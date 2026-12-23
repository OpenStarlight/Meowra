package cn.starlight.meowra.ui.screen

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserSession
import cn.starlight.meowra.browser.BrowserSource
import cn.starlight.meowra.browser.BrowserSettings
import cn.starlight.meowra.ui.*
import cn.starlight.meowra.ui.widget.*
import cn.starlight.meowra.util.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.TabRow as MiuixTabRow
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixProgressIndicator
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.BottomSplitScreen1
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.Rocket
import top.yukonga.miuix.kmp.icon.symbol.Slideshow
import top.yukonga.miuix.kmp.icon.symbol.Sort2
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.ThemeCategories
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.runtime.NavChange
import top.yukonga.miuix.kmp.nav.transition.NavSettlePhase
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.window.WindowListPopup
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds

private data object MainRoute : NavKey
private data object ThemeRoute : NavKey
private data object AboutRoute : NavKey
private data object ReferencesRoute : NavKey
private data object BrowserSettingsRoute : NavKey
private data object GallerySettingsRoute : NavKey
private data object GalleryContentProtectionRoute : NavKey
private data object ExtensionSettingsRoute : NavKey
private data object ConfigurationEditorRoute : NavKey
private class ConfigurationTestRoute(val url: String) : NavKey {
    val contentKey = "configuration-test:${UUID.randomUUID()}"
}
private data class GalleryAlbumRoute(val albumId: String, val duplicateSearch: GalleryDuplicateSearch? = null) : NavKey
private class GalleryAlbumEditorRoute(val albumId: String?, val onCreated: ((GalleryAlbum) -> Unit)? = null) : NavKey
private data class GalleryImageRoute(val albumId: String, val imageId: String) : NavKey
private data class GalleryCropRoute(val albumId: String, val imageId: String?, val uri: Uri? = null, val photoEditor: Boolean = false) : NavKey
private data class CropRoute(val image: String, val initialCrop: BackgroundCrop) : NavKey
private class BrowserRoute(val source: BrowserSource, val session: BrowserSession) : NavKey {
    val contentKey = "browser:${UUID.randomUUID()}"
}

private fun NavKey.privateAlbumAccessKey(): String? = when (this) {
    is GalleryAlbumRoute -> if (duplicateSearch == null) "album:$albumId" else "duplicates:$albumId"
    is GalleryAlbumEditorRoute -> albumId?.let { "editor:$it" }
    is GalleryImageRoute -> "image:$albumId:$imageId"
    is GalleryCropRoute -> "crop:$albumId:$imageId:$uri:$photoEditor"
    else -> null
}

private data class GalleryAlbumEditorFields(
    val name: TextFieldState,
    val isPrivate: Boolean,
    val sensitive: MutableState<Boolean>,
    val randomBrowse: MutableState<Boolean>,
    val randomAlbum: MutableState<Boolean>,
)

private val ArtworkNavTransition = navGraphicsTransition { scope ->
    val depth = scope.relativeDepth
    val direction = if (scope.layoutDirection == LayoutDirection.Rtl) -1 else 1
    val distance = direction * scope.layoutSize.width * depth.coerceIn(-1f, 1f)
    if (depth <= 0f) {
        translationX = -distance.roundToInt().toFloat()
    } else {
        translationX = -distance * 0.25f
        // 进子页时隐藏下层内容，返回手势拖动和取消时跟随进度渐显或渐隐
        val pushing = scope.change == NavChange.Push || scope.change is NavChange.MultiPush
        alpha = if (pushing && scope.gesture == null && scope.settle?.phase != NavSettlePhase.Cancel) {
            0f
        } else {
            (1f - depth).coerceIn(0f, 1f)
        }
    }
}

private enum class ThemeTab(val label: Int) {
    General(R.string.theme_tab_general),
    Colors(R.string.theme_tab_colors),
    BottomBar(R.string.theme_tab_bottom_bar),
    Background(R.string.theme_tab_background),
    Gesture(R.string.settings_gestures),
}

