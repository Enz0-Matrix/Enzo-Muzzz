package ru.enzo.muzzz.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.PowerManager
import android.view.View
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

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

/** Screen background: rust speckles for the wasteland, brushed steel for diesel. Drawn once, costs nothing. */
class Backdrop(private val skin: Skin) : Drawable() {
    private val paint = Paint()

    init {
        val size = 256
        val tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(tile)
        canvas.drawColor(skin.background)
        val random = Random(7)
        val dots = Paint(Paint.ANTI_ALIAS_FLAG)
        when (skin.name) {
            "Пустошь" -> repeat(900) {
                dots.color = if (it % 3 == 0) skin.accent else skin.edge
                dots.alpha = random.nextInt(12, 55)
                canvas.drawCircle(random.nextFloat() * size, random.nextFloat() * size,
                    random.nextFloat() * 2.5f, dots)
            }
            "Дизельпанк" -> repeat(500) {
                dots.color = skin.text
                dots.alpha = random.nextInt(5, 20)
                val x = random.nextFloat() * size
                val y = random.nextFloat() * size
                canvas.drawLine(x, y, x + random.nextFloat() * 60, y, dots)
            }
        }
        paint.shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    override fun draw(canvas: Canvas) = canvas.drawRect(bounds, paint)
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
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

/** A view that animates at 20 fps only while music plays and the battery saver is off. */
abstract class Animated(context: Context) : View(context) {
    var active = false
        set(value) {
            field = value
            invalidate()
        }
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val d = resources.displayMetrics.density

    protected fun next() {
        if (active && !context.getSystemService(PowerManager::class.java).isPowerSaveMode) postInvalidateDelayed(50)
    }
}

/** Oscilloscope fed with the samples that are really being played; a needle gauge for diesel. */
class Scope(context: Context, private val skin: Skin) : Animated(context) {
    private var needle = 0f

    override fun onDraw(canvas: Canvas) {
        val wave = if (active) EarProcessor.wave else FloatArray(2)
        if (skin.name == "Дизельпанк") gauge(canvas, wave) else scope(canvas, wave)
        next()
    }

    private fun scope(canvas: Canvas, wave: FloatArray) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = d
        paint.color = skin.edge
        paint.alpha = 90
        for (i in 0..8) canvas.drawLine(width * i / 8f, 0f, width * i / 8f, height.toFloat(), paint)
        canvas.drawLine(0f, height / 2f, width.toFloat(), height / 2f, paint)
        paint.color = skin.accent
        paint.strokeWidth = 2 * d
        for (i in 1 until wave.size) {
            canvas.drawLine(width * (i - 1f) / (wave.size - 1), height / 2f * (1 - wave[i - 1]),
                width * i.toFloat() / (wave.size - 1), height / 2f * (1 - wave[i]), paint)
        }
    }

    private fun gauge(canvas: Canvas, wave: FloatArray) {
        val level = sqrt(wave.map { it * it }.average()).toFloat()
        needle += ((level * 3).coerceIn(0f, 1f) - needle) * 0.35f
        val cx = width / 2f
        val cy = height * 1.5f
        val radius = height * 1.35f
        paint.style = Paint.Style.STROKE
        for (i in 0..20) {
            val a = Math.toRadians(230.0 + i * 4)
            paint.color = if (i > 15) skin.accent else skin.dim
            paint.strokeWidth = (if (i % 5 == 0) 3 else 1) * d
            canvas.drawLine(cx + radius * 0.86f * cos(a).toFloat(), cy + radius * 0.86f * sin(a).toFloat(),
                cx + radius * cos(a).toFloat(), cy + radius * sin(a).toFloat(), paint)
        }
        val a = Math.toRadians(230.0 + needle * 80)
        paint.color = skin.text
        paint.strokeWidth = 2 * d
        canvas.drawLine(cx, cy, cx + radius * 0.95f * cos(a).toFloat(), cy + radius * 0.95f * sin(a).toFloat(), paint)
    }
}

/** Cover art on a turning cog wheel; can show lyrics on top instead. */
class Deck(context: Context, private val skin: Skin) : Animated(context) {
    var cover: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }
    /** Lines to show and the index of the current one (-1 when the text is not timed). */
    var lyrics: Pair<List<String>, Int>? = null
        set(value) {
            field = value
            invalidate()
        }
    private var angle = 0f

