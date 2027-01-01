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
        eye(canvas, WIDTH / 2 - EYES_X)
        eye(canvas, WIDTH / 2 + EYES_X)
        canvas.restore()
    }

    /** Les deux pattes posées sur le bord du rouleau. [out] : 0 rentrées, 1 sorties. */
    fun paws(canvas: Canvas, left: Float, edge: Float, width: Int, out: Float = 1f) {
        if (out <= 0) return
        canvas.save()
        canvas.translate(left + width / 2f, edge)
        canvas.scale(width / WIDTH * out, width / WIDTH * out)
        for (x in floatArrayOf(-PAWS_X, PAWS_X)) {
            oval(canvas, R.color.cat, x, 7f, 15f, 12.5f)
            for (toe in floatArrayOf(-4.5f, 4.5f)) oval(canvas, R.color.cat_shadow, x + toe, 13f, 1.3f, 4f)
        }
        canvas.restore()
    }

    private fun eye(canvas: Canvas, x: Float) {
        val at = x + lookX * 4
        val y = EYES_Y + lookY * 3
        oval(canvas, R.color.cat_line, at, y, 12f, 14.6f)
        oval(canvas, R.color.eye, at + 3.9f, y - 5.6f, 4.5f, 5.2f)
        oval(canvas, R.color.eye, at - 4.3f, y + 6, 2.2f, 2.4f)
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
        return abs((now - nextBlink) / (BLINK_MS / 2f) - 1).coerceIn(0.08f, 1f)
    }

    private companion object {
        const val WIDTH = 150f
        const val HEIGHT = 128
        const val EYES_X = 31f
        const val EYES_Y = 71f
        const val PAWS_X = 41f
        const val BLINK_MS = 170L
    }
}
