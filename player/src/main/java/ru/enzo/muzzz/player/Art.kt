package ru.enzo.muzzz.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View

/** Metal plate with bevelled corners and rivets. */
class Plate(private val skin: Skin, private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val inset = 2 * density
        val l = bounds.left + inset
        val t = bounds.top + inset
        val r = bounds.right - inset
        val b = bounds.bottom - inset
        val c = skin.cut * density
        val path = Path().apply {
            moveTo(l + c, t); lineTo(r, t); lineTo(r, b - c); lineTo(r - c, b); lineTo(l, b); lineTo(l, t + c); close()
        }
        paint.style = Paint.Style.FILL
        paint.color = skin.panel
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * density
        paint.color = skin.edge
        canvas.drawPath(path, paint)
        if (skin.stripes) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(r - 6 * density, t + 6 * density, 1.8f * density, paint)
            canvas.drawCircle(l + 6 * density, b - 6 * density, 1.8f * density, paint)
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Warning tape. */
class Stripes(context: Context, private val color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        paint.color = color
        val h = height.toFloat()
        var x = -h
        while (x < width) {
            val path = Path().apply { moveTo(x, h); lineTo(x + h, 0f); lineTo(x + 2 * h, 0f); lineTo(x + h, h); close() }
            canvas.drawPath(path, paint)
            x += 2.4f * h
        }
    }
}

/** Oscilloscope fed with the samples that are really being played. */
class Scope(context: Context, private val skin: Skin) : View(context) {
    var active = false
        set(value) {
            field = value
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        paint.strokeWidth = d
        paint.color = skin.edge
        paint.alpha = 90
        for (i in 0..8) canvas.drawLine(width * i / 8f, 0f, width * i / 8f, height.toFloat(), paint)
        canvas.drawLine(0f, height / 2f, width.toFloat(), height / 2f, paint)
        paint.color = skin.accent
        paint.strokeWidth = 2 * d
        val wave = if (active) EarProcessor.wave else FloatArray(2)
        for (i in 1 until wave.size) {
            canvas.drawLine(width * (i - 1f) / (wave.size - 1), height / 2f * (1 - wave[i - 1]),
                width * i.toFloat() / (wave.size - 1), height / 2f * (1 - wave[i]), paint)
        }
        if (active) postInvalidateDelayed(50)
    }
}
