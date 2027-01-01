package app.noscrool.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.noscrool.R
import app.noscrool.core.Level
import kotlin.math.ceil
import kotlin.math.sqrt

/** Une longueur de papier qui pend du rouleau, déchirée à la main en bas. */
class Sheet(context: Context) : LinearLayout(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val tear = context.dp(9).toFloat()

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)
        setPadding(context.dp(22), context.dp(26), context.dp(22), context.dp(40))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val base = height - tear
        path.rewind()
        path.moveTo(0f, 0f)
        path.lineTo(w, 0f)
        path.lineTo(w, base)
        path.tearTo(w, 0f, base, tear)
        path.close()
        paint.color = context.getColor(R.color.paper)
        canvas.drawPath(path, paint)
        // Ombre du rouleau sur la feuille.
        paint.color = context.getColor(R.color.paper_shadow)
        canvas.drawRect(0f, 0f, w, context.dp(7).toFloat(), paint)
    }

    /** Se déroule depuis le rouleau. */
    fun unroll() {
        ValueAnimator.ofFloat(-context.dp(460).toFloat(), 0f).apply {
            duration = 420
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { translationY = it.animatedValue as Float }
            start()
        }
    }
}

/** Bord déchiré irrégulier, de droite à gauche. Toujours le même dessin pour une même largeur. */
private fun Path.tearTo(from: Float, to: Float, y: Float, depth: Float) {
    val bumps = floatArrayOf(0.5f, 1f, 0.35f, 0.8f, 0.2f, 0.95f, 0.45f, 0.7f)
    val count = ceil((from - to) / (depth * 3.2f)).toInt().coerceAtLeast(2)
    val step = (from - to) / count
    for (i in 0 until count) {
        val x = from - step * i
        quadTo(x - step * 0.45f, y + depth * bumps[i % bumps.size] * 1.9f - depth * 0.6f, x - step, y)
    }
}

/** La perforation entre deux feuilles. Elle va d'un bord à l'autre, comme sur un vrai rouleau. */
private class Perforation(context: Context) : View(context) {
    private val paint = Paint().apply { color = context.getColor(R.color.paper_shadow) }

    override fun onDraw(canvas: Canvas) {
        val dash = context.dp(9).toFloat()
        val gap = context.dp(7).toFloat()
        var x = -gap / 2
        while (x < width) {
            canvas.drawRect(x, 0f, x + dash, height.toFloat(), paint)
            x += dash + gap
        }
    }
}

fun Sheet.perforation() {
    add(Perforation(context), top = 28, height = context.dp(3)).apply {
        (layoutParams as LinearLayout.LayoutParams).apply {
            marginStart = -context.dp(22)
            marginEnd = -context.dp(22)
        }
    }
}

/** Le mur, le rouleau qui maigrit, et le chat caché derrière : moins il reste de papier, plus on le voit. */
class RollHeader(context: Context) : View(context) {
    var used = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cat = context.getDrawable(R.drawable.cat_face_watch)!!
    private val mark = Wordmark(context, R.color.on_wall, 34f)

    init {
        contentDescription = "NoScrool"
    }

    override fun onMeasure(w: Int, h: Int) {
        mark.measure(0, 0)
        mark.layout(0, 0, mark.measuredWidth, mark.measuredHeight)
        setMeasuredDimension(MeasureSpec.getSize(w), context.dp(196))
    }

    override fun onDraw(canvas: Canvas) {
        val side = context.dp(SIDE).toFloat()
        val w = width.toFloat()
        val h = height.toFloat()

        canvas.save()
        canvas.translate(side, context.dp(18).toFloat())
        mark.draw(canvas)
        canvas.restore()

        // À longueur de papier égale, c'est la section du rouleau qui diminue, pas son diamètre.
        val tube = context.dp(40).toFloat()
        val full = context.dp(122).toFloat()
        val size = sqrt(tube * tube + (full * full - tube * tube) * (1 - used))
        val top = h - size

        val catWidth = context.dp(124)
        val catLeft = (w - side - catWidth - context.dp(10)).toInt()
        val catTop = (top - context.dp(60) - context.dp(38) * used).toInt()
        cat.setBounds(catLeft, catTop, catLeft + catWidth, catTop + catWidth * 112 / 132)
        cat.draw(canvas)

        val middle = h - size / 2
        rect(canvas, R.color.metal, 0f, middle - context.dp(5), w, middle + context.dp(5))
        val out = context.dp(7).toFloat()
        rect(canvas, R.color.kraft, side - out, middle - tube / 2, w - side + out, middle + tube / 2)
        rect(canvas, R.color.kraft_shadow, side - out, middle + tube / 5, w - side + out, middle + tube / 2)
        if (used < 1f) {
            rect(canvas, R.color.paper, side, top, w - side, h)
            rect(canvas, R.color.paper_light, side, top + size * 0.14f, w - side, top + size * 0.24f)
            rect(canvas, R.color.paper_shadow, side, top + size * 0.8f, w - side, h)
        }
    }

