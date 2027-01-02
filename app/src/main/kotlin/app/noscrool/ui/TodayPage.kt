package app.noscrool.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.Usage
import app.noscrool.core.AppUse
import app.noscrool.core.DayStats
import app.noscrool.core.TargetApp
import app.noscrool.guard.GuardService
import app.noscrool.installedApps
import app.noscrool.names
import java.text.DateFormat
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/** Part du quota du jour déjà utilisée : le premier des deux compteurs qui arrive au bout. */
fun Engine.used(): Float {
    val s = guard.settings
    val today = today()
    return maxOf(ratio(today.quotaScrolls, s.scrollsPerDay), ratio(today.quotaMillis, s.minutesPerDay * 60_000L))
}

fun Activity.todayPage(engine: Engine): Sheet = Sheet(this).apply {
    val now = engine.now()
    val today = engine.today(now)
    val day = engine.day(now)

    val on = GuardService.isEnabled(context)
    if (!on) setup(this)
    else if (GuardService.running == null) crashed(this)
    if (!on || GuardService.running == null) perforation()
    val news = engine.newApps()
    if (on && news.isNotEmpty()) {
        newApps(this, engine, news)
        perforation()
    } else if (on && engine.store.taps == 0) {
        seeTaps(this, engine)
        perforation()
    }
    remaining(engine, today, if (on && GuardService.running != null && news.isEmpty() && engine.store.taps != 0) 8 else 24)

    // Éteint, une pause ne servirait qu'à en gaspiller une.
    if (on) band(R.color.kraft) { pauseBlock(engine, now) } else perforation()

    val missing = rights().filter { it.isNeeded && !it.isGiven }
    if (on && missing.isNotEmpty()) {
        add(heading(plural(missing.size, "droit manquant", "droits manquants"), R.drawable.st_cle), top = 22)
        add(text("${missing.joinToString(", ") { it.name.lowercase() }.replaceFirstChar { it.uppercase() }}. Sans ça, le blocage peut s'éteindre ou mal compter.", 17f), top = 6)
        add(button("Vérifier les droits", false) { (context as? MainActivity)?.openSettings() }, top = 14)
        perforation()
    }

    add(heading("Aujourd'hui", R.drawable.st_telephone), top = 22)
    val here = installedApps()
    val shown = engine.guard.settings.apps.filter { it in here || it in today.perApp }
        // Rien d'installé, rien d'ouvert : les principales, pour montrer ce qui sera compté.
        .ifEmpty { engine.guard.settings.apps.filter { it.ordinal < TargetApp.FIRST } }
    shown.sortedBy { it.ordinal }.forEachIndexed { i, app ->
        val use = today.perApp[app] ?: AppUse()
        add(line(app.label, "${plural(use.scrolls, "scroll")}, ${minutes(use.millis)} min"), top = if (i == 0) 8 else 12)
        add(Bar(context, ratio(use.scrolls, engine.guard.settings.scrollsPerDay)), top = 6, height = dp(10))
    }
    add(line("Vidéos envoyées par tes potes", "${today.friendVideos}"), top = 18)
    add(line("Fois où tu as renoncé", "${today.gatesDeclined}"), top = 8)
    if (Usage.isAllowed(context)) {
        add(line("Temps total, messages compris", "${minutes(engine.totalToday(context, now))} min"), top = 8)
        val unguarded = today.unguardedMillis + if (GuardService.running == null) engine.unguardedSince(context, now) else 0
        if (minutes(unguarded) > 0) add(line("Pendant que c'était éteint", "${minutes(unguarded)} min", Voice.STRONG), top = 8)
    }
    perforation()

    add(heading("Ta semaine", R.drawable.st_semaine), top = 22)
    val bars = (6L downTo 0).map { back ->
        val d = day.minusDays(back)
        val s = if (back == 0L) today else engine.store.day(d) ?: DayStats(d)
        DayBar(d, minutes(s.millis), s.scrolls)
    }
    val caption = text("", 17f)
    fun describe(bar: DayBar) {
        val name = if (bar.day == day) "Aujourd'hui"
        else bar.day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRENCH).replaceFirstChar { it.uppercase() }
        caption.text = unbroken("$name : ${bar.minutes} min, ${plural(bar.scrolls, "scroll")}")
    }
    describe(bars.last())
    add(WeekBars(context).apply { this.bars = bars; onSelect = ::describe }, top = 14)
    add(caption, top = 10)
}

/** Sur un téléphone déjà installé, les nouvelles applis ne sont regardées qu'après un oui. */
private fun Activity.newApps(sheet: Sheet, engine: Engine, news: List<TargetApp>) = with(sheet) {
    val here = installedApps().filter { it in news }
    val others = news.size - here.size
    add(title("Et les autres applis ?", 30f), top = if (GuardService.running == null) 22 else 0)
    add(
        text(
            "Scrouleau sait maintenant limiter " + (if (here.isEmpty()) news.names() else here.names()) +
                (if (here.isEmpty() || others == 0) "." else ". ${plural(others, "autre suivra", "autres suivront")} si tu les installes, et sur leurs sites."),
            17f,
        ),
        top = 8,
    )
    add(text("Il regardera quel écran y est ouvert, comme pour Instagram. Tes messages restent libres, et rien ne quitte ton téléphone.", 17f), top = 6)
    fun answer(yes: Boolean) {
        engine.answerNewApps(yes)
        (context as? MainActivity)?.render()
    }
    add(button("Les limiter aussi", true) { answer(true) }, top = 16)
    add(button("Non merci", false) { answer(false) }, top = 10)
    add(text("Tu peux choisir appli par appli dans Réglages.", 16f, R.color.muted), top = 10)
}