@Composable
internal fun MeowraScreen(
    page: MeowraPage,
    homePostcard: HomePostcard,
    homePostcardTheme: HomePostcardTheme?,
    appearance: Appearance,
    language: AppLanguage,
    themeMode: ThemeMode,
    palette: PaletteSettings,
    bottomBar: BottomBarSettings,
    interaction: InteractionSettings,
    background: BackgroundSettings,
    backgroundImage: Bitmap?,
    viewport: IntSize,
    configurations: ConfigurationState,
    gallery: GalleryStore,
    privateAlbumSession: PrivateAlbumSession,
    authenticatePrivateAlbum: (String, (Boolean) -> Unit) -> Unit,
    privateAlbumAuthTimeout: PrivateAlbumAuthTimeout,
    onPrivateAlbumAuthTimeoutChange: (PrivateAlbumAuthTimeout) -> Unit,
    launchCount: Long,
    rootAvailable: Boolean?,
    hiddenGalleryStorage: Boolean,
    galleryStorageBusy: Boolean,
    browserSettings: BrowserSettings,
    highQualitySave: Boolean,
    sharedPixivPid: String?,
    onSharedPixivLookupConsumed: () -> Unit,
    onNavigate: (MeowraPage) -> Unit,
    onConfigurationsChange: (ConfigurationState) -> Unit,
    onBrowserStart: () -> Unit,
    onResetLaunchCount: () -> Unit,
    onGallerySettingsChange: (GallerySettings) -> Unit,
    onHiddenGalleryStorageChange: (Boolean) -> Unit,
    onBrowserSettingsChange: (BrowserSettings) -> Unit,
    onHighQualitySaveChange: (Boolean) -> Unit,
    onAppearanceChange: (Appearance) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onHomePostcardThemeChange: (HomePostcardTheme?) -> Unit,
    onPaletteChange: (PaletteSettings) -> Unit,
    onBottomBarChange: (BottomBarSettings) -> Unit,
    onInteractionChange: (InteractionSettings) -> Unit,
    onBackgroundChange: (BackgroundSettings) -> Unit,
) {
    (val canvas = background, val surface, val text, val secondaryText, val primary, val secondaryContainer, val tertiaryContainer, val accent, val outline, val caption) = LocalMeowraStyle.current
    val context = LocalContext.current
    val activity = LocalActivity.current
    val activityLifecycle = LocalLifecycleOwner.current.lifecycle
    val gallerySettings = LocalGallerySettings.current
    val checkMiui = page == MeowraPage.ExtensionSettings || gallerySettings.forceBlurRecentsPreview
    val miui by produceState<Boolean?>(null, checkMiui) {
        if (checkMiui) value = withContext(Dispatchers.IO) { SystemUtil.isMiuiOrHyperOs }
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    @Suppress("DEPRECATION")
    val appInfo = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0) }
    val buildNumber = PackageInfoCompat.getLongVersionCode(appInfo).toString()
    val version = stringResource(R.string.app_version, appInfo.versionName.orEmpty(), buildNumber)
    val material = appearance == Appearance.Material
    val wallpaper = background.source == BackgroundSource.Wallpaper && background.wallpaperImage != null
    val hasArtwork = backgroundImage != null
    val showContentArtwork = hasArtwork && background.showOnContentPages
    val cardAlpha = if (hasArtwork) background.cardOpacity / 100f else 1f
    val backgroundBlurAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val pageGutter = if (material) 16.dp else 12.dp
    val supportsEffects = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val glassUi = appearance == Appearance.MiuixGlass && supportsEffects
    val artworkBackdrop = if (hasArtwork && supportsEffects && (bottomBar.blur || bottomBar.glass || !material)) {
        rememberLayerBackdrop()
    } else null
    val pageInsets = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    val pageBackground = pageInsets.then(if (hasArtwork) Modifier else Modifier.background(canvas))
    val bottomInset = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues().calculateBottomPadding()
    val liquidBottomBar = supportsEffects && bottomBar.glass && isRuntimeShaderSupported()
    val floatingBarBottom = when {
        material && !liquidBottomBar -> bottomInset + 12.dp
        glassUi && !liquidBottomBar -> maxOf(24.dp, bottomInset + 8.dp)
        bottomInset > 0.dp -> bottomInset + 8.dp
        else -> 28.dp
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val predictiveBackAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val usePredictiveBack = predictiveBackAvailable && interaction.predictiveBack
    val swipeDismiss = when {
        !interaction.swipeDismiss -> NavSwipeDirection.None
        isRtl -> NavSwipeDirection.RightToLeft
        else -> NavSwipeDirection.LeftToRight
    }
    var barHeight by remember { mutableIntStateOf(0) }
    var cropImage by rememberSaveable { mutableStateOf<String?>(null) }
    var editingConfigurationId by rememberSaveable { mutableStateOf<String?>(null) }
    var openAlbumId by rememberSaveable { mutableStateOf<String?>(null) }
    var showingDuplicates by rememberSaveable { mutableStateOf(false) }
    var editingAlbumId by rememberSaveable { mutableStateOf<String?>(null) }
    var albumEditorOpen by rememberSaveable { mutableStateOf(false) }
    var savingAlbum by remember { mutableStateOf(false) }
    var contextAlbumId by rememberSaveable { mutableStateOf<String?>(null) }
    var configurationQuery by rememberSaveable { mutableStateOf("") }
    var albumQuery by rememberSaveable { mutableStateOf("") }
    var galleryImageAnchorId by rememberSaveable { mutableStateOf<String?>(null) }
    var editedImageToShow by rememberSaveable { mutableStateOf<String?>(null) }
    var coverCropImageId by rememberSaveable { mutableStateOf<String?>(null) }
    var coverCropUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var editingPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    var savingGalleryCrop by remember { mutableStateOf(false) }
    var imageOriginalOrientation by rememberSaveable { mutableStateOf<Int?>(null) }
    var browserUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var browserImageLinkKey by rememberSaveable { mutableStateOf<String?>(null) }
    var browserDisableCache by rememberSaveable { mutableStateOf(false) }
    var browserPixivPid by rememberSaveable { mutableStateOf<String?>(null) }
    var browserAboveAlbumEditor by rememberSaveable { mutableStateOf(false) }
    val browserOpen = browserUrl != null || browserPixivPid != null
    val composedBrowsers = remember { mutableStateListOf<BrowserRoute>() }
    var resetLaunchCountUntil by remember(page, browserOpen, launchCount) { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    val privateAlbumTitle = stringResource(R.string.gallery_album_private)
    val authTimeoutTitle = stringResource(R.string.gallery_private_album_auth_timeout)
    val timeoutMillis = privateAlbumAuthTimeout.timeoutMillis
    fun grantPrivateAlbumRoute(route: NavKey) {
        if (timeoutMillis == 0L) route.privateAlbumAccessKey()?.let { privateAlbumSession.immediateRoutes[it] = Unit }
    }
    fun authorizeAlbum(album: GalleryAlbum, onAuthorized: () -> Unit) {
        (val id, val isPrivate) = gallery.albums.firstOrNull { it.id == album.id } ?: return
        if (!isPrivate || privateAlbumSession.isAuthenticated(id, timeoutMillis)) {
            onAuthorized()
        } else {
            authenticatePrivateAlbum(privateAlbumTitle) { success ->
                if (success) {
                    if (timeoutMillis != 0L) privateAlbumSession.authenticate(id)
                    onAuthorized()
                }
            }
        }
    }
    fun canViewAlbum(album: GalleryAlbum, route: NavKey): Boolean = !album.isPrivate ||
        if (timeoutMillis == 0L) route.privateAlbumAccessKey()?.let { it in privateAlbumSession.immediateRoutes } == true
        else privateAlbumSession.isAuthenticated(album.id, timeoutMillis)
    LaunchedEffect(privateAlbumSession, timeoutMillis) {
        if (timeoutMillis != null && timeoutMillis > 0) {
            snapshotFlow { privateAlbumSession.nextExpiryAt(timeoutMillis) }.collectLatest { expiresAt ->
                if (expiresAt != null) {
                    delay((expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(0).milliseconds)
                    privateAlbumSession.expire(timeoutMillis)
                }
            }
        }
    }
    DisposableEffect(activityLifecycle, privateAlbumSession, timeoutMillis) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && timeoutMillis != null && timeoutMillis > 0) {
                privateAlbumSession.expire(timeoutMillis)
            }
        }
        activityLifecycle.addObserver(observer)
        onDispose { activityLifecycle.removeObserver(observer) }
    }
    val browserRoutes = remember { mutableSetOf<BrowserRoute>() }
    val stack = remember {
        when (page) {
            MeowraPage.Theme -> navBackStackOf(MainRoute, ThemeRoute).also { routes ->
                cropImage?.let { image ->
                    routes.add(CropRoute(image, if (image == background.image) background.crop else BackgroundCrop()))
                }
            }
            MeowraPage.About -> navBackStackOf(MainRoute, AboutRoute)
            MeowraPage.References -> navBackStackOf(MainRoute, AboutRoute, ReferencesRoute)
            MeowraPage.BrowserSettings -> navBackStackOf(MainRoute, BrowserSettingsRoute)
            MeowraPage.GallerySettings -> navBackStackOf(MainRoute, GallerySettingsRoute)
            MeowraPage.GalleryContentProtection -> navBackStackOf(MainRoute, GallerySettingsRoute, GalleryContentProtectionRoute)
            MeowraPage.ExtensionSettings -> navBackStackOf(MainRoute, ExtensionSettingsRoute)
            MeowraPage.ConfigurationEditor -> navBackStackOf(MainRoute, ConfigurationEditorRoute)
            MeowraPage.Home, MeowraPage.Configurations, MeowraPage.Gallery, MeowraPage.Settings, MeowraPage.GalleryAlbumEditor ->
                navBackStackOf(MainRoute)
        }.apply {
            openAlbumId?.let { albumId ->
                add(GalleryAlbumRoute(albumId))
                if (showingDuplicates) add(GalleryAlbumRoute(albumId, GalleryDuplicateSearch()))
                galleryImageAnchorId?.let { add(GalleryImageRoute(albumId, it)) }
                if (coverCropImageId != null || coverCropUri != null) add(GalleryCropRoute(albumId, coverCropImageId, coverCropUri))
                editingPhotoId?.let { add(GalleryCropRoute(albumId, it, photoEditor = true)) }
            }
            val source = browserPixivPid?.let { BrowserSource.Pixiv(it) }
                ?: browserUrl?.let { BrowserSource.Configuration(it, browserImageLinkKey, browserDisableCache) }
            if (albumEditorOpen && browserAboveAlbumEditor) add(GalleryAlbumEditorRoute(editingAlbumId))
            source?.let {
                val route = BrowserRoute(it, BrowserSession(scope))
                browserRoutes.add(route)
                add(route)
            }
            if (albumEditorOpen && !browserAboveAlbumEditor) add(GalleryAlbumEditorRoute(editingAlbumId))
        }
    }
    DisposableEffect(browserRoutes) {
        onDispose {
            browserRoutes.forEach { it.session.close() }
            browserRoutes.clear()
        }
    }
    val pager = rememberPagerState(initialPage = when (page) {
        MeowraPage.ConfigurationEditor -> MeowraPage.Configurations.ordinal
        MeowraPage.GalleryAlbumEditor -> MeowraPage.Gallery.ordinal
        MeowraPage.Theme, MeowraPage.About, MeowraPage.References, MeowraPage.BrowserSettings,
        MeowraPage.GallerySettings, MeowraPage.GalleryContentProtection, MeowraPage.ExtensionSettings -> MeowraPage.Settings.ordinal
        else -> if (openAlbumId != null) MeowraPage.Gallery.ordinal else page.ordinal
    }) { MeowraMainPages.size }
    val openAlbumEditor: (String?, ((GalleryAlbum) -> Unit)?) -> Unit = { albumId, onCreated ->
        val source = stack.lastOrNull()
        if (source != null && source !is GalleryAlbumEditorRoute) {
            val open: () -> Unit = {
                if (stack.lastOrNull() === source) {
                    privateAlbumSession.privacyChange = null
                    val route = GalleryAlbumEditorRoute(albumId, onCreated)
                    if (albumId != null) grantPrivateAlbumRoute(route)
                    editingAlbumId = albumId
                    albumEditorOpen = true
                    stack.add(route)
                }
            }
            val album = gallery.albums.firstOrNull { it.id == albumId }
            if (album != null) authorizeAlbum(album, open) else if (albumId == null) open()
        }
    }
    var importingBackground by remember { mutableStateOf(false) }
    var readingWallpaper by remember { mutableStateOf(false) }
    val currentBackground by rememberUpdatedState(background)
    val changeBackground by rememberUpdatedState(onBackgroundChange)
    val openCrop: (String, BackgroundCrop) -> Unit = { image, initial ->
        if (stack.lastOrNull() == ThemeRoute) {
            cropImage = image
            stack.add(CropRoute(image, initial))
        } else if (image != background.image) scope.launch(Dispatchers.IO) { context.backgroundFile(image).delete() }
    }
    val closeCrop: (Boolean) -> Unit = { applied ->
        (stack.lastOrNull() as? CropRoute)?.let { route ->
            cropImage = null
            stack.removeAt(stack.lastIndex)
            if (!applied && background.image != route.image) {
                scope.launch(Dispatchers.IO) { context.backgroundFile(route.image).delete() }
            }
        }
    }
    val currentOpenCrop by rememberUpdatedState(openCrop)
    val pickBackground = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            importingBackground = true
            scope.launch {
                try {
                    val image = importBackground(context.applicationContext, uri)
                    if (image != null) currentOpenCrop(image, BackgroundCrop())
                    else Toast.makeText(context, R.string.background_read_failed, Toast.LENGTH_SHORT).show()
                } finally {
                    importingBackground = false
                }
            }
        }
    }
    var requestedTab by remember(pager) { mutableStateOf<Int?>(null) }
    val albumGridState = rememberLazyGridState()
    val selectTab: (Int) -> Unit = remember(pager, scope) {
        var pending: Job? = null
        val select: (Int) -> Unit = { target ->
            if (requestedTab != target) {
                val previous = pending
                requestedTab = target
                val next = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        if (pager.currentPage != target || pager.currentPageOffsetFraction != 0f || pager.isScrollInProgress) {
                            pager.springAnimateToPage(target)
                        }
                    } finally {
                        if (pending === coroutineContext[Job]) requestedTab = null
                    }
                }
                pending = next
                previous?.cancel()
                next.start()
            }
        }
        select
    }
    val navigate: (MeowraPage) -> Unit = { destination ->
        val route = when (destination) {
            MeowraPage.Theme -> ThemeRoute
            MeowraPage.About -> AboutRoute
            MeowraPage.References -> ReferencesRoute
            MeowraPage.BrowserSettings -> BrowserSettingsRoute
            MeowraPage.GallerySettings -> GallerySettingsRoute
            MeowraPage.GalleryContentProtection -> GalleryContentProtectionRoute
            MeowraPage.ExtensionSettings -> ExtensionSettingsRoute
            MeowraPage.ConfigurationEditor -> ConfigurationEditorRoute
            MeowraPage.Home, MeowraPage.Configurations, MeowraPage.Gallery, MeowraPage.Settings, MeowraPage.GalleryAlbumEditor -> null
        }
        val currentRoute = stack.lastOrNull()
        val parent = when (route) {
            ReferencesRoute -> AboutRoute
            GalleryContentProtectionRoute -> GallerySettingsRoute
            else -> MainRoute
        }
        if (route != null && currentRoute == parent) {
            stack.add(route)
            onNavigate(destination)
        } else if (route == null && currentRoute != null && currentRoute != MainRoute && currentRoute !is CropRoute && currentRoute !is GalleryCropRoute) {
            stack.removeAt(stack.lastIndex)
            onNavigate(destination)
        }
        selectTab(when (destination) {
            MeowraPage.Theme, MeowraPage.About, MeowraPage.References, MeowraPage.BrowserSettings,
            MeowraPage.GallerySettings, MeowraPage.GalleryContentProtection, MeowraPage.ExtensionSettings -> MeowraPage.Settings.ordinal
            MeowraPage.ConfigurationEditor -> pager.currentPage
            MeowraPage.GalleryAlbumEditor -> MeowraPage.Gallery.ordinal
            else -> destination.ordinal
        })
    }
    fun rememberBrowserRoute() {
        val index = stack.indexOfLast { it is BrowserRoute }
        val source = (stack.getOrNull(index) as? BrowserRoute)?.source
        val configuration = source as? BrowserSource.Configuration
        browserUrl = configuration?.url
        browserImageLinkKey = configuration?.imageLinkKey
        browserDisableCache = configuration?.disableCache == true
        browserPixivPid = (source as? BrowserSource.Pixiv)?.pid
        browserAboveAlbumEditor = index >= 0 && stack.take(index).any { it is GalleryAlbumEditorRoute }
    }
    fun openBrowser(source: BrowserSource) {
        val route = BrowserRoute(source, BrowserSession(scope))
        browserRoutes.add(route)
        route.session.start(context, source, canvas.copy(alpha = 1f).toArgb(), browserSettings)
        stack.add(route)
        rememberBrowserRoute()
        onBrowserStart()
    }
    val closeBrowser: (BrowserRoute) -> Unit = { route ->
        if (stack.lastOrNull() === route) {
            route.session.cancelLookup()
            route.session.historyJob?.cancel()
            stack.removeAt(stack.lastIndex)
            rememberBrowserRoute()
            if (route !in composedBrowsers && browserRoutes.remove(route)) route.session.close()
        }
    }
    LaunchedEffect(sharedPixivPid) {
        if (sharedPixivPid != null) {
            val source = BrowserSource.Pixiv(sharedPixivPid)
            if ((stack.lastOrNull() as? BrowserRoute)?.source != source) openBrowser(source)
            onSharedPixivLookupConsumed()
        }
    }
    val onBack: () -> Unit = {
        val route = stack.lastOrNull()
        when (route) {
            is CropRoute -> closeCrop(false)
            is BrowserRoute -> if (route !in composedBrowsers) closeBrowser(route)
            is GalleryAlbumEditorRoute -> if (!savingAlbum) {
                privateAlbumSession.privacyChange = null
                albumEditorOpen = false
                editingAlbumId = null
                stack.removeAt(stack.lastIndex)
            }
            is ConfigurationTestRoute -> stack.removeAt(stack.lastIndex)
            is GalleryCropRoute -> if (!savingGalleryCrop) {
                coverCropImageId = null
                coverCropUri = null
                editingPhotoId = null
                stack.removeAt(stack.lastIndex)
            }
            is GalleryImageRoute -> {
                val restoreOrientation = imageOriginalOrientation
                imageOriginalOrientation = null
                galleryImageAnchorId = null
                editedImageToShow = null
                stack.removeAt(stack.lastIndex)
                restoreOrientation?.let { activity?.requestedOrientation = it }
            }
            is GalleryAlbumRoute -> {
                if (route.duplicateSearch != null) showingDuplicates = false else openAlbumId = null
                galleryImageAnchorId = null
                editedImageToShow = null
                stack.removeAt(stack.lastIndex)
            }
            ConfigurationEditorRoute -> navigate(MeowraMainPages[pager.currentPage])
            ReferencesRoute -> {
                stack.removeAt(stack.lastIndex)
                onNavigate(MeowraPage.About)
            }
            GalleryContentProtectionRoute -> {
                stack.removeAt(stack.lastIndex)
                onNavigate(MeowraPage.GallerySettings)
            }
            else -> navigate(MeowraPage.Settings)
        }
        if (route != null && route !in stack) route.privateAlbumAccessKey()?.let { privateAlbumSession.immediateRoutes.remove(it) }
    }
    val changePage by rememberUpdatedState(onNavigate)
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { settled ->
            if (stack.lastOrNull() == MainRoute) changePage(MeowraMainPages[settled])
        }
    }
    BackHandler(!browserOpen && stack.lastOrNull() == MainRoute && (pager.currentPage != 0 || pager.targetPage != 0)) {
        navigate(MeowraPage.Home)
    }
    BackHandler(stack.lastOrNull() == MainRoute && pager.currentPage == 0 && pager.targetPage == 0 && activity != null) {
        privateAlbumSession.clear()
        activity?.finish()
    }
    BackHandler(stack.lastOrNull().let { it is BrowserRoute && it !in composedBrowsers }, onBack = onBack)
    LaunchedEffect(pager.currentPage) {
        if (MeowraMainPages[pager.currentPage] != MeowraPage.Gallery) contextAlbumId = null
    }

    val pageContent: @Composable (MeowraPage, Boolean, GalleryAlbumEditorRoute?) -> Unit = { destination, active, albumEditor ->
        val density = LocalDensity.current
        val focusManager = LocalFocusManager.current
        val isSubpage = destination !in MeowraMainPages
        val searchQuery = when (destination) {
            MeowraPage.Configurations -> configurationQuery
            MeowraPage.Gallery -> albumQuery
            else -> null
        }
        val isAbout = destination == MeowraPage.About
        val editorId = editingConfigurationId
        val editorFields = if (destination == MeowraPage.ConfigurationEditor) {
            val configuration = configurations.items.firstOrNull { it.id == editorId }
            key(editorId) {
                ConfigurationEditorFields(
                    name = rememberTextFieldState(initialText = configuration?.name.orEmpty()),
                    description = rememberTextFieldState(initialText = configuration?.description.orEmpty()),
                    url = rememberTextFieldState(initialText = configuration?.url.orEmpty()),
                    weight = rememberSaveable { mutableIntStateOf(configuration?.weight ?: 100) },
                    returnType = rememberSaveable { mutableStateOf(configuration?.returnType ?: ConfigurationReturnType.Image) },
                    imageLinkKey = rememberTextFieldState(initialText = configuration?.imageLinkKey.orEmpty()),
                    disableCache = rememberSaveable { mutableStateOf(configuration?.disableCache == true) },
                    configurations = configurations.items,
                    editingId = editorId,
                )
            }
        } else null
        val albumFields = if (albumEditor != null && gallery.loaded) {
            val album = gallery.albums.firstOrNull { it.id == albumEditor.albumId }
            key(albumEditor.albumId) {
                GalleryAlbumEditorFields(
                    name = rememberTextFieldState(initialText = album?.name.orEmpty()),
                    isPrivate = privateAlbumSession.privacyChange?.isPrivate ?: (album?.isPrivate == true),
                    sensitive = rememberSaveable { mutableStateOf(album?.sensitive == true) },
                    randomBrowse = rememberSaveable { mutableStateOf(album?.randomBrowse == true) },
                    randomAlbum = rememberSaveable { mutableStateOf(album?.randomAlbum == true) },
                )
            }
        } else null
        val cleanAlbumName = albumFields?.let { albumName(it.name.text.toString()) }
        val duplicateAlbumName = cleanAlbumName != null && gallery.albums.any {
            it.id != albumEditor?.albumId && it.name.equals(cleanAlbumName, ignoreCase = true)
        }
        val aboutPhase = if (isAbout) {
            val phase = remember { mutableFloatStateOf(0f) }
            val visible = stack.lastOrNull() == AboutRoute
            LaunchedEffect(visible) {
                if (!visible) return@LaunchedEffect
                val start = withFrameNanos { it }
                val initialPhase = phase.floatValue
                while (true) {
                    withFrameNanos { now ->
                        val progress = (now - start) % 8_000_000_000L / 8_000_000_000f
                        phase.floatValue = initialPhase + progress * (2 * PI).toFloat()
                    }
                }
            }
            phase
        } else null
        val contentBackdrop = if (supportsEffects && active &&
            (bottomBar.blur || glassUi || (destination == MeowraPage.Theme && !material))
        ) {
            rememberLayerBackdrop(backgroundColor = if (!isAbout && artworkBackdrop == null) canvas else Color.Unspecified)
        } else null
        val backdrop = if (!isAbout && artworkBackdrop != null && contentBackdrop != null) {
            remember(artworkBackdrop, contentBackdrop) { LayeredBackdrop(artworkBackdrop, contentBackdrop) }
        } else contentBackdrop
        val themeLabels = if (destination == MeowraPage.Theme) {
            ThemeTab.entries.map { stringResource(it.label) }
        } else emptyList()
        val themePager = if (themeLabels.isNotEmpty()) rememberPagerState { themeLabels.size } else null
        val galleryGrid = if (destination == MeowraPage.Gallery) albumGridState else null
        val fixedTopInset = searchQuery != null || isSubpage && (!material || themePager != null)
        val scrollStates = if (themePager == null) listOf(rememberScrollState()) else {
            themeLabels.indices.map { index -> key(index) { rememberScrollState() } }
        }
        val isScrolled by remember(themePager, scrollStates, galleryGrid) {
            derivedStateOf {
                galleryGrid?.let { it.firstVisibleItemIndex > 0 || it.firstVisibleItemScrollOffset > 0 }
                    ?: (scrollStates[(themePager?.currentPage ?: 0).coerceAtMost(scrollStates.lastIndex)].value > 0)
            }
        }
        val materialScroll = when {
            !material -> null
            isSubpage -> TopAppBarDefaults.pinnedScrollBehavior()
            else -> TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        }
        val miuixScroll = if (material) null else MiuixScrollBehavior()
        val nestedScroll = materialScroll?.nestedScrollConnection ?: checkNotNull(miuixScroll).nestedScrollConnection
        var topHeight by remember { mutableIntStateOf(0) }
        var editCustomColor by rememberSaveable { mutableStateOf(false) }
        val contentPadding = remember(density, pageGutter, material, bottomInset, fixedTopInset, destination) {
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = pageGutter
                override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = pageGutter
                override fun calculateTopPadding(): Dp =
                    (if (fixedTopInset) 0.dp else with(density) { topHeight.toDp() }) + when {
                        !material -> 12.dp
                        isSubpage -> 16.dp
                        else -> 4.dp
                    }
                override fun calculateBottomPadding(): Dp =
                    if (isSubpage) bottomInset + 16.dp
                    else maxOf(with(density) { barHeight.toDp() }, bottomInset + 64.dp) +
                        if (destination == MeowraPage.Configurations || destination == MeowraPage.Gallery) 88.dp else 16.dp
            }
        }

        val panel: @Composable (Int, ScrollState) -> Unit = { tabIndex, scroll ->
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(scroll)
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (destination) {
                    MeowraPage.Home -> HomeContent(
                        postcard = homePostcard,
                        enabledConfigurations = configurations.enabled,
                        versionName = appInfo.versionName.orEmpty(),
                        configurationCount = configurations.items.size,
                        launchCount = launchCount,
                        rootAvailable = rootAvailable,
                        motionActive = stack.lastOrNull() == MainRoute && pager.currentPage == MeowraPage.Home.ordinal &&
                            activityLifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED),
                        onOpenConfigurations = {
                            if (!browserOpen) {
                                resetLaunchCountUntil = 0L
                                navigate(MeowraPage.Configurations)
                            }
                        },
                        onLaunchCountClick = {
                            if (!browserOpen) {
                                val now = SystemClock.elapsedRealtime()
                                if (now < resetLaunchCountUntil) {
                                    resetLaunchCountUntil = 0L
                                    onResetLaunchCount()
                                } else {
                                    resetLaunchCountUntil = now + 3_000L
                                    Toast.makeText(context, R.string.home_reset_launch_count_hint, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onLookupPixiv = {
                            if (!browserOpen && stack.lastOrNull() == MainRoute) openBrowser(BrowserSource.Pixiv(it))
                        },
                        onStart = {
                            if (!browserOpen && stack.lastOrNull() == MainRoute) {
                                val initialConfiguration = configurations.pickEnabled()
                                if (initialConfiguration == null) {
                                    resetLaunchCountUntil = 0L
                                    if (configurations.items.isEmpty()) {
                                        editingConfigurationId = null
                                        navigate(MeowraPage.ConfigurationEditor)
                                    } else navigate(MeowraPage.Configurations)
                                } else {
                                    openBrowser(initialConfiguration.browserSource)
                                }
                            }
                        },
                    )
                    MeowraPage.Configurations -> ConfigurationList(
                        configurations = configurations,
                        searchQuery = configurationQuery.trim(),
                        onToggle = { id, enabled -> onConfigurationsChange(configurations.setEnabled(id, enabled)) },
                        onEdit = {
                            focusManager.clearFocus()
                            editingConfigurationId = it
                            navigate(MeowraPage.ConfigurationEditor)
                        },
                        onDelete = { onConfigurationsChange(configurations.delete(it)) },
                    )
                    MeowraPage.Gallery -> Unit
                    MeowraPage.ConfigurationEditor -> ConfigurationEditor(
                        checkNotNull(editorFields), active = stack.lastOrNull() == ConfigurationEditorRoute,
                    )
                    MeowraPage.GalleryAlbumEditor -> if (albumFields != null) {
                        val editable = stack.lastOrNull() === albumEditor && !savingAlbum
                        EditorNameField(
                            albumFields.name, stringResource(R.string.gallery_name), duplicateAlbumName,
                            active = editable, enabled = editable,
                        )
                        SettingGroup {
                            SettingRow(
                                R.string.gallery_album_private, 0, 4,
                                icon = MiuixIcons.Symbol.Lock,
                                summary = stringResource(R.string.gallery_album_private_summary),
                                checked = albumFields.isPrivate, enabled = editable,
                                onCheckedChange = { checked ->
                                    if (editable && checked != albumFields.isPrivate) {
                                        authenticatePrivateAlbum(privateAlbumTitle) { success ->
                                            if (success && stack.lastOrNull() === albumEditor && !savingAlbum) {
                                                val timestamp = SystemClock.elapsedRealtime()
                                                privateAlbumSession.privacyChange = PrivateAlbumSession.PrivacyChange(checked, timestamp)
                                                val albumId = albumEditor?.albumId
                                                if (timeoutMillis != 0L && albumId != null &&
                                                    gallery.albums.any { it.id == albumId && it.isPrivate }
                                                ) {
                                                    privateAlbumSession.authenticate(albumId, timestamp)
                                                }
                                            }
                                        }
                                    }
                                },
                            )
                            SettingRow(
                                R.string.gallery_album_sensitive, 1, 4,
                                icon = MiuixIcons.Symbol.Hide,
                                summary = stringResource(R.string.gallery_album_sensitive_summary),
                                checked = albumFields.sensitive.value, enabled = editable,
                                onCheckedChange = { albumFields.sensitive.value = it },
                            )
                            SettingRow(
                                R.string.gallery_random_browse, 2, 4,
                                icon = MiuixIcons.Symbol.Slideshow,
                                summary = stringResource(R.string.gallery_random_browse_summary),
                                checked = albumFields.randomBrowse.value, enabled = editable,
                                onCheckedChange = { albumFields.randomBrowse.value = it },
                            )
                            SettingRow(
                                R.string.gallery_random_album, 3, 4,
                                icon = MiuixIcons.Symbol.Sort2,
                                summary = stringResource(R.string.gallery_random_album_summary),
                                checked = albumFields.randomAlbum.value, enabled = editable,
                                onCheckedChange = { albumFields.randomAlbum.value = it },
                            )
                        }
                    } else if (material) CircularWavyProgressIndicator() else MiuixProgressIndicator()
                    MeowraPage.About -> AboutContent(version, checkNotNull(aboutPhase), scroll) { navigate(MeowraPage.References) }
                    MeowraPage.References -> ReferencesContent()
                    MeowraPage.BrowserSettings -> BrowserSettingsContent(
                        browserSettings, glassBackdrop = if (glassUi) backdrop else null,
                        onSettingsChange = onBrowserSettingsChange,
                    )
                    MeowraPage.GallerySettings -> GallerySettingsContent(
                        gallery, glassBackdrop = if (glassUi) backdrop else null, scope = scope,
                        hiddenStorage = hiddenGalleryStorage, storageBusy = galleryStorageBusy,
                        privateAlbumAuthTimeout = privateAlbumAuthTimeout,
                        onOpenContentProtection = { navigate(MeowraPage.GalleryContentProtection) },
                        onPrivateAlbumAuthTimeoutChange = { timeout ->
                            if (timeout != privateAlbumAuthTimeout && stack.lastOrNull() == GallerySettingsRoute) {
                                authenticatePrivateAlbum(authTimeoutTitle) { success ->
                                    if (success && stack.lastOrNull() == GallerySettingsRoute) onPrivateAlbumAuthTimeoutChange(timeout)
                                }
                            }
                        },
                        onSettingsChange = onGallerySettingsChange,
                    )
                    MeowraPage.GalleryContentProtection -> GalleryContentProtectionSettings(onGallerySettingsChange)
                    MeowraPage.ExtensionSettings -> ExtensionSettingsContent(
                        rootAvailable, miui, hiddenGalleryStorage, galleryStorageBusy,
                        highQualitySave, browserSettings.refererFix,
                        onHiddenGalleryStorageChange, onGallerySettingsChange, onHighQualitySaveChange,
                        onRefererFixChange = { onBrowserSettingsChange(browserSettings.copy(refererFix = it)) },
                    )
                    MeowraPage.Settings -> {
                        SettingGroup {
                            val count = 3
                            SettingCombo(
                                R.string.appearance, Appearance.entries.map { stringResource(it.label) },
                                appearance.ordinal, 0, count, if (glassUi) backdrop else null,
                                icon = MiuixIcons.Symbol.AppSettings,
                                summary = stringResource(R.string.appearance_summary),
                            ) { onAppearanceChange(Appearance.entries[it]) }
                            SettingCombo(
                                R.string.language, AppLanguage.entries.map { stringResource(it.label) },
                                language.ordinal, 1, count, if (glassUi) backdrop else null,
                                icon = MiuixIcons.Symbol.Translate,
                                summary = stringResource(R.string.language_summary),
                            ) { onLanguageChange(AppLanguage.entries[it]) }
                            SettingRow(
                                R.string.theme_settings, 2, count,
                                icon = MiuixIcons.Symbol.Theme,
                                summary = stringResource(R.string.theme_settings_summary),
                                onClick = { navigate(MeowraPage.Theme) },
                                trailing = {
                                    Symbol(
                                        MiuixIcons.Symbol.Next, null,
                                        Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                                        tint = secondaryText,
                                    )
                                },
                            )
                        }
                        SettingGroup {
                            SettingRow(
                                R.string.browser_settings, 0, 2,
                                iconRes = R.drawable.ic_settings_browser,
                                summary = stringResource(R.string.browser_settings_summary),
                                onClick = { navigate(MeowraPage.BrowserSettings) },
                                trailing = {
                                    Symbol(
                                        MiuixIcons.Symbol.Next, null,
                                        Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                                        tint = secondaryText,
                                    )
                                },
                            )
                            SettingRow(
                                R.string.gallery_settings, 1, 2,
                                iconRes = R.drawable.ic_nav_gallery,
                                summary = stringResource(R.string.gallery_settings_summary),
                                onClick = { navigate(MeowraPage.GallerySettings) },
                                trailing = {
                                    Symbol(
                                        MiuixIcons.Symbol.Next, null,
                                        Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                                        tint = secondaryText,
                                    )
                                },
                            )
                        }
                        SettingGroup {
                            SettingRow(
                                R.string.extension_settings, 0, 1,
                                icon = MiuixIcons.Symbol.Rocket,
                                summary = stringResource(R.string.extension_settings_summary),
                                onClick = { navigate(MeowraPage.ExtensionSettings) },
                                trailing = {
                                    Symbol(
                                        MiuixIcons.Symbol.Next, null,
                                        Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                                        tint = secondaryText,
                                    )
                                },
                            )
                        }
                        SettingGroup {
                            SettingRow(
                                R.string.settings_about, 0, 1,
                                icon = MiuixIcons.Symbol.Info,
                                summary = stringResource(R.string.settings_about_summary),
                                onClick = { navigate(MeowraPage.About) },
                                trailing = {
                                    Symbol(
                                        MiuixIcons.Symbol.Next, null,
                                        Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                                        tint = secondaryText,
                                    )
                                },
                            )
                        }
                    }
                    MeowraPage.Theme -> {
                        val choiceBackdrop = if (glassUi) backdrop else null
                        when (ThemeTab.entries[tabIndex]) {
                            ThemeTab.General -> SettingGroup {
                                SettingCombo(
                                    R.string.theme_mode, ThemeMode.entries.map { stringResource(it.label) },
                                    themeMode.ordinal, 0, 3, choiceBackdrop,
                                    icon = MiuixIcons.Symbol.DisplayBrightness,
                                ) { onThemeModeChange(ThemeMode.entries[it]) }
                                val homeStyles = listOf<HomePostcardTheme?>(null) + HomePostcardTheme.entries
                                SettingCombo(
                                    R.string.home_style, homeStyles.map { stringResource(it?.label ?: R.string.home_style_random) },
                                    homeStyles.indexOf(homePostcardTheme), 1, 3, choiceBackdrop,
                                    iconRes = R.drawable.ic_nav_home,
                                ) { onHomePostcardThemeChange(homeStyles[it]) }
                                SettingSlider(
                                    R.string.settings_page_scale, R.string.settings_page_scale_summary,
                                    interaction.pageScale, 80f..110f, true,
                                    { onInteractionChange(interaction.copy(pageScale = it)) },
                                    index = 2, count = 3,
                                    miuixKeyPoints = listOf(80f, 90f, 100f, 110f),
                                    iconRes = R.drawable.ic_gesture_aspect_ratio,
                                )
                            }
                            ThemeTab.Colors -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (material) {
                                        Text(
                                            stringResource(R.string.palette_preview), Modifier.padding(horizontal = 12.dp)
                                                .semantics { heading() },
                                            color = primary, style = MaterialTheme.typography.labelLarge,
                                        )
                                    } else {
                                        MiuixText(
                                            stringResource(R.string.palette_preview), Modifier.padding(horizontal = 12.dp)
                                                .semantics { heading() },
                                            color = secondaryText, style = caption,
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth().clip(CircleShape).border(1.dp, outline, CircleShape)) {
                                        listOf(primary, accent, secondaryContainer, tertiaryContainer, canvas)
                                            .forEach { color -> Box(Modifier.weight(1f).size(32.dp).background(color)) }
                                    }
                                }

                                val sources = ThemePalette.entries.map {
                                    stringResource(it.label)
                                }.toMutableList().apply {
                                    if (palette.source == ThemePalette.Custom) {
                                        this[ThemePalette.Custom.ordinal] =
                                            stringResource(R.string.palette_custom_value, palette.customColor.toColorHex())
                                    }
                                }
                                val specs = palette.style.supportedSpecs
                                SettingGroup {
                                    SettingCombo(
                                        R.string.theme_palette, sources, palette.source.ordinal, 0, 3, choiceBackdrop,
                                        icon = MiuixIcons.Symbol.Theme,
                                        summary = if (palette.usesGeneratedColors) null else when (palette.source) {
                                            ThemePalette.Wallpaper -> stringResource(R.string.palette_wallpaper_fallback)
                                            ThemePalette.Background -> stringResource(R.string.palette_background_fallback)
                                            else -> null
                                        },
                                    ) {
                                        val option = ThemePalette.entries[it]
                                        if (option == ThemePalette.Custom) editCustomColor = true
                                        else onPaletteChange(palette.copy(source = option))
                                    }
                                    SettingCombo(
                                        R.string.palette_style, PaletteStyle.entries.map { stringResource(it.label) },
                                        palette.style.ordinal, 1, 3, choiceBackdrop, enabled = palette.usesGeneratedColors,
                                        icon = MiuixIcons.Symbol.ThemeCategories,
                                    ) { onPaletteChange(palette.copy(style = PaletteStyle.entries[it])) }
                                    SettingCombo(
                                        R.string.palette_spec, specs.map { stringResource(it.label) },
                                        specs.indexOf(palette.effectiveSpec), 2, 3, choiceBackdrop,
                                        icon = MiuixIcons.Symbol.Document,
                                        enabled = palette.usesGeneratedColors && specs.size > 1,
                                    ) { onPaletteChange(palette.copy(preferredSpec = specs[it])) }
                                }
                            }
                            ThemeTab.BottomBar -> SettingGroup {
                                SettingRow(
                                    R.string.bottom_bar_floating, 0, 2, checked = bottomBar.floating,
                                    icon = MiuixIcons.Symbol.BottomSplitScreen1,
                                    summary = stringResource(R.string.bottom_bar_floating_summary),
                                    onCheckedChange = { onBottomBarChange(bottomBar.copy(floating = it)) },
                                )
                                SettingRow(
                                    R.string.bottom_bar_glass, 1, 2, checked = bottomBar.glass, enabled = supportsEffects,
                                    icon = MiuixIcons.Symbol.ThemeCategories,
                                    summary = stringResource(
                                        if (supportsEffects) R.string.bottom_bar_glass_summary else R.string.bottom_bar_effects_support,
                                    ),
                                    onCheckedChange = { onBottomBarChange(bottomBar.copy(glass = it)) },
                                )
                            }
                            ThemeTab.Background -> {
                                val busy = importingBackground || readingWallpaper
                                SettingGroup {
                                    SettingRow(
                                        R.string.bottom_bar_blur, 0, 2, checked = bottomBar.blur, enabled = supportsEffects,
                                        iconRes = R.drawable.ic_background_blur_on,
                                        summary = stringResource(when {
                                            !supportsEffects -> R.string.bottom_bar_effects_support
                                            material && bottomBar.floating -> R.string.top_bar_blur_summary
                                            else -> R.string.bottom_bar_blur_summary
                                        }),
                                        onCheckedChange = { onBottomBarChange(bottomBar.copy(blur = it)) },
                                    )
                                    SettingRow(
                                        R.string.theme_amoled, 1, 2, iconRes = R.drawable.ic_background_brightness_1,
                                        summary = stringResource(R.string.theme_amoled_summary), checked = palette.amoled,
                                        onCheckedChange = { onPaletteChange(palette.copy(amoled = it)) },
                                    )
                                }
                                SettingGroup {
                                    SettingRow(
                                        R.string.background_custom, 0, 4, iconRes = R.drawable.ic_background_image,
                                        summary = stringResource(if (importingBackground) R.string.background_importing else R.string.background_custom_summary),
                                        enabled = !busy,
                                        onClick = { pickBackground.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                                        trailing = if (background.image != null) {
                                            {
                                                val clear = stringResource(R.string.background_clear)
                                                val clearPicture = {
                                                    onBackgroundChange(background.copy(
                                                        source = if (wallpaper) BackgroundSource.Wallpaper else BackgroundSource.None,
                                                        image = null, crop = BackgroundCrop(),
                                                    ))
                                                }
                                                val modifier = Modifier.semantics { contentDescription = clear }
                                                val icon: @Composable () -> Unit = {
                                                    Symbol(MiuixIcons.Symbol.Close1, null, Modifier.size(18.dp), tint = secondaryText)
                                                }
                                                if (material) FilledTonalIconButton(
                                                    clearPicture,
                                                    IconButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape),
                                                    modifier, enabled = !busy, content = icon,
                                                ) else if (glassUi && !busy) {
                                                    // 只采样独立背景层，避免把按钮自身录入玻璃的采样源
                                                    GlassIconButton(onClick = clearPicture, modifier = modifier, backdrop = artworkBackdrop,
                                                        size = 36.dp, shadow = Os4ControlShadow, content = icon)
                                                } else MiuixIconButton(onClick = clearPicture, modifier = modifier, enabled = !busy, content = icon)
                                            }
                                        } else null,
                                    )
                                    SettingRow(
                                        R.string.background_wallpaper, 1, 4, checked = wallpaper,
                                        enabled = rootAvailable == true && !busy, iconRes = R.drawable.ic_background_wallpaper,
                                        summary = stringResource(when {
                                            readingWallpaper -> R.string.background_wallpaper_reading
                                            rootAvailable == true -> R.string.background_wallpaper_summary
                                            rootAvailable == null -> R.string.background_wallpaper_checking_root
                                            else -> R.string.background_wallpaper_root_required
                                        }),
                                        onCheckedChange = { useWallpaper ->
                                            if (rootAvailable != true || importingBackground || readingWallpaper) return@SettingRow
                                            if (!useWallpaper) {
                                                val source = if (background.image != null) BackgroundSource.Custom else BackgroundSource.None
                                                onBackgroundChange(background.copy(source = source, wallpaperImage = null))
                                            } else {
                                                readingWallpaper = true
                                                scope.launch {
                                                    try {
                                                        val image = captureBackgroundWallpaper(context.applicationContext)
                                                        if (image != null) {
                                                            changeBackground(currentBackground.copy(source = BackgroundSource.Wallpaper, wallpaperImage = image))
                                                        } else Toast.makeText(context, R.string.background_wallpaper_failed, Toast.LENGTH_LONG).show()
                                                    } finally {
                                                        readingWallpaper = false
                                                    }
                                                }
                                            }
                                        },
                                    )
                                    SettingRow(
                                        R.string.background_show_on_content_pages, 2, 4,
                                        checked = background.showOnContentPages, iconRes = R.drawable.ic_background_image,
                                        summary = stringResource(R.string.background_show_on_content_pages_summary),
                                        onCheckedChange = { onBackgroundChange(background.copy(showOnContentPages = it)) },
                                    )
                                    SettingRow(
                                        R.string.background_recrop, 3, 4, iconRes = R.drawable.ic_background_crop,
                                        summary = stringResource(R.string.background_recrop_summary),
                                        enabled = !busy && background.image != null && !wallpaper,
                                        onClick = { background.image?.let { openCrop(it, background.crop) } },
                                    )
                                }
                                SettingGroup {
                                    SettingSlider(
                                        R.string.background_card_opacity, R.string.background_card_opacity_summary,
                                        background.cardOpacity, 10f..91f, hasArtwork,
                                        { onBackgroundChange(background.copy(cardOpacity = it)) },
                                        index = 0, iconRes = R.drawable.ic_background_opacity,
                                    )
                                    SettingSlider(
                                        R.string.background_blur, if (backgroundBlurAvailable) R.string.background_blur_summary else R.string.background_blur_unavailable,
                                        background.blur, 0f..100f, hasArtwork && backgroundBlurAvailable,
                                        { onBackgroundChange(background.copy(blur = it)) },
                                        index = 1, iconRes = R.drawable.ic_background_blur_on,
                                    )
                                    SettingSlider(
                                        R.string.background_scrim, R.string.background_scrim_summary,
                                        background.scrim, -100f..100f, hasArtwork,
                                        { onBackgroundChange(background.copy(scrim = it)) },
                                        R.string.background_scrim_darker to R.string.background_scrim_lighter,
                                        index = 2, iconRes = R.drawable.ic_background_contrast,
                                    )
                                }
                            }
                            ThemeTab.Gesture -> SettingGroup {
                                val swipeIndex = if (predictiveBackAvailable) 1 else 0
                                val count = swipeIndex + 2
                                if (predictiveBackAvailable) {
                                    SettingRow(
                                        R.string.settings_enable_predictive_back, 0, count,
                                        iconRes = R.drawable.ic_gesture_menu_open,
                                        summary = stringResource(R.string.settings_enable_predictive_back_summary),
                                        checked = interaction.predictiveBack,
                                        onCheckedChange = { onInteractionChange(interaction.copy(predictiveBack = it)) },
                                    )
                                }
                                SettingRow(
                                    R.string.settings_enable_swipe_dismiss, swipeIndex, count,
                                    iconRes = R.drawable.ic_gesture_swipe,
                                    summary = stringResource(R.string.settings_enable_swipe_dismiss_summary),
                                    checked = interaction.swipeDismiss,
                                    onCheckedChange = { onInteractionChange(interaction.copy(swipeDismiss = it)) },
                                )
                                SettingCombo(
                                    R.string.settings_pager_gesture_mode, PageGestureMode.entries.map { stringResource(it.label) },
                                    interaction.pageGesture.ordinal, swipeIndex + 1, count, choiceBackdrop,
                                    iconRes = R.drawable.ic_gesture_view_carousel,
                                ) { onInteractionChange(interaction.copy(pageGesture = PageGestureMode.entries[it])) }
                            }
                        }
                    }
                }
            }
        }

        val capture = if (contentBackdrop != null) Modifier.layerBackdrop(contentBackdrop) else Modifier
        Box(Modifier.fillMaxSize().nestedScroll(nestedScroll)) {
            Box(
                Modifier.fillMaxSize().then(
                    if (fixedTopInset && !isAbout) Modifier.padding(top = with(density) { topHeight.toDp() }).clipToBounds()
                    else Modifier,
                ).then(capture),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (aboutPhase != null) {
                    AboutBackdrop(Modifier.matchParentSize(), aboutPhase)
                    Box(
                        Modifier.fillMaxSize().then(
                            if (!material) Modifier.padding(top = with(density) { topHeight.toDp() }).clipToBounds()
                            else Modifier,
                        ),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        panel(0, scrollStates[0])
                    }
                } else if (galleryGrid != null) {
                    val previewScope = rememberCoroutineScope()
                    GalleryList(
                        gallery, contentPadding,
                            contextAlbumId = contextAlbumId,
                            onContextAlbumChange = {
                                if (stack.lastOrNull() == MainRoute && MeowraMainPages[pager.currentPage] == MeowraPage.Gallery) {
                                    contextAlbumId = it
                                }
                            },
                        onOpen = { album ->
                            if (stack.lastOrNull() == MainRoute) {
                                authorizeAlbum(album) {
                                    if (stack.lastOrNull() == MainRoute && pager.currentPage == MeowraPage.Gallery.ordinal) {
                                        focusManager.clearFocus()
                                        val route = GalleryAlbumRoute(album.id)
                                        grantPrivateAlbumRoute(route)
                                        album.images.take(16).forEach { image ->
                                            previewScope.preloadGalleryPhoto(image, gallerySettings.maskSensitiveContent && image.sensitive)
                                        }
                                        openAlbumId = album.id
                                        stack.add(route)
                                        onNavigate(MeowraPage.Gallery)
                                    }
                                }
                            }
                        },
                        state = galleryGrid,
                        searchQuery = albumQuery.trim(),
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
                    )
                } else if (themePager == null) {
                    panel(0, scrollStates[0])
                } else {
                    HorizontalPager(
                        state = themePager,
                        modifier = Modifier.fillMaxSize(),
                        beyondViewportPageCount = 1,
                        overscrollEffect = null,
                        flingBehavior = PagerDefaults.flingBehavior(themePager, snapAnimationSpec = PagerNavigationSpringSpec),
                    ) { index ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            panel(index, scrollStates[index])
                        }
                    }
                }
            }

            val backIcon: @Composable () -> Unit = {
                if (isSubpage) {
                    val description = stringResource(R.string.navigate_back)
                    val icon: @Composable () -> Unit = {
                        Symbol(
                            MiuixIcons.Symbol.ChevronBackward, null,
                            Modifier.size(22.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                            tint = text,
                        )
                    }
                    val modifier = Modifier.semantics { contentDescription = description }
                    if (material) {
                        FilledTonalIconButton(
                            onClick = onBack,
                            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape),
                            modifier = modifier, content = icon,
                        )
                    } else if (glassUi) {
                        GlassIconButton(onClick = onBack, modifier = modifier, content = icon)
                    } else {
                        MiuixIconButton(onClick = onBack, modifier = modifier, content = icon)
                    }
                }
            }
            val editorActions: @Composable RowScope.() -> Unit = {
                if (editorFields != null) {
                    val editing = stack.lastOrNull() == ConfigurationEditorRoute
                    val focus = LocalFocusManager.current
                    TopBarActionButton(
                        label = stringResource(R.string.config_test),
                        enabled = editing && editorFields.urlValid,
                        materialIcon = R.drawable.ic_config_test,
                        miuixIcon = MiuixIcons.Symbol.Play,
                    ) {
                        if (stack.lastOrNull() == ConfigurationEditorRoute) {
                            normalizeConfigurationUrl(editorFields.url.text.toString())?.let {
                                focus.clearFocus()
                                stack.add(ConfigurationTestRoute(it))
                            }
                        }
                    }
                    val save: () -> Unit = {
                        if (stack.lastOrNull() == ConfigurationEditorRoute && editorFields.canSave) {
                            val saved = configurations.save(
                                editorId, editorFields.name.text.toString(),
                                editorFields.description.text.toString(), editorFields.url.text.toString(),
                                editorFields.weight.intValue, editorFields.returnType.value, editorFields.imageLinkKey.text.toString(),
                                editorFields.disableCache.value,
                            )
                            if (saved != configurations) onConfigurationsChange(saved)
                            navigate(MeowraMainPages[pager.currentPage])
                        }
                    }
                    TopBarActionButton(stringResource(R.string.config_save), editing && editorFields.canSave, onClick = save)
                }
                if (albumEditor != null) {
                    val canSave = stack.lastOrNull() === albumEditor && !savingAlbum && cleanAlbumName != null && !duplicateAlbumName
                    val focus = LocalFocusManager.current
                    TopBarActionButton(stringResource(R.string.config_save), canSave) {
                        val name = albumFields?.let { albumName(it.name.text.toString()) }
                        if (stack.lastOrNull() === albumEditor && !savingAlbum && albumFields != null && name != null &&
                            gallery.albums.none { it.id != albumEditor.albumId && it.name.equals(name, ignoreCase = true) }
                        ) {
                            val existing = gallery.albums.firstOrNull { it.id == albumEditor.albumId }
                            if (existing != null && !canViewAlbum(existing, albumEditor)) return@TopBarActionButton
                            val isPrivate = albumFields.isPrivate
                            val privacyChanged = isPrivate != (existing?.isPrivate == true)
                            val privacyApprovedAt = privateAlbumSession.privacyChange?.takeIf { it.isPrivate == isPrivate }?.approvedAt
                            val sensitive = albumFields.sensitive.value
                            val randomBrowse = albumFields.randomBrowse.value
                            val randomAlbum = albumFields.randomAlbum.value
                            val save: (Long?) -> Unit = { approvedAt ->
                                if (stack.lastOrNull() === albumEditor && !savingAlbum) {
                                    savingAlbum = true
                                    focus.clearFocus()
                                    scope.launch {
                                        try {
                                            val albumId = albumEditor.albumId
                                            val savedAlbum = if (albumId == null) {
                                                gallery.createAlbum(name, randomBrowse, randomAlbum, sensitive, isPrivate)
                                            } else {
                                                when (gallery.updateAlbumSettings(albumId, name, randomBrowse, randomAlbum, sensitive, isPrivate)) {
                                                    GalleryAlbumChangeResult.Failed -> null
                                                    GalleryAlbumChangeResult.Completed -> gallery.albums.find { it.id == albumId }
                                                    GalleryAlbumChangeResult.CleanupPending -> {
                                                        Toast.makeText(context, R.string.gallery_album_cleanup_pending, Toast.LENGTH_LONG).show()
                                                        gallery.albums.find { it.id == albumId }
                                                    }
                                                }
                                            }
                                            if (savedAlbum == null) {
                                                Toast.makeText(context, R.string.gallery_album_save_failed, Toast.LENGTH_SHORT).show()
                                            } else {
                                                if (!isPrivate) privateAlbumSession.revoke(savedAlbum.id)
                                                else if (privacyChanged && approvedAt != null && timeoutMillis != 0L) {
                                                    privateAlbumSession.authenticate(savedAlbum.id, approvedAt)
                                                }
                                                if (stack.lastOrNull() === albumEditor) {
                                                    savingAlbum = false
                                                    albumEditor.onCreated?.invoke(savedAlbum)
                                                    onBack()
                                                }
                                            }
                                        } finally {
                                            savingAlbum = false
                                        }
                                    }
                                }
                            }
                            if (privacyChanged && (privacyApprovedAt == null ||
                                    (timeoutMillis != null && timeoutMillis > 0 && SystemClock.elapsedRealtime() - privacyApprovedAt >= timeoutMillis))
                            ) {
                                authenticatePrivateAlbum(privateAlbumTitle) { success ->
                                    if (success) save(SystemClock.elapsedRealtime())
                                }
                            } else save(privacyApprovedAt)
                        }
                    }
                }
            }
            val title = when {
                destination == MeowraPage.Home -> stringResource(R.string.app_name)
                destination == MeowraPage.ConfigurationEditor && editingConfigurationId != null -> stringResource(R.string.config_edit)
                albumEditor?.albumId != null -> stringResource(R.string.gallery_edit)
                else -> destination.title()
            }
            var topModifier = Modifier.fillMaxWidth().then(
                if (themePager == null && searchQuery == null) Modifier.onSizeChanged { topHeight = it.height } else Modifier,
            )
            if (supportsEffects && backdrop != null && bottomBar.blur && !glassUi && active) {
                topModifier = topModifier.barBlur(backdrop, canvas, ProgressiveBlur.Top)
            }
            val topBar: @Composable () -> Unit = {
                val centerObstruction = if (isSubpage) Dp.Infinity else Dp.Unspecified
                when {
                    material -> {
                        val colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = if (isAbout || hasArtwork || supportsEffects && bottomBar.blur && active) Color.Transparent else canvas,
                            scrolledContainerColor = if (supportsEffects && bottomBar.blur && active) Color.Transparent else surface.copy(alpha = if (isAbout) 1f else cardAlpha),
                        )
                        if (isSubpage) {
                            TopAppBar(
                                title = {
                                    Text(
                                        title, Modifier.padding(start = 6.dp).semantics { heading() },
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                subtitle = {},
                                modifier = topModifier,
                                navigationIcon = backIcon,
                                actions = editorActions,
                                scrollBehavior = materialScroll,
                                colors = colors,
                            )
                        } else {
                            LargeFlexibleTopAppBar(
                                title = { Text(title, Modifier.semantics { heading() }) },
                                modifier = topModifier,
                                navigationIcon = backIcon,
                                scrollBehavior = materialScroll,
                                colors = colors,
                            )
                        }
                    }
                    glassUi -> GlassTopAppBar(
                        title = title,
                        modifier = topModifier,
                        expandable = !isSubpage,
                        isContentScrolled = isScrolled,
                        backdrop = backdrop.takeIf { active },
                        bandBrush = if (isAbout) SolidColor(Color.Transparent) else GlassTopAppBarDefaults.bandBrush(MiuixTheme.colorScheme.surface),
                        progressiveBlur = bottomBar.blur && active,
                        scrollBehavior = miuixScroll,
                        navigationIcon = backIcon,
                        actions = editorActions,
                        buttonShadow = Os4ControlShadow,
                        centerObstructionStart = centerObstruction,
                    )
                    else -> MiuixTopAppBar(
                        title = title, modifier = topModifier, scrollBehavior = miuixScroll,
                        expandable = !isSubpage,
                        color = if (isAbout || hasArtwork || supportsEffects && bottomBar.blur && active) Color.Transparent else canvas,
                        navigationIcon = backIcon,
                        actions = editorActions,
                        centerObstructionStart = centerObstruction,
                    )
                }
            }
            if (searchQuery != null) {
                Column(
                    Modifier.fillMaxWidth().onSizeChanged { topHeight = it.height },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    topBar()
                    key(destination) {
                        PageSearchBar(
                            query = searchQuery,
                            onQueryChange = {
                                if (destination == MeowraPage.Gallery) {
                                    albumQuery = it
                                    contextAlbumId = null
                                    galleryGrid?.requestScrollToItem(0)
                                } else {
                                    configurationQuery = it
                                    scope.launch { scrollStates[0].scrollTo(0) }
                                }
                            },
                            placeholder = stringResource(if (destination == MeowraPage.Gallery) R.string.search_albums else R.string.search_configurations),
                            modifier = Modifier.widthIn(max = if (destination == MeowraPage.Gallery) 680.dp else 560.dp)
                                .padding(horizontal = pageGutter, vertical = 4.dp),
                        )
                    }
                }
            } else if (themePager == null) {
                topBar()
            } else {
                val tabScope = rememberCoroutineScope()
                Column(
                    Modifier.fillMaxWidth().onSizeChanged { topHeight = it.height },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    topBar()
                    ThemeTabBar(
                        themeLabels, themePager.currentPage.coerceAtMost(themeLabels.lastIndex),
                        backdrop, isScrolled, hasArtwork, pageGutter,
                        onSelect = { index ->
                            tabScope.launch {
                                themePager.animateScrollToPage(index, animationSpec = PagerNavigationSpringSpec)
                            }
                        },
                    )
                }
            }
            if (destination == MeowraPage.Configurations) {
                ConfigurationAddButton(
                    onClick = {
                        focusManager.clearFocus()
                        editingConfigurationId = null
                        navigate(MeowraPage.ConfigurationEditor)
                    },
                    backdrop = backdrop,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(
                        end = pageGutter,
                        bottom = maxOf(with(density) { barHeight.toDp() }, bottomInset + 64.dp) + 16.dp,
                    ),
                )
            } else if (destination == MeowraPage.Gallery && gallery.albums.none { it.id == contextAlbumId }) {
                GalleryAddButton(
                    onClick = {
                        if (stack.lastOrNull() == MainRoute) {
                            focusManager.clearFocus()
                            openAlbumEditor(null, null)
                        }
                    },
                    backdrop = backdrop,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(
                        end = pageGutter,
                        bottom = maxOf(with(density) { barHeight.toDp() }, bottomInset + 64.dp) + 16.dp,
                    ),
                )
            }
        }

        if (editCustomColor && active) {
            CustomColorDialog(
                color = palette.customColor,
                onDismiss = { editCustomColor = false },
                onApply = {
                    editCustomColor = false
                    onPaletteChange(palette.copy(source = ThemePalette.Custom, customColor = it))
                },
            )
        }
    }
    val mainEntry by rememberUpdatedState<@Composable () -> Unit>({
        val contextAlbum = gallery.albums.firstOrNull { it.id == contextAlbumId }
            .takeIf { MeowraMainPages[pager.currentPage] == MeowraPage.Gallery }
        val density = LocalDensity.current
        BackHandler(contextAlbum != null && stack.lastOrNull() == MainRoute) { contextAlbumId = null }
        val contentBackdrop = if (supportsEffects && (bottomBar.blur || bottomBar.glass || glassUi)) {
            rememberLayerBackdrop(backgroundColor = if (artworkBackdrop == null) canvas else Color.Unspecified)
        } else null
        val backdrop = if (artworkBackdrop != null && contentBackdrop != null) {
            remember(artworkBackdrop, contentBackdrop) { LayeredBackdrop(artworkBackdrop, contentBackdrop) }
        } else contentBackdrop
        Box(Modifier.fillMaxSize().then(pageBackground)) {
            val pagerFling = PagerDefaults.flingBehavior(pager, snapAnimationSpec = PagerNavigationSpringSpec)
            val crossAxis = interaction.pageGesture == PageGestureMode.CrossAxis
            val pagerGestures = when (interaction.pageGesture) {
                PageGestureMode.Native -> Modifier
                PageGestureMode.CrossAxis -> Modifier.pagerGestureOverride(pager, pagerFling)
                PageGestureMode.IosLike -> Modifier.haltPagerMomentum()
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().then(pagerGestures).then(
                    if (supportsEffects && contentBackdrop != null) Modifier.layerBackdrop(contentBackdrop) else Modifier,
                ),
                beyondViewportPageCount = 1,
                overscrollEffect = null,
                userScrollEnabled = !crossAxis,
                pageNestedScrollConnection = if (crossAxis) PagerGestureNestedScrollConnection
                else PagerDefaults.pageNestedScrollConnection(pager, Orientation.Horizontal),
                flingBehavior = pagerFling,
            ) { index ->
                pageContent(
                    MeowraMainPages[index],
                    pager.currentPage == index || pager.targetPage == index || pager.settledPage == index,
                    null,
                )
            }
            val navigationBar: @Composable (Modifier) -> Unit = { modifier ->
                MeowraBottomBar(
                    modifier.onSizeChanged { barHeight = it.height },
                    bottomBar, backdrop, pager.currentPage,
                    requestedIndex = requestedTab,
                    floatingBottom = floatingBarBottom,
                    pageProgress = { pager.currentPage + pager.currentPageOffsetFraction },
                    onSelect = {
                        if (!browserOpen && stack.lastOrNull() == MainRoute &&
                            (!bottomBar.floating || contextAlbum == null)
                        ) selectTab(it)
                    },
                )
            }
            if (!bottomBar.floating) navigationBar(Modifier.align(Alignment.BottomCenter))
            GalleryToolbarTransition(contextAlbum, Modifier.align(Alignment.BottomCenter), contentKey = { it?.id }) { album ->
                if (album != null) {
                    GalleryAlbumContextToolbar(
                        gallery, album, active = contextAlbum?.id == album.id && stack.lastOrNull() == MainRoute,
                        onDismiss = { if (contextAlbumId == album.id) contextAlbumId = null },
                        onEdit = {
                            if (stack.lastOrNull() == MainRoute) {
                                contextAlbumId = null
                                openAlbumEditor(album.id, null)
                            }
                        },
                        authorizeOperation = { action ->
                            if (contextAlbumId == album.id && stack.lastOrNull() == MainRoute) authorizeAlbum(album) {
                                if (contextAlbumId == album.id && stack.lastOrNull() == MainRoute) action()
                            }
                        },
                        backdrop = backdrop,
                        modifier = Modifier.padding(bottom = if (bottomBar.floating) floatingBarBottom else
                            maxOf(with(density) { barHeight.toDp() }, bottomInset + 64.dp) + 8.dp),
                    )
                } else if (bottomBar.floating) navigationBar(Modifier)
            }
        }
    })
    val subpageEntry by rememberUpdatedState<@Composable (MeowraPage, NavKey) -> Unit>({ destination, route ->
        BackHandler(enabled = stack.lastOrNull() == route &&
            (!usePredictiveBack || (route is GalleryAlbumEditorRoute && savingAlbum)), onBack = onBack)
        Box(Modifier.fillMaxSize().clipToBounds().then(pageBackground).then(
            if (destination == MeowraPage.ConfigurationEditor || route is GalleryAlbumEditorRoute) Modifier.imePadding() else Modifier,
        )) {
            pageContent(destination, true, route as? GalleryAlbumEditorRoute)
            if (destination == MeowraPage.Theme && interaction.swipeDismiss) {
                // 从留白开始的横移交给导航，标签区里的横移仍由分页处理
                Spacer(
                    Modifier.align(Alignment.CenterStart).fillMaxHeight().width(pageGutter)
                        .pointerInput(Unit) {
                            awaitPointerEventScope { while (true) awaitPointerEvent() }
                        },
                )
            }
        }
    })
    val canBlurRecents = miui == true && rootAvailable == true
    val protection = remember(activity, activityLifecycle, gallerySettings, canBlurRecents) {
        activity?.let { GalleryWindowProtection(it, activityLifecycle, gallerySettings, canBlurRecents) }
    }
    val showAlbumAccess by rememberUpdatedState<@Composable (NavKey, GalleryAlbum?, () -> Unit, @Composable (GalleryAlbum) -> Unit) -> Unit>(
        { route, album, close, content ->
            val active = stack.lastOrNull() == route
            if (protection != null && route !is GalleryAlbumEditorRoute && album != null && gallerySettings.protects(album)) {
                val transition = LocalNavTransitionScope.current
                val visible by remember(transition) { derivedStateOf { transition.relativeDepth < 1f } }
                if (visible) {
                    DisposableEffect(protection) {
                        protection.enter()
                        onDispose { protection.leave() }
                    }
                }
            }
            val albumPageState = rememberSaveableStateHolder()
            LaunchedEffect(active, gallery.loaded, album == null) {
                if (active && gallery.loaded && album == null) close()
            }
            if (album != null && canViewAlbum(album, route)) {
                albumPageState.SaveableStateProvider(album.id) { content(album) }
            } else if (album != null) {
                LockedGalleryAlbum(album, close) {
                    if (stack.lastOrNull() == route) authorizeAlbum(album) {
                        if (stack.lastOrNull() == route) grantPrivateAlbumRoute(route)
                    }
                }
            } else {
                Box(Modifier.fillMaxSize().background(canvas), contentAlignment = Alignment.Center) {
                    if (material) CircularWavyProgressIndicator() else MiuixProgressIndicator()
                }
            }
        },
    )
    val content: @Composable () -> Unit = {
        NavDisplay(
            backStack = stack,
            modifier = Modifier.fillMaxSize(),
            onBack = onBack,
            transition = if (hasArtwork) ArtworkNavTransition else NavTransitions.MiuixDefault,
            effects = NavDisplayEffects(
                cornerClipRadius = rememberNavSystemCornerRadius(),
                dimAmount = if (hasArtwork) 0f else 0.5f,
            ),
        ) {
            entry<MainRoute>(contentKey = { "main" }) { mainEntry() }
            entry<ThemeRoute>(contentKey = { "theme" }, swipeDismiss = swipeDismiss) { subpageEntry(MeowraPage.Theme, it) }
            entry<AboutRoute>(contentKey = { "about" }, swipeDismiss = swipeDismiss) { subpageEntry(MeowraPage.About, it) }
            entry<ReferencesRoute>(contentKey = { "references" }, swipeDismiss = swipeDismiss) { subpageEntry(MeowraPage.References, it) }
            entry<BrowserSettingsRoute>(contentKey = { "browser-settings" }, swipeDismiss = swipeDismiss) {
                subpageEntry(MeowraPage.BrowserSettings, it)
            }
            entry<GallerySettingsRoute>(contentKey = { "gallery-settings" }, swipeDismiss = swipeDismiss) {
                subpageEntry(MeowraPage.GallerySettings, it)
            }
            entry<GalleryContentProtectionRoute>(contentKey = { "gallery-content-protection" }, swipeDismiss = swipeDismiss) {
                subpageEntry(MeowraPage.GalleryContentProtection, it)
            }
            entry<ExtensionSettingsRoute>(contentKey = { "extension-settings" }, swipeDismiss = swipeDismiss) {
                subpageEntry(MeowraPage.ExtensionSettings, it)
            }
            entry<ConfigurationEditorRoute>(contentKey = { "configuration-editor" }, swipeDismiss = swipeDismiss) {
                subpageEntry(MeowraPage.ConfigurationEditor, it)
            }
            entry<GalleryAlbumEditorRoute>(contentKey = { "gallery-album-editor:${it.albumId}" },
                swipeDismiss = if (savingAlbum) NavSwipeDirection.None else swipeDismiss,
            ) { route ->
                if (route.albumId == null) subpageEntry(MeowraPage.GalleryAlbumEditor, route)
                else {
                    val close = { if (stack.lastOrNull() == route) onBack() }
                    val album = gallery.albums.firstOrNull { it.id == route.albumId }
                    BackHandler(enabled = !usePredictiveBack && stack.lastOrNull() == route, onBack = close)
                    showAlbumAccess(route, album, close) { subpageEntry(MeowraPage.GalleryAlbumEditor, route) }
                }
            }
            entry<ConfigurationTestRoute>(contentKey = { it.contentKey }, swipeDismiss = NavSwipeDirection.None) { route ->
                val close = { if (stack.lastOrNull() == route) onBack() }
                BackHandler(enabled = !usePredictiveBack && stack.lastOrNull() == route, onBack = close)
                ConfigurationTestScreen(route.url, browserSettings, close)
            }
            entry<GalleryAlbumRoute>(contentKey = { "gallery-${it.privateAlbumAccessKey()}" }, swipeDismiss = swipeDismiss) { route ->
                val close = { if (stack.lastOrNull() == route) onBack() }
                BackHandler(enabled = !usePredictiveBack && stack.lastOrNull() == route, onBack = close)
                val album = gallery.albums.firstOrNull { it.id == route.albumId }
                showAlbumAccess(route, album, close) { album ->
                    GalleryAlbumScreen(
                        gallery, album, close, floatingBarBottom,
                        showBackground = hasArtwork, artworkBackdrop = artworkBackdrop,
                        active = stack.lastOrNull() == route,
                        duplicateSearch = route.duplicateSearch,
                        onFindDuplicates = {
                            if (stack.lastOrNull() == route) {
                                val results = GalleryAlbumRoute(album.id, GalleryDuplicateSearch())
                                grantPrivateAlbumRoute(results)
                                showingDuplicates = true
                                stack.add(results)
                            }
                        },
                        canUseAlbum = { stack.lastOrNull() == route && canViewAlbum(album, route) },
                        authorizeReorder = {
                            if (album.isPrivate && timeoutMillis == 0L) {
                                suspendCancellableCoroutine { result ->
                                    authenticatePrivateAlbum(privateAlbumTitle) { success ->
                                        result.resume(success && stack.lastOrNull() == route && canViewAlbum(album, route))
                                    }
                                }
                            } else stack.lastOrNull() == route && canViewAlbum(album, route)
                        },
                        authorizeOperation = { action ->
                            if (stack.lastOrNull() == route) authorizeAlbum(album) {
                                if (stack.lastOrNull() == route) action()
                            }
                        },
                        onEditAlbum = {
                            if (stack.lastOrNull() == route) openAlbumEditor(album.id, null)
                        },
                        onCropCover = { imageId, uri ->
                            if (stack.lastOrNull() == route && (imageId != null || uri != null)) {
                                authorizeAlbum(album) {
                                    if (stack.lastOrNull() == route) {
                                        coverCropImageId = imageId
                                        coverCropUri = uri
                                        val crop = GalleryCropRoute(album.id, imageId, uri)
                                        grantPrivateAlbumRoute(crop)
                                        stack.add(crop)
                                    }
                                }
                            }
                        },
                        onEditImage = { image ->
                            if (stack.lastOrNull() == route) {
                                authorizeAlbum(album) {
                                    if (stack.lastOrNull() == route) {
                                        editingPhotoId = image.id
                                        val crop = GalleryCropRoute(album.id, image.id, photoEditor = true)
                                        grantPrivateAlbumRoute(crop)
                                        stack.add(crop)
                                    }
                                }
                            }
                        },
                        onOpen = { image ->
                            if (stack.lastOrNull() == route) {
                                authorizeAlbum(album) {
                                    if (stack.lastOrNull() == route) {
                                        galleryImageAnchorId = image.id
                                        val imageRoute = GalleryImageRoute(album.id, image.id)
                                        grantPrivateAlbumRoute(imageRoute)
                                        stack.add(imageRoute)
                                    }
                                }
                            }
                        },
                    )
                }
            }
            entry<GalleryImageRoute>(contentKey = { "gallery-image:${it.albumId}:${it.imageId}" }, swipeDismiss = NavSwipeDirection.None) { route ->
                val close = { if (stack.lastOrNull() == route) onBack() }
                BackHandler(enabled = !usePredictiveBack && stack.lastOrNull() == route, onBack = close)
                val album = gallery.albums.firstOrNull { it.id == route.albumId }
                val missing = gallery.loaded && album?.images.isNullOrEmpty() && stack.lastOrNull() == route
                LaunchedEffect(missing) { if (missing) close() }
                showAlbumAccess(route, album, close) { album ->
                    GalleryImageScreen(
                        gallery, route.albumId, album.images, route.imageId, randomBrowse = album.randomBrowse,
                        duplicateSearch = (stack.lastOrNull { it is GalleryAlbumRoute } as? GalleryAlbumRoute)?.duplicateSearch,
                        authorizeAlbum = ::authorizeAlbum,
                        canUseAlbum = { stack.lastOrNull() == route && canViewAlbum(album, route) },
                        authorizeOperation = { action ->
                            if (stack.lastOrNull() == route) authorizeAlbum(album) {
                                if (stack.lastOrNull() == route) action()
                            }
                        },
                        showBackground = showContentArtwork,
                        backdrop = artworkBackdrop.takeIf { showContentArtwork },
                        active = stack.lastOrNull() == route,
                        editedImageId = editedImageToShow,
                        onEditedImageShown = { if (stack.lastOrNull() == route) editedImageToShow = null },
                        onEdit = { image ->
                            if (stack.lastOrNull() == route) {
                                authorizeAlbum(album) {
                                    if (stack.lastOrNull() == route) {
                                        editingPhotoId = image.id
                                        val crop = GalleryCropRoute(route.albumId, image.id, photoEditor = true)
                                        grantPrivateAlbumRoute(crop)
                                        stack.add(crop)
                                    }
                                }
                            }
                        },
                        onRotate = activity?.let { owner ->
                            {
                                if (stack.lastOrNull() == route) {
                                    if (imageOriginalOrientation == null) imageOriginalOrientation = owner.requestedOrientation
                                    owner.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                }
                            }
                        },
                        onBack = close,
                    )
                }
            }
            entry<GalleryCropRoute>(contentKey = { "gallery-crop:${it.albumId}:${it.photoEditor}:${it.imageId ?: it.uri}" }, swipeDismiss = NavSwipeDirection.None) { route ->
                val active = stack.lastOrNull() == route
                BackHandler(enabled = active && (!usePredictiveBack || savingGalleryCrop), onBack = onBack)
                val album = gallery.albums.firstOrNull { it.id == route.albumId }
                val close = { if (stack.lastOrNull() == route) onBack() }
                showAlbumAccess(route, album, close) { album ->
                    val source = album.images.firstOrNull { it.id == route.imageId }
                    val editedImageName = if (route.photoEditor && source != null) {
                        stringResource(R.string.gallery_photo_edit_name, source.name.substringBeforeLast('.'))
                    } else null
                    val loaded = gallery.loaded
                    val image by produceState(BackgroundImage(), route, source?.file, source?.encrypted, loaded) {
                        if (source != null || route.uri != null) {
                            value = withContext(Dispatchers.IO) {
                                val bitmap = runCatching {
                                    if (source != null) decodeImageBitmap(source) else route.uri?.let { decodeImageBitmap(context, it) }
                                }.getOrNull()
                                BackgroundImage(bitmap, failed = bitmap == null)
                            }
                        } else if (loaded) value = BackgroundImage(failed = true)
                    }
                    Box(Modifier.fillMaxSize().then(pageInsets)) {
                        BackgroundCropScreen(
                            image.bitmap, failed = image.failed, initialCrop = BackgroundCrop(), viewport = viewport,
                            onBack = { if (stack.lastOrNull() == route) onBack() },
                            albumCover = !route.photoEditor, photoEditor = route.photoEditor, saving = savingGalleryCrop,
                            onApply = { crop ->
                                val bitmap = image.bitmap
                                if (bitmap != null && canViewAlbum(album, route) && stack.lastOrNull() == route && !savingGalleryCrop) {
                                    savingGalleryCrop = true
                                    scope.launch {
                                        try {
                                            if (route.photoEditor) {
                                                val edited = if (source != null && editedImageName != null) {
                                                    gallery.addEditedImage(route.albumId, source.id, crop, editedImageName)
                                                } else null
                                                if (edited == null) {
                                                    Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show()
                                                } else if (stack.lastOrNull() == route) {
                                                    Snapshot.withMutableSnapshot {
                                                        editingPhotoId = null
                                                        stack.removeAt(stack.lastIndex)
                                                        route.privateAlbumAccessKey()?.let { privateAlbumSession.immediateRoutes.remove(it) }
                                                        if (stack.lastOrNull() is GalleryImageRoute) {
                                                            editedImageToShow = edited.id
                                                        } else {
                                                            galleryImageAnchorId = edited.id
                                                            val imageRoute = GalleryImageRoute(route.albumId, edited.id)
                                                            grantPrivateAlbumRoute(imageRoute)
                                                            stack.add(imageRoute)
                                                        }
                                                    }
                                                    Toast.makeText(context, R.string.gallery_photo_edit_saved, Toast.LENGTH_SHORT).show()
                                                }
                                            } else if (gallery.setAlbumCover(route.albumId, route.imageId, bitmap, crop)) {
                                                savingGalleryCrop = false
                                                if (stack.lastOrNull() == route) onBack()
                                            } else {
                                                Toast.makeText(context, R.string.gallery_cover_save_failed, Toast.LENGTH_SHORT).show()
                                            }
                                        } finally {
                                            savingGalleryCrop = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
            entry<BrowserRoute>(contentKey = { it.contentKey }, swipeDismiss = NavSwipeDirection.None) { route ->
                DisposableEffect(route) {
                    composedBrowsers.add(route)
                    onDispose {
                        composedBrowsers.remove(route)
                        if (route !in stack && browserRoutes.remove(route)) route.session.close()
                    }
                }
                LaunchedEffect(route, stack.lastOrNull() === route) {
                    if (stack.lastOrNull() === route) {
                        route.session.start(context, route.source, canvas.copy(alpha = 1f).toArgb(), browserSettings)
                    }
                }
                BrowserScreen(route.source, route.session, browserSettings, gallery,
                    lifecycle = activityLifecycle, pickConfiguration = { configurations.pickEnabled() }, showBackground = showContentArtwork,
                    highQualitySave = highQualitySave,
                    authorizeAlbum = ::authorizeAlbum,
                    isRouteActive = { stack.lastOrNull() === route },
                    onCreateAlbum = { onCreated ->
                        if (stack.lastOrNull() == route) openAlbumEditor(null, onCreated)
                    },
                ) { closeBrowser(route) }
            }
            entry<CropRoute>(contentKey = { "background-crop:${it.image}" }, swipeDismiss = NavSwipeDirection.None) { route ->
                BackHandler(enabled = !usePredictiveBack && stack.lastOrNull() == route, onBack = onBack)
                val existing = backgroundImage.takeIf { !wallpaper && route.image == background.image }
                val image = if (existing != null) BackgroundImage(existing) else rememberBackgroundBitmap(route.image)
                Box(Modifier.fillMaxSize().then(pageInsets)) {
                    BackgroundCropScreen(
                        image.bitmap, failed = image.failed,
                        initialCrop = route.initialCrop, viewport = viewport, onBack = { closeCrop(false) },
                        onApply = { crop ->
                            onBackgroundChange(background.copy(source = BackgroundSource.Custom, image = route.image, crop = crop, wallpaperImage = null))
                            closeCrop(true)
                        },
                    )
                }
            }
        }
    }
    val unlockedPrivateAlbumIds = buildSet {
        for (album in gallery.albums) {
            if (album.isPrivate && privateAlbumSession.isAuthenticated(album.id, timeoutMillis)) add(album.id)
        }
    }
    LaunchedEffect(requestedTab, gallery.loaded) {
        if (requestedTab == MeowraPage.Gallery.ordinal && stack.lastOrNull() == MainRoute) {
            val query = albumQuery.trim()
            gallery.albums.asSequence().filter { query.isEmpty() || it.name.contains(query, ignoreCase = true) }
                .drop(albumGridState.firstVisibleItemIndex).take(12).forEach { album ->
                    val locked = album.isPrivate && album.id !in unlockedPrivateAlbumIds
                    album.cover?.let { preloadGalleryPhoto(it, locked || (gallerySettings.maskSensitiveContent && album.sensitive)) }
                }
        }
    }
    CompositionLocalProvider(
        LocalBackgroundCardAlpha provides cardAlpha,
        LocalUnlockedPrivateAlbumIds provides unlockedPrivateAlbumIds,
    ) {
        Box(Modifier.fillMaxSize().background(canvas)) {
            if (hasArtwork) {
                BackgroundArtwork(
                    backgroundImage,
                    if (wallpaper) background.copy(crop = BackgroundCrop()) else background,
                    if (supportsEffects && artworkBackdrop != null) Modifier.layerBackdrop(artworkBackdrop) else Modifier,
                )
            }
            if (material) content()
            else MiuixScaffold(containerColor = if (hasArtwork) Color.Transparent else canvas) {
                val browserVisible = browserOpen || composedBrowsers.isNotEmpty()
                val dialogLayer = if (glassUi && !browserVisible) {
                    rememberLayerBackdrop(backgroundColor = if (artworkBackdrop == null) canvas else Color.Unspecified)
                } else null
                val dialogBackdrop = if (artworkBackdrop != null && dialogLayer != null) {
                    remember(artworkBackdrop, dialogLayer) { LayeredBackdrop(artworkBackdrop, dialogLayer) }
                } else if (browserVisible && showContentArtwork) artworkBackdrop else dialogLayer
                CompositionLocalProvider(LocalActionDialogBackdrop provides dialogBackdrop) {
                    Box(Modifier.fillMaxSize().then(
                        if (dialogLayer == null) Modifier else Modifier.layerBackdrop(dialogLayer),
                    )) { content() }
                }
            }
        }
    }
}

@Composable
private fun LockedGalleryAlbum(album: GalleryAlbum, onBack: () -> Unit, onUnlock: () -> Unit) {
    val style = LocalMeowraStyle.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(Modifier.fillMaxSize().background(style.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        GalleryDetailTopBar(
            title = album.name,
            subtitle = stringResource(R.string.gallery_album_private),
            navigationIcon = {
                GalleryIconButton(MiuixIcons.Symbol.ChevronBackward, R.string.navigate_back, onBack, mirrored = rtl)
            },
            actions = {},
        )
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Symbol(MiuixIcons.Symbol.Lock, null, Modifier.size(40.dp), tint = style.secondaryText)
                val label = stringResource(R.string.gallery_album_unlock)
                if (style.appearance == Appearance.Material) {
                    Button(onUnlock, ButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape)) { Text(label) }
                } else {
                    MiuixTextButton(label, onUnlock, colors = MiuixButtonDefaults.textButtonColorsPrimary(), cornerRadius = 24.dp)
                }
            }
        }
    }
}

@Composable
private fun AboutBackdrop(modifier: Modifier, phase: State<Float>) {
    val background = LocalMeowraStyle.current.background.copy(alpha = 1f)
    val dark = background.luminance() < 0.5f
    Spacer(modifier.graphicsLayer().drawWithCache {
        val base = Brush.verticalGradient(
            listOf(
                lerp(background, if (dark) Color(0xFF222B50) else Color(0xFFE1EEFF), 0.62f),
                lerp(background, if (dark) Color(0xFF24203D) else Color(0xFFF1E8FF), 0.60f),
            ),
        )
        val radius = (size.maxDimension * 0.59f).coerceAtLeast(1f)
        val colors = if (dark) listOf(Color(0xFF267ECB), Color(0xFF5446CE), Color(0xFFAB4E9F))
        else listOf(Color(0xFF6CBFFF), Color(0xFF8F95FF), Color(0xFFE99AF2))
        val glows = colors.map { color ->
            Brush.radialGradient(
                0f to color,
                0.52f to color.copy(alpha = 0.54f),
                1f to color.copy(alpha = 0f),
                center = Offset.Zero,
                radius = radius,
            )
        }
        onDrawBehind {
            drawRect(base)
            val position = phase.value
            glows.forEachIndexed { index, glow ->
                val angle = position + index * (2.0 * PI / glows.size).toFloat()
                translate(
                    left = size.width * (0.5f + 0.35f * cos(angle)),
                    top = size.height * (0.5f + 0.33f * sin(angle)),
                ) {
                    drawCircle(brush = glow, radius = radius, center = Offset.Zero, alpha = if (dark) 0.70f else 0.76f)
                }
            }
        }
    })
}

private fun Modifier.aboutArtwork(phase: State<Float>, dark: Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val brush = Brush.linearGradient(
            colors = if (dark) listOf(Color(0xFF80DEFF), Color(0xFFBDB1FF), Color(0xFFF3B7FF))
            else listOf(Color(0xFF175488), Color(0xFF4F479F), Color(0xFF883F8E)),
            end = Offset(size.width, size.height * 0.65f),
            tileMode = TileMode.Mirror,
        )
        onDrawWithContent {
            drawContent()
            val shift = size.width * 0.95f * sin(phase.value)
            translate(left = shift) {
                drawRect(brush, topLeft = Offset(-shift, 0f), size = size, blendMode = BlendMode.SrcIn)
            }
        }
    }

@Composable
private fun AboutContent(version: String, phase: State<Float>, scroll: ScrollState, onOpenReferences: () -> Unit) {
    val style = LocalMeowraStyle.current
    val dark = style.background.luminance() < 0.5f
    val material = style.appearance == Appearance.Material
    val uriHandler = LocalUriHandler.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Column(
        Modifier.fillMaxWidth().heightIn(min = 320.dp)
            .graphicsLayer {
                val progress = (scroll.value / 180.dp.toPx()).coerceIn(0f, 1f)
                alpha = 1f - progress * 0.65f
                scaleX = 1f - progress * 0.08f
                scaleY = scaleX
            }
            .padding(horizontal = 12.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painterResource(R.drawable.about_illustration),
            contentDescription = null,
            modifier = Modifier.size(width = 90.dp, height = 160.dp)
                .graphicsLayer {
                    translationX = 5.dp.toPx()
                    translationY = 4.dp.toPx() - 3.dp.toPx() * sin(phase.value)
                },
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.size(10.dp))
        val name = stringResource(R.string.app_name)
        val nameModifier = Modifier.semantics { heading() }.aboutArtwork(phase, dark)
        val nameStyle = style.title.copy(
            fontSize = 46.sp, lineHeight = 54.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.8).sp,
            textAlign = TextAlign.Center,
        )
        val versionStyle = style.body.copy(fontSize = 15.sp, textAlign = TextAlign.Center)
        if (material) {
            Text(name, nameModifier, color = style.text, style = nameStyle)
            Text(version, color = style.secondaryText, style = versionStyle)
        } else {
            MiuixText(name, nameModifier, color = style.text, style = nameStyle)
            MiuixText(version, color = style.secondaryText, style = versionStyle)
        }
    }
    Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val label = stringResource(R.string.about_developer)
        val headingModifier = Modifier.padding(horizontal = 12.dp).semantics { heading() }
        if (material) {
            Text(label, headingModifier, color = style.secondaryText, style = MaterialTheme.typography.labelLarge)
        } else {
            MiuixText(label, headingModifier, color = style.secondaryText, style = style.caption)
        }
        CompositionLocalProvider(LocalBackgroundCardAlpha provides 1f) {
            SettingGroup {
                SettingRow(
                    R.string.about_developer_name, 0, 1,
                    summary = stringResource(R.string.about_developer_handle),
                    onClick = { uriHandler.openUri("https://space.bilibili.com/670866766") },
                    leadingContent = {
                        Image(
                            painterResource(R.drawable.about_developer_avatar), null,
                            Modifier.size(48.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    },
                    trailing = {
                        Symbol(
                            MiuixIcons.Symbol.Next, null,
                            Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                            tint = style.secondaryText,
                        )
                    },
                )
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val label = stringResource(R.string.about_other)
        val headingModifier = Modifier.padding(horizontal = 12.dp).semantics { heading() }
        if (material) {
            Text(label, headingModifier, color = style.secondaryText, style = MaterialTheme.typography.labelLarge)
        } else {
            MiuixText(label, headingModifier, color = style.secondaryText, style = style.caption)
        }
        CompositionLocalProvider(LocalBackgroundCardAlpha provides 1f) {
            SettingGroup {
                SettingRow(
                    R.string.about_source_repository, 0, 3,
                    onClick = { uriHandler.openUri("https://github.com/OpenStarlight/Meowra") },
                    trailing = { Symbol(MiuixIcons.Symbol.Link, null, Modifier.size(18.dp), tint = style.secondaryText) },
                )
                SettingRow(
                    R.string.about_artwork_source, 1, 3,
                    onClick = { uriHandler.openUri("https://www.pixiv.net/users/1688603") },
                    trailing = { Symbol(MiuixIcons.Symbol.Link, null, Modifier.size(18.dp), tint = style.secondaryText) },
                )
                SettingRow(
                    MeowraPage.References.title(), 2, 3, onClick = onOpenReferences,
                    trailing = {
                        Symbol(
                            MiuixIcons.Symbol.Next, null,
                            Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                            tint = style.secondaryText,
                        )
                    },
                )
            }
        }
    }
}
