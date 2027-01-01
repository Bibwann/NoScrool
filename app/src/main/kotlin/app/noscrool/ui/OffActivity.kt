package app.noscrool.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.guard.GuardService

/**
 * Éteindre Scrouleau, volontairement pénible : vider le rouleau au doigt, puis recopier une phrase.
 * Assouplir les réglages ne demande que le rouleau.
 * Toujours faisable jusqu'au bout. Quitter l'écran remet tout à zéro.
 */
class OffActivity : Activity() {
    private val engine by lazy { Engine.get(this) }
    private val store get() = engine.store
    private val handler = Handler(Looper.getMainLooper())
    private val loosens by lazy { intent.getBooleanExtra(LOOSEN, false) }
    private val stay get() = if (loosens) "Laisser comme avant" else "Laisser Scrouleau allumé"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        unrollEverything()
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacksAndMessages(null)
        finish()
    }

    private fun words(): LinearLayout = column(24)

    private fun unrollEverything() {
        val times = if (loosens) store.loosenCount else store.offCount
        val meters = (METERS + EXTRA_METERS * times).coerceAtMost(MAX_METERS)
        val left = text("", 18f, R.color.on_wall)
        fun say(n: Int) {
            left.text = unbroken("Encore ${plural(n, "mètre")}. Si tu lâches, le chat rembobine.")
        }
        say(meters)
        val roll = PullRoll(this, meters) { n ->
            if (n == 0) handler.postDelayed(::unrolled, 700) else say(n)
        }
        val words = words().apply {
            setBackgroundColor(getColor(R.color.floor))
            add(title("Déroule tout", 42f, R.color.on_wall))
            add(left, top = 8)
            add(button(stay, true, wall = true) { finish() }, top = 20)
            val other = link("Je ne peux pas dérouler", wall = true) { waitInstead() }
            add(other, top = 4, width = WRAP_CONTENT).center()
        }
        setContentView(
            column().apply {
                setBackgroundColor(getColor(R.color.wall))
                add(roll, height = 0, weight = 1f)
                add(words)
            }.fitBars(words),
        )
    }

    /** Même effort sans le geste, pour qui ne peut pas glisser le doigt longtemps. */
    private fun waitInstead() {
        val count = Counter(this, WAIT_SECONDS).apply { setTextColor(getColor(R.color.on_wall)) }
        show(
            R.drawable.cat_sleep,
            words().apply {
                add(title("Alors attends", 42f, R.color.on_wall))
                add(count, top = 12)
                add(text("Garde cet écran ouvert jusqu'à zéro.", 18f, R.color.on_wall), top = 12)
                add(button(stay, true, wall = true) { finish() }, top = 20)
            },
        )
        fun tick(left: Int) {
            count.text = "$left"
            if (left > 0) handler.postDelayed({ tick(left - 1) }, 1_000) else unrolled()
        }
        tick(WAIT_SECONDS)
    }

    private fun unrolled() = if (loosens) loosen() else copySentence()

    private fun loosen() {
        engine.draft?.let {
            engine.request(it)
            store.loosenCount += 1
            Toast.makeText(this, "C'est noté. Ça s'appliquera demain à 4 h.", Toast.LENGTH_LONG).show()
        }
        finish()
    }

    private fun copySentence() {
        val off = button("Éteindre", false, wall = true) { turnOff() }.apply { setEnabledLook(false) }
        val field = HandWritten(this).apply {
            hint = "Recopie ici"
            textSize = 18f
            typeface = Voice.BODY.typeface(context)
            setTextColor(getColor(R.color.ink))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.paper))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            addTextChangedListener(
                object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                    override fun afterTextChanged(s: Editable) = off.setEnabledLook(same(s.toString(), SENTENCE))
                },
            )
        }
        show(
            R.drawable.cat_end,
            words().apply {
                add(title("Recopie ça", 42f, R.color.on_wall))
                add(text("« $SENTENCE »", 18f, R.color.on_wall), top = 8)
                add(field, top = 16)
                add(off, top = 10)
                add(button("Laisser Scrouleau allumé", true, wall = true) { finish() }, top = 10)
            },
        )
    }

    private fun turnOff() {
        store.offAt = engine.now()
        store.offCount += 1
        GuardService.running?.disableSelf()
        currentFocus?.clearFocus()
        show(
            R.drawable.cat_back,
            words().apply {
                add(title("C'est éteint", 42f, R.color.on_wall))
                add(
                    text("Le scroll est libre, et tu peux désinstaller l'appli normalement. Demain, je te proposerai de rallumer.", 18f, R.color.on_wall),
                    top = 8,
                )
                add(button("Fermer", true, wall = true) { finish() }, top = 20)
                val remove = link("Désinstaller", wall = true) {
                    startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")))
                }
                add(remove, top = 4, width = WRAP_CONTENT).center()
            },
        )
    }

    private fun show(picture: Int, words: LinearLayout) {
        handler.removeCallbacksAndMessages(null)
        setContentView(poster(picture, words).fitBars(words))
    }

    companion object {
        private const val METERS = 12
        private const val EXTRA_METERS = 4
        private const val MAX_METERS = 40
        private const val WAIT_SECONDS = 180
        private const val LOOSEN = "loosen"

        fun loosen(context: Context): Intent = Intent(context, OffActivity::class.java).putExtra(LOOSEN, true)

        const val SENTENCE = "Je coupe Scrouleau pour pouvoir scroller"

        fun same(typed: String, wanted: String): Boolean = typed.trim().trimEnd('.').equals(wanted, ignoreCase = true)
    }
}

/** Un champ où l'on ne peut pas coller. */
@SuppressLint("AppCompatCustomView")
private class HandWritten(context: Context) : EditText(context) {
    init {
        gravity = Gravity.CENTER_VERTICAL
    }

    override fun onTextContextMenuItem(id: Int): Boolean =
        if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) true else super.onTextContextMenuItem(id)
}
