package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import app.noscrool.R
import app.noscrool.ui.Voice
import app.noscrool.ui.dp
import app.noscrool.ui.moves
import app.noscrool.ui.plural

/** Le petit rouleau accroché au bord de l'écran pendant que tu scrolles : ce qu'il te reste aujourd'hui. */
class Tally(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private var view: TallyView? = null
    private var top = 0

    fun show(info: VeilInfo, window: Rect) {
        val at = window.top + window.height() * 22 / 100
        val view = view ?: TallyView(service).also {
            view = it
            windows.addView(it, params(window.left, at))
        }
        if (at != top) {
            top = at
            windows.updateViewLayout(view, params(window.left, at))
        }
        view.set(info)
    }

    fun hide() {
        view?.let(windows::removeViewImmediate)
        view = null
    }

    /** Le doigt passe au travers : il ne gêne ni les boutons ni le scroll. */
    private fun params(left: Int, top: Int) = WindowManager.LayoutParams(
        service.dp(TallyView.WIDTH), service.dp(TallyView.HEIGHT), left, top,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        title = "Scrouleau, reste"
    }
}

/** À chaque scroll, la feuille du nombre d'avant se détache et tombe. */
class TallyView(context: Context) : View(context) {
    private val u = context.dp(1).toFloat()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Voice.DISPLAY.typeface(context)
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()

    private var label = ""
    private var before = ""
    private var left = 1f
    private var few = false
    private var fall = 1f
    private var tear: ValueAnimator? = null

    fun set(info: VeilInfo) {
        // Le temps s'affiche à la place des scrolls quand c'est lui qui va fermer.
        val byTime = info.minutesLeft <= LAST_MINUTES && info.minutesLeft < info.scrollsLeft
        val new = if (byTime) "${info.minutesLeft.coerceAtLeast(1)} min" else "${info.scrollsLeft}"
        if (new == label) return
        before = label
        label = new
        left = if (info.scrollsMax == 0) 0f else info.scrollsLeft.toFloat() / info.scrollsMax
        few = byTime || info.scrollsLeft <= FEW
        contentDescription = if (byTime) "Il te reste ${info.minutesLeft} min" else "Il te reste ${plural(info.scrollsLeft, "scroll")}"
        tear?.cancel()
        if (before.isEmpty() || !moves()) {
            fall = 1f
            return invalidate()
        }
        tear = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            interpolator = DecelerateInterpolator(1.4f)
            addUpdateListener {
                fall = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        tear?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val thick = (13 + 15 * left) * u
        val axis = 17 * u
        val x1 = 7 * u
        val x2 = 51 * u

        if (fall < 1f) {
            // L'ancienne feuille tombe derrière la nouvelle, un peu de travers.
            canvas.save()
            canvas.translate(-6 * u * fall, 46 * u * fall)
            canvas.rotate(-16 * fall, (x1 + x2) / 2, 50 * u)
            sheet(canvas, x1, x2, axis, before, 1f - fall)
            canvas.restore()
        }
        sheet(canvas, x1, x2, axis, label, 1f, drop = (1f - fall) * -18 * u)

        // L'axe sort du bord de l'écran, et le rouleau maigrit avec ce qu'il reste.
        paint.alpha = 255
        rect(canvas, R.color.metal, 0f, axis - 2.5f * u, x2 + 4 * u, axis + 2.5f * u, 2.5f)
        rect(canvas, R.color.kraft_light, x1 - 2 * u, axis - 6 * u, x2 + 2 * u, axis + 6 * u, 2f)
        rect(canvas, if (few) R.color.ink else R.color.paper, x1, axis - thick / 2, x2, axis + thick / 2, 5f)
        rect(canvas, if (few) R.color.paper else R.color.paper_light, x1 + 5 * u, axis - thick / 2 + 3 * u, x2 - 5 * u, axis - thick / 2 + 5 * u, 1f)
    }

    private fun sheet(canvas: Canvas, x1: Float, x2: Float, top: Float, text: String, alpha: Float, drop: Float = 0f) {
        val bottom = 66 * u + drop
        val teeth = 6
        path.reset()
        path.moveTo(x1, top)
        path.lineTo(x2, top)
        path.lineTo(x2, bottom)
        val step = (x2 - x1) / teeth
        for (i in 0 until teeth) {
            val x = x2 - step * i
            path.lineTo(x - step / 2, bottom + 4 * u)
            path.lineTo(x - step, bottom)
        }
        path.close()
        paint.color = context.getColor(if (few) R.color.ink else R.color.paper)
        paint.alpha = (alpha * 255).toInt()
        canvas.drawPath(path, paint)
        words.color = context.getColor(if (few) R.color.paper else R.color.ink)
        words.alpha = (alpha * 255).toInt()
        words.textSize = (if (text.length > 2) 17 else 25) * u
        canvas.drawText(text, (x1 + x2) / 2, bottom - 9 * u, words)
    }

    private fun rect(canvas: Canvas, color: Int, l: Float, t: Float, r: Float, b: Float, round: Float) {
        paint.color = context.getColor(color)
        canvas.drawRoundRect(l, t, r, b, round * u, round * u, paint)
    }

    companion object {
        const val WIDTH = 64
        const val HEIGHT = 120
        private const val FEW = 5
        private const val LAST_MINUTES = 3
    }
}
