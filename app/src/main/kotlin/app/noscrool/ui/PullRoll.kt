package app.noscrool.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import app.noscrool.R
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Le rouleau à vider au doigt pour éteindre l'appli. Si on le lâche, le chat rembobine.
 * @param meters longueur à dérouler
 */
class PullRoll(context: Context, private val meters: Int, private val onPull: (left: Int) -> Unit) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cat = CatHead(this)
    private val total = meters * context.dp(DP_PER_METER).toFloat()
    private var pulled = 0f
    private var lastY = 0f
    private var held = false
    private var releasedAt = 0L

    val isEmpty: Boolean get() = pulled >= total

    init {
        contentDescription = "Rouleau à dérouler"
        isHapticFeedbackEnabled = true
    }

    @SuppressLint("ClickableViewAccessibility") // l'attente de 3 minutes remplace le geste
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastY = e.y
                held = true
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (e.y > lastY) pull(e.y - lastY)
                lastY = e.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                held = false
                releasedAt = drawingTime
                invalidate()
            }
        }
        return true
    }

    private fun pull(by: Float) {
        if (isEmpty) return
        val before = left()
        pulled = (pulled + by).coerceIn(0f, total)
        if (left() != before) {
            if (by > 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onPull(left())
        }
        invalidate()
    }

    private fun left() = ceil((total - pulled) / total * meters).toInt()

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
    }

    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        if (action != AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return super.performAccessibilityAction(action, args)
        pull(context.dp(DP_PER_METER) / 2f)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        // Le chat rembobine quand on lâche depuis un moment.
        if (!held && pulled > 0 && !isEmpty) {
            if (drawingTime - releasedAt > PATIENCE_MS) pull(-context.dp(5).toFloat()) else postInvalidateOnAnimation()
        }
        val side = context.dp(RollHeader.SIDE).toFloat()
        val w = width.toFloat()
        val used = pulled / total
        val axis = context.dp(150).toFloat()
        val size = rollSize(context, used)
        val left = w - side - context.dp(132)
        val edge = axis - size / 2
        cat.draw(canvas, left, edge - context.dp(72) - context.dp(10) * used, context.dp(112))

        if (!isEmpty) {
            paint.color = context.getColor(R.color.paper)
            canvas.drawRect(side, axis, w - side, height.toFloat(), paint)
            paint.color = context.getColor(R.color.paper_shadow)
            val every = context.dp(130).toFloat()
            var y = axis + pulled % every
            while (y < height) {
                var x = side
                while (x < w - side) {
                    canvas.drawRect(x, y, minOf(x + context.dp(9), w - side), y + context.dp(3), paint)
                    x += context.dp(16)
                }
                y += every
            }
        }
        canvas.drawRoll(context, paint, side, w, axis + size / 2, used, pulled)
        cat.paws(canvas, left, edge, context.dp(112))
    }

    private companion object {
        const val DP_PER_METER = 900
        const val PATIENCE_MS = 2_500L
    }
}

/** À longueur de papier égale, c'est la section du rouleau qui diminue, pas son diamètre. */
fun rollSize(context: Context, used: Float): Float {
    val tube = context.dp(40).toFloat()
    val full = context.dp(112).toFloat()
    return sqrt(tube * tube + (full * full - tube * tube) * (1 - used))
}

/** Le rouleau vu de face, posé sur sa tige. */
fun Canvas.drawRoll(context: Context, paint: Paint, side: Float, w: Float, bottom: Float, used: Float, spin: Float = 0f) {
    fun rect(color: Int, l: Float, t: Float, r: Float, b: Float) {
        paint.color = context.getColor(color)
        drawRect(l, t, r, b, paint)
    }

    val tube = context.dp(40).toFloat()
    val size = rollSize(context, used)
    val top = bottom - size
    val middle = bottom - size / 2
    val shift = context.dp(9).toFloat()
    val fat = if (used < 1f) size else tube
    rect(R.color.wall_shadow, side + shift, bottom - size / 2 - fat / 2 + shift, w - side + shift, bottom)
    rect(R.color.metal, 0f, middle - context.dp(5), w, middle + context.dp(5))
    val out = context.dp(7).toFloat()
    rect(R.color.kraft, side - out, middle - tube / 2, w - side + out, middle + tube / 2)
    rect(R.color.kraft_shadow, side - out, middle + tube / 5, w - side + out, middle + tube / 2)
    if (used < 1f) {
        rect(R.color.paper, side, top, w - side, bottom)
        rect(R.color.paper_light, side, top + size * 0.14f, w - side, top + size * 0.24f)
        rect(R.color.paper_shadow, side, top + size * 0.8f, w - side, bottom)
        embossing(context, paint, side, w - side, top, size, spin)
    }
}

/** Le gaufrage : des losanges qui tournent avec le rouleau, et s'écrasent vers les bords comme sur un cylindre. */
private fun Canvas.embossing(context: Context, paint: Paint, left: Float, right: Float, top: Float, size: Float, spin: Float) {
    val r = context.dp(4).toFloat()
    val gap = context.dp(30).toFloat()
    val rows = 8
    val turn = spin / (size * Math.PI.toFloat()) * 2
    val dot = Path()
    paint.color = context.getColor(R.color.paper_light)
    for (row in 0 until rows) {
        // L'angle de la rangée sur la face visible, de 0 (en haut) à π (en bas).
        val angle = ((row.toFloat() / rows + turn) % 1f + 1f) % 1f * Math.PI.toFloat()
        val y = top + size / 2 * (1 - cos(angle))
        val flat = sin(angle)
        if (flat < 0.35f || y > top + size * 0.76f || y < top + size * 0.3f) continue
        var x = left + gap * if (row % 2 == 0) 0.5f else 1f
        while (x < right - r) {
            dot.moveTo(x, y - r * flat)
            dot.lineTo(x + r, y)
            dot.lineTo(x, y + r * flat)
            dot.lineTo(x - r, y)
            dot.close()
            x += gap
        }
    }
    drawPath(dot, paint)
}
