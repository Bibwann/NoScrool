package app.noscrool.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.PauseReason

/** Une pause se demande : une raison, une durée, et une attente qui s'allonge à chaque fois. */
class PauseActivity : Activity() {
    private val engine by lazy { Engine.get(this) }
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var body: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        body = column(28).apply { gravity = Gravity.CENTER_VERTICAL }
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(body) })
        askReason()
    }

    /** Sortir pendant l'attente la remet à zéro. */
    override fun onStop() {
        super.onStop()
        handler.removeCallbacksAndMessages(null)
        finish()
    }

    private fun step(vararg views: Pair<View, Int>) {
        handler.removeCallbacksAndMessages(null)
        body.removeAllViews()
        views.forEach { (v, top) -> body.add(v, top) }
    }

    private fun heading(value: String) = text(value, 28f, medium = true).apply { isAccessibilityHeading = true }

    private fun askReason() {
        if (!engine.guard.pauseOffer(now()).available) {
            return step(
                heading("Plus de pause aujourd'hui") to 0,
                text("Tes messages et les vidéos de tes potes restent ouverts.", 17f, R.color.muted) to 10,
                button("Fermer", true) { finish() } to 32,
            )
        }
        val reasons = PauseReason.entries.mapIndexed { i, reason ->
            button(reason.label, false) { answer(reason) } to if (i == 0) 28 else 10
        }
        step(heading("Pourquoi une pause ?") to 0, *reasons.toTypedArray(), cancel() to 14)
    }

    private fun answer(reason: PauseReason) = when (reason) {
        PauseReason.FRIEND -> step(
            heading("Pas besoin de pause") to 0,
            text(
                "Ouvre la vidéo depuis la conversation : elle passe toujours, même quota épuisé et même la nuit.",
                17f, R.color.muted,
            ) to 10,
            button("OK, j'y vais", true) { back() } to 32,
            button("Ça ne marche pas, pause quand même", false) { askDuration() } to 10,
        )

        PauseReason.BORED -> step(
            heading("Si tu essayais autre chose ?") to 0,
            text("${IDEAS.random()} L'envie de scroller passe souvent en quelques minutes.", 17f, R.color.muted) to 10,
            button("OK, je laisse tomber", true) { finish() } to 32,
            button("Pause quand même", false) { askDuration() } to 10,
        )

        PauseReason.SEARCH, PauseReason.OTHER -> askDuration()
    }

    private fun askDuration() {
        val offer = engine.guard.pauseOffer(now())
        val choices = offer.durations.mapIndexed { i, minutes ->
            button("$minutes min", false) { waitThenStart(minutes, offer.waitSeconds) } to if (i == 0) 28 else 10
        }
        step(
            heading("Combien de temps ?") to 0,
            text("Le blocage reprend tout seul à la fin, ou si tu quittes les applis plus de 2 minutes.", 17f, R.color.muted) to 10,
            *choices.toTypedArray(),
            cancel() to 14,
        )
    }

    private fun waitThenStart(minutes: Int, seconds: Int) {
        val count = text("$seconds", 88f).apply { fontFeatureSettings = "tnum" }
        step(
            heading("Respire un coup") to 0,
            count to 16,
            text("La pause de $minutes min commence juste après. Chaque pause du jour fait attendre plus longtemps.", 17f, R.color.muted) to 8,
            button("Finalement non", true) { finish() } to 32,
        )
        fun tick(left: Int) {
            count.text = "$left"
            if (left > 0) handler.postDelayed({ tick(left - 1) }, 1_000)
            else if (engine.guard.startPause(now(), minutes)) {
                engine.save()
                back()
            } else finish()
        }
        tick(seconds)
    }

    private fun cancel() = link("Annuler") { finish() }.apply { gravity = Gravity.CENTER }

    private fun back() {
        intent.getStringExtra(RETURN_TO)?.let(packageManager::getLaunchIntentForPackage)?.let(::startActivity)
        finish()
    }

    private fun now() = System.currentTimeMillis()

    companion object {
        const val RETURN_TO = "returnTo"
        private val IDEAS = listOf(
            "Fais dix pompes ou marche deux minutes.",
            "Bois un grand verre d'eau.",
            "Envoie un message à un pote pour de vrai.",
            "Sors prendre l'air cinq minutes.",
            "Mets une musique et ne fais rien d'autre.",
        )
    }
}
