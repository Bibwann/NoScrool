package app.noscrool.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import app.noscrool.R
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DayBar(val day: LocalDate, val minutes: Int, val scrolls: Int)

/**
 * Minutes de scroll sur 7 jours : chaque jour est une bande de papier qui pend, plus longue si tu as plus scrollé.
 * Toucher une bande donne le détail.
 */
class WeekBars(context: Context) : View(context), Lively {
    var bars: List<DayBar> = emptyList()
        set(value) {
            field = value
            selected = value.lastIndex
            contentDescription = value.joinToString(", ") { "${name(it.day)} : ${it.minutes} minutes" }
            invalidate()
        }
    var onSelect: (DayBar) -> Unit = {}
    private var selected = -1
    private var grown = 1f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
        typeface = Voice.BODY.typeface(context)
    }

    /** Les bandes se déroulent l'une après l'autre. */
    override fun play() {
        if (!moves()) return
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            startDelay = 200
            addUpdateListener { grown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun grown(i: Int): Float {
        val t = (grown * (bars.size + 3) - i) / 4
        return 1 - (1 - t.coerceIn(0f, 1f)).let { it * it }
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), context.dp(190))

    override fun onDraw(canvas: Canvas) {
        if (bars.isEmpty()) return
        val rod = context.dp(26).toFloat()
        val bottom = height - context.dp(8).toFloat()
        val scale = max(REFERENCE * 1.25f, bars.maxOf { it.minutes }.toFloat())
        val left = gutter()
        val slot = (width - left) / bars.size
        val half = context.dp(13).toFloat()
        val limit = rod + (bottom - rod) * REFERENCE / scale

        bars.forEachIndexed { i, d ->
            val x = left + slot * i + slot / 2
            val end = rod + (bottom - rod) * d.minutes / scale * grown(i)
            paint.color = context.getColor(R.color.strip)
            canvas.drawRect(x - half, rod, x + half, min(end, limit), paint)
            // Ce qui dépasse le repère est plus foncé.
            if (end > limit) {
                paint.color = context.getColor(R.color.ink)
                canvas.drawRect(x - half, limit, x + half, end, paint)
            }
            val text = name(d.day)
            val current = i == selected
            label.typeface = (if (current) Voice.STRONG else Voice.BODY).typeface(context)
            label.color = context.getColor(if (current) R.color.ink else R.color.muted)
            val w = label.measureText(text) / 2
            canvas.drawText(text, x - w, context.dp(14).toFloat(), label)
            if (current) {
                paint.color = context.getColor(R.color.ink)
                canvas.drawRect(x - w, context.dp(17).toFloat(), x + w, context.dp(19).toFloat(), paint)
            }
        }
        paint.color = context.getColor(R.color.ink)
        canvas.drawRect(left, rod - context.dp(3), width.toFloat(), rod, paint)

        label.typeface = Voice.BODY.typeface(context)
        label.color = context.getColor(R.color.ink)
        canvas.drawText(REFERENCE_LABEL, 0f, limit + label.textSize / 3, label)
        canvas.drawRect(left, limit - context.dp(1), width.toFloat(), limit + context.dp(1), paint)
    }

    /** Place à gauche pour l'étiquette du repère, hors des barres. */
    private fun gutter() = label.measureText(REFERENCE_LABEL) + context.dp(6)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bars.isEmpty()) return false
        if (event.action == MotionEvent.ACTION_UP) {
            selected = ((event.x - gutter()) / (width - gutter()) * bars.size).toInt().coerceIn(bars.indices)
            onSelect(bars[selected])
            invalidate()
        }
        return true
    }

    private fun name(day: LocalDate) =
        day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.FRENCH).removeSuffix(".")

    private companion object {
        const val REFERENCE = 30f
        const val REFERENCE_LABEL = "30 min"
    }
}

fun ratio(used: Number, limit: Number): Float =
    if (limit.toFloat() <= 0f) 1f else used.toFloat() / limit.toFloat()

fun minutes(millis: Long): Int = (millis / 60_000.0).roundToInt()
