package app.noscrool.ui

import android.app.Activity
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.Toast
import app.noscrool.BuildConfig
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.Settings
import app.noscrool.core.TargetApp
import app.noscrool.guard.Diagnostic
import app.noscrool.update.Updater

fun MainActivity.settingsPage(engine: Engine): View = column(20).apply {
    val s = engine.wanted
    fun change(new: Settings) {
        engine.request(new)
        render()
    }

    add(title("Limites"), top = 8)
    add(
        text(
            if (engine.store.pending != null) "Une partie de tes changements est plus souple : elle s'appliquera demain à 4 h."
            else "Plus strict : tout de suite. Plus souple : demain à 4 h, pour ne pas céder sur le moment.",
            15f, if (engine.store.pending != null) R.color.watch else R.color.muted,
        ),
        top = 6,
    )
    add(
        row().apply {
            listOf("Strict" to Settings.STRICT, "Conseillé" to Settings.RECOMMENDED, "Doux" to Settings.SOFT)
                .forEachIndexed { i, (name, preset) ->
                    val kept = preset.copy(
                        apps = s.apps, limitFeed = s.limitFeed, limitExplore = s.limitExplore,
                        nightEnabled = s.nightEnabled, nightStart = s.nightStart, nightEnd = s.nightEnd,
                    )
                    val b = button(name, primary = s == kept) { change(kept) }
                    b.setPadding(dp(4), dp(10), dp(4), dp(10))
                    b.isSelected = s == kept
                    add(b, top = if (i == 0) 0 else 8, width = 0, weight = 1f)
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

    add(title("Nuit"), top = 32)
    add(toggle("Bloquer le scroll la nuit", s.nightEnabled) { change(s.copy(nightEnabled = it)) }, top = 6)
    if (s.nightEnabled) {
        add(time("Début", s.nightStart) { change(s.copy(nightStart = it)) })
        add(time("Fin", s.nightEnd) { change(s.copy(nightEnd = it)) })
    }

    add(title("Applis"), top = 32)
    TargetApp.entries.forEach { app ->
        add(toggle(app.label, app in s.apps) { change(s.copy(apps = if (it) s.apps + app else s.apps - app)) }, top = 2)
    }
    if (TargetApp.INSTAGRAM in s.apps) {
        add(toggle("Fil d'accueil Instagram", s.limitFeed) { change(s.copy(limitFeed = it)) })
        add(toggle("Explorer Instagram", s.limitExplore) { change(s.copy(limitExplore = it)) })
    }

    add(title("Mises à jour"), top = 32)
    add(updates(), top = 6)

    add(title("Ça bloque mal ?"), top = 32)
    add(diagnostic(), top = 6)
}

private fun Activity.stepper(label: String, shown: String, value: Int, range: IntRange, step: Int, set: (Int) -> Unit): View =
    row().apply {
        minimumHeight = dp(56)
        add(text(label, 16f), width = 0, weight = 1f)
        fun round(sign: String, spoken: String, next: Int) = button(sign, false) { set(next) }.apply {
            contentDescription = "$label : $spoken"
            setPadding(0, 0, 0, 0)
            minHeight = dp(44)
            setEnabledLook(next != value)
        }
        // Les pas tombent sur des valeurs rondes, même si on part de 8 s ou d'un ancien réglage.
        add(round("−", "moins", (value - step).coerceIn(range)), width = dp(48), height = dp(44))
        add(
            text(shown, 16f, medium = true).apply { gravity = Gravity.CENTER; fontFeatureSettings = "tnum" },
            width = dp(70),
        )
        add(round("+", "plus", (value + step).coerceIn(range)), width = dp(48), height = dp(44))
    }

private fun Activity.toggle(label: String, on: Boolean, set: (Boolean) -> Unit): View = Switch(this).apply {
    text = label
    textSize = 16f
    setTextColor(getColor(R.color.ink))
    minHeight = dp(52)
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    thumbTintList = ColorStateList(states, intArrayOf(getColor(R.color.accent), getColor(R.color.muted)))
    trackTintList = ColorStateList(states, intArrayOf(getColor(R.color.accent), getColor(R.color.muted)))
    isChecked = on
    setOnCheckedChangeListener { _, checked -> set(checked) }
}

private fun Activity.time(label: String, value: Int, set: (Int) -> Unit): View = row().apply {
    minimumHeight = dp(56)
    add(text(label, 16f), width = 0, weight = 1f)
    val pick = button(clock(value), false) {
        TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, value / 60, value % 60, true).show()
    }
    pick.contentDescription = "$label : ${clock(value)}, modifier"
    pick.minHeight = dp(44)
    add(pick, width = LinearLayout.LayoutParams.WRAP_CONTENT, height = dp(46))
}

private fun MainActivity.updates(): View = column().apply {
    val status = text("Version ${BuildConfig.VERSION_NAME}. ${Updater.lastStatus(context)}", 15f, R.color.muted)
    add(status)
    if (!packageManager.canRequestPackageInstalls()) {
        add(
            text("Autorise NoScrool à installer des applis pour qu'il se mette à jour tout seul.", 15f, R.color.muted),
            top = 6,
        )
        add(
            button("Autoriser", true) {
                startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
                )
            },
            top = 12,
        )
    } else {
        add(
            button("Chercher une mise à jour", false) { v ->
                v.setEnabledLook(false)
                status.text = "Recherche en cours…"
                Updater.run(context) { result ->
                    runOnUiThread {
                        status.text = "Version ${BuildConfig.VERSION_NAME}. $result"
                        v.setEnabledLook(true)
                    }
                }
            },
            top = 12,
        )
    }
}

private fun MainActivity.diagnostic(): View = column().apply {
    val now = System.currentTimeMillis()
    add(
        text(
            when {
                Diagnostic.isRunning(now) -> "Enregistrement en cours (2 min). Va dans l'appli qui pose problème, ouvre le fil, une conversation et une vidéo envoyée par un pote, puis reviens ici."
                else -> "Si une appli change, la détection peut se tromper. Le diagnostic note les identifiants techniques des écrans pendant 2 min, pas tes messages."
            },
            15f, R.color.muted,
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
                    .setPrimaryClip(ClipData.newPlainText("Diagnostic NoScrool", Diagnostic.report()))
                Toast.makeText(context, "Copié. Colle-le à Claude pour corriger.", Toast.LENGTH_LONG).show()
            },
            top = 10,
        )
    }
}
