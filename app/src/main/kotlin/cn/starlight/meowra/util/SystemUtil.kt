package cn.starlight.meowra.util

import android.Manifest
import android.app.Activity
import android.app.LocaleManager
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.Settings
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cn.starlight.meowra.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

internal object SystemUtil {
    val isMiuiOrHyperOs by lazy {
        listOf("ro.mi.os.version.name", "ro.miui.ui.version.name").any { key ->
            runCatching {
                val process = ProcessBuilder("/system/bin/getprop", key).start()
                try {
                    process.waitFor(1, TimeUnit.SECONDS) && process.exitValue() == 0 &&
                        process.inputStream.bufferedReader().use { !it.readLine().isNullOrBlank() }
                } finally {
                    if (process.isAlive) process.destroyForcibly()
                }
            }.getOrDefault(false)
        }
    }

    private val rootCheckMutex = Mutex()

    @Volatile
    private var rootResult: Boolean? = null

    suspend fun hasRoot(): Boolean = rootResult ?: rootCheckMutex.withLock {
        rootResult ?: runInterruptible(Dispatchers.IO) {
            val process = runCatching {
                ProcessBuilder("su", "-c", "exec /system/bin/id -u").redirectError(File("/dev/null")).start()
            }.getOrNull()
            if (process == null) {
                false
            } else {
                try {
                    process.waitFor(25, TimeUnit.SECONDS) && process.exitValue() == 0 &&
                        runCatching { process.inputStream.bufferedReader().use { it.readLine()?.trim() == "0" } }
                            .getOrDefault(false)
                } finally {
                    if (process.isAlive) process.destroyForcibly()
                }
            }
        }.also { rootResult = it }
    }

    private val userId get() = Process.myUid() / 100_000

