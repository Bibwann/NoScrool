package app.noscrool.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import app.noscrool.R
import app.noscrool.core.Level

// Petite boîte à outils pour construire l'interface sans dépendance externe.

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

fun Context.column(pad: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
}

fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.text(value: CharSequence, size: Float = 15f, color: Int = R.color.ink, medium: Boolean = false): TextView =
    TextView(this).apply {
        text = unbroken(value)
        textSize = size
        setTextColor(getColor(color))
        setLineSpacing(0f, 1.15f)
        if (medium) typeface = MEDIUM
    }

private val GLUE = Regex(""" (?=[»%?!:;])|(?<=«) |(?<=\d) (?=(?:min|h|s)\b)""")

/** Espaces insécables : pas de « % » ou de « ? » seul en début de ligne. */
fun unbroken(value: CharSequence): String = GLUE.replace(value, "\u00A0")

fun Context.title(value: CharSequence): TextView = text(value, 20f, medium = true).apply { isAccessibilityHeading = true }

fun Context.shape(color: Int, radius: Int = 16, stroke: Int? = null): GradientDrawable = GradientDrawable().apply {
    cornerRadius = dp(radius).toFloat()
    setColor(color)
    stroke?.let { setStroke(dp(1), it) }
}

private fun Context.pressable(shape: GradientDrawable, ripple: Int): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(ripple and 0x00FFFFFF or 0x33000000), shape, shape(Color.WHITE, 14))

fun Context.button(label: CharSequence, primary: Boolean, onClick: (View) -> Unit): TextView =
    text(label, 16f, if (primary) R.color.on_accent else R.color.ink, medium = true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(52)
        setPadding(dp(18), dp(12), dp(18), dp(12))
        background = if (primary) pressable(shape(getColor(R.color.accent), 14), getColor(R.color.on_accent))
        else pressable(shape(getColor(R.color.surface), 14, getColor(R.color.line)), getColor(R.color.ink))
        setOnClickListener(onClick)
        accessibilityDelegate = ButtonRole
    }

/** Action discrète, sans contour. */
fun Context.link(label: CharSequence, onClick: (View) -> Unit): TextView =
    text(label, 15f, R.color.accent, medium = true).apply {
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(48)
        setOnClickListener(onClick)
        accessibilityDelegate = ButtonRole
    }

private object ButtonRole : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = "android.widget.Button"
    }
}

/** @param linkLast le dernier élément est un lien, qui a déjà sa propre marge. */
fun Context.card(linkLast: Boolean = false): LinearLayout = column(18).apply {
    background = shape(getColor(R.color.surface))
    if (linkLast) setPadding(paddingLeft, paddingTop, paddingRight, dp(4))
}

fun LinearLayout.add(view: View, top: Int = 0, width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT, weight: Float = 0f): View {
    addView(
        view,
        LinearLayout.LayoutParams(width, height, weight).apply {
            if (orientation == LinearLayout.VERTICAL) topMargin = context.dp(top) else marginStart = context.dp(top)
        },
    )
    return view
}

fun View.setEnabledLook(enabled: Boolean) {
    isEnabled = enabled
    alpha = if (enabled) 1f else 0.45f
}

val Level.color: Int
    get() = when (this) {
        Level.GOOD -> R.color.accent
        Level.WATCH -> R.color.watch
        Level.HIGH -> R.color.high
        Level.INFO -> R.color.muted
    }

/** Le niveau est toujours écrit en plus de la couleur. */
val Level.label: String?
    get() = when (this) {
        Level.GOOD -> "Bien"
        Level.WATCH -> "À surveiller"
        Level.HIGH -> "Élevé"
        Level.INFO -> null
    }

fun plural(n: Int, one: String, many: String = one + "s"): String = "$n ${if (n < 2) one else many}"

fun clock(minutes: Int): String = "%d h %02d".format(minutes / 60, minutes % 60)

val ViewGroup.children: List<View> get() = (0 until childCount).map(::getChildAt)
