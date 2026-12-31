package com.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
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
    private val onFailure: () -> Unit,
) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var failures = 0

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
            media.setOnPreparedListener {
                failures = 0
                it.start()
            }
            media.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Video wallpaper error $what/$extra")
                fail()
                true
            }
            media.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "Could not play video wallpaper", e)
            fail()
        }
    }

    private fun fail() {
        release()
        if (++failures <= 5) postDelayed({ open() }, 2000) else onFailure()
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = crop()

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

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
        player?.release()
        player = null
        surface?.release()
        surface = null
    }

    private companion object { const val TAG = "VideoWallpaper" }
}
