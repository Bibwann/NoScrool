package app.noscrool.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.ImageView

/** Une vignette collée sur la feuille. Chacune penche à sa façon, toujours la même. */
@SuppressLint("AppCompatCustomView", "ViewConstructor")
class Sticker(context: Context, drawable: Int) : ImageView(context), Lively {
    private val tilt = TILTS[drawable.mod(TILTS.size)]

    init {
        setImageResource(drawable)
        rotation = tilt
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Se recolle d'un coup sec. */
    override fun play() {
        if (!moves()) return
        scaleX = 0.3f
        scaleY = 0.3f
        rotation = tilt - 40
        animate().scaleX(1f).scaleY(1f).rotation(tilt).setStartDelay(160).setDuration(420).setInterpolator(OvershootInterpolator(2.4f)).start()
    }

    private companion object {
        val TILTS = floatArrayOf(-7f, 6f, -4f, 8f, 4f)
    }
}