    override fun onDraw(canvas: Canvas) {
        val text = lyrics
        if (text != null) return words(canvas, text.first, text.second)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) / 2f - 2 * d
        if (active) angle = (angle + 1.5f) % 360
        cog(canvas, cx, cy, radius)
        val art = cover
        val inner = radius * 0.68f
        if (art != null) {
            val side = minOf(art.width, art.height)
            val src = android.graphics.Rect((art.width - side) / 2, (art.height - side) / 2,
                (art.width + side) / 2, (art.height + side) / 2)
            val clip = Path().apply { addCircle(cx, cy, inner, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(clip)
            canvas.drawBitmap(art, src, RectF(cx - inner, cy - inner, cx + inner, cy + inner), paint)
            canvas.restore()
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 10 * d
            paint.color = skin.edge
            for (i in 0..2) {
                val a = Math.toRadians(angle * 2.0 + i * 120)
                canvas.drawLine(cx, cy, cx + inner * cos(a).toFloat(), cy + inner * sin(a).toFloat(), paint)
            }
            paint.style = Paint.Style.FILL
            paint.color = skin.accent
            canvas.drawCircle(cx, cy, inner * 0.22f, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3 * d
        paint.color = skin.accent
        canvas.drawCircle(cx, cy, inner, paint)
        next()
    }

    private fun cog(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val teeth = 16
        val path = Path()
        for (i in 0 until teeth * 4) {
            val r = if (i % 4 < 2) radius else radius * 0.9f
            val a = Math.toRadians(angle + i * 360.0 / (teeth * 4))
            val x = cx + r * cos(a).toFloat()
            val y = cy + r * sin(a).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = skin.panel
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * d
        paint.color = skin.edge
        canvas.drawPath(path, paint)
    }

    private fun words(canvas: Canvas, lines: List<String>, current: Int) {
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 16 * d
        val step = 24 * d
        val fit = (height / step).toInt()
        val first = (current - fit / 2).coerceIn(0, maxOf(0, lines.size - fit))
        lines.drop(first).take(fit).forEachIndexed { i, line ->
            paint.color = if (first + i == current) skin.accent else skin.text
            val chars = paint.breakText(line, true, width - 8 * d, null)
            canvas.drawText(line.take(chars), width / 2f, step * (i + 0.75f), paint)
        }
    }
}

enum class Icon { PREV, PLAY, PAUSE, NEXT, HEART, HEART_ON, BACK30, FORWARD30 }

/** Big round or bevelled key with a drawn icon. */
class Key(context: Context, private val skin: Skin, icon: Icon, private val round: Boolean = false) : View(context) {
    var icon = icon
        set(value) {
            if (field != value) invalidate()
            field = value
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    init {
        isClickable = true
        contentDescription = icon.name
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        if (round) {
            val r = minOf(width, height) / 2f - 3 * d
            paint.style = Paint.Style.FILL
            paint.color = if (isPressed) skin.edge else skin.panel
            canvas.drawCircle(cx, cy, r, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4 * d
            paint.color = skin.accent
            canvas.drawCircle(cx, cy, r, paint)
        } else {
            Plate(skin, d).apply { setBounds(0, 0, width, height) }.draw(canvas)
            if (isPressed) canvas.drawColor(skin.accent and 0x40FFFFFF)
        }
        val s = height * (if (round) 0.2f else 0.18f)
        paint.style = Paint.Style.FILL
        paint.color = if (icon == Icon.HEART_ON || round) skin.accent else skin.text
        fun triangle(x: Float, dir: Int) = canvas.drawPath(Path().apply {
            moveTo(x - dir * s * 0.7f, cy - s); lineTo(x + dir * s * 0.8f, cy); lineTo(x - dir * s * 0.7f, cy + s); close()
        }, paint)
        when (icon) {
            Icon.PLAY -> triangle(cx + s * 0.1f, 1)
            Icon.PAUSE -> {
                canvas.drawRect(cx - s * 0.75f, cy - s, cx - s * 0.2f, cy + s, paint)
                canvas.drawRect(cx + s * 0.2f, cy - s, cx + s * 0.75f, cy + s, paint)
            }
            Icon.NEXT -> { triangle(cx - s * 0.4f, 1); canvas.drawRect(cx + s * 0.6f, cy - s, cx + s, cy + s, paint) }
            Icon.PREV -> { triangle(cx + s * 0.4f, -1); canvas.drawRect(cx - s, cy - s, cx - s * 0.6f, cy + s, paint) }
            Icon.HEART, Icon.HEART_ON -> {
                if (icon == Icon.HEART) { paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d }
                canvas.drawPath(Path().apply {
                    moveTo(cx, cy + s)
                    cubicTo(cx - s * 2, cy - s * 0.3f, cx - s * 0.7f, cy - s * 1.6f, cx, cy - s * 0.5f)
                    cubicTo(cx + s * 0.7f, cy - s * 1.6f, cx + s * 2, cy - s * 0.3f, cx, cy + s)
                }, paint)
            }
            Icon.BACK30, Icon.FORWARD30 -> {
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = s * 1.6f
                canvas.drawText(if (icon == Icon.BACK30) "−30" else "+30", cx, cy + s * 0.55f, paint)
            }
        }
    }
}
