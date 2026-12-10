package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Canvas
import android.widget.VideoView
import divan.web.Videos

/** Draw the video in the same layer as the slide so its close control remains visible. */
internal class AdClipVideo(
    context: Context, source: String, cover: Boolean,
    cropX: Float, cropY: Float, radius: Float, failed: (() -> Unit)?
) : VideoView(context) {
    override fun drawsIntoCanvas() = true

    override fun onDraw(canvas: Canvas) {
        Videos.draw(this, canvas.context(), width, height)
    }

    init {
        setAdCrop(cover, cropX, cropY, radius / resources.displayMetrics.density)
        setOnCompletionListener { start() }
        setOnErrorListener { _, _, _ ->
            visibility = INVISIBLE
            failed?.invoke()
            true
        }
        setVideoPath(source)
        start()
    }
}
