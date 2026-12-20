package com.meysam.divanemtiaz.memory

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import com.meysam.divanemtiaz.MainActivity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class MemoryTheme(val title: String, val names: List<String>) {
    SHAPES("شکل‌های رنگی", listOf("دایره", "مثلث", "مربع", "لوزی", "پنج‌ضلعی", "شش‌ضلعی", "ستاره", "هلال", "قلب", "حلقه")),
    SKY("آسمان و فضا", listOf("خورشید", "ابر", "ماه", "ستارهٔ دنباله‌دار", "سیارهٔ حلقه‌دار", "رنگین‌کمان", "ماهواره", "بادبادک", "سیارهٔ راه‌راه", "صورت فلکی"))
}

/** Original illustrations drawn from simple shapes and packaged as code. */
internal class MemoryTile(host: MainActivity, private val theme: MemoryTheme, private val face: Int?,
                          private val paired: Boolean) : View(host) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val side = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(side, side)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(width / 100f, height / 100f)
        val background = when { paired -> 0xFF173E3D.toInt(); face == null -> 0xFF253E61.toInt(); else -> 0xFF14273B.toInt() }
        fill(background)
        canvas.drawRoundRect(2f, 2f, 98f, 98f, 12f, 12f, paint)
        val image = face
        if (image == null) {
            fill(0xFFDAAF72.toInt())
            polygon(canvas, 4, 17f, PI / 4)
            fill(background)
            polygon(canvas, 4, 9f, PI / 4)
        } else {
            val color = palette[image]
            fill(color)
            if (theme == MemoryTheme.SHAPES) drawShape(canvas, image, background) else drawSky(canvas, image, color, background)
        }
        canvas.restore()
    }

    private fun fill(color: Int) { paint.color = color; paint.style = Paint.Style.FILL }
    private fun stroke(color: Int, width: Float) { paint.color = color; paint.style = Paint.Style.STROKE; paint.strokeWidth = width }

    private fun polygon(canvas: Canvas, points: Int, radius: Float, offset: Double, inner: Float = radius) {
        path.reset()
        for (i in 0 until points) {
            val step = offset + 2 * PI * i / points
            val distance = if (i % 2 == 0) radius else inner
            val x = 50f + distance * cos(step).toFloat()
            val y = 50f + distance * sin(step).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawShape(canvas: Canvas, image: Int, background: Int) {
        when (image) {
            0 -> canvas.drawCircle(50f, 50f, 25f, paint)
            1 -> polygon(canvas, 3, 31f, -PI / 2)
            2 -> polygon(canvas, 4, 32f, PI / 4)
            3 -> polygon(canvas, 4, 31f, 0.0, 23f)
            4 -> polygon(canvas, 5, 28f, -PI / 2)
            5 -> polygon(canvas, 6, 28f, 0.0)
            6 -> polygon(canvas, 10, 32f, -PI / 2, 14f)
            7 -> { canvas.drawCircle(46f, 51f, 25f, paint); fill(background); canvas.drawCircle(57f, 42f, 24f, paint) }
            8 -> {
                path.reset()
                path.moveTo(50f, 76f)
                path.cubicTo(5f, 45f, 28f, 20f, 50f, 43f)
                path.cubicTo(72f, 20f, 95f, 45f, 50f, 76f)
                canvas.drawPath(path, paint)
            }
            else -> { canvas.drawCircle(50f, 50f, 28f, paint); fill(background); canvas.drawCircle(50f, 50f, 16f, paint) }
        }
    }

    private fun drawSky(canvas: Canvas, image: Int, color: Int, background: Int) {
        when (image) {
            0 -> {
                polygon(canvas, 16, 33f, 0.0, 21f)
                canvas.drawCircle(50f, 50f, 23f, paint)
            }
            1 -> {
                canvas.drawCircle(36f, 52f, 13f, paint)
                canvas.drawCircle(50f, 43f, 17f, paint)
                canvas.drawCircle(67f, 54f, 12f, paint)
                canvas.drawRoundRect(23f, 50f, 79f, 66f, 8f, 8f, paint)
            }
            2 -> drawShape(canvas, 7, background)
            3 -> {
                polygon(canvas, 10, 22f, -PI / 2, 9f)
                stroke(color, 4f)
                canvas.drawLine(18f, 75f, 35f, 62f, paint)
                canvas.drawLine(18f, 60f, 33f, 52f, paint)
            }
            4 -> {
                canvas.drawCircle(50f, 50f, 21f, paint)
                stroke(Color.WHITE, 4f)
                canvas.save(); canvas.rotate(-23f, 50f, 50f); canvas.drawOval(17f, 37f, 83f, 63f, paint); canvas.restore()
            }
            5 -> {
                for ((offset, band) in listOf(0f to color, 8f to 0xFFF9C866.toInt(), 16f to 0xFF85D8B9.toInt())) {
                    stroke(band, 5f)
                    canvas.drawArc(15f + offset, 26f + offset, 85f - offset, 96f - offset, 180f, 180f, false, paint)
                }
            }
            6 -> {
                canvas.save(); canvas.rotate(-25f, 50f, 50f)
                canvas.drawRect(20f, 42f, 38f, 60f, paint); canvas.drawRect(62f, 42f, 80f, 60f, paint)
                fill(Color.WHITE); canvas.drawRoundRect(42f, 34f, 58f, 67f, 3f, 3f, paint)
                canvas.restore()
            }
            7 -> {
                polygon(canvas, 4, 27f, 0.0, 19f)
                stroke(Color.WHITE, 3f)
                canvas.drawLine(49f, 66f, 35f, 83f, paint)
            }
            8 -> {
                canvas.drawCircle(50f, 50f, 26f, paint)
                fill(background)
                canvas.drawRect(27f, 42f, 73f, 47f, paint)
                canvas.drawRect(25f, 55f, 75f, 59f, paint)
            }
            else -> {
                stroke(color, 3f)
                canvas.drawLine(24f, 66f, 45f, 32f, paint); canvas.drawLine(45f, 32f, 66f, 51f, paint)
                canvas.drawLine(66f, 51f, 79f, 29f, paint)
                fill(Color.WHITE)
                for ((x, y) in listOf(24f to 66f, 45f to 32f, 66f to 51f, 79f to 29f)) canvas.drawCircle(x, y, 4f, paint)
            }
        }
    }

    private companion object {
        val palette = listOf(0xFFE6A956, 0xFF94D4FF, 0xFFFF98B0, 0xFF7FDBC7, 0xFFBAACEF, 0xFFF3A274, 0xFFA9D68C, 0xFFF2C977, 0xFFEF8D99, 0xFF92CBE4).map(Long::toInt)
    }
}
