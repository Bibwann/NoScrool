package app.noscrool.ui

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.StateListAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import app.noscrool.R

// Petite boîte à outils pour construire l'interface sans dépendance externe.
// La direction artistique est décrite dans docs/da.md.

/** L'affiche parle en [DISPLAY], le reste en [BODY] et [STRONG]. */
enum class Voice(private val font: Int) {
    DISPLAY(R.font.display), BODY(R.font.body), STRONG(R.font.strong);

    private var loaded: Typeface? = null
    fun typeface(c: Context): Typeface = loaded ?: c.resources.getFont(font).also { loaded = it }
}

fun Context.dp(value: Number): Int = (value.toFloat() * resources.displayMetrics.density + 0.5f).toInt()

fun Context.column(pad: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
}

fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

private val GLUE = Regex(""" (?=[»%?!:;])|(?<=«) |(?<=\d) (?=(?:min|h|s)\b)""")

/** Apostrophes courbes, et espaces insécables : pas de « % » ou de « ? » seul en début de ligne. */
fun unbroken(value: CharSequence): String = GLUE.replace(value, "\u00A0").replace('\'', '’')

fun Context.text(value: CharSequence, size: Float = 16f, color: Int = R.color.ink, voice: Voice = Voice.BODY): TextView =
    TextView(this).apply {
        text = unbroken(value)
        textSize = size
        setTextColor(getColor(color))
        typeface = voice.typeface(context)
        setLineSpacing(0f, if (voice == Voice.DISPLAY) 0.76f else 1.12f)
    }

fun Context.title(value: CharSequence, size: Float = 25f, color: Int = R.color.ink): TextView =
    text(value, size, color, Voice.DISPLAY).apply { isAccessibilityHeading = true }

/** Titre de rubrique, avec sa vignette collée un peu de travers. */
fun Context.heading(value: CharSequence, sticker: Int, size: Float = 25f, color: Int = R.color.ink): LinearLayout = row().apply {
    add(title(value, size, color), width = 0, weight = 1f)
    add(Sticker(context, sticker), top = 12, width = dp(54), height = dp(54))
}

/** Titre à l'intérieur d'une section. */
fun Context.subtitle(value: CharSequence): TextView = text(value, 20f, voice = Voice.STRONG).apply { isAccessibilityHeading = true }

private fun Context.shape(color: Int, stroke: Int? = null): GradientDrawable = GradientDrawable().apply {
    cornerRadius = dp(12).toFloat()
    setColor(color)
    stroke?.let { setStroke(dp(2), it) }
}

/** @param wall le bouton est posé sur le mur bleu, pas sur le papier. */
fun Context.button(label: CharSequence, primary: Boolean, wall: Boolean = false, onClick: (View) -> Unit): TextView {
    val line = if (wall) R.color.on_wall else R.color.ink
    val front = if (primary) (if (wall) R.color.ink else R.color.paper) else line
    return text(label, 17f, front, Voice.STRONG).apply {
        gravity = Gravity.CENTER
        includeFontPadding = false
        minHeight = dp(54)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        val back = if (primary) shape(getColor(if (wall) R.color.paper else R.color.ink)) else shape(Color.TRANSPARENT, getColor(line))
        background = RippleDrawable(ColorStateList.valueOf(getColor(front) and 0x00FFFFFF or 0x33000000), back, shape(Color.WHITE))
        setOnClickListener(onClick)
        pressable()
        accessibilityDelegate = ButtonRole
    }
}

/** Un choix parmi plusieurs, avec la tête que fait le chat. */
fun Context.choice(label: CharSequence, face: Int, selected: Boolean, onClick: (View) -> Unit): TextView =
    button(label, false, wall = selected, onClick).apply {
        val cat = context.getDrawable(face)!!.apply { setBounds(0, 0, dp(59), dp(50)) }
        setCompoundDrawables(null, cat, null, null)
        compoundDrawablePadding = dp(4)
        if (selected) background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(getColor(R.color.strip)), shape(Color.WHITE))
        isSelected = selected
    }

/** Action discrète, soulignée comme un lien. */
fun Context.link(label: CharSequence, wall: Boolean = false, onClick: (View) -> Unit): TextView =
    text(label, 16f, if (wall) R.color.on_wall else R.color.ink, Voice.STRONG).apply {
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(48)
        paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        setOnClickListener(onClick)
        accessibilityDelegate = ButtonRole
    }

/** Faux si « Supprimer les animations » est activé dans le téléphone. */
fun moves(): Boolean = ValueAnimator.areAnimatorsEnabled()

/** S'enfonce un peu sous le doigt. */
private fun View.pressable() {
    stateListAnimator = StateListAnimator().apply {
        fun scale(to: Float) = ObjectAnimator.ofPropertyValuesHolder(
            this@pressable, PropertyValuesHolder.ofFloat(View.SCALE_X, to), PropertyValuesHolder.ofFloat(View.SCALE_Y, to),
        ).setDuration(90)
        addState(intArrayOf(android.R.attr.state_pressed), scale(0.96f))
        addState(intArrayOf(), scale(1f))
    }
}

private object ButtonRole : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = "android.widget.Button"
    }
}

fun <T : View> LinearLayout.add(view: T, top: Int = 0, width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT, weight: Float = 0f): T {
    addView(
        view,
        LinearLayout.LayoutParams(width, height, weight).apply {
            if (orientation == LinearLayout.VERTICAL) topMargin = context.dp(top) else marginStart = context.dp(top)
        },
    )
    return view
}

/** @param dim opacité quand c'est désactivé. Plus forte si le texte doit rester lu, comme un compte à rebours. */
fun View.setEnabledLook(enabled: Boolean, dim: Float = 0.45f) {
    isEnabled = enabled
    alpha = if (enabled) 1f else dim
}

/**
 * Depuis Android 15, l'appli dessine sous les barres du système : on s'en écarte.
 * @param bottom ce qui touche le bas de l'écran, pour que sa couleur continue sous la barre de navigation
 */
fun <T : View> T.fitBars(bottom: View): T = apply {
    val under = bottom.paddingBottom
    setOnApplyWindowInsetsListener { _, insets ->
        if (Build.VERSION.SDK_INT < 30) return@setOnApplyWindowInsetsListener insets
        val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
        setPadding(b.left, b.top, b.right, 0)
        bottom.setPadding(bottom.paddingLeft, bottom.paddingTop, bottom.paddingRight, under + b.bottom)
        WindowInsets.CONSUMED
    }
}

fun plural(n: Int, one: String, many: String = one + "s"): String = "$n ${if (n < 2) one else many}"

fun clock(minutes: Int): String = "%d h %02d".format(minutes / 60, minutes % 60)

val ViewGroup.children: List<View> get() = (0 until childCount).map(::getChildAt)

fun View.center() {
    (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
}
