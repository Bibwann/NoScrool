package app.noscrool.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import app.noscrool.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** La tête du chat, avec des yeux qui suivent et qui clignent. */
class CatHead(private val host: View) {
    /** Où il regarde, de -1 à 1. */
    var lookX = 0.7f
    var lookY = 0f

    private val head = host.context.getDrawable(R.drawable.cat_head)!!
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var nextBlink = 0L

    fun draw(canvas: Canvas, left: Float, top: Float, width: Int) {
        val unit = width / WIDTH
        canvas.save()
        canvas.translate(left, top)
        head.setBounds(0, 0, width, (HEIGHT * unit).roundToInt())
        head.draw(canvas)
        val open = openness()
        eye(canvas, unit, 43f, 60f, open)
        eye(canvas, unit, 89f, 59f, open)
        canvas.restore()
    }

    private fun eye(canvas: Canvas, u: Float, x: Float, y: Float, open: Float) {
        oval(canvas, R.color.eye, u, x, y, 15f, 16f * open)
        oval(canvas, R.color.pupil, u, x + lookX * 7, y + 1 + lookY * 4, 6f, 11f * open)
    }

    private fun oval(canvas: Canvas, color: Int, u: Float, x: Float, y: Float, rx: Float, ry: Float) {
        paint.color = host.context.getColor(color)
        canvas.drawOval((x - rx) * u, (y - ry) * u, (x + rx) * u, (y + ry) * u, paint)
    }

    /** 1 = ouvert. Cligne toutes les quelques secondes, et redemande un dessin au bon moment. */
    private fun openness(): Float {
        if (!moves()) return 1f
        val now = SystemClock.uptimeMillis()
        if (nextBlink == 0L || now > nextBlink + BLINK_MS) {
            nextBlink = now + Random.nextLong(2_200, 5_500)
            host.postInvalidateDelayed(nextBlink - now)
        }
        if (now < nextBlink) return 1f
        host.postInvalidateOnAnimation()
        return abs((now - nextBlink) / (BLINK_MS / 2f) - 1).coerceIn(0.06f, 1f)
    }

    private companion object {
        const val WIDTH = 132f
        const val HEIGHT = 112f
        const val BLINK_MS = 170L
    }
}
