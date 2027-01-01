package app.noscrool.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.widget.CompoundButton
import app.noscrool.R

/** Interrupteur à plat, sans ombre, calé à droite comme les boutons. Annoncé comme un interrupteur aux lecteurs d'écran. */
class FlatSwitch(context: Context) : CompoundButton(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val w = context.dp(54).toFloat()
    private val h = context.dp(30).toFloat()
    private val line = context.dp(2).toFloat()
    private var at = 0f
    private var slide: ValueAnimator? = null

    init {
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        isFocusable = true
        setPadding(0, context.dp(6), w.toInt() + context.dp(14), context.dp(6))
    }

    override fun setChecked(checked: Boolean) {
        super.setChecked(checked)
        val to = if (checked) 1f else 0f
        slide?.cancel()
        if (isLaidOut && moves()) {
            slide = ValueAnimator.ofFloat(at, to).apply {
                duration = 140
                addUpdateListener { at = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            at = to
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = width - w
        val top = (height - h) / 2
        paint.color = context.getColor(R.color.ink)
        canvas.drawRoundRect(left, top, left + w, top + h, h / 2, h / 2, paint)
        if (!isChecked) {
            paint.color = context.getColor(R.color.paper)
            canvas.drawRoundRect(left + line, top + line, left + w - line, top + h - line, h / 2, h / 2, paint)
        }
        paint.color = context.getColor(if (isChecked) R.color.paper else R.color.ink)
        canvas.drawCircle(left + h / 2 + (w - h) * at, top + h / 2, h / 2 - context.dp(6), paint)
    }

    override fun getAccessibilityClassName(): CharSequence = "android.widget.Switch"
}
