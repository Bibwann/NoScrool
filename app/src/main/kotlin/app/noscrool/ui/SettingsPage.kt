package app.noscrool.ui

import android.app.Activity
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import app.noscrool.BuildConfig
import app.noscrool.Edition
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.Settings
import app.noscrool.core.TargetApp
import app.noscrool.guard.Diagnostic
import app.noscrool.guard.GuardService
import app.noscrool.installedApps

fun MainActivity.settingsPage(engine: Engine): Sheet = Sheet(this).apply {
    val s = engine.draft ?: engine.wanted
    fun change(new: Settings) {
        if (engine.asksEffort(new)) engine.draft = new else engine.request(new)
        render()
    }

    val admin = Edition.admin(this@settingsPage, engine, ::render)
    if (admin != null) {
        add(admin)
        perforation()
    }

    val missing = rights().any { it.isNeeded && !it.isGiven }
    if (missing) {
        rightsList(this, first = admin == null)
        perforation()
    }
    val second = missing || admin != null
    add(heading("Limites", R.drawable.st_rouleau, if (second) 25f else 40f), top = if (second) 22 else 0)
    add(
        text(
            if (engine.store.pending != null) "Une partie de tes changements est plus souple : elle s'appliquera demain à 4 h."
            else if (engine.guard.settings.lock) "Plus strict : tout de suite. Plus souple : il faut dérouler un rouleau, et ça s'applique demain à 4 h."
            else "Plus strict : tout de suite. Plus souple : demain à 4 h, pour ne pas céder sur le moment.",
            17f, voice = if (engine.store.pending != null) Voice.STRONG else Voice.BODY,
        ),
        top = 6,
    )
    add(
        // Côte à côte, les mots se couperaient en grand texte.
        (if (bigText()) column() else row()).apply {
            val side = !bigText()
            listOf(
                Triple("Strict", Settings.STRICT, R.drawable.cat_face_watch),
                Triple("Conseillé", Settings.RECOMMENDED, R.drawable.cat_face_calm),
                Triple("Doux", Settings.SOFT, R.drawable.cat_face_good),
            )
                .forEachIndexed { i, (name, preset, face) ->
                    val kept = preset.copy(
                        apps = s.apps, limitFeed = s.limitFeed, hideFeedReels = s.hideFeedReels, limitExplore = s.limitExplore, limitWeb = s.limitWeb, counter = s.counter, lock = s.lock,
                        nightEnabled = s.nightEnabled, nightStart = s.nightStart, nightEnd = s.nightEnd,
                    )
                    val b = choice(name, face, s == kept) { change(kept) }
                    b.setPadding(dp(4), dp(10), dp(4), dp(10))
                    if (side) add(b, top = if (i == 0) 0 else 8, width = 0, weight = 1f) else add(b, top = if (i == 0) 0 else 8)
                }
        },
        top = 14,
    )
    add(stepper("Scrolls par jour", "${s.scrollsPerDay}", s.scrollsPerDay, 0..300, 10) { change(s.copy(scrollsPerDay = it)) }, top = 16)
    add(stepper("Temps par jour", "${s.minutesPerDay} min", s.minutesPerDay, 0..120, 5) { change(s.copy(minutesPerDay = it)) })
    add(stepper("Coupure après", "${s.sessionMinutes} min", s.sessionMinutes, 5..60, 5) { change(s.copy(sessionMinutes = it)) })
    add(stepper("Durée de la coupure", "${s.breakMinutes} min", s.breakMinutes, 5..60, 5) { change(s.copy(breakMinutes = it)) })
    add(stepper("Attente avant de scroller", "${s.gateSeconds} s", s.gateSeconds, 0..60, 1) { change(s.copy(gateSeconds = it)) })
    add(stepper("Pauses par jour", "${s.pausesPerDay}", s.pausesPerDay, 0..10, 1) { change(s.copy(pausesPerDay = it)) })

    band(R.color.night) {
        add(
            row().apply {
                add(title("Nuit", color = R.color.on_wall), width = 0, weight = 1f)
                add(Sticker(context, if (s.nightEnabled) R.drawable.cat_face_good else R.drawable.cat_face_high), top = 12, width = dp(75), height = dp(64))
            },
        )
        add(toggle("Bloquer le scroll la nuit", s.nightEnabled, dark = true) { change(s.copy(nightEnabled = it)) }, top = 2)
        if (s.nightEnabled) {
            add(time("Début", s.nightStart) { change(s.copy(nightStart = it)) })
            add(time("Fin", s.nightEnd) { change(s.copy(nightEnd = it)) })
        }
    }

    add(heading("Applis", R.drawable.st_telephone), top = 22)
    val here = installedApps()
    // Les absentes comptent quand même : leur site s'ouvre dans le navigateur.
    val (shown, others) = TargetApp.entries.partition { allApps || it in here || it.ordinal < TargetApp.FIRST }
    shown.forEach { app ->
        add(toggle(app.label, app in s.apps) { change(s.copy(apps = if (it) s.apps + app else s.apps - app)) }, top = 2)
        if (app == TargetApp.INSTAGRAM && app in s.apps) {
            add(toggle("Cacher les Reels du fil Instagram", s.hideFeedReels) { change(s.copy(hideFeedReels = it)) })
            add(toggle("Limiter tout le fil Instagram", s.limitFeed) { change(s.copy(limitFeed = it)) })
            add(toggle("Explorer Instagram", s.limitExplore) { change(s.copy(limitExplore = it)) })
        }
    }
    if (others.isNotEmpty()) {
        add(
            link("Voir les ${others.size} autres") {
                allApps = true
                render()
            },
            width = LinearLayout.LayoutParams.WRAP_CONTENT,
        )
    }
    add(toggle("Leurs sites dans le navigateur", s.limitWeb) { change(s.copy(limitWeb = it)) })
    add(toggle("Afficher ce qu'il reste pendant le scroll", s.counter) { change(s.copy(counter = it)) })
    add(toggle("Fermer dès que je touche un onglet", engine.store.taps == 1) { engine.store.taps = if (it) 1 else 2 })

    Edition.updates(this@settingsPage)?.let {
        perforation()
        add(heading("Mises à jour", R.drawable.st_colis), top = 22)
        add(it, top = 6)
    }

    perforation()
    add(heading("Ça bloque mal ?", R.drawable.st_loupe), top = 22)
    add(diagnostic(), top = 6)

    if (!missing) {
        perforation()
        rightsList(this, first = false)
    }

    perforation()
    add(heading("Éteindre Scrouleau", R.drawable.st_prise), top = 22)
    add(toggle("Rendre l'arrêt pénible", s.lock) { change(s.copy(lock = it)) }, top = 6)
    add(
        text(
            if (s.lock) "Pour assouplir une limite, il faut vider un rouleau au doigt. Pour éteindre, il faut aussi recopier une phrase. ${if (Edition.GUARDS_SETTINGS) "Pareil si tu passes par les réglages d'Android. " else ""}Chaque fois, le rouleau s'allonge."
            else "Un simple bouton suffit, ici ou dans les réglages d'Android.",
            17f,
        ),
        top = 2,
    )
    add(
        button("Éteindre", false) {
            if (engine.guard.settings.lock) startActivity(Intent(context, OffActivity::class.java))
            else {
                engine.store.offAt = engine.now()
                GuardService.running?.disableSelf()
                window.decorView.postDelayed({ render() }, 500)
            }
        }.apply { setEnabledLook(GuardService.isEnabled(context)) },
        top = 14,
    )

    perforation()
    add(heading("À propos", R.drawable.st_patte), top = 22)
    val about = add(
        text(
            "Version ${BuildConfig.VERSION_NAME}. Scrouleau est un logiciel libre, gratuit et sans pub. Il n'est lié à aucune des applis qu'il limite. Ce n'est pas un dispositif médical.",
            17f,
        ),
        top = 6,
    )
    Edition.hideAdminBehind(about, engine, ::render)
    LegalActivity.Page.entries.forEachIndexed { i, page ->
        add(link(page.label) { startActivity(LegalActivity.open(context, page)) }, top = if (i == 0) 6 else 0, width = LinearLayout.LayoutParams.WRAP_CONTENT)
    }
    add(
        link("Code source") { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${BuildConfig.REPO}"))) },
        width = LinearLayout.LayoutParams.WRAP_CONTENT,
    )
}

private fun Activity.bigText() = resources.configuration.fontScale > 1.15f

private fun Activity.stepper(label: String, shown: String, value: Int, range: IntRange, step: Int, set: (Int) -> Unit): View =
    row().apply {
        setPadding(0, dp(5), 0, dp(5))
        add(text(label, 17f), width = 0, weight = 1f)
        fun round(sign: String, spoken: String, next: Int) = button(sign, false) { set(next) }.apply {
            contentDescription = "$label : $spoken"
            setPadding(0, 0, 0, 0)
            minHeight = dp(48)
            setEnabledLook(next != value)
        }
        add(round("−", "moins", (value - step).coerceIn(range)), width = dp(56), height = dp(48))
        add(
            text(shown, 17f, voice = Voice.STRONG).apply { gravity = Gravity.CENTER; fontFeatureSettings = "tnum" },
            width = dp(80 * resources.configuration.fontScale),
        )
        add(round("+", "plus", (value + step).coerceIn(range)), width = dp(56), height = dp(48))
    }

private fun Activity.toggle(label: String, on: Boolean, dark: Boolean = false, set: (Boolean) -> Unit): View = FlatSwitch(this, dark).apply {
    text = unbroken(label)
    textSize = 17f
    typeface = Voice.BODY.typeface(context)
    setTextColor(getColor(if (dark) R.color.on_wall else R.color.ink))
    minHeight = dp(52)
    isChecked = on
    setOnCheckedChangeListener { _, checked -> set(checked) }
}

private fun Activity.time(label: String, value: Int, set: (Int) -> Unit): View = row().apply {
    minimumHeight = dp(56)
    add(text(label, 17f, R.color.on_wall), width = 0, weight = 1f)
    val pick = button(clock(value), false, wall = true) {
        TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, value / 60, value % 60, true).show()
    }
    pick.contentDescription = "$label : ${clock(value)}, modifier"
    pick.minHeight = dp(48)
    add(pick, width = LinearLayout.LayoutParams.WRAP_CONTENT)
}

private fun MainActivity.diagnostic(): View = column().apply {
    val now = System.currentTimeMillis()
    add(
        text(
            when {
                Diagnostic.isRunning(now) -> "Enregistrement en cours (2 min). Va dans l'appli qui pose problème, ouvre le fil, une conversation et une vidéo envoyée par un pote, puis reviens ici."
                else -> "Si une appli change, la détection peut se tromper. Le diagnostic note les identifiants techniques des écrans pendant 2 min, pas tes messages."
            },
            17f,
        ),
    )
    add(
        button("Lancer le diagnostic", false) {
            Diagnostic.start(System.currentTimeMillis())
            render()
        },
        top = 12,
    )
    if (!Diagnostic.isEmpty) {
        add(
            button("Copier le résultat", true) {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Diagnostic Scrouleau", Diagnostic.report()))
                Toast.makeText(context, "Copié.", Toast.LENGTH_LONG).show()
            },
            top = 10,
        )
    }
}
