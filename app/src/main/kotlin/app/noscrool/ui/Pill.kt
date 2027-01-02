package app.noscrool.ui

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect

/** Laisse le menu flottant de l'appli visible : un trou en pastille, un peu plus grand que ses boutons. */
fun Canvas.leaveOut(bar: Rect, margin: Int) {
    val hole = Path()
    val radius = (bar.height() / 2 + margin).toFloat()
    hole.addRoundRect(
        (bar.left - margin).toFloat(), (bar.top - margin).toFloat(), (bar.right + margin).toFloat(), (bar.bottom + margin).toFloat(),
        radius, radius, Path.Direction.CW,
    )
    clipOutPath(hole)
}
