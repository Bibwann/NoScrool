package app.noscrool.admin

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import app.noscrool.Engine
import app.noscrool.core.AppUse
import app.noscrool.core.DayStats
import app.noscrool.core.TargetApp
import app.noscrool.guard.GuardService
import app.noscrool.ui.Voice
import app.noscrool.ui.add
import app.noscrool.ui.button
import app.noscrool.ui.column
import app.noscrool.ui.dp
import app.noscrool.ui.text
import app.noscrool.ui.title
import java.text.DateFormat
import java.util.Date

// Mode admin, provisoire : sert à débuguer, et permet donc de tricher. Absent de la version Play Store.

private const val HOUR_MS = 3_600_000L
private const val KNOCKS = 7

/** Sept touches d'affilée sur le numéro de version ouvrent le mode admin pour une heure. */
fun knock(view: View, engine: Engine, render: () -> Unit) {
    var count = 0
    view.setOnClickListener {
        if (++count < KNOCKS) return@setOnClickListener
        engine.store.adminUntil = engine.now() + HOUR_MS
        render()
    }
}

fun adminPanel(activity: Activity, engine: Engine, render: () -> Unit): View = activity.column().apply {
    val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(engine.store.adminUntil))
    add(activity.title("Mode admin"))
    add(activity.text("Jusqu'à $until. Les réglages s'appliquent tout de suite, et l'écran reconnu s'affiche en bas des applis.", 17f), top = 6)
    fun action(label: String, top: Int = 10, act: () -> Unit) = add(
        activity.button(label, false) {
            act()
            engine.save()
            render()
        },
        top = top,
    )
    fun used(scrolls: Int) = engine.guard.restart(
        engine.now(), DayStats(engine.day(), mapOf(TargetApp.INSTAGRAM to AppUse(scrolls.coerceAtLeast(0), 0))),
    )
    action("Remettre la journée à zéro", top = 14) { used(0) }
    action("Plus que 3 scrolls") { used(engine.guard.settings.scrollsPerDay - 3) }
    action("Quota vide") { used(engine.guard.settings.scrollsPerDay) }
    action("Éteindre le blocage tout de suite") { GuardService.running?.disableSelf() }
    action("Quitter le mode admin") { engine.store.adminUntil = 0 }
}

/** Ce que Scrouleau croit voir, écrit en bas de l'écran. */
@SuppressLint("StaticFieldLeak") // vidé dès que le blocage s'arrête
object Trace {
    private var view: TextView? = null

    fun show(context: Context, text: String?) {
        val windows = context.getSystemService(WindowManager::class.java)
        if (text == null) {
            view?.let(windows::removeViewImmediate)
            view = null
            return
        }
        val line = view ?: TextView(context).also {
            view = it
            it.typeface = Voice.STRONG.typeface(context)
            it.textSize = 12f
            it.setTextColor(Color.WHITE)
            it.setBackgroundColor(Color.BLACK)
            it.setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
            windows.addView(it, place(context))
        }
        line.text = text
    }

    private fun place(context: Context) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, 0, context.dp(90),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        title = "Scrouleau, admin"
    }
}
