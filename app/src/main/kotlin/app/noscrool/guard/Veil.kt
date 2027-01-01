package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.noscrool.R
import app.noscrool.core.BlockReason
import app.noscrool.core.Decision
import app.noscrool.core.TargetApp
import app.noscrool.ui.add
import app.noscrool.ui.button
import app.noscrool.ui.column
import app.noscrool.ui.link
import app.noscrool.ui.plural
import app.noscrool.ui.setEnabledLook
import app.noscrool.ui.text
import java.text.DateFormat
import java.util.Date

interface VeilActions {
    fun acceptGate()
    fun declineGate()
    fun goToMessages()
    fun goBack()
    fun leave()
    fun askPause()
}

data class VeilInfo(val app: TargetApp, val scrollsLeft: Int, val minutesLeft: Int, val pausesLeft: Int)

/** L'écran qui recouvre le scroll. Il laisse la barre d'onglets libre pour aller aux messages. */
class Veil(private val service: AccessibilityService, private val actions: VeilActions) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val audio = service.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setOnAudioFocusChangeListener {}
        .build()

    private var view: View? = null
    private var shown: Decision? = null
    private var bounds = 0 to 0

    val isVisible: Boolean get() = view != null

    fun show(decision: Decision, info: VeilInfo, top: Int, height: Int) {
        if (shown == decision && view != null) {
            if (bounds != top to height) {
                bounds = top to height
                windows.updateViewLayout(view, params(top, height))
            }
            return
        }
        hide()
        val content = content(service, decision, info, actions, handler)
        view = content
        shown = decision
        bounds = top to height
        windows.addView(content, params(top, height))
        // Coupe le son de la vidéo qui continue dessous.
        audio.requestAudioFocus(focus)
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        view?.let {
            windows.removeViewImmediate(it)
            audio.abandonAudioFocusRequest(focus)
        }
        view = null
        shown = null
    }

    private fun params(top: Int, height: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        height,
        0,
        top,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.OPAQUE,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        title = "NoScrool"
    }

    companion object {
        /** Séparé de la fenêtre pour pouvoir le tester et le photographier. */
        fun content(c: Context, decision: Decision, info: VeilInfo, actions: VeilActions, handler: Handler): View {
            val body = c.column(28).apply { gravity = Gravity.CENTER_VERTICAL }
            when (decision) {
                is Decision.Gate -> gate(c, body, decision, info, actions, handler)
                is Decision.Blocked -> blocked(c, body, decision, info, actions)
                else -> Unit
            }
            return FrameLayout(c).apply {
                setBackgroundColor(c.getColor(R.color.bg))
                isClickable = true
                addView(ScrollView(c).apply { isFillViewport = true; addView(body) })
            }
        }

        private fun gate(
            c: Context, body: LinearLayout, d: Decision.Gate, info: VeilInfo, actions: VeilActions, handler: Handler,
        ) {
            body.add(
                c.text(
                    if (d.afterFriend) "La vidéo de ton pote est finie" else "Tu veux vraiment scroller ?",
                    28f, medium = true,
                ),
            )
            body.add(
                c.text(
                    (if (d.afterFriend) "La suite compte dans ton quota. " else "") +
                        "Il te reste ${plural(info.scrollsLeft, "scroll")} et ${info.minutesLeft} min aujourd'hui.",
                    17f, R.color.muted,
                ),
                top = 10,
            )
            val no = if (d.afterFriend) c.button("Retour à la conversation", true) { actions.goBack() }
            else c.button("Non merci, je sors", true) { actions.declineGate() }
            body.add(no, top = 32)

            val go = c.button("", false) { actions.acceptGate() } as TextView
            body.add(go, top = 10)
            if (!d.afterFriend && info.app != TargetApp.YOUTUBE) {
                body.add(c.link("Aller à mes messages") { actions.goToMessages() }.centered(), top = 10)
            }

            fun count(left: Int) {
                go.text = if (left > 0) "Scroller (attends $left s)" else "Scroller"
                go.setEnabledLook(left == 0)
                if (left > 0) handler.postDelayed({ count(left - 1) }, 1_000)
            }
            count(d.seconds)
        }

        private fun blocked(c: Context, body: LinearLayout, d: Decision.Blocked, info: VeilInfo, actions: VeilActions) {
            val at = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(d.until))
            val (title, detail) = when (d.reason) {
                BlockReason.SCROLLS -> "Plus de scroll pour aujourd'hui" to "Tu as utilisé tous tes scrolls. Ça repart demain matin à $at."
                BlockReason.MINUTES -> "Plus de scroll pour aujourd'hui" to "Tu as utilisé tout ton temps. Ça repart demain matin à $at."
                BlockReason.NIGHT -> "C'est l'heure de dormir" to "Le scroll revient à $at. Tes messages restent ouverts."
                BlockReason.BREAK -> "Fais une coupure" to "Tu scrolles depuis un moment. Tu pourras reprendre à $at."
            }
            body.add(c.text(if (d.afterFriend) "La vidéo de ton pote est finie" else title, 28f, medium = true))
            body.add(c.text(if (d.afterFriend) "La suite, c'est du scroll. $detail" else detail, 17f, R.color.muted), top = 10)

            val primary = when {
                d.afterFriend -> c.button("Retour à la conversation", true) { actions.goBack() }
                info.app == TargetApp.YOUTUBE -> c.button("Retour à YouTube", true) { actions.goBack() }
                else -> c.button("Aller à mes messages", true) { actions.goToMessages() }
            }
            body.add(primary, top = 32)
            body.add(c.button("Quitter ${info.app.label}", false) { actions.leave() }, top = 10)
            if (info.pausesLeft > 0) {
                body.add(c.link("Demander une pause (${plural(info.pausesLeft, "restante")})") { actions.askPause() }.centered(), top = 10)
            }
        }

        private fun TextView.centered() = apply { gravity = Gravity.CENTER }
    }
}
