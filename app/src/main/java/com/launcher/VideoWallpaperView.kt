package com.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import kotlin.math.max

/**
 * Plays a muted video in an endless loop, center cropped. The player is released while the
 * window is hidden, so other apps get the TV's video decoder.
 */
@SuppressLint("ViewConstructor")
class VideoWallpaperView(
    context: Context,
    private val video: Uri,
    private val onFailure: (code: String, playedWell: Boolean) -> Unit,
) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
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
        val media = MediaPlayer().also { player = it }
        try {
            media.setSurface(target)
            media.setDataSource(context, video)
            media.isLooping = true
            media.setVolume(0f, 0f)
            media.setOnVideoSizeChangedListener { _, _, _ -> crop() }
            media.setOnPreparedListener { it.start() }
            media.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Video wallpaper error $what/$extra")
                fail("$what/$extra")
                true
            }
            media.prepareAsync()
            openedAt = SystemClock.elapsedRealtime()
            lastFrameAt = openedAt
            postDelayed(watchdog, CHECK_MS)
        } catch (e: Exception) {
            Log.w(TAG, "Could not play video wallpaper", e)
            fail(e.javaClass.simpleName)
        }
    }

    private fun fail(code: String) {
        val playedWell = lastFrameAt - openedAt > HEALTHY_MS
        release()
        // Posted, so the view is not removed from inside its own surface callback.
        post { onFailure(code, playedWell) }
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
        val videoWidth = media.videoWidth
        val videoHeight = media.videoHeight
        if (videoWidth == 0 || videoHeight == 0 || width == 0 || height == 0) return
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
