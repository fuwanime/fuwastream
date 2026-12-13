package com.fuwanime.desktop.player

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat

/**
 * libVLC through VLCJ. Frames are copied into a Compose image, so the controls are ordinary Compose drawn over
 * the video. Creating it throws when no VLC 3 runtime is installed; the screen catches that and says so.
 * shortcut: every frame is copied through the CPU; if 1080p costs too much on a mid laptop, move to a
 * heavyweight Swing surface with the controls in an overlay window.
 */
class VlcEngine : PlayerEngine {
    private val _playback = MutableStateFlow(Playback())
    override val playback: StateFlow<Playback> = _playback
    private val _frame = MutableStateFlow<ImageBitmap?>(null)
    override val frame: StateFlow<ImageBitmap?> = _frame

    private val factory = run {
        useBundledVlc()
        MediaPlayerFactory("--no-video-title-show", "--quiet")
    }
    private val player = factory.mediaPlayers().newEmbeddedMediaPlayer()
    private var pixels = ByteArray(0)

    private val format = object : BufferFormatCallback {
        override fun getBufferFormat(sourceWidth: Int, sourceHeight: Int): BufferFormat = RV32BufferFormat(sourceWidth, sourceHeight)
        override fun newFormatSize(bufferWidth: Int, bufferHeight: Int, displayWidth: Int, displayHeight: Int) {}
        override fun allocatedBuffers(buffers: Array<out ByteBuffer>) {}
    }

    private val render = object : RenderCallback {
        override fun lock(mediaPlayer: MediaPlayer) {}
        override fun unlock(mediaPlayer: MediaPlayer) {}
        override fun display(mediaPlayer: MediaPlayer, nativeBuffers: Array<out ByteBuffer>, bufferFormat: BufferFormat, displayWidth: Int, displayHeight: Int) {
            val w = bufferFormat.width
            val h = bufferFormat.height
            val buffer = nativeBuffers[0]
            if (pixels.size != w * h * 4) pixels = ByteArray(w * h * 4)
            buffer.rewind()
            buffer.get(pixels, 0, minOf(pixels.size, buffer.remaining()))
            // RV32 is BGRA in memory, which is exactly Skia's BGRA_8888.
            _frame.value = Image.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), pixels, w * 4).toComposeImageBitmap()
        }
    }

    init {
        player.videoSurface().set(factory.videoSurfaces().newVideoSurface(format, render, true))
        player.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun playing(mediaPlayer: MediaPlayer) = _playback.update {
                it.copy(playing = true, started = true, ended = false, hasSubtitles = mediaPlayer.subpictures().trackCount() > 0)
            }
            override fun paused(mediaPlayer: MediaPlayer) = _playback.update { it.copy(playing = false) }
            override fun finished(mediaPlayer: MediaPlayer) = _playback.update { it.copy(playing = false, ended = true) }
            override fun error(mediaPlayer: MediaPlayer) = _playback.update { it.copy(playing = false, failed = true) }
            override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) = _playback.update { it.copy(positionMs = newTime) }
            override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) = _playback.update { it.copy(durationMs = newLength) }
        })
    }

    override fun open(url: String, headers: Map<String, String>, startMs: Long) {
        _playback.update { Playback(volume = it.volume, muted = it.muted, subtitlesOn = it.subtitlesOn, positionMs = startMs) }
        player.media().play(url, *vlcOptions(headers, startMs))
    }

    override fun setPlaying(playing: Boolean) = player.controls().setPause(!playing)

    override fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0)
        player.controls().setTime(target)
        _playback.update { it.copy(positionMs = target) }
    }

    override fun setVolume(volume: Int) {
        val v = volume.coerceIn(0, 100)
        player.audio().setVolume(v)
        _playback.update { it.copy(volume = v) }
    }

    override fun setMuted(muted: Boolean) {
        player.audio().setMute(muted)
        _playback.update { it.copy(muted = muted) }
    }

    override fun setSubtitles(on: Boolean) {
        // -1 switches subtitles off; the first real track is the one MKV files mark as default.
        val track = if (on) player.subpictures().trackDescriptions().firstOrNull { it.id() >= 0 }?.id() ?: -1 else -1
        player.subpictures().setTrack(track)
        _playback.update { it.copy(subtitlesOn = on) }
    }

    override fun release() {
        runCatching { player.controls().stop() }
        runCatching { player.release() }
        runCatching { factory.release() }
    }
}

/**
 * The Windows installer ships libVLC in the app's resources folder; point the native loader at it.
 * libVLC finds its plugins folder beside the library by itself. Elsewhere this does nothing and the system's VLC is used.
 */
internal fun useBundledVlc(resourcesDir: String? = System.getProperty("compose.application.resources.dir")) {
    val dir = resourcesDir?.let { java.io.File(it) } ?: return
    if (java.io.File(dir, "libvlc.dll").exists()) System.setProperty("jna.library.path", dir.path)
}
