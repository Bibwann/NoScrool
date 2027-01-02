package app.noscrool.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import app.noscrool.R

/** Ce qui prend la place d'un Reel : un fond sombre et l'icône de l'appli, sans un mot. */
class HiddenReel(context: Context) : Drawable() {
    private val logo = context.getDrawable(R.mipmap.ic_launcher)!!
    private val floor = context.getColor(R.color.floor)

    /** Toujours la même taille, même quand le Reel dépasse de l'écran : redessiner l'icône à chaque image coûterait cher. */
    private val size = context.dp(LOGO_DP)

    init {
        logo.setBounds(0, 0, size, size)
    }

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.clipRect(bounds)
        canvas.drawColor(floor)
        canvas.translate((bounds.centerX() - size / 2).toFloat(), (bounds.centerY() - size / 2).toFloat())
        logo.draw(canvas)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE

    private companion object {
        const val LOGO_DP = 132
    }
}
