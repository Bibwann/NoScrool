package app.noscrool.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import app.noscrool.R
import kotlin.math.abs
import kotlin.random.Random

/** La tête du chat, avec des yeux qui suivent et qui clignent. */
class CatHead(private val host: View) {
    /** Où il regarde, de -1 à 1. */
    var lookX = 0.7f
    var lookY = 0f

    private val head = host.context.getDrawable(R.drawable.cat_head)!!
    private val eyes = host.context.getDrawable(R.drawable.cat_eyes)!!
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var nextBlink = 0L

    fun draw(canvas: Canvas, left: Float, top: Float, width: Int) {
        val unit = width / WIDTH
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(unit, unit)
        head.setBounds(0, 0, WIDTH.toInt(), HEIGHT)
        head.draw(canvas)
        canvas.scale(1f, openness(), 0f, EYES_Y)
        eyes.setBounds(0, 0, WIDTH.toInt(), HEIGHT)
        eyes.draw(canvas)
        pupil(canvas, 50f)
        pupil(canvas, 100f)
        canvas.restore()
    }

    private fun pupil(canvas: Canvas, x: Float) {
        val at = x + lookX * 4.5f
        val y = EYES_Y + 1 + lookY * 3
        oval(canvas, R.color.pupil, at, y, 7.5f, 12f)
        oval(canvas, R.color.eye, at + 2.6f, y - 5, 2.5f, 3f)
    }

    private fun oval(canvas: Canvas, color: Int, x: Float, y: Float, rx: Float, ry: Float) {
        paint.color = host.context.getColor(color)
        canvas.drawOval(x - rx, y - ry, x + rx, y + ry, paint)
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
        const val WIDTH = 150f
        const val HEIGHT = 128
        const val EYES_Y = 73f
        const val BLINK_MS = 170L
    }
}