    fun windowBrightness(window: Window): Float = window.attributes.screenBrightness.takeIf { it >= 0f }
        ?: (Settings.System.getInt(window.context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f)

    fun setWindowBrightness(window: Window, brightness: Float) {
        window.attributes = window.attributes.apply { screenBrightness = brightness }
    }

    fun hasStoragePermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun requestStoragePermission(
        context: Context,
        allFiles: ActivityResultLauncher<Intent>,
        legacy: ActivityResultLauncher<Array<String>>,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                allFiles.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null)))
            } catch (_: ActivityNotFoundException) {
                allFiles.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    object AppLocales {
        fun localizedContext(context: Context): Context {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return context
            val tag = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", null)
            if (tag.isNullOrEmpty()) return context
            val config = Configuration(context.resources.configuration)
            config.setLocales(LocaleList.forLanguageTags(tag))
            return context.createConfigurationContext(config)
        }

        fun migrate(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
            val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            if (!preferences.contains("language")) return
            val manager = context.getSystemService(LocaleManager::class.java)
            if (manager != null && manager.applicationLocales.isEmpty) {
                manager.applicationLocales = LocaleList.forLanguageTags(preferences.getString("language", ""))
            }
            preferences.edit { remove("language") }
        }

        fun getTag(context: Context): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales?.get(0)?.toLanguageTag()
        } else {
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", null)
        }

        fun setTag(activity: Activity, tag: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(tag)
            } else {
                activity.getSharedPreferences("settings", Context.MODE_PRIVATE).edit { putString("language", tag) }
                activity.recreate()
            }
        }
    }

    // 获取系统壁纸，需要 Root 权限
    @Suppress("MissingPermission")
    suspend fun captureBackgroundWallpaper(context: Context): String? = withContext(Dispatchers.IO) {
        val target = runCatching {
            val directory = File(context.filesDir, "backgrounds").apply { mkdirs() }
            File.createTempFile("wallpaper_", ".img", directory)
        }.getOrNull() ?: return@withContext null
        var keep = false
        try {
            val manager = WallpaperManager.getInstance(context)
            runCatching {
                manager.getWallpaperFile(WallpaperManager.FLAG_SYSTEM)?.let { descriptor ->
                    ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            var preview = runCatching { decodeImageBitmap(target, 256) }.getOrNull()
            if (preview == null) {
                val hyperOs = "/data/system/theme_magic/users/$userId/wallpaper/image"
                val system = "/data/system/users/$userId"
                val paths = listOf("$hyperOs/home_wallpaper.jpg", "$hyperOs/home_wallpaper.png", "$system/wallpaper", "$system/wallpaper_orig")
                val command = "[ \"$(/system/bin/id -u)\" = 0 ] || exit 1; best=; for file in ${paths.joinToString(" ")}; do " +
                        $$"[ -s \"$file\" ] && [ -r \"$file\" ] || continue; " +
                        $$"if [ -z \"$best\" ] || [ \"$file\" -nt \"$best\" ]; then best=$file; fi; " +
                        $$"done; [ -n \"$best\" ] && exec cat \"$best\""
                val process = runCatching {
                    ProcessBuilder("su", "-c", command).redirectOutput(target).redirectError(File("/dev/null")).start()
                }.getOrNull()
                if (process != null) {
                    try {
                        if (process.waitFor(25, TimeUnit.SECONDS) && process.exitValue() == 0) {
                            preview = runCatching { decodeImageBitmap(target, 256) }.getOrNull()
                        }
                    } finally {
                        if (process.isAlive) process.destroyForcibly()
                    }
                }
            }
            preview?.recycle()
            ensureActive()
            keep = preview != null
            target.name.takeIf { keep }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        } finally {
            if (!keep) target.delete()
        }
    }

    class WindowProtection(
        private val activity: Activity,
        private val lifecycle: Lifecycle,
        private val blockScreenCapture: Boolean,
        private val hideRecentsPreview: Boolean,
        useBlur: Boolean,
    ) {
        private val blurRecents = hideRecentsPreview && useBlur

        // 相册和单图在转场时可能同时可见
        private var visiblePages = 0
        private var hidingPreview = false
        private val legacyObserver = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
            hideRecentsPreview && !blockScreenCapture
        ) {
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> activity.window.addFlags(FLAG_SECURE)
                    Lifecycle.Event.ON_RESUME -> activity.window.clearFlags(FLAG_SECURE)
                    else -> Unit
                }
            }
        } else null

        fun enter() {
            if (++visiblePages != 1) return
            if (blockScreenCapture) activity.window.addFlags(FLAG_SECURE)
            if (hideRecentsPreview) {
                if (blurRecents) MiuiRecentsBlur.enable(activity, ::hidePreview) else hidePreview()
            }
        }

        private fun hidePreview() {
            if (hidingPreview || visiblePages == 0) return
            hidingPreview = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.setRecentsScreenshotEnabled(false)
            } else if (legacyObserver != null) {
                if (lifecycle.currentState != Lifecycle.State.RESUMED) activity.window.addFlags(FLAG_SECURE)
                lifecycle.addObserver(legacyObserver)
            }
        }

        fun leave() {
            if (--visiblePages != 0) return
            if (blurRecents) MiuiRecentsBlur.restore(activity)
            if (blockScreenCapture) activity.window.clearFlags(FLAG_SECURE)
            if (hidingPreview) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    activity.setRecentsScreenshotEnabled(true)
                } else if (legacyObserver != null) {
                    lifecycle.removeObserver(legacyObserver)
                    activity.window.clearFlags(FLAG_SECURE)
                }
                hidingPreview = false
            }
        }
    }

    object MiuiRecentsBlur {
        private const val addedByApp = "gallery_recents_blur_added"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val changes = Mutex()
        private val windows = mutableMapOf<Activity, () -> Unit>()

        suspend fun settingsIntent(context: Context): Intent? = withContext(Dispatchers.IO) {
            Intent("com.android.settings.action.PRIVACY_THUMBNAIL_BLUR_SETTING").setPackage("com.android.settings")
                .takeIf { it.resolveActivityInfo(context.packageManager, 0)?.exported == true && SystemUtil.isMiuiOrHyperOs }
        }

        fun enable(activity: Activity, onFailure: () -> Unit) {
            windows[activity] = onFailure
            update(activity.applicationContext, enabled = true)
        }

        // 仅在配置变化时等待新窗口接管，正常离开相册或冷启动时立即清理
        fun restore(activity: Activity) {
            val removed = windows.remove(activity) != null
            if (windows.isNotEmpty()) return
            val preferences = activity.getSharedPreferences("settings", Context.MODE_PRIVATE)
            if (!removed && !changes.isLocked && !preferences.getBoolean(addedByApp, false)) return
            update(activity.applicationContext, enabled = false, deferred = activity.isChangingConfigurations)
        }

        private fun update(context: Context, enabled: Boolean, deferred: Boolean = false) {
            scope.launch {
                if (deferred) delay(400.milliseconds)
                changes.withLock {
                    if (enabled != windows.isNotEmpty()) return@withLock
                    val success = withContext(Dispatchers.IO) {
                        if (!SystemUtil.isMiuiOrHyperOs || !SystemUtil.hasRoot()) return@withContext false
                        runCatching { updateList(context, enabled) }.getOrDefault(false)
                    }
                    if (!success && enabled == windows.isNotEmpty()) {
                        if (enabled) windows.values.forEach { it() }
                        Toast.makeText(context, R.string.extension_force_blur_recents_preview_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        private fun updateList(context: Context, enabled: Boolean): Boolean {
            val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            if (!enabled && !preferences.getBoolean(addedByApp, false)) return true
            val key = "miui_recents_privacy_thumbnail_blur"
            val pkg = context.packageName
            val old = Settings.System.getString(context.contentResolver, key) ?: return false
            if (old == "null" || !old.matches(Regex("[A-Za-z0-9_.,]*")) || !pkg.matches(Regex("[A-Za-z0-9_.]+"))) return false
            val packages = if (old.isEmpty()) emptyList() else old.split(',')
            if ((pkg in packages) == enabled) return enabled || preferences.edit().remove(addedByApp).commit()
            val next = (if (enabled) packages + pkg else packages - pkg).joinToString(",")
            val read = "/system/bin/settings --user $userId get system $key"
            val command = $$"""
                [ "$(/system/bin/id -u)" = 0 ] || exit 11
                list=$($$read) || exit 12
                [ "$list" = '$$old' ] || exit 13
                echo writing
                /system/bin/settings --user $$userId put system $$key '$$next' || exit 14
                list=$($$read) || exit 15
                [ "$list" = '$$next' ] || exit 16
                echo verified
            """.trimIndent()
            // 写前持久化，进程被终止后也能在下次启动时清理临时添加的包名
            if (enabled && !preferences.edit().putBoolean(addedByApp, true).commit()) return false
            var attempted = false
            val verified = runCatching {
                val su = ProcessBuilder("su", "-c", command).redirectError(File("/dev/null")).start()
                try {
                    attempted = true
                    su.outputStream.close()
                    if (!su.waitFor(20, TimeUnit.SECONDS)) return@runCatching false
                    val reply = su.inputStream.bufferedReader().use { it.readLines() }
                    attempted = "writing" in reply
                    su.exitValue() == 0 && attempted && "verified" in reply
                } finally {
                    if (su.isAlive) su.destroyForcibly()
                }
            }.getOrDefault(false)
            if (verified) return enabled || preferences.edit().remove(addedByApp).commit()
            val current = runCatching { Settings.System.getString(context.contentResolver, key) }.getOrNull()
            if ((enabled && !attempted) || (current != null && current != "null" && pkg !in current.split(','))) {
                preferences.edit(commit = true) { remove(addedByApp) }
            }
            return false
        }
    }
}
