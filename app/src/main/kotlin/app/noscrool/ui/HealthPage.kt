package app.noscrool.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.HealthReport
import app.noscrool.core.Insight
import app.noscrool.core.Source

fun Activity.healthPage(engine: Engine): Sheet = Sheet(this).apply {
    add(heading("Ton bilan", R.drawable.st_coeur, 40f))
    HealthReport.of(engine.store.history(engine.day())).forEachIndexed { i, it -> add(insight(it), top = if (i == 0) 18 else 30) }
    perforation()

    add(heading("Ce que disent les études", R.drawable.st_livre), top = 22)
    add(
        text(
            "Pas de limite officielle pour les adultes. Seuls les 30 min et l'attente viennent d'études.",
            16f, R.color.muted,
        ),
        top = 8,
    )
    Source.entries.forEach { add(source(it), top = 24) }
    perforation()

    add(
        text(
            "Pas un avis médical. Sommeil, moral ou contrôle en baisse : vois un médecin. Addictions : CSAPA, ou CJC (12-25 ans, gratuit).",
            16f, R.color.muted,
        ),
        top = 20,
    )
    fun call(label: String, number: String) = link(label) {
        runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
    }
    add(call("Drogues info service : 0 800 23 13 13", "0800231313"), width = WRAP_CONTENT, top = 10)
    add(call("Idées noires : 3114, jour et nuit", "3114"), width = WRAP_CONTENT)
}

private fun Activity.insight(i: Insight): View = column().apply {
    verdict(i.level)?.let { add(it) }
    add(subtitle(i.title), top = 8)
    add(text(i.detail, 17f), top = 5)
}

private fun Activity.source(s: Source): View = column().apply {
    add(subtitle(s.title))
    add(text(s.evidence.label, 16f, R.color.muted), top = 2)
    val more = column().apply {
        visibility = View.GONE
        add(text(s.finding, 17f), top = 6)
        add(text("Limites", voice = Voice.STRONG), top = 10)
        add(text(s.limits, color = R.color.muted), top = 2)
        add(text("Dans l'appli", voice = Voice.STRONG), top = 10)
        add(text(s.inApp, color = R.color.muted), top = 2)
        add(link("Lire la source") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) } }, width = WRAP_CONTENT)
    }
    add(more)
    val toggle = link("Détails") { v ->
        more.visibility = View.VISIBLE
        v.visibility = View.GONE
    }
    add(toggle, width = WRAP_CONTENT)
}
