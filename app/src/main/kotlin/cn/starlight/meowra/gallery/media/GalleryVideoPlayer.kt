package cn.starlight.meowra.gallery.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import cn.starlight.meowra.gallery.GalleryImage

internal class GalleryVideoSound(muted: Boolean = true, volume: Float = 1f) {
    var muted by mutableStateOf(muted)
    var volume by mutableFloatStateOf(volume)
    val level get() = if (muted) 0f else volume

    companion object {
        val Saver = listSaver<GalleryVideoSound, Any>(
            save = { listOf(it.muted, it.volume) },
            restore = { GalleryVideoSound(it[0] as Boolean, it[1] as Float) },
        )
    }
}

// 播放器和所有回调共用同一条线程，文件读取和释放不占用界面线程
internal class GalleryVideoPlayer(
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
