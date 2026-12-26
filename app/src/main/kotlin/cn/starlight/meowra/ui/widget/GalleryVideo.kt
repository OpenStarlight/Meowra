package cn.starlight.meowra.ui.widget

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.GalleryImage
import cn.starlight.meowra.ui.GalleryVideoSound
import cn.starlight.meowra.ui.LocalGallerySettings
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.util.SystemUtil
import cn.starlight.meowra.util.gallery.videoSource
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixProgressIndicator
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults as MiuixProgressDefaults
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SliderDefaults as MiuixSliderDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.JumpNext
import top.yukonga.miuix.kmp.icon.symbol.JumpPrevious
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.PlaybackSpeed
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

// 播放器和所有回调共用同一条线程，文件读取和释放不占用界面线程
private class GalleryVideoPlayer(
    context: Context, image: GalleryImage, surface: Surface,
    private val position: MutableIntState, private val playWhenReady: MutableState<Boolean>,
    private val sound: GalleryVideoSound, private val onSoundUnavailable: () -> Unit,
) {
    var playing by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var aspect by mutableFloatStateOf(0f)
        private set
    var duration by mutableIntStateOf(image.durationMillis.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        private set

    private val thread = HandlerThread("GalleryVideo").apply { start() }
    private val handler = Handler(thread.looper)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
    private var focused = false
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ if (it < 0 && focused && !closed) playWhenReady.value = false }, handler).build()
    private var source: MediaDataSource? = null
    private var player: MediaPlayer? = null
    @Volatile var frameQueued = false
        private set
    private var seeking = false
    private var appliedSpeed = 1f
    @Volatile private var closed = false
    private val tick = object : Runnable {
        override fun run() {
            if (closed || !playing) return
            if (!seeking) {
                position.intValue = runCatching { player?.currentPosition?.coerceAtLeast(0) }.getOrNull() ?: return
            }
            handler.postDelayed(this, 200L)
        }
    }

    init {
        handler.post {
            if (closed) return@post
            try {
                val media = MediaPlayer()
                player = media
                media.setAudioAttributes(attributes)
                media.setSurface(surface)
                media.setOnVideoSizeChangedListener { _, width, height ->
                    if (width > 0 && height > 0) aspect = width.toFloat() / height
                }
                media.setOnInfoListener { _, what, _ ->
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) frameQueued = true
                    false
                }
                media.setOnSeekCompleteListener {
                    seeking = false
                    frameQueued = true
                }
                media.setOnPreparedListener {
                    if (closed) return@setOnPreparedListener
                    try {
                        val width = it.videoWidth
                        val height = it.videoHeight
                        if (width > 0 && height > 0) {
                            aspect = width.toFloat() / height
                        } else if (it.trackInfo.none { track -> track.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO }) {
                            close(failed = true)
                            return@setOnPreparedListener
                        }
                        val length = it.duration
                        if (length > 0) duration = length
                        if (position.intValue in 1 until duration) {
                            seeking = true
                            it.seekTo(position.intValue.toLong(), MediaPlayer.SEEK_CLOSEST)
                        }
                        ready = true
                    } catch (_: IllegalStateException) {
                        close(failed = true)
                    }
                }
                media.setOnCompletionListener {
                    if (!closed) {
                        position.intValue = 0
                        playWhenReady.value = false
                        playing = false
                        seeking = false
                        handler.removeCallbacks(tick)
                        releaseFocus()
                    }
                }
                media.setOnErrorListener { _, _, _ ->
                    close(failed = true)
                    true
                }
                val input = image.videoSource()
                source = input
                if (closed) return@post
                if (input == null) media.setDataSource(image.file.absolutePath) else media.setDataSource(input)
                if (!closed) media.prepareAsync()
            } catch (_: Exception) {
                close(failed = true)
            }
        }
    }

    private fun releaseFocus() {
        if (!focused) return
        focused = false
        audio?.abandonAudioFocusRequest(focus)
    }

    private fun applyVolume(media: MediaPlayer) {
        val level = sound.level
        if (level > 0f && !focused) {
            focused = runCatching { audio?.requestAudioFocus(focus) }.getOrNull() == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (!focused) {
                sound.muted = true
                Handler(Looper.getMainLooper()).post { if (!closed) onSoundUnavailable() }
            }
        }
        val gain = if (focused) level * level else 0f
        media.setVolume(gain, gain)
        if (level == 0f) releaseFocus()
    }

    fun updateVolume() {
        handler.post {
            if (closed || !playing) return@post
            try {
                player?.let { applyVolume(it) }
            } catch (_: IllegalStateException) {
                close(failed = true)
            }
        }
    }

    fun play(enabled: Boolean) {
        handler.post {
            val media = player ?: return@post
            if (closed || !ready || playing == enabled) return@post
            try {
                if (!enabled) {
                    media.pause()
                    if (!seeking) position.intValue = media.currentPosition.coerceAtLeast(0)
                    playing = false
                    handler.removeCallbacks(tick)
                    releaseFocus()
                } else {
                    applyVolume(media)
                    media.start()
                    playing = true
                    handler.post(tick)
                }
            } catch (_: Exception) {
                close(failed = true)
            }
        }
    }

    fun setSpeed(value: Float, onRejected: (Float) -> Unit) {
        handler.post {
            val media = player ?: return@post
            // 设置非零倍速会让暂停的视频开始播放
            if (closed || !playing || appliedSpeed == value) return@post
            try {
                media.playbackParams = PlaybackParams().setSpeed(value).setPitch(1f)
                appliedSpeed = value
            } catch (_: RuntimeException) {
                val previous = appliedSpeed
                Handler(Looper.getMainLooper()).post { if (!closed) onRejected(previous) }
            }
        }
    }

    fun seek(millis: Int, relative: Boolean = false) {
        handler.post {
            val media = player ?: return@post
            if (closed || !ready) return@post
            try {
                val base = if (!relative) 0 else if (seeking) position.intValue else media.currentPosition
                val target = (base.toLong() + millis).coerceIn(0L, duration.toLong())
                position.intValue = target.toInt()
                seeking = true
                media.seekTo(target, MediaPlayer.SEEK_CLOSEST)
            } catch (_: IllegalStateException) {
                close(failed = true)
            }
        }
    }

    @Synchronized
    fun close(failed: Boolean = false) {
        if (closed) return
        closed = true
        this.failed = failed
        handler.post {
            handler.removeCallbacks(tick)
            runCatching { releaseFocus() }
            playing = false
            runCatching { player?.release() }
            runCatching { source?.close() }
            thread.quitSafely()
        }
    }
}

