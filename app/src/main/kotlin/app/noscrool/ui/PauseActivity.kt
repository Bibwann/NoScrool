package app.noscrool.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.PauseReason

/** Une pause se demande : une raison, une durée, et une attente qui s'allonge à chaque fois. */
class PauseActivity : Activity() {
    private val engine by lazy { Engine.get(this) }
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        askReason()
    }

    /** Sortir pendant l'attente la remet à zéro. */
    override fun onStop() {
        super.onStop()
        handler.removeCallbacksAndMessages(null)
        finish()
    }

    private fun step(picture: Int, title: String, vararg views: Pair<View, Int>) {
        handler.removeCallbacksAndMessages(null)
        val words = column(24).apply {
            add(title(title, 42f, R.color.on_wall))
            views.forEach { (v, top) -> add(v, top) }
        }
        setContentView(poster(picture, words).fitBars(words))
    }

    private fun say(value: String) = text(value, 18f, R.color.on_wall)

    private fun askReason() {
        if (!engine.guard.pauseOffer(now()).available) {
            return step(
                R.drawable.cat_end, "Plus de pause aujourd'hui",
                say("Tes messages et les vidéos de tes potes restent ouverts.") to 10,
                button("Fermer", true, wall = true) { finish() } to 22,
            )
        }
        val reasons = PauseReason.entries.mapIndexed { i, reason ->
            button(reason.label, false, wall = true) { answer(reason) } to if (i == 0) 20 else 10
        }
        step(R.drawable.cat_pull, "Pourquoi une pause ?", *reasons.toTypedArray(), cancel() to 4)
    }

    private fun answer(reason: PauseReason) = when (reason) {
        PauseReason.FRIEND -> step(
            R.drawable.cat_gift, "Pas besoin de pause",
            say("Ouvre la vidéo depuis la conversation : elle passe toujours, même quota épuisé et même la nuit.") to 10,
            button(if (intent.hasExtra(RETURN_TO)) "OK, j'y vais" else "Compris", true, wall = true) { back() } to 22,
            button("Ça ne marche pas, pause quand même", false, wall = true) { askDuration() } to 10,
        )

        PauseReason.BORED -> step(
            R.drawable.cat_back, "Si tu essayais autre chose ?",
            say("${IDEAS.random()} L'envie de scroller passe souvent en quelques minutes.") to 10,
            button("OK, je laisse tomber", true, wall = true) { finish() } to 22,
            button("Pause quand même", false, wall = true) { askDuration() } to 10,
        )

        PauseReason.SEARCH, PauseReason.OTHER -> askDuration()
    }

    private fun askDuration() {
        val offer = engine.guard.pauseOffer(now())
        val choices = offer.durations.mapIndexed { i, minutes ->
            button("$minutes min", false, wall = true) { waitThenStart(minutes, offer.waitSeconds) } to if (i == 0) 20 else 10
        }
        step(
            R.drawable.cat_back, "Combien de temps ?",
            say("Le blocage reprend tout seul à la fin, ou si tu quittes les applis plus de 2 minutes.") to 10,
            *choices.toTypedArray(),
            cancel() to 4,
        )
    }

    private fun waitThenStart(minutes: Int, seconds: Int) {
        val count = Counter(this, seconds).apply { setTextColor(getColor(R.color.on_wall)) }
        step(
            R.drawable.cat_sleep, "Respire un coup",
            count to 12,
            say("La pause de $minutes min commence juste après. Chaque pause du jour fait attendre plus longtemps.") to 12,
            button("Finalement non", true, wall = true) { finish() } to 22,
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

    private fun cancel() = link("Annuler", wall = true) { finish() }.apply { gravity = Gravity.CENTER }

    private fun back() {
        intent.getStringExtra(RETURN_TO)?.let(packageManager::getLaunchIntentForPackage)?.let(::startActivity)
        finish()
    }

    private fun now() = engine.now()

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
