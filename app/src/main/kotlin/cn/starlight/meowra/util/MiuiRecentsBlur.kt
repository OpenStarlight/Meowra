package cn.starlight.meowra.util

import android.app.Activity
import android.content.Context
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import cn.starlight.meowra.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

internal object MiuiRecentsBlur {
    private const val addedByApp = "gallery_recents_blur_added"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val changes = Mutex()
    private val windows = mutableMapOf<Activity, () -> Unit>()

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
            if (deferred) delay(400)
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
        val user = Process.myUid() / 100_000
        val key = "miui_recents_privacy_thumbnail_blur"
        val pkg = context.packageName
        val old = Settings.System.getString(context.contentResolver, key) ?: return false
        if (old == "null" || !old.matches(Regex("[A-Za-z0-9_.,]*")) || !pkg.matches(Regex("[A-Za-z0-9_.]+"))) return false
        val packages = if (old.isEmpty()) emptyList() else old.split(',')
        if ((pkg in packages) == enabled) return enabled || preferences.edit().remove(addedByApp).commit()
        val next = (if (enabled) packages + pkg else packages - pkg).joinToString(",")
        val read = "/system/bin/settings --user $user get system $key"
        val command = $$"""
            [ "$(/system/bin/id -u)" = 0 ] || exit 11
            list=$($$read) || exit 12
            [ "$list" = '$$old' ] || exit 13
            echo writing
            /system/bin/settings --user $$user put system $$key '$$next' || exit 14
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
            preferences.edit().remove(addedByApp).commit()
        }
        return false
    }
}
