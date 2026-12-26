package com.meysam.divanemtiaz

import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

internal fun RoyalKit.pantoTopicIcon(category: Int, tint: Int, size: Int): View {
    val resource = context.resources.getIdentifier("panto_topic_$category", "drawable", context.packageName)
    if (resource == 0) return icon(RoyalIcon.EDIT, tint, size) // The separate personal word collection.
    return ImageView(context).apply {
        setImageDrawable(context.resources.getDrawable(resource, context.theme).mutate().apply { setTint(tint) })
        val pixels = avatarPixels(size)
        layoutParams = LinearLayout.LayoutParams(pixels, pixels)
    }
}
