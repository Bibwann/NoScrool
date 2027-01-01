package app.noscrool.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.AppUse
import app.noscrool.core.DayStats
import app.noscrool.guard.GuardService
import java.text.DateFormat
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

fun Activity.todayPage(engine: Engine): View = column(20).apply {
    val now = System.currentTimeMillis()
    val today = engine.today(now)
    if (!GuardService.isEnabled(context)) add(setupCard(), top = 4)
    add(remaining(engine, today), top = 20)
    add(pauseBlock(engine, now), top = 24)

    add(title("Aujourd'hui"), top = 32)
    engine.guard.settings.apps.sortedBy { it.ordinal }.forEach { app ->
        val use = today.perApp[app] ?: AppUse()
        add(line(app.label, "${plural(use.scrolls, "scroll")}, ${minutes(use.millis)} min"), top = 10)
    }
    add(line("Vidéos envoyées par tes potes", "${today.friendVideos}"), top = 10)
    add(line("Fois où tu as renoncé", "${today.gatesDeclined}"), top = 10)

    add(title("Cette semaine"), top = 32)
    val day = engine.day(now)
    val bars = (6L downTo 0).map { back ->
        val d = day.minusDays(back)
        val s = if (back == 0L) today else engine.store.day(d) ?: DayStats(d)
        DayBar(d, minutes(s.millis), s.scrolls)
    }
    val caption = text("", 14f, R.color.muted)
    fun describe(bar: DayBar) {
        val name = if (bar.day == day) "Aujourd'hui"
        else bar.day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRENCH).replaceFirstChar { it.uppercase() }
        caption.text = "$name : ${bar.minutes} min, ${plural(bar.scrolls, "scroll")}"
    }
    describe(bars.last())
    add(WeekBars(context).apply { this.bars = bars; onSelect = ::describe }, top = 12)
    add(caption, top = 8)
}

private fun Activity.setupCard(): View = card(linkLast = true).apply {
    add(text("Le blocage n'est pas activé", 18f, medium = true))
    add(
        text("Dans Accessibilité, ouvre NoScrool (parfois sous « Applis installées ») et active-le.", 15f, R.color.muted),
        top = 6,
    )
    add(button("Ouvrir Accessibilité", true) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, top = 16)
    add(
        text(
            "Android affiche « Paramètre restreint » ? Ouvre les infos de l'appli, touche ⋮ en haut à droite, " +
                "puis « Autoriser les paramètres restreints », et réessaie.",
            14f, R.color.muted,
        ),
        top = 14,
    )
    add(
        link("Infos de l'appli") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        },
    )
}

private fun Activity.remaining(engine: Engine, today: DayStats): View = row().apply {
    val s = engine.guard.settings
    val left = (s.scrollsPerDay - today.quotaScrolls).coerceAtLeast(0)
    val minutesLeft = (s.minutesPerDay - (today.quotaMillis / 60_000).toInt()).coerceAtLeast(0)
    val done = left == 0 || minutesLeft == 0

    val words = column().apply {
        add(
            text("$left", 88f).apply {
                fontFeatureSettings = "tnum"
                includeFontPadding = false
                setLineSpacing(0f, 1f)
                setTextColor(getColor(if (done) R.color.high else R.color.ink))
            },
        )
        add(text(if (left < 2) "scroll restant sur ${s.scrollsPerDay}" else "scrolls restants sur ${s.scrollsPerDay}", 17f), top = 4)
        add(text("et $minutesLeft min sur ${s.minutesPerDay}", 17f, R.color.muted), top = 2)
    }
    add(words, width = 0, weight = 1f)
    val rail = ScrollRail(context).apply {
        used = maxOf(ratio(today.quotaScrolls, s.scrollsPerDay), ratio(today.quotaMillis, s.minutesPerDay * 60_000L))
    }
    add(rail, width = dp(26), height = dp(170))
}

private fun Activity.pauseBlock(engine: Engine, now: Long): View = column().apply {
    val guard = engine.guard
    if (guard.isPaused(now)) {
        val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(guard.pause!!.until))
        add(text("Blocage en pause jusqu'à $until", 17f, medium = true))
        add(text("Ça reprend aussi tout seul si tu quittes les applis plus de 2 minutes.", 14f, R.color.muted), top = 4)
        add(
            button("Reprendre le blocage", true) {
                guard.stopPause()
                engine.save()
                (this@pauseBlock as? MainActivity)?.render()
            },
            top = 14,
        )
    } else {
        val left = guard.pauseOffer(now).left
        val button = button("Mettre en pause", false) { startActivity(Intent(context, PauseActivity::class.java)) }
        button.setEnabledLook(left > 0)
        add(button)
        add(
            text(if (left > 0) plural(left, "pause restante", "pauses restantes") + " aujourd'hui" else "Plus de pause aujourd'hui", 14f, R.color.muted)
                .apply { gravity = Gravity.CENTER },
            top = 8,
        )
    }
}

private fun Activity.line(label: String, value: String): LinearLayout = row().apply {
    add(text(label, 16f), width = 0, weight = 1f)
    add(text(value, 16f, R.color.muted).apply { fontFeatureSettings = "tnum" }, top = 12, width = LinearLayout.LayoutParams.WRAP_CONTENT)
}