/** L'accord d'avant ne parlait pas des onglets touchés : sans un oui, on fait comme avant. */
private fun Activity.seeTaps(sheet: Sheet, engine: Engine) = with(sheet) {
    add(title("Fermer plus vite ?", 30f), top = if (GuardService.running == null) 22 else 0)
    add(
        text(
            "S'il voit quel onglet tu touches, Scrouleau ferme les Reels avant même qu'ils s'affichent, et s'efface dès que tu vas à tes messages.",
            17f,
        ),
        top = 8,
    )
    add(text("Seulement dans les applis que tu limites. Il n'en garde rien, et rien ne quitte ton téléphone.", 17f), top = 6)
    fun answer(yes: Boolean) {
        engine.store.taps = if (yes) 1 else 2
        (context as? MainActivity)?.render()
    }
    add(button("D'accord", true) { answer(true) }, top = 16)
    add(button("Non merci", false) { answer(false) }, top = 10)
    add(text("Tu peux changer d'avis dans Réglages.", 16f, R.color.muted), top = 10)
}

/** Coché dans les réglages mais pas en marche. Juste après un démarrage, Android met quelques secondes. */
private fun Activity.crashed(sheet: Sheet) = with(sheet) {
    add(title("Le blocage ne répond pas", 30f))
    add(text("Il redémarre tout seul après une mise à jour. Si ce message reste, décoche puis recoche Scrouleau dans Accessibilité.", 17f), top = 8)
    add(button("Ouvrir Accessibilité", true) { openAccessibility() }, top = 16)
}

private fun Activity.setup(sheet: Sheet) = with(sheet) {
    add(title("Le blocage est éteint", 30f))
    add(text("Dans Accessibilité, ouvre Scrouleau (parfois rangé dans « Applis installées ») et active-le.", 17f), top = 8)
    add(button("Ouvrir Accessibilité", true) { openAccessibility() }, top = 16)
    add(
        text(
            "Android refuse l'accès ? Dans les infos de l'appli, touche les trois points en haut à droite, " +
                "puis « Autoriser les paramètres restreints », et réessaie.",
            16f, R.color.muted,
        ),
        top = 16,
    )
    add(
        link("Infos de l'appli") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        },
        width = WRAP_CONTENT,
    )
    val s = Engine.get(context).guard.settings
    add(title("Ce qui va changer"), top = 24)
    add(text("Un scroll, c'est passer à la vidéo suivante, ou un coup de pouce dans un fil.", 17f), top = 6)
    add(text("${s.scrollsPerDay} scrolls et ${s.minutesPerDay} min par jour. Après ${s.sessionMinutes} min d'affilée, ${s.breakMinutes} min de coupure.", 17f), top = 6)
    if (s.nightEnabled) add(text("Pas de scroll la nuit, de ${clock(s.nightStart)} à ${clock(s.nightEnd)}.", 17f), top = 6)
    add(text("Tes messages et les vidéos de tes potes passent toujours.", 17f), top = 6)
    add(link("Changer les limites") { (context as? MainActivity)?.openSettings() }, width = WRAP_CONTENT)
    if (s.lock) {
        add(text("Une fois allumé, l'éteindre demandera un effort. C'est fait exprès, et ça se règle dans Réglages.", 16f, R.color.muted), top = 4)
    }
}

private fun Sheet.remaining(engine: Engine, today: DayStats, top: Int) {
    val s = engine.guard.settings
    val left = (s.scrollsPerDay - today.quotaScrolls).coerceAtLeast(0)
    val minutesLeft = (s.minutesPerDay - (today.quotaMillis / 60_000).toInt()).coerceAtLeast(0)
    add(Counter(context, left, from = s.scrollsPerDay), top = top)
    add(context.title(if (left < 2) "scroll restant" else "scrolls restants", 30f), top = 2)
    add(context.text("sur ${s.scrollsPerDay} aujourd'hui, et encore $minutesLeft min", 17f), top = 6)
    add(Leaves(context, ratio(left, s.scrollsPerDay)), top = 14, height = context.dp(24))
    if (s.nightEnabled) add(context.text("Nuit fermée de ${clock(s.nightStart)} à ${clock(s.nightEnd)}", 17f), top = 12)
}

private fun LinearLayout.pauseBlock(engine: Engine, now: Long) {
    val guard = engine.guard
    if (guard.isPaused(now)) {
        val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(guard.pause!!.until))
        add(context.heading("En pause jusqu'à $until", R.drawable.st_tasse))
        add(context.text("Ça reprend aussi tout seul si tu quittes les applis plus de 2 minutes.", 17f), top = 6)
        add(
            context.button("Reprendre le blocage", true) {
                guard.stopPause()
                engine.save()
                (context as? MainActivity)?.render()
            },
            top = 16,
        )
    } else {
        val left = guard.pauseOffer(now).left
        val button = context.button("Mettre en pause", false) { context.startActivity(Intent(context, PauseActivity::class.java)) }
        button.setEnabledLook(left > 0)
        add(context.heading("Besoin d'une pause ?", R.drawable.st_tasse))
        add(button, top = 12)
        add(
            context.text(
                if (left > 0) "${plural(left, "pause restante", "pauses restantes")} aujourd'hui" else "Plus de pause aujourd'hui",
                16f,
            ),
            top = 10,
        )
    }
}