@Composable
internal fun GalleryVideo(
    image: GalleryImage, foreground: Boolean, position: MutableIntState?, enabled: Boolean, swiping: Boolean, speed: MutableFloatState,
    sound: GalleryVideoSound, brightness: MutableFloatState, controls: Modifier?, toolbarHeight: Dp, onTap: () -> Unit,
) {
    val poster = rememberGalleryBitmap(image, IntSize(1280, 1280), foreground)
    val playWhenReady = rememberSaveable(image.id, position != null) { mutableStateOf(true) }
    if (position == null) {
        if (poster != null) Image(remember(poster) { poster.asImageBitmap() }, image.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        return
    }

    val style = LocalMeowraStyle.current
    val context = LocalContext.current
    var player by remember(image.file) { mutableStateOf<GalleryVideoPlayer?>(null) }
    var surface by remember(image.file) { mutableStateOf<Surface?>(null) }
    var hasFrame by remember(image.file) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val output = surface
    if (enabled && output != null) LifecycleResumeEffect(image.file, output, attempt) {
        val session = GalleryVideoPlayer(context, image, output, position, playWhenReady, sound) {
            Toast.makeText(context, R.string.gallery_video_audio_unavailable, Toast.LENGTH_SHORT).show()
        }
        player = session
        onPauseOrDispose { session.close() }
    }
    val current = player
    Box(
        Modifier.fillMaxSize().then(if (enabled && current?.playing == true) Modifier.keepScreenOn() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        // 系统通常已处理旋转，只有宽高颠倒时才按未裁剪的预览帧校正
        val preview = poster?.let { it.width.toFloat() / it.height } ?: 0f
        val video = current?.aspect ?: 0f
        val ratio = if (video <= 0f || abs(video * preview - 1f) < 0.01f) preview else video
        Box(if (ratio > 0f) Modifier.aspectRatio(ratio) else Modifier.fillMaxSize()) {
            // 纹理跟随页面退场，首帧真正显示后再淡出预览
            AndroidView(
                modifier = Modifier.matchParentSize(),
                factory = { owner ->
                    TextureView(owner).apply {
                        isOpaque = false
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                                hasFrame = false
                                surface = Surface(texture)
                            }

                            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

                            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
                                if (!hasFrame && (player?.frameQueued == true || texture.timestamp != 0L)) hasFrame = true
                            }

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                player?.close()
                                surface?.release()
                                surface = null
                                return true
                            }
                        }
                    }
                },
            )
            if (poster != null) {
                val cover by animateFloatAsState(
                    if (hasFrame && current?.failed != true) 0f else 1f, tween(120), label = "Video preview",
                )
                if (cover > 0f) Image(
                    remember(poster) { poster.asImageBitmap() }, image.name, Modifier.matchParentSize(),
                    contentScale = ContentScale.Fit, alpha = cover,
                )
            }
        }
        if (enabled && current != null) {
            if (current.failed) {
                LaunchedEffect(current) {
                    Toast.makeText(context, R.string.gallery_video_failed, Toast.LENGTH_SHORT).show()
                }
            } else {
                // 横滑和回弹只暂停播放器，保留用户选择的播放状态
                if (current.ready) LaunchedEffect(current, swiping, playWhenReady.value) {
                    current.play(playWhenReady.value && !swiping)
                }
                GalleryVideoGestures(current, speed, sound, brightness, if (controls != null) toolbarHeight else 0.dp, onTap)
            }
        }
        if (controls != null) {
            Box(
                Modifier.align(Alignment.TopCenter).then(controls).fillMaxWidth()
                    .background(Brush.verticalGradient(
                        0f to style.background.copy(alpha = 0.88f), 0.6f to style.background.copy(alpha = 0.7f),
                        1f to style.background.copy(alpha = 0f),
                    ))
                    .windowInsetsPadding(WindowInsets.contentSafeDrawing.only(WindowInsetsSides.Top))
                    .height(toolbarHeight + 32.dp),
            )
            Box(
                Modifier.align(Alignment.BottomCenter).then(controls).fillMaxWidth()
                    .background(Brush.verticalGradient(
                        0f to Color.Transparent, 0.3f to Color.Black.copy(alpha = 0.6f), 1f to Color.Black.copy(alpha = 0.7f),
                    ))
                    .windowInsetsPadding(WindowInsets.contentSafeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(top = 16.dp, bottom = toolbarHeight),
                contentAlignment = Alignment.Center,
            ) {
                if (current != null) GalleryVideoControls(current, position, sound, playWhenReady.value && !current.failed) {
                    if (!enabled || swiping) return@GalleryVideoControls
                    if (current.failed) {
                        playWhenReady.value = true
                        attempt++
                    } else playWhenReady.value = !playWhenReady.value
                } else Box(Modifier.height(64.dp))
            }
        }
    }
}

