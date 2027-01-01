package app.noscrool.ui

import android.content.Context
import android.graphics.drawable.Animatable
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import app.noscrool.R

/** Une affiche : l'image posée sur le sol, et le texte dans le sol. */
fun Context.poster(drawable: Int, words: View): ScrollView {
    val image = Picture(this).apply {
        setImageResource(drawable)
        scaleType = ImageView.ScaleType.FIT_END
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setPadding(dp(20), dp(44), dp(20), 0)
        minimumHeight = dp(130)
    }
    words.setBackgroundColor(getColor(R.color.floor))
    return ScrollView(this).apply {
        setBackgroundColor(context.getColor(R.color.wall))
        isFillViewport = true
        // Visible seulement si le texte dépasse, pour montrer qu'il y a une suite.
        isScrollbarFadingEnabled = false
        accessibilityPaneTitle = (words as? ViewGroup)?.children?.firstOrNull { it.isAccessibilityHeading }?.let { (it as TextView).text }
        addView(
            column().apply {
                add(image, height = 0, weight = 1f)
                add(words)
            },
        )
    }
}

/** Le bas d'une page : le dessin sur le mur, le mot de la fin dans le sol. */
fun Context.ending(drawable: Int, words: String): View = column().apply {
    add(
        Picture(context).apply {
            setImageResource(drawable)
            scaleType = ImageView.ScaleType.FIT_END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(0, dp(16), dp(24), 0)
        },
        height = dp(190),
    )
    add(
        title(words, 25f, R.color.on_wall).apply {
            setBackgroundColor(getColor(R.color.floor))
            setPadding(dp(24), dp(20), dp(24), dp(26))
        },
    )
}

/**
 * L'image prend la place que le texte laisse, sans jamais pousser les boutons hors de l'écran.
 * Elle sort de derrière le sol, puis bouge toute seule.
 */
private class Picture(context: Context) : ImageView(context) {
    override fun onMeasure(w: Int, h: Int) {
        if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) setMeasuredDimension(MeasureSpec.getSize(w), minimumHeight)
        else super.onMeasure(w, h)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!moves()) return
        translationY = context.dp(90).toFloat()
        animate().translationY(0f).setDuration(380).setInterpolator(DecelerateInterpolator(2f)).start()
        (drawable as? Animatable)?.start()
    }

    override fun onDetachedFromWindow() {
        (drawable as? Animatable)?.stop()
        super.onDetachedFromWindow()
    }
}
