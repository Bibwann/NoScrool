package app.noscrool.ui

import android.content.Context
import android.view.View
import android.widget.ImageView
import android.widget.ScrollView
import app.noscrool.R

/** Une affiche : l'image posée sur le sol, et le texte dans le sol. */
fun Context.poster(drawable: Int, words: View): ScrollView {
    val image = Picture(this).apply {
        setImageResource(drawable)
        scaleType = ImageView.ScaleType.FIT_END
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setPadding(dp(20), dp(44), dp(20), 0)
        minimumHeight = dp(230)
    }
    words.setBackgroundColor(getColor(R.color.floor))
    return ScrollView(this).apply {
        setBackgroundColor(context.getColor(R.color.wall))
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        addView(
            column().apply {
                add(image, height = 0, weight = 1f)
                add(words)
            },
        )
    }
}

/** L'image prend la place que le texte laisse, sans jamais pousser les boutons hors de l'écran. */
private class Picture(context: Context) : ImageView(context) {
    override fun onMeasure(w: Int, h: Int) {
        if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) setMeasuredDimension(MeasureSpec.getSize(w), minimumHeight)
        else super.onMeasure(w, h)
    }
}
