package cn.starlight.meowra.hook.pixiv

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.downloadBrowserOriginal
import cn.starlight.meowra.browser.isPixivOriginal
import cn.starlight.meowra.browser.resolvePixivOriginalLinks
import cn.starlight.meowra.hook.HookSettings
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.GalleryAlbum
import cn.starlight.meowra.ui.GalleryDuplicateCheck
import cn.starlight.meowra.ui.GallerySettings
import cn.starlight.meowra.ui.GalleryStore
import cn.starlight.meowra.ui.LocalGallerySettings
import cn.starlight.meowra.ui.MeowraTheme
import cn.starlight.meowra.ui.ThemeMode
import cn.starlight.meowra.ui.albumName
import cn.starlight.meowra.ui.readPalette
import cn.starlight.meowra.ui.screen.GalleryDestinationDialog
import cn.starlight.meowra.ui.screen.GalleryDuplicateDialog
import cn.starlight.meowra.ui.screen.HomePostcardSession
import cn.starlight.meowra.ui.screen.readHomePostcardTheme
import cn.starlight.meowra.ui.widget.BrowserDownloadProgressDialog
import cn.starlight.meowra.ui.widget.EditorNameField
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.util.SystemUtil
import cn.starlight.meowra.util.gallery.PrivateAlbumAuthentication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import java.io.File
import java.net.URI

class PixivSaveActivity : ComponentActivity() {
    private val authentication = PrivateAlbumAuthentication(this)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SystemUtil.AppLocales.localizedContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (callingPackage != PixivPackage) {
            finish()
            return
        }
        HookSettings.connect(this)
        val pid = intent.getLongExtra("pid", 0)
        val page = intent.getIntExtra("page", -1)
        if (!HookSettings.pixivEnabled || pid <= 0L || page < 0) {
            finish()
            return
        }
        val original = runCatching { URI(intent.getStringExtra("original").orEmpty()) }.getOrNull()?.takeIf { it.isPixivOriginal() }
        enableEdgeToEdge()
        val preferences = getSharedPreferences("settings", MODE_PRIVATE)
        val appearance = Appearance.entries.firstOrNull { it.name == preferences.getString("appearance", null) } ?: Appearance.Material
        val themeMode = preferences.getString("theme_mode", null)
        val palette = preferences.readPalette()
        val postcard = if (preferences.getBoolean("full_postcard_theme", false)) {
            preferences.readHomePostcardTheme() ?: HomePostcardSession.randomTheme
        } else null
        val scale = preferences.getInt("page_scale", 100).coerceIn(80, 110) / 100f
        val gallerySettings = GallerySettings(
            maskSensitiveContent = preferences.getBoolean("gallery_mask_sensitive_content", false),
            checkDuplicatesOnSave = preferences.getBoolean("gallery_check_duplicates_on_save", true),
        )
        val gallery = GalleryStore(applicationContext)
        val state = ViewModelProvider(this)[PixivSaveState::class.java]
        setContent {
            val dark = when (themeMode) {
                ThemeMode.Dark.name -> true
                ThemeMode.Light.name -> false
                else -> isSystemInDarkTheme()
            }
            val density = LocalDensity.current
            var selected by rememberSaveable { mutableStateOf<String?>(null) }
            var creating by rememberSaveable { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(Unit) {
                if (!gallery.awaitLoaded()) {
                    Toast.makeText(applicationContext, R.string.hook_gallery_unavailable, Toast.LENGTH_LONG).show()
                    finish()
                }
            }
            LaunchedEffect(state.result) {
                state.result?.let { saved ->
                    val message = if (saved) R.string.browser_image_saved_to_gallery else R.string.browser_image_save_failed
                    Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * scale, density.fontScale),
                LocalGallerySettings provides gallerySettings,
            ) {
                val dialog: @Composable () -> Unit = {
                    val duplicate = state.duplicateCheck.pending
                    when {
                        !HookSettings.pixivEnabled -> LaunchedEffect(Unit) { finish() }
                        duplicate != null -> GalleryDuplicateDialog(duplicate)
                        state.saving -> BrowserDownloadProgressDialog(state.progress)
                        creating -> {
                            val name = rememberTextFieldState()
                            val clean = albumName(name.text.toString())
                            val duplicate = gallery.albums.any { it.name.equals(clean, ignoreCase = true) }
                            var busy by remember { mutableStateOf(false) }
                            MeowraActionDialog(
                                title = stringResource(R.string.gallery_create),
                                bottomAligned = true,
                                onDismiss = { if (!busy) creating = false },
                                confirmLabel = stringResource(R.string.config_save),
                                canConfirm = clean != null && !duplicate && !busy && !gallery.migrating,
                                onConfirm = {
                                    if (clean != null && !busy) {
                                        busy = true
                                        scope.launch {
                                            val album = gallery.createAlbum(clean)
                                            busy = false
                                            if (album == null) {
                                                Toast.makeText(applicationContext, R.string.gallery_album_save_failed, Toast.LENGTH_SHORT).show()
                                            } else {
                                                selected = album.id
                                                creating = false
                                            }
                                        }
                                    }
                                },
                            ) {
                                EditorNameField(name, stringResource(R.string.gallery_name), duplicate, active = true, enabled = !busy)
                            }
                        }
                        else -> GalleryDestinationDialog(
                            store = gallery,
                            selectedId = selected,
                            onSelectionChange = { selected = it },
                            enabled = !gallery.migrating,
                            bottomAligned = true,
                            onDismiss = { finish() },
                            onCreateAlbum = { creating = true },
                            authorizeAlbum = { album, authorized ->
                                if (!album.isPrivate) authorized()
                                else authentication.authenticate(getString(R.string.gallery_album_private)) { if (it) authorized() }
                            },
                            onSelect = { album ->
                                if (HookSettings.pixivEnabled) {
                                    state.save(gallery, album, pid, page, original, cacheDir, gallerySettings.checkDuplicatesOnSave)
                                }
                            },
                        )
                    }
                }
                MeowraTheme(appearance, dark, palette, postcard?.colors(dark)) {
                    if (appearance == Appearance.Material) dialog()
                    else MiuixScaffold(containerColor = Color.Transparent) { dialog() }
                }
            }
        }
    }

    override fun onDestroy() {
        authentication.cancel()
        super.onDestroy()
    }
}

internal class PixivSaveState : ViewModel() {
    val duplicateCheck = GalleryDuplicateCheck()
    var saving by mutableStateOf(false)
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    var result by mutableStateOf<Boolean?>(null)
        private set

    fun save(gallery: GalleryStore, album: GalleryAlbum, pid: Long, page: Int, original: URI?, cache: File, checkDuplicates: Boolean) {
        if (saving) return
        saving = true
        progress = null
        viewModelScope.launch {
            result = try {
                withContext(Dispatchers.IO) {
                    val file = File.createTempFile("pixiv-", ".image", cache)
                    try {
                        val agent = System.getProperty("http.agent").orEmpty()
                        suspend fun saveImage(url: URI): Boolean? {
                            val type = downloadBrowserOriginal(url, agent, file, refererFix = true) { progress = it } ?: return null
                            return HookSettings.pixivEnabled && gallery.addImage(
                                album, file, url.path.substringAfterLast('/'), type, duplicateCheck.takeIf { checkDuplicates },
                            )
                        }
                        original?.let { saveImage(it) }
                            ?: resolvePixivOriginalLinks(pid.toString(), agent)?.getOrNull(page)?.let { saveImage(URI(it)) }
                            ?: false
                    } finally {
                        file.delete()
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) {
                    saving = false
                    throw error
                }
                false
            }
        }
    }
}
