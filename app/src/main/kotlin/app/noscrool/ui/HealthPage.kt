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
            "Aucune autorité de santé ne fixe un nombre de scrolls ou de minutes pour les adultes. " +
                "Dans l'appli, seuls les 30 min par jour et le principe de l'attente viennent d'études. " +
                "Le reste (60 scrolls, coupures, pauses, heures de nuit) est un choix pratique, à adapter.",
            16f, R.color.muted,
        ),
        top = 8,
    )
    Source.entries.forEach { add(source(it), top = 24) }
    perforation()

    add(
        text(
            "L'appli ne remplace pas un avis médical. Si tu dors mal, si ton moral baisse ou si tu n'arrives pas à " +
                "t'arrêter malgré toi, parles-en à un médecin. À tout âge, un CSAPA (centre d'addictologie) suit aussi " +
                "les addictions sans produit. Entre 12 et 25 ans, les Consultations jeunes consommateurs sont gratuites.",
            16f, R.color.muted,
        ),
        top = 20,
    )
    fun call(label: String, number: String) = link(label) {
        runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
    }
    add(text("Drogues info service t'oriente vers quelqu'un près de chez toi, gratuitement, de 8 h à 2 h.", 16f, R.color.muted), top = 14)
    add(call("Appeler le 0 800 23 13 13", "0800231313"), width = WRAP_CONTENT)
    add(text("Idées noires, pour toi ou un proche : le 3114 répond jour et nuit, gratuitement.", 16f, R.color.muted), top = 6)
    add(call("Appeler le 3114", "3114"), width = WRAP_CONTENT)
}

private fun Activity.insight(i: Insight): View = column().apply {
    verdict(i.level)?.let { add(it) }
    add(subtitle(i.title), top = 8)
    add(text(i.detail, 17f), top = 5)
}

private fun Activity.source(s: Source): View = column().apply {
    add(subtitle(s.title))
    add(text(s.evidence.label, 16f, R.color.muted), top = 2)
    add(text(s.finding, 17f), top = 6)
    val more = column().apply {
        visibility = View.GONE
        add(text("Limites", voice = Voice.STRONG), top = 10)
        add(text(s.limits, color = R.color.muted), top = 2)
        add(text("Dans l'appli", voice = Voice.STRONG), top = 10)
        add(text(s.inApp, color = R.color.muted), top = 2)
        add(link("Lire la source") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) } }, width = WRAP_CONTENT)
    }
    add(more)
    val toggle = link("Limites et source") { v ->
        more.visibility = View.VISIBLE
        v.visibility = View.GONE
    }
    add(toggle, width = WRAP_CONTENT)
}
