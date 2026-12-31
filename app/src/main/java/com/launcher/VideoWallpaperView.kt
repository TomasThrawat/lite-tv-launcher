@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import kotlin.math.max

/**
 * Plays a muted video in an endless loop, center cropped. The player is released while the
 * window is hidden, so other apps get the TV's video decoder.
 */
@SuppressLint("ViewConstructor")
class VideoWallpaperView(
    context: Context,
    private val video: Uri,
    private val software: Boolean,
    private val onFailure: (code: String, playedWell: Boolean) -> Unit,
) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var player: ExoPlayer? = null
    private var videoSize = VideoSize.UNKNOWN
    private var decoder = "?"
    private var surface: Surface? = null
    private var openedAt = 0L
    private var lastFrameAt = 0L

    // Some TV decoders stop delivering frames after a reboot without reporting any error.
    private val watchdog = object : Runnable {
        override fun run() {
            if (player == null) return
            val now = SystemClock.elapsedRealtime()
            if (context.getSystemService(PowerManager::class.java)?.isInteractive == false) {
                lastFrameAt = now // Screen off: no frames are expected.
            }
            if (now - lastFrameAt > STALL_MS) fail("stall") else postDelayed(this, CHECK_MS)
        }
    }

    init {
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) = open()

    private fun open() {
        val texture = surfaceTexture ?: return
        if (player != null || windowVisibility != View.VISIBLE) return
        val target = Surface(texture).also { surface = it }
        try {
            val media = ExoPlayer.Builder(context, renderers()).build().also { player = it }
            media.trackSelectionParameters = media.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            media.repeatMode = Player.REPEAT_MODE_ONE
            media.addListener(object : Player.Listener {
                override fun onVideoSizeChanged(size: VideoSize) {
                    videoSize = size
                    crop()
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "Video wallpaper error", error)
                    fail(error.errorCodeName)
                }
            })
            media.addAnalyticsListener(object : AnalyticsListener {
                override fun onVideoDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    decoder = decoderName
                }
            })
            media.setVideoSurface(target)
            media.setMediaItem(MediaItem.fromUri(video))
            media.playWhenReady = true
            media.prepare()
            openedAt = SystemClock.elapsedRealtime()
            lastFrameAt = openedAt
            postDelayed(watchdog, CHECK_MS)
        } catch (e: Exception) {
            Log.w(TAG, "Could not play video wallpaper", e)
            fail(e.javaClass.simpleName)
        }
    }

    /** With [software] set, only software decoders are offered, if the device has any. */
    private fun renderers(): DefaultRenderersFactory {
        val factory = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        if (software) {
            factory.setMediaCodecSelector { mime, secure, tunneling ->
                val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
                all.filter { it.softwareOnly }.ifEmpty { all }
            }
        }
        return factory
    }

    private fun fail(code: String) {
        val playedWell = lastFrameAt - openedAt > HEALTHY_MS
        release()
        // Posted, so the view is not removed from inside its own surface callback.
        val detail = "$code, $decoder"
        post { onFailure(detail, playedWell) }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = crop()

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        lastFrameAt = SystemClock.elapsedRealtime()
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) open() else release()
    }

    private fun crop() {
        val media = player ?: return
        if (media.playbackState == Player.STATE_IDLE) return
        val videoWidth = videoSize.width * videoSize.pixelWidthHeightRatio
        val videoHeight = videoSize.height.toFloat()
        if (videoWidth == 0f || videoHeight == 0f || width == 0 || height == 0) return
        val scale = max(width.toFloat() / videoWidth, height.toFloat() / videoHeight)
        setTransform(Matrix().apply {
            setScale(videoWidth * scale / width, videoHeight * scale / height, width / 2f, height / 2f)
        })
    }

    private fun release() {
        removeCallbacks(watchdog)
        player?.release()
        player = null
        surface?.release()
        surface = null
    }

    private companion object {
        const val TAG = "VideoWallpaper"
        const val CHECK_MS = 2_000L
        const val STALL_MS = 6_000L
        const val HEALTHY_MS = 30_000L
    }
}
