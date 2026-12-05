package com.meysam.divanemtiaz

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import org.json.JSONArray
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt

internal data class RoyalAvatar(val key: String, val name: String, val gender: String) {
    val number = 10_000 + key.substringBefore('_').toInt()
    val path = "avatars/$key.webp"
}

/** Old emblem numbers keep their save values. New picks use the supplied immutable numeric ID prefix. */
internal object AvatarRegistry {
    private var loaded: List<RoyalAvatar>? = null
    private var byNumber: Map<Int, RoyalAvatar> = emptyMap()

    fun all(context: Context): List<RoyalAvatar> {
        loaded?.let { return it }
        val source = context.assets.open("avatars/index.json").bufferedReader().use { JSONArray(it.readText()) }
        val entries = (0 until source.length()).map { i ->
            val row = source.getJSONObject(i)
            RoyalAvatar(row.getString("id"), row.getString("name_fa"), row.optString("gender"))
        }.sortedBy { it.number }
        byNumber = entries.associateBy { it.number }
        loaded = entries
        return entries
    }

    fun get(context: Context, avatar: Int): RoyalAvatar? {
        all(context)
        // Reserve the entire photo namespace, including a photo whose data is missing from this device.
        if (PhotoStore.isPhoto(avatar)) return null
        return byNumber[avatar] ?: fallback(context, avatar)
    }

    fun fallback(context: Context, avatar: Int): RoyalAvatar? {
        all(context)
        return byNumber[10_001 + (avatar % Emblems.COUNT + Emblems.COUNT) % Emblems.COUNT]
    }
}

internal data class AvatarImage(val bitmap: Bitmap, val photo: Boolean = false)

/** The view requests its thumbnail when drawn. Only the worker opens files or decodes Android bitmaps. */
internal object AvatarImages {
    val web = android.os.Build.DEVICE == "web"
    private val bitmaps = object : LruCache<Int, AvatarImage>(7 * 1024) {
        override fun sizeOf(key: Int, value: AvatarImage) = (value.bitmap.byteCount / 1024).coerceAtLeast(1)
    }
    private val worker by lazy { Executors.newSingleThreadExecutor() }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val waiting = mutableMapOf<Int, MutableList<(AvatarImage?) -> Unit>>()

    fun sample(pixels: Int): Int = when {
        pixels <= 144 -> 4
        pixels <= 288 -> 2
        else -> 1
    }

    fun get(context: Context, avatar: Int, sample: Int, onReady: (AvatarImage?) -> Unit): AvatarImage? {
        val isPhoto = PhotoStore.isPhoto(avatar)
        val portrait = AvatarRegistry.get(context, avatar) ?: AvatarRegistry.fallback(context, avatar)
        val key = if (isPhoto) avatar else (portrait?.number ?: return null) * 8 + sample
        bitmaps.get(key)?.let { return it }

        fun decode(): AvatarImage? {
            if (isPhoto) PhotoStore.bitmap(avatar)?.let { return AvatarImage(it, photo = true) }
            if (portrait == null) return null
            return runCatching {
                context.applicationContext.assets.open(portrait.path).use { input ->
                    BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }?.let { AvatarImage(it) }
            }.getOrNull()
        }

        // The browser's shared BitmapFactory requests images asynchronously and repaints on arrival.
        if (web) return decode()?.also { if (!isPhoto || it.photo) bitmaps.put(key, it) }
        waiting[key]?.let { it.add(onReady); return null }
        waiting[key] = mutableListOf(onReady)
        worker.execute {
            val image = decode()
            main.post {
                if (image != null && (!isPhoto || image.photo)) bitmaps.put(key, image)
                waiting.remove(key)?.forEach { it(image) }
            }
        }
        return null
    }
}

/** Draw the beveled card first, leaving room above and to the sides for the unmasked character. */
internal class RoyalAvatarFrame {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val face = RectF()
    private val inner = RectF()
    private val portrait = RectF()
    private val mask = Path()
    private var lastWidth = 0
    private var lastHeight = 0
    private var lastTheme = -1
    private var radius = 0f
    private var scale = 0f
    private var faceGradient: Shader? = null
    private var innerGradient: Shader? = null

    fun draw(canvas: Canvas, width: Int, height: Int, image: Bitmap?, photo: Boolean, selected: Boolean) {
        if (width <= 0 || height <= 0) return
        if (lastWidth != width || lastHeight != height || lastTheme != ThemeEngine.version) prepare(width, height)
        paint.color = Royal.alpha(Royal.metalShadow, .27f)
        canvas.drawRoundRect(face.left, face.top + scale * 2f, face.right, face.bottom + scale * 2f, radius, radius, paint)
        paint.shader = faceGradient
        canvas.drawRoundRect(face, radius, radius, paint)
        paint.shader = innerGradient
        canvas.drawRoundRect(inner, radius - scale * 2.6f, radius - scale * 2.6f, paint)
        paint.shader = null
        if (image != null) {
            if (photo) {
                val save = canvas.save()
                canvas.clipPath(mask)
                paint.color = Color.WHITE
                canvas.drawBitmap(image, null, inner, paint)
                canvas.restoreToCount(save)
            } else {
                val factor = min((width * .94f) / image.width, (height * .94f) / image.height)
                val w = image.width * factor
                val h = image.height * factor
                portrait.set((width - w) / 2f, face.bottom - h, (width + w) / 2f, face.bottom)
                paint.color = Color.WHITE
                canvas.drawBitmap(image, null, portrait, paint)
            }
        }
        if (selected) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = scale * 2.8f
            paint.color = Royal.turquoise
            canvas.drawRoundRect(face, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun prepare(width: Int, height: Int) {
        lastWidth = width; lastHeight = height; lastTheme = ThemeEngine.version
        scale = min(width, height) / 80f
        radius = 15f * scale
        face.set(width * .065f, height * .11f, width * .935f, height * .95f)
        inner.set(face.left + 2.8f * scale, face.top + 2.8f * scale, face.right - 2.8f * scale, face.bottom - 2.8f * scale)
        mask.reset()
        mask.addRoundRect(inner, radius - scale * 2.6f, radius - scale * 2.6f, Path.Direction.CW)
        faceGradient = LinearGradient(0f, face.top, width * .65f, face.bottom,
            intArrayOf(Royal.metalLight, Royal.metal, Royal.metalDeep, Royal.metalLight, Royal.metalShadow),
            floatArrayOf(0f, .22f, .46f, .73f, 1f), Shader.TileMode.CLAMP)
        innerGradient = LinearGradient(0f, inner.top, 0f, inner.bottom,
            Royal.mix(Royal.panelTop, Royal.metalLight, .19f), Royal.mix(Royal.panelBottom, Royal.metalShadow, .15f), Shader.TileMode.CLAMP)
    }
}

internal fun RoyalKit.avatarPixels(dp: Int): Int = (dp * min(density, context.resources.displayMetrics.density)).roundToInt()

internal fun RoyalKit.avatarNamePlate(name: String) = text(name, TextStyle.CAPTION,
    ReadableColors.onGradient(Royal.ivory, Royal.panelTop, Royal.panelBottom), android.view.Gravity.CENTER).apply {
    typeface = RoyalFonts.get(context, true)
    background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Royal.panelTop, Royal.panelBottom)).apply {
        cornerRadius = dpf(8f)
        setStroke(avatarPixels(2).coerceAtLeast(1), Royal.metal)
    }
    setPadding(avatarPixels(4), avatarPixels(2), avatarPixels(4), avatarPixels(2))
}
