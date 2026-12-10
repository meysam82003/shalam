package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider

/** A muted ad slide that can be clipped and stacked together with normal Android views. */
internal class AdClipVideo(
    context: Context, private val source: String, private val cover: Boolean,
    private val cropX: Float, private val cropY: Float, radius: Float, private val failed: (() -> Unit)?
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var ready = false

    init {
        isOpaque = false
        surfaceTextureListener = this
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        clipToOutline = true
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        release()
        val media = MediaPlayer()
        player = media
        try {
            Surface(texture).let { surface ->
                try { media.setSurface(surface) } finally { surface.release() }
            }
            media.setVolume(0f, 0f)
            media.isLooping = true
            media.setOnVideoSizeChangedListener { _, w, h -> position(w, h) }
            media.setOnPreparedListener {
                if (player === it) {
                    ready = true
                    position(it.videoWidth, it.videoHeight)
                    playback()
                }
            }
            media.setOnErrorListener { broken, _, _ ->
                if (player === broken) error()
                true
            }
            media.setDataSource(source)
            media.prepareAsync()
        } catch (_: Exception) {
            error()
        }
    }

    private fun error() {
        release()
        visibility = INVISIBLE
        post { failed?.invoke() }
    }

    private fun position(videoWidth: Int, videoHeight: Int) {
        if (width <= 0 || height <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        val scale = if (cover) maxOf(width.toFloat() / videoWidth, height.toFloat() / videoHeight)
            else minOf(width.toFloat() / videoWidth, height.toFloat() / videoHeight)
        val scaledWidth = videoWidth * scale
        val scaledHeight = videoHeight * scale
        setTransform(Matrix().apply {
            setScale(scaledWidth / width, scaledHeight / height)
            postTranslate((width - scaledWidth) * cropX, (height - scaledHeight) * cropY)
        })
    }

    private fun playback() {
        val media = player ?: return
        if (!ready) return
        if (isShown && windowVisibility == VISIBLE) media.start() else media.pause()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        playback()
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        player?.takeIf { ready }?.let { position(it.videoWidth, it.videoHeight) }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}

    private fun release() {
        val media = player
        player = null
        ready = false
        media?.release()
    }
}
