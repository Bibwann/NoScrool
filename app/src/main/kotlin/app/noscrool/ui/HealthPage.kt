package app.noscrool.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.HealthReport
import app.noscrool.core.Insight
import app.noscrool.core.Source

fun Activity.healthPage(engine: Engine): View = column(20).apply {
    add(title("Ton bilan"), top = 8)
    HealthReport.of(engine.store.history(engine.day())).forEach { add(insight(it), top = 12) }

    add(title("Ce que disent les études"), top = 36)
    add(
        text(
            "Aucune autorité de santé ne fixe un nombre de scrolls ou de minutes pour les adultes. " +
                "Les réglages de l'appli partent des études ci-dessous, pas d'un seuil médical.",
            15f, R.color.muted,
        ),
        top = 8,
    )
    Source.entries.forEach { add(source(it), top = 12) }

    add(
        text(
            "L'appli ne remplace pas un avis médical. Si tu dors mal, si ton moral baisse ou si tu n'arrives pas à " +
                "t'arrêter malgré toi, parles-en à un médecin. En France, entre 12 et 25 ans, les Consultations jeunes " +
                "consommateurs reçoivent gratuitement, y compris pour les écrans.",
            14f, R.color.muted,
        ),
        top = 24,
    )
}

private fun Activity.insight(i: Insight): View = card().apply {
    i.level.label?.let { add(text(it, 13f, i.level.color, medium = true)) }
    add(text(i.title, 18f, medium = true), top = 2)
    add(text(i.detail, 15f, R.color.muted), top = 4)
}

private fun Activity.source(s: Source): View = card(linkLast = true).apply {
    add(text(s.title, 17f, medium = true))
    add(text(s.evidence.label, 13f, R.color.accent, medium = true), top = 2)
    val more = column().apply {
        visibility = View.GONE
        add(text("Limites", 14f, medium = true), top = 12)
        add(text(s.limits, 15f, R.color.muted), top = 2)
        add(text("Dans l'appli", 14f, medium = true), top = 12)
        add(text(s.inApp, 15f, R.color.muted), top = 2)
        add(link("Lire la source") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) } }, top = 4)
    }
    add(text(s.finding, 15f, R.color.muted), top = 8)
    add(more)
    val toggle = link("Limites et source") { v ->
        more.visibility = View.VISIBLE
        v.visibility = View.GONE
    }
    add(toggle)
}
