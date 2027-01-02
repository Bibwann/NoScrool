package app.noscrool.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.view.View
import app.noscrool.R

/** L'attente avant de scroller : les secondes dans un rond qui se remplit, puis un ▶ à toucher. */
@SuppressLint("ViewConstructor")
class Countdown(context: Context, private val seconds: Int, private val clock: Handler, done: () -> Unit) : View(context) {
    private var left = seconds
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val figures = Voice.STRONG.typeface(context)
    private val arrow = Path()

    init {
        setOnClickListener { done() }
        show(seconds)
    }

    private fun show(now: Int) {
        left = now
        isEnabled = now == 0
        // Un lecteur d'écran annonce la fin de l'attente, pas chaque seconde.
        if (now == 0) accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        contentDescription = if (now > 0) "Attends ${plural(now, "seconde")}" else "Scroller"
        invalidate()
        if (now > 0) clock.postDelayed({ show(now - 1) }, 1_000)
    }

    override fun getAccessibilityClassName(): CharSequence = "android.widget.Button"

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(context.dp(SIZE_DP), context.dp(SIZE_DP))

    override fun onDraw(canvas: Canvas) {
        val middle = width / 2f
        val stroke = context.dp(5).toFloat()
        val radius = middle - stroke
        if (left == 0) {
            paint.style = Paint.Style.FILL
            paint.color = context.getColor(R.color.paper)
            canvas.drawCircle(middle, middle, middle, paint)
            paint.color = context.getColor(R.color.ink)
            arrow.rewind()
            arrow.moveTo(middle - radius * 0.24f, middle - radius * 0.38f)
            arrow.lineTo(middle + radius * 0.44f, middle)
            arrow.lineTo(middle - radius * 0.24f, middle + radius * 0.38f)
            arrow.close()
            canvas.drawPath(arrow, paint)
            return
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = context.getColor(R.color.on_wall)
        paint.alpha = 60
        canvas.drawCircle(middle, middle, radius, paint)
        paint.alpha = 255
        canvas.drawArc(middle - radius, middle - radius, middle + radius, middle + radius, -90f, 360f * (seconds - left) / seconds, false, paint)
        paint.style = Paint.Style.FILL
        paint.typeface = figures
        paint.textSize = context.dp(34).toFloat()
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("$left", middle, middle - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private companion object {
        const val SIZE_DP = 88
    }
}
