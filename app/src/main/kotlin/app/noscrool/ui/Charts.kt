package app.noscrool.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import app.noscrool.R
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** Une barre de défilement : le curseur descend à mesure que le quota part, et bute en bas. */
class ScrollRail(context: Context) : View(context) {
    var used = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val stop = context.dp(5).toFloat()
        val end = height - stop - context.dp(5)
        paint.color = context.getColor(R.color.line)
        box.set(w * 0.25f, 0f, w * 0.75f, end)
        canvas.drawRoundRect(box, w, w, paint)
        paint.color = context.getColor(R.color.muted)
        box.set(0f, height - stop, w, height.toFloat())
        canvas.drawRoundRect(box, stop, stop, paint)

        val thumb = end * 0.3f
        val y = (end - thumb) * used
        paint.color = context.getColor(if (used >= 1f) R.color.high else R.color.accent)
        box.set(w * 0.1f, y, w * 0.9f, y + thumb)
        canvas.drawRoundRect(box, w / 3, w / 3, paint)
    }
}

data class DayBar(val day: LocalDate, val minutes: Int, val scrolls: Int)

/** Minutes de scroll sur 7 jours, avec le repère de 30 min. Toucher une barre donne le détail. */
class WeekBars(context: Context) : View(context) {
    var bars: List<DayBar> = emptyList()
        set(value) {
            field = value
            selected = value.lastIndex
            contentDescription = value.joinToString(", ") { "${name(it.day)} : ${it.minutes} minutes" }
            invalidate()
        }
    var onSelect: (DayBar) -> Unit = {}
    private var selected = -1

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
        color = context.getColor(R.color.muted)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), context.dp(150))

    override fun onDraw(canvas: Canvas) {
        if (bars.isEmpty()) return
        val base = height - context.dp(24).toFloat()
        val top = context.dp(16).toFloat()
        val scale = max(REFERENCE * 1.25f, bars.maxOf { it.minutes }.toFloat())
        val left = gutter()
        val slot = (width - left) / bars.size
        val bar = context.dp(22).toFloat()
        val radius = context.dp(4).toFloat()

        bars.forEachIndexed { i, d ->
            val x = left + slot * i + slot / 2
            val h = (base - top) * d.minutes / scale
            paint.color = context.getColor(R.color.accent)
            paint.alpha = if (i == selected) 255 else 115
            if (d.minutes > 0) {
                canvas.save()
                canvas.clipRect(0f, 0f, width.toFloat(), base)
                canvas.drawRoundRect(x - bar / 2, base - h, x + bar / 2, base + radius, radius, radius, paint)
                canvas.restore()
            }
            val text = name(d.day)
            label.color = context.getColor(if (i == selected) R.color.ink else R.color.muted)
            canvas.drawText(text, x - label.measureText(text) / 2, height - context.dp(6).toFloat(), label)
        }
        paint.alpha = 255
        paint.color = context.getColor(R.color.line)
        canvas.drawRect(left, base, width.toFloat(), base + context.dp(1), paint)

        val y = base - (base - top) * REFERENCE / scale
        paint.color = context.getColor(R.color.muted)
        canvas.drawRect(left, y, width.toFloat(), y + context.dp(1), paint)
        label.color = context.getColor(R.color.muted)
        canvas.drawText(REFERENCE_LABEL, 0f, y + label.textSize / 3, label)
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