@Composable
private fun GalleryVideoGestures(
    player: GalleryVideoPlayer, speed: MutableFloatState, sound: GalleryVideoSound,
    brightness: MutableFloatState, toolbarHeight: Dp, onTap: () -> Unit,
) {
    val holdSpeed = LocalGallerySettings.current.longPressSpeed
    val window = LocalActivity.current?.window
    val context = LocalContext.current
    val toggleControls by rememberUpdatedState(onTap)
    var holding by remember(player) { mutableStateOf(false) }
    var adjustingBrightness by remember(player) { mutableStateOf<Boolean?>(null) }
    var skip by remember(player) { mutableStateOf<Pair<Boolean, Long>?>(null) }
    LaunchedEffect(player) {
        snapshotFlow { sound.level }.collect { player.updateVolume() }
    }
    if (player.playing) {
        val requested = if (holding) holdSpeed else speed.floatValue
        LaunchedEffect(player, requested) {
            player.setSpeed(requested) { previous ->
                if (holding && requested == holdSpeed) holding = false
                else if (speed.floatValue == requested) speed.floatValue = previous
                Toast.makeText(context, R.string.gallery_video_speed_unsupported, Toast.LENGTH_SHORT).show()
            }
        }
    }
    LaunchedEffect(skip) {
        if (skip != null) {
            delay(650)
            skip = null
        }
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(player, window, sound) {
                var level = 0f
                var previousVolume = sound.volume
                detectVerticalDragGestures(
                    onDragStart = { start ->
                        val left = start.x < size.width / 2f
                        skip = null
                        adjustingBrightness = left
                        previousVolume = sound.volume
                        level = if (left) brightness.floatValue.takeIf { it >= 0f }
                            ?: window?.let(SystemUtil::windowBrightness) ?: 0.5f else sound.level
                    },
                    onDragEnd = { adjustingBrightness = null },
                    onDragCancel = { adjustingBrightness = null },
                ) { _, distance ->
                    level = (level - distance / (size.height * 0.65f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    if (adjustingBrightness == true) {
                        brightness.floatValue = level.coerceAtLeast(0.01f)
                    } else {
                        if (level == 0f) {
                            sound.muted = true
                            sound.volume = previousVolume
                        } else {
                            sound.volume = level
                            sound.muted = false
                        }
                    }
                }
            }
            .pointerInput(player, holdSpeed) {
                detectTapGestures(
                    onTap = { toggleControls() },
                    onDoubleTap = { tap ->
                        if (player.ready && player.duration > 0) {
                            val forward = tap.x >= size.width / 2f
                            player.seek(if (forward) 15_000 else -15_000, relative = true)
                            skip = forward to SystemClock.elapsedRealtime()
                        }
                    },
                    onLongPress = if (holdSpeed > 0f) ({ _ ->
                        skip = null
                        holding = player.playing
                    }) else null,
                    onPress = {
                        try {
                            tryAwaitRelease()
                        } finally {
                            holding = false
                        }
                    },
                )
            },
    )
    // 提示画在工具栏渐变上方，手势仍由进度条下方的触摸层接收
    BoxWithConstraints(
        Modifier.fillMaxSize().zIndex(1f).windowInsetsPadding(WindowInsets.contentSafeDrawing).padding(horizontal = 16.dp),
    ) {
        val panel = Color.Black.copy(alpha = 0.6f)
        val caption = LocalMeowraStyle.current.caption.copy(lineHeight = 1.2.em, letterSpacing = 0.sp, fontFeatureSettings = "tnum")
        val valueSize = remember { TextAutoSize.StepBased(5.sp, 11.sp, 0.5.sp) }
        val enter = remember { fadeIn(tween(110, easing = LinearOutSlowInEasing)) }
        val exit = remember { fadeOut(tween(160, easing = FastOutLinearInEasing)) }
        val top = ((maxHeight - 112.dp) * 0.5f).coerceIn(0.dp, toolbarHeight)
        val bottom = if (toolbarHeight > 0.dp) (maxHeight - top - 112.dp).coerceIn(top, toolbarHeight + 56.dp) else 0.dp
        AnimatedVisibility(
            visible = holding && player.playing,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (toolbarHeight > 0.dp) toolbarHeight + 12.dp else 24.dp),
            enter = enter, exit = exit,
        ) {
            Row(
                Modifier.widthIn(max = 74.dp).background(panel, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Symbol(MiuixIcons.Symbol.PlaybackSpeed, null, Modifier.size(16.dp), tint = Color.White)
                Text(
                    stringResource(R.string.gallery_video_speed_value, holdSpeed.toString().removeSuffix(".0")),
                    color = Color.White, style = caption, maxLines = 1, autoSize = TextAutoSize.StepBased(7.sp, 12.sp, 0.5.sp),
                )
            }
        }
        repeat(2) { side ->
            val left = side == 0
            val position = Modifier.align(if (left) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
            AnimatedVisibility(
                visible = adjustingBrightness == left,
                modifier = position.padding(top = top, bottom = if (maxWidth >= 540.dp + 40.dp * 2) top else bottom),
                enter = enter, exit = exit,
            ) {
                val level = if (left) brightness.floatValue.coerceIn(0f, 1f) else sound.level
                val percent = (level * 100).roundToInt()
                val description = stringResource(if (left) R.string.gallery_video_brightness else R.string.gallery_video_volume, percent)
                Column(
                    Modifier.width(40.dp).heightIn(max = 156.dp).background(panel, CircleShape)
                        .clearAndSetSemantics { contentDescription = description }
                        .padding(horizontal = 3.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GalleryVideoIcon(
                        if (left) MiuixIcons.Symbol.DisplayBrightness
                        else if (sound.muted) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp,
                        size = 18.dp,
                    )
                    Box(
                        Modifier.width(5.dp).weight(1f).clip(CircleShape).background(Color.White.copy(alpha = 0.26f)),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight(level).background(Color.White, CircleShape))
                    }
                    Box(Modifier.height(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.setting_slider_value, percent), color = Color.White,
                            style = caption, maxLines = 1, autoSize = valueSize,
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = skip?.first == !left,
                modifier = position.padding(top = top, bottom = if (maxWidth >= 540.dp + 64.dp * 2) top else bottom),
                enter = enter, exit = exit,
            ) {
                Column(
                    Modifier.widthIn(min = 48.dp, max = 64.dp).background(panel, RoundedCornerShape(16.dp))
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    // 当前图标库的 JumpNext 朝左，JumpPrevious 朝右
                    Symbol(
                        if (left) MiuixIcons.Symbol.JumpNext else MiuixIcons.Symbol.JumpPrevious, null,
                        Modifier.size(22.dp), tint = Color.White,
                    )
                    Text(
                        stringResource(if (left) R.string.gallery_video_rewind else R.string.gallery_video_forward),
                        color = Color.White, style = caption, maxLines = 1, autoSize = valueSize,
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryVideoIcon(icon: VariableSymbol, label: String? = null, size: Dp = 20.dp) {
    Crossfade(
        icon, if (label == null) Modifier else Modifier.semantics { contentDescription = label },
        animationSpec = tween(140), label = "Video icon",
    ) {
        // 有声图标的轮廓中心比静音图标偏右约 1 dp
        val offset = if (it == MiuixIcons.Symbol.VolumeUp) (-1).dp else 0.dp
        Symbol(it, null, Modifier.size(size).absoluteOffset(x = offset), tint = Color.White)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GalleryVideoButton(icon: VariableSymbol, label: Int, onClick: () -> Unit) {
    val appearance = LocalMeowraStyle.current.appearance
    val content: @Composable () -> Unit = {
        GalleryVideoIcon(icon, stringResource(label))
    }
    when {
        appearance == Appearance.Material -> IconButton(onClick, IconButtonDefaults.shapes(), Modifier.size(40.dp), content = content)
        appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
            GlassIconButton(onClick, Modifier.padding(4.dp), size = 32.dp, fill = Color.White.copy(alpha = 0.12f), shadow = null, content = content)
        else -> MiuixIconButton(onClick, Modifier.size(40.dp), content = content)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GalleryVideoControls(
    player: GalleryVideoPlayer, position: MutableIntState, sound: GalleryVideoSound, playing: Boolean, onToggle: () -> Unit,
) {
    val style = LocalMeowraStyle.current
    val duration = player.duration
    val seekable = duration > 0 && player.ready && !player.failed
    var draft by remember(player) { mutableStateOf<Float?>(null) }
    val elapsed = (draft?.toInt() ?: position.intValue).coerceAtLeast(0)
    val timeStyle = style.caption.copy(fontFeatureSettings = "tnum", letterSpacing = 0.sp)
    val timeSize = remember { TextAutoSize.StepBased(6.sp, 11.sp, 0.5.sp) }
    Row(
        Modifier.widthIn(max = 540.dp).fillMaxWidth().padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!player.ready && !player.failed) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (style.appearance == Appearance.Material) {
                    CircularWavyProgressIndicator(Modifier.size(20.dp), color = Color.White, trackColor = Color.Transparent)
                } else MiuixProgressIndicator(
                    size = 20.dp, strokeWidth = 2.dp,
                    colors = MiuixProgressDefaults.progressIndicatorColors(foregroundColor = Color.White),
                )
            }
        } else GalleryVideoButton(
            if (playing) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play,
            if (playing) R.string.gallery_video_pause else R.string.gallery_video_play, onToggle,
        )
        Text(
            remember(elapsed / 1000) { DateUtils.formatElapsedTime(elapsed / 1000L) }, Modifier.widthIn(max = 64.dp),
            color = Color.White, style = timeStyle, autoSize = timeSize, maxLines = 1,
        )
        val label = stringResource(R.string.gallery_video_seek)
        val material = style.appearance == Appearance.Material
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val slider = Modifier.fillMaxWidth().padding(horizontal = 6.dp).semantics { contentDescription = label }
        val range = 0f..duration.coerceAtLeast(1).toFloat()
        val value = (draft ?: elapsed.toFloat()).coerceIn(range)
        val change = { progress: Float -> draft = progress }
        val finish = {
            draft?.let { player.seek(it.toInt()) }
            draft = null
        }
        val remaining = Color.White.copy(alpha = 0.32f)
        Box(Modifier.weight(1f).height(64.dp), contentAlignment = Alignment.Center) {
            if (material) {
                val interaction = remember { MutableInteractionSource() }
                val state = remember(player, duration) { SliderState(value, trackRange = range) }
                state.value = value
                val colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = remaining)
                Slider(
                    state, change, slider, enabled = seekable, onValueChangeFinished = finish, interactionSource = interaction,
                    thumb = {
                        SliderDefaults.Thumb(interaction, isVertical = false, enabled = seekable, colors = colors, thumbSize = DpSize(4.dp, 16.dp))
                    },
                    track = {
                        SliderDefaults.Track(
                            sliderState = it, trackCornerSize = 2.dp, modifier = Modifier.height(4.dp), enabled = seekable,
                            drawStopIndicator = null, thumbTrackGapSize = 3.dp, colors = colors,
                        )
                    },
                )
            } else {
                MiuixSlider(
                    value, change, slider, enabled = seekable, valueRange = range, onValueChangeFinished = finish, height = 8.dp,
                    colors = MiuixSliderDefaults.sliderColors(
                        foregroundColor = Color.White, backgroundColor = remaining, thumbColor = Color.Black.copy(alpha = 0.5f),
                    ),
                )
            }
            // 命中整段触摸区后持续接管手势，避免横向翻页抢走拖动
            if (seekable) Box(Modifier.matchParentSize().pointerInput(player, duration, rtl, material) {
                val inset = (if (material) 8.dp else 10.dp).toPx()
                val scrub: (PointerInputChange) -> Unit = { touch ->
                    touch.consume()
                    val fraction = ((touch.position.x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    draft = (if (rtl) 1f - fraction else fraction) * duration
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    scrub(down)
                    try {
                        if (drag(down.id, scrub)) finish()
                    } finally {
                        draft = null
                    }
                }
            })
        }
        Text(
            if (duration > 0) remember(duration) { DateUtils.formatElapsedTime((duration / 1000L).coerceAtLeast(1)) }
            else stringResource(R.string.gallery_video_time_unknown),
            Modifier.widthIn(max = 64.dp), color = Color.White.copy(alpha = 0.85f), style = timeStyle, autoSize = timeSize, maxLines = 1,
        )
        GalleryVideoButton(
            if (sound.muted) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp,
            if (sound.muted) R.string.gallery_video_unmute else R.string.gallery_video_mute,
        ) { sound.muted = !sound.muted }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GalleryVideoSpeedButton(speed: MutableFloatState, enabled: Boolean, modifier: Modifier = Modifier) {
    val style = LocalMeowraStyle.current
    val title = stringResource(R.string.gallery_video_speed)
    val current = speed.floatValue.toString().removeSuffix(".0")
    var open by rememberSaveable { mutableStateOf(false) }
    MeowraIconButton({ open = true }, modifier, enabled = enabled, glassShadow = false) {
        Text(
            stringResource(R.string.gallery_video_speed_value, current),
            Modifier.widthIn(max = 34.dp).semantics { contentDescription = title },
            color = if (enabled) style.text else style.secondaryText.copy(alpha = 0.5f),
            style = style.body, autoSize = TextAutoSize.StepBased(7.sp, 15.sp, 0.5.sp), maxLines = 1,
        )
    }
    if (!open || !enabled) return
    val input = rememberTextFieldState(current, TextRange(0, current.length))
    val text = input.text.toString().trim().replace(',', '.')
    val value = text.toFloatOrNull()?.takeIf {
        it in 0.25f..4f && text.all { c -> c.isDigit() || c == '.' } && text.substringAfter('.', "").length <= 2
    }
    val select: (Float) -> Unit = {
        speed.floatValue = it
        open = false
    }
    MeowraActionDialog(
        title = title, onDismiss = { open = false }, confirmLabel = stringResource(R.string.palette_apply),
        canConfirm = value != null, onConfirm = { value?.let(select) }, bottomAligned = true,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f).chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { preset ->
                        val label = stringResource(R.string.gallery_video_speed_value, preset.toString().removeSuffix(".0"))
                        val selected = preset == speed.floatValue
                        val choose = { select(preset) }
                        val postcard = style.postcard
                        val size = TextAutoSize.StepBased(7.sp, 14.sp, 0.5.sp)
                        if (style.appearance == Appearance.Material) {
                            FilterChip(
                                selected = selected, onClick = choose, modifier = Modifier.weight(1f),
                                label = { Text(label, autoSize = size, maxLines = 1) },
                                shapes = FilterChipDefaults.shapes(), horizontalArrangement = Arrangement.Center,
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                border = postcard?.border ?: FilterChipDefaults.filterChipBorder(true, selected),
                                colors = if (postcard == null) FilterChipDefaults.tonalFilterChipColors() else FilterChipDefaults.filterChipColors(
                                    containerColor = postcard.deviceCard, labelColor = postcard.ink,
                                    selectedContainerColor = postcard.action, selectedLabelColor = postcard.onAction,
                                ),
                            )
                        } else {
                            val colors = MiuixTheme.colorScheme
                            Box(
                                Modifier.weight(1f).height(40.dp).postcardBorder().clip(CircleShape)
                                    .background(if (selected) postcard?.action ?: colors.primary else colors.secondaryVariant)
                                    .selectable(selected, role = Role.RadioButton, onClick = choose).padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label, style = style.body, autoSize = size, maxLines = 1,
                                    color = if (selected) postcard?.onAction ?: colors.onPrimary else colors.onSecondaryVariant,
                                )
                            }
                        }
                    }
                }
            }
            MeowraTextField(
                input, stringResource(R.string.gallery_video_speed_custom), isError = text.isNotEmpty() && value == null,
                supportingText = stringResource(R.string.gallery_video_speed_hint),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                onKeyboardAction = { value?.let(select) },
            )
        }
    }
}
