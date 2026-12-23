package cn.starlight.meowra

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import cn.starlight.meowra.browser.BrowserLoadingIndicator
import cn.starlight.meowra.ui.AppLanguage
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.browser.BrowserSettings
import cn.starlight.meowra.browser.BrowserUserAgent
import cn.starlight.meowra.browser.BrowserWarmup
import cn.starlight.meowra.browser.extractPixivPid
import cn.starlight.meowra.ui.BackgroundCrop
import cn.starlight.meowra.ui.BackgroundCropRatio
import cn.starlight.meowra.ui.BackgroundSettings
import cn.starlight.meowra.ui.BackgroundSource
import cn.starlight.meowra.ui.BottomBarSettings
import cn.starlight.meowra.ui.GalleryProtectionScope
import cn.starlight.meowra.ui.GallerySettings
import cn.starlight.meowra.ui.GalleryStorageLocation
import cn.starlight.meowra.ui.HiddenGalleryMoveResult
import cn.starlight.meowra.ui.GalleryStore
import cn.starlight.meowra.ui.InteractionSettings
import cn.starlight.meowra.ui.LocalGallerySettings
import cn.starlight.meowra.ui.MeowraTheme
import cn.starlight.meowra.ui.PageGestureMode
import cn.starlight.meowra.ui.PaletteSettings
import cn.starlight.meowra.ui.PaletteSpec
import cn.starlight.meowra.ui.PaletteStyle
import cn.starlight.meowra.ui.ThemeMode
import cn.starlight.meowra.ui.ThemePalette
import cn.starlight.meowra.ui.MeowraPage
import cn.starlight.meowra.ui.PrivateAlbumAuthTimeout
import cn.starlight.meowra.ui.screen.HomePostcardSession
import cn.starlight.meowra.ui.screen.HomePostcardTheme
import cn.starlight.meowra.ui.screen.MeowraScreen
import cn.starlight.meowra.util.MiuiRecentsBlur
import cn.starlight.meowra.util.PrivateAlbumAuthentication
import cn.starlight.meowra.util.PrivateAlbumSession
import cn.starlight.meowra.util.SystemUtil
import cn.starlight.meowra.util.backgroundColor
import cn.starlight.meowra.util.backgroundFile
import cn.starlight.meowra.util.pruneGalleryShares
import cn.starlight.meowra.util.rememberBackgroundBitmap
import cn.starlight.meowra.util.readConfigurations
import cn.starlight.meowra.util.writeConfigurations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val preferences by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val privateAlbumAuthentication = PrivateAlbumAuthentication(this)
    private val privateAlbumSession by lazy { ViewModelProvider(this)[PrivateAlbumSession::class.java] }
    private var language by mutableStateOf(AppLanguage.System)
    private var rootAvailable by mutableStateOf<Boolean?>(null)
    private var pendingSharedPixivPid by mutableStateOf<String?>(null)

    private fun receivePixivLookup(intent: Intent) {
        if (intent.action == PixivShareActivity.ACTION_LOOKUP) {
            intent.getStringExtra(PixivShareActivity.EXTRA_PID)
                ?.takeIf { extractPixivPid(it) == it }
                ?.let { pendingSharedPixivPid = it }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val tag = newBase.getSharedPreferences("settings", MODE_PRIVATE).getString("language", null)
            if (!tag.isNullOrEmpty()) {
                val config = Configuration(newBase.resources.configuration)
                config.setLocales(LocaleList.forLanguageTags(tag))
                super.attachBaseContext(newBase.createConfigurationContext(config))
                return
            }
        }
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (lastNonConfigurationInstance == null) MiuiRecentsBlur.restore(this)
        if (savedInstanceState == null) receivePixivLookup(intent)
        else pendingSharedPixivPid = savedInstanceState.getString(PixivShareActivity.EXTRA_PID)
        enableEdgeToEdge()
        val homePostcards = ViewModelProvider(this)[HomePostcardSession::class.java]
        val gallery = GalleryStore(applicationContext)
        lifecycleScope.launch {
            val available = SystemUtil.hasRoot()
            gallery.initializeRoot(available)
            rootAvailable = available
        }
        lifecycleScope.launch(Dispatchers.IO) { pruneGalleryShares(applicationContext) }
        var configurations by mutableStateOf(preferences.readConfigurations())
        var launchCount by mutableLongStateOf(preferences.getLong("browser_launch_count", 0L))
        var highQualitySave by mutableStateOf(preferences.getBoolean("high_quality_save", false))
        var privateAlbumAuthTimeout by mutableStateOf(
            preferences.getString("gallery_private_album_auth_timeout", null).let { saved ->
                PrivateAlbumAuthTimeout.entries.firstOrNull { it.name == saved }
            } ?: PrivateAlbumAuthTimeout.FifteenMinutes,
        )
        var gallerySettings by mutableStateOf(
            GallerySettings(
                maskSensitiveContent = preferences.getBoolean("gallery_mask_sensitive_content", false),
                protectionScope = preferences.getStringSet("gallery_protection_scope", null)?.let { saved ->
                    GalleryProtectionScope.entries.filterTo(mutableSetOf()) { it.name in saved }
                } ?: GallerySettings().protectionScope,
                blockScreenCapture = preferences.getBoolean("gallery_block_screen_capture", true),
                hideRecentsPreview = preferences.getBoolean("gallery_hide_recents_preview", false),
                forceBlurRecentsPreview = preferences.getBoolean("gallery_force_blur_recents_preview", false),
            ),
        )
        var browserSettings by mutableStateOf(
            BrowserSettings(
                operationGestures = preferences.getBoolean("browser_operation_gestures", false),
                swapButtons = preferences.getBoolean("swap_browser_buttons", false),
                disableCache = preferences.getBoolean("browser_disable_cache", false),
                userAgent = BrowserUserAgent.entries.firstOrNull {
                    it.name == preferences.getString("browser_user_agent_preset", null)
                } ?: BrowserUserAgent.System,
                loadingIndicator = preferences.getString("browser_loading_indicator", null).let { saved ->
                    BrowserLoadingIndicator.entries.firstOrNull { it.name == saved }
                } ?: BrowserLoadingIndicator.Timeout,
                refererFix = preferences.getBoolean("pixiv_referer_fix", false),
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && preferences.contains("language")) {
            val manager = getSystemService(LocaleManager::class.java)
            if (manager != null && manager.applicationLocales.isEmpty) {
                manager.applicationLocales = LocaleList.forLanguageTags(preferences.getString("language", ""))
            }
            preferences.edit { remove("language") }
        }
        var appearance by mutableStateOf(Appearance.entries.firstOrNull { it.name == preferences.getString("appearance", null) } ?: Appearance.Material)
        var themeMode by mutableStateOf(ThemeMode.entries.firstOrNull { it.name == preferences.getString("theme_mode", null) } ?: ThemeMode.System)
        val savedHomeStyle = preferences.getString("home_postcard_theme", null)
        var homePostcardTheme by mutableStateOf(HomePostcardTheme.entries.firstOrNull { it.name == savedHomeStyle })
        val savedPalette = preferences.getString("theme_palette", null)
        val savedStyle = preferences.getString("palette_style", null)
        val savedSpec = preferences.getString("palette_spec", null)
        var palette by mutableStateOf(
            PaletteSettings(
                source = ThemePalette.entries.firstOrNull { it.name == savedPalette } ?: ThemePalette.Default,
                customColor = preferences.getInt("custom_theme_color", checkNotNull(ThemePalette.Blue.seed).toArgb()),
                style = PaletteStyle.entries.firstOrNull { it.name == savedStyle } ?: PaletteStyle.TonalSpot,
                preferredSpec = PaletteSpec.entries.firstOrNull { it.name == savedSpec } ?: PaletteSpec.Spec2021,
                amoled = preferences.getBoolean("amoled", false),
            ),
        )
        var bottomBar by mutableStateOf(
            BottomBarSettings(
                blur = preferences.getBoolean("bottom_bar_blur", false),
                floating = preferences.getBoolean("bottom_bar_floating", false),
                glass = preferences.getBoolean("bottom_bar_glass", false),
            ),
        )
        val defaultInteraction = InteractionSettings()
        var interaction by mutableStateOf(
            InteractionSettings(
                predictiveBack = preferences.getBoolean("predictive_back", defaultInteraction.predictiveBack),
                swipeDismiss = preferences.getBoolean("swipe_dismiss", defaultInteraction.swipeDismiss),
                pageGesture = PageGestureMode.entries.firstOrNull { it.name == preferences.getString("page_gesture", null) }
                    ?: defaultInteraction.pageGesture,
                pageScale = preferences.getInt("page_scale", defaultInteraction.pageScale).coerceIn(80, 110),
            ),
        )
        val defaultBackground = BackgroundSettings()
        var background by mutableStateOf(
            BackgroundSettings(
                source = BackgroundSource.entries.firstOrNull { it.name == preferences.getString("background_source", null) }
                    ?: defaultBackground.source,
                image = preferences.getString("background_image", null),
                wallpaperImage = preferences.getString("background_wallpaper_image", null),
                crop = BackgroundCrop(
                    preferences.getFloat("background_crop_x", 0.5f).coerceIn(0f, 1f),
                    preferences.getFloat("background_crop_y", 0.5f).coerceIn(0f, 1f),
                    preferences.getFloat("background_crop_zoom", 1f).coerceIn(1f, 6f),
                    preferences.getInt("background_crop_turns", 0).coerceIn(0, 3),
                    BackgroundCropRatio.entries.firstOrNull { it.name == preferences.getString("background_crop_ratio", null) }
                        ?: BackgroundCropRatio.Screen,
                ),
                cardOpacity = preferences.getInt("background_card_opacity", defaultBackground.cardOpacity).coerceIn(10, 91),
                blur = preferences.getInt("background_blur", defaultBackground.blur).coerceIn(0, 100),
                scrim = preferences.getInt("background_scrim", defaultBackground.scrim).coerceIn(-100, 100),
                showOnContentPages = preferences.getBoolean("background_show_on_content_pages", defaultBackground.showOnContentPages),
            ),
        )
        setContent {
            var page by rememberSaveable { mutableStateOf(MeowraPage.Home) }
            var viewport by remember { mutableStateOf(IntSize.Zero) }
            val view = LocalView.current
            val warmBrowser = page == MeowraPage.Home && viewport != IntSize.Zero &&
                configurations.enabledIds.isNotEmpty()
            LaunchedEffect(warmBrowser, view) {
                if (warmBrowser) {
                    withFrameNanos { view.post { BrowserWarmup.start(applicationContext) } }
                }
            }
            val scope = rememberCoroutineScope()
            val wallpaper = background.source == BackgroundSource.Wallpaper && background.wallpaperImage != null
            val picture = rememberBackgroundBitmap(when {
                wallpaper -> background.wallpaperImage
                background.source != BackgroundSource.None -> background.image
                else -> null
            }).bitmap
            val crop = if (wallpaper) BackgroundCrop() else background.crop
            val backgroundSeed = if (palette.source == ThemePalette.Background && picture != null) {
                val size = viewport
                val seed by produceState<Int?>(null, picture, crop, size) {
                    value = withContext(Dispatchers.Default) { backgroundColor(picture, crop, size) }
                }
                seed
            } else null
            val dark = when (themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            val displayPalette = palette.copy(backgroundSeed = backgroundSeed)
            val systemDensity = LocalDensity.current
            val scale = interaction.pageScale / 100f
            CompositionLocalProvider(
                LocalDensity provides Density(systemDensity.density * scale, systemDensity.fontScale),
                LocalGallerySettings provides gallerySettings,
            ) {
                MeowraTheme(appearance, dark, displayPalette) {
                    Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }) {
                        MeowraScreen(
                            page = page,
                            homePostcard = homePostcards.postcard(homePostcardTheme),
                            homePostcardTheme = homePostcardTheme,
                            appearance = appearance,
                            language = language,
                            themeMode = themeMode,
                            palette = displayPalette,
                            bottomBar = bottomBar,
                            interaction = interaction,
                            background = background,
                            backgroundImage = picture,
                            viewport = viewport,
                            configurations = configurations,
                            gallery = gallery,
                            privateAlbumSession = privateAlbumSession,
                            authenticatePrivateAlbum = privateAlbumAuthentication::authenticate,
                            privateAlbumAuthTimeout = privateAlbumAuthTimeout,
                            onPrivateAlbumAuthTimeoutChange = { timeout ->
                                if (privateAlbumAuthTimeout != timeout) {
                                    privateAlbumSession.clear()
                                    privateAlbumAuthTimeout = timeout
                                    preferences.edit { putString("gallery_private_album_auth_timeout", timeout.name) }
                                }
                            },
                            hiddenGalleryStorage = gallery.storageLocation == GalleryStorageLocation.Hidden,
                            galleryStorageBusy = gallery.migrating,
                            launchCount = launchCount,
                            rootAvailable = rootAvailable,
                            browserSettings = browserSettings,
                            highQualitySave = highQualitySave,
                            sharedPixivPid = pendingSharedPixivPid,
                            onSharedPixivLookupConsumed = { pendingSharedPixivPid = null },
                            onNavigate = { page = it },
                            onConfigurationsChange = {
                                configurations = it
                                preferences.writeConfigurations(it)
                            },
                            onBrowserStart = {
                                launchCount++
                                preferences.edit { putLong("browser_launch_count", launchCount) }
                            },
                            onResetLaunchCount = {
                                launchCount = 0L
                                preferences.edit { putLong("browser_launch_count", launchCount) }
                            },
                            onGallerySettingsChange = {
                                if ((gallerySettings.forceBlurRecentsPreview && !it.forceBlurRecentsPreview) ||
                                    (gallerySettings.hideRecentsPreview && !it.hideRecentsPreview)
                                ) {
                                    MiuiRecentsBlur.restore(this@MainActivity)
                                }
                                gallerySettings = it
                                preferences.edit {
                                    putBoolean("gallery_mask_sensitive_content", it.maskSensitiveContent)
                                    putStringSet("gallery_protection_scope", it.protectionScope.mapTo(mutableSetOf()) { scope -> scope.name })
                                    putBoolean("gallery_block_screen_capture", it.blockScreenCapture)
                                    putBoolean("gallery_hide_recents_preview", it.hideRecentsPreview)
                                    putBoolean("gallery_force_blur_recents_preview", it.forceBlurRecentsPreview)
                                }
                            },
                            onHiddenGalleryStorageChange = { enabled ->
                                if (rootAvailable == true && !gallery.migrating) {
                                    lifecycleScope.launch {
                                        val message = when (gallery.setHiddenStorage(enabled)) {
                                            HiddenGalleryMoveResult.Completed -> null
                                            HiddenGalleryMoveResult.CleanupPending -> R.string.gallery_move_cleanup_pending
                                            HiddenGalleryMoveResult.Failed -> R.string.gallery_move_failed
                                        }
                                        message?.let { Toast.makeText(applicationContext, it, Toast.LENGTH_LONG).show() }
                                    }
                                }
                            },
                            onBrowserSettingsChange = {
                                browserSettings = it
                                preferences.edit {
                                    putBoolean("browser_operation_gestures", it.operationGestures)
                                    putBoolean("swap_browser_buttons", it.swapButtons)
                                    putBoolean("browser_disable_cache", it.disableCache)
                                    putString("browser_user_agent_preset", it.userAgent.name)
                                    putString("browser_loading_indicator", it.loadingIndicator.name)
                                    putBoolean("pixiv_referer_fix", it.refererFix)
                                }
                            },
                            onHighQualitySaveChange = {
                                highQualitySave = it
                                preferences.edit { putBoolean("high_quality_save", it) }
                            },
                            onAppearanceChange = {
                                appearance = it
                                preferences.edit { putString("appearance", it.name) }
                            },
                            onLanguageChange = {
                                if (language != it) {
                                    language = it
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(it.tag)
                                    } else {
                                        preferences.edit { putString("language", it.tag) }
                                        recreate()
                                    }
                                }
                            },
                            onThemeModeChange = {
                                themeMode = it
                                preferences.edit { putString("theme_mode", it.name) }
                            },
                            onHomePostcardThemeChange = {
                                homePostcardTheme = it
                                preferences.edit { putString("home_postcard_theme", it?.name) }
                            },
                            onPaletteChange = {
                                palette = it
                                preferences.edit {
                                    putString("theme_palette", it.source.name)
                                    putInt("custom_theme_color", it.customColor)
                                    putString("palette_style", it.style.name)
                                    putString("palette_spec", it.preferredSpec.name)
                                    putBoolean("amoled", it.amoled)
                                }
                            },
                            onBottomBarChange = {
                                bottomBar = it
                                preferences.edit {
                                    putBoolean("bottom_bar_blur", it.blur)
                                    putBoolean("bottom_bar_floating", it.floating)
                                    putBoolean("bottom_bar_glass", it.glass)
                                }
                            },
                            onInteractionChange = {
                                interaction = it
                                preferences.edit {
                                    putBoolean("predictive_back", it.predictiveBack)
                                    putBoolean("swipe_dismiss", it.swipeDismiss)
                                    putString("page_gesture", it.pageGesture.name)
                                    putInt("page_scale", it.pageScale)
                                }
                            },
                            onBackgroundChange = {
                                val oldImage = background.image
                                val oldWallpaper = background.wallpaperImage
                                background = it
                                preferences.edit {
                                    putString("background_source", it.source.name)
                                    putString("background_image", it.image)
                                    putString("background_wallpaper_image", it.wallpaperImage)
                                    putFloat("background_crop_x", it.crop.x)
                                    putFloat("background_crop_y", it.crop.y)
                                    putFloat("background_crop_zoom", it.crop.zoom)
                                    putInt("background_crop_turns", it.crop.turns)
                                    putString("background_crop_ratio", it.crop.ratio.name)
                                    putInt("background_card_opacity", it.cardOpacity)
                                    putInt("background_blur", it.blur)
                                    putInt("background_scrim", it.scrim)
                                    putBoolean("background_show_on_content_pages", it.showOnContentPages)
                                }
                                if (oldImage != null && oldImage != it.image) scope.launch(Dispatchers.IO) { backgroundFile(oldImage).delete() }
                                if (oldWallpaper != null && oldWallpaper != it.wallpaperImage) scope.launch(Dispatchers.IO) { backgroundFile(oldWallpaper).delete() }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receivePixivLookup(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PixivShareActivity.EXTRA_PID, pendingSharedPixivPid)
    }

    override fun onDestroy() {
        MiuiRecentsBlur.restore(this)
        privateAlbumAuthentication.cancel()
        super.onDestroy()
    }

    // 重新检测语言
    override fun onResume() {
        super.onResume()
        val tag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getSystemService(LocaleManager::class.java)?.applicationLocales?.get(0)?.toLanguageTag()
        } else {
            preferences.getString("language", null)
        }
        language = AppLanguage.entries.firstOrNull { it.tag == tag } ?: AppLanguage.System
    }
}
