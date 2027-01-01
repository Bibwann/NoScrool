package app.noscrool.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.widget.TextView
import app.noscrool.R

/** Un onglet. Celui de la page ouverte est une feuille déchirée glissée dans la barre. */
@SuppressLint("AppCompatCustomView", "ViewConstructor")
class Tab(context: Context, private val current: Boolean) : TextView(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.paper) }
    private val path = Path()

    init {
        gravity = Gravity.CENTER
        textSize = 14f
        maxLines = 1
        includeFontPadding = false
        compoundDrawablePadding = context.dp(3)
        setPadding(0, context.dp(10), 0, context.dp(8))
    }

    override fun onDraw(canvas: Canvas) {
        if (current) {
            val u = context.dp(1).toFloat()
            val left = 8 * u
            val right = width - 8 * u
            path.rewind()
            path.moveTo(left, height.toFloat())
            path.lineTo(left, 8 * u)
            val teeth = 7
            val step = (right - left) / teeth
            for (i in 0 until teeth) path.quadTo(left + step * (i + 0.5f), if (i % 2 == 0) 2 * u else 5 * u, left + step * (i + 1), 8 * u)
            path.lineTo(right, height.toFloat())
            path.close()
            canvas.drawPath(path, paint)
        }
        super.onDraw(canvas)
    }
}