    private fun rect(canvas: Canvas, color: Int, l: Float, t: Float, r: Float, b: Float) {
        paint.color = context.getColor(color)
        canvas.drawRect(l, t, r, b, paint)
    }

    companion object {
        const val SIDE = 20
    }
}

/** NoScrool : le premier « o » est un rouleau neuf, le deuxième un tube vide. */
class Wordmark(context: Context, private val color: Int, size: Float) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Voice.DISPLAY.typeface(context)
        textSize = context.dp(size).toFloat()
    }
    private val reel = Rect().also { paint.getTextBounds("o", 0, 1, it) }.height() * 0.52f
    private val gap = paint.textSize * 0.03f
    private val start = paint.measureText(START)

    init {
        contentDescription = "NoScrool"
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(
        ceil(start + 4 * reel + 2 * gap + paint.measureText(END)).toInt(),
        ceil(paint.textSize).toInt(),
    )

    override fun onDraw(canvas: Canvas) {
        val base = paint.textSize * 0.82f
        val y = base - reel * 0.95f
        val left = start + reel
        val right = left + 2 * reel + gap
        paint.color = context.getColor(color)
        canvas.drawText(START, 0f, base, paint)
        canvas.drawText(END, right + reel + gap, base, paint)
        circle(canvas, R.color.paper, left, y, reel)
        circle(canvas, R.color.kraft, left, y, reel * 0.46f)
        circle(canvas, R.color.kraft_hole, left, y, reel * 0.3f)
        circle(canvas, R.color.kraft, right, y, reel)
        circle(canvas, R.color.kraft_hole, right, y, reel * 0.68f)
    }

    private fun circle(canvas: Canvas, color: Int, x: Float, y: Float, r: Float) {
        paint.color = context.getColor(color)
        canvas.drawCircle(x, y, r, paint)
    }

    private companion object {
        const val START = "NoScr"
        const val END = "l"
    }
}

fun Context.picture(drawable: Int, width: Int, height: Int): ImageView = ImageView(this).apply {
    setImageResource(drawable)
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    layoutParams = LinearLayout.LayoutParams(dp(width), dp(height))
}

/** Un libellé à gauche, sa valeur à droite. */
fun Context.line(label: String, value: String, voice: Voice = Voice.BODY, color: Int = R.color.ink): View = row().apply {
    contentDescription = "$label : $value"
    add(text(label, 17f, color, voice), width = 0, weight = 1f)
    add(text(value, 17f, color, voice).apply { fontFeatureSettings = "tnum" }, top = 12, width = WRAP_CONTENT)
}

/** Le verdict du chat. Le mot est toujours écrit, la tête ne fait que l'appuyer. */
fun Context.verdict(level: Level): View? {
    val (face, label) = when (level) {
        Level.GOOD -> R.drawable.cat_face_good to "Tranquille"
        Level.WATCH -> R.drawable.cat_face_watch to "À surveiller"
        Level.HIGH -> R.drawable.cat_face_high to "Ça fait beaucoup"
        Level.INFO -> return null
    }
    return row().apply {
        addView(picture(face, 59, 50))
        add(text(label, 16f, voice = Voice.STRONG), top = 10, width = WRAP_CONTENT)
    }
}

/** Très gros chiffre, sans le vide que la police laisse au-dessus et en dessous. */
fun Context.counter(value: String): TextView = text(value, 132f, voice = Voice.DISPLAY).apply {
    includeFontPadding = false
    val ink = Rect().also { paint.getTextBounds("0", 0, 1, it) }
    val m = paint.fontMetricsInt
    setPadding(0, m.ascent - ink.top, 0, ink.bottom - m.descent)
}

