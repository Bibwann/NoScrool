package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.noscrool.R
import app.noscrool.core.BlockReason
import app.noscrool.core.Decision
import app.noscrool.core.TargetApp
import app.noscrool.ui.CatHead
import app.noscrool.ui.add
import app.noscrool.ui.button
import app.noscrool.ui.center
import app.noscrool.ui.column
import app.noscrool.ui.dp
import app.noscrool.ui.link
import app.noscrool.ui.plural
import app.noscrool.ui.poster
import app.noscrool.ui.setEnabledLook
import app.noscrool.ui.text
import app.noscrool.ui.title
import app.noscrool.ui.unbroken
import java.text.DateFormat
import java.util.Date

interface VeilActions {
    fun acceptGate()
    fun goToMessages()
    fun goBack()
    fun leave()
    fun askPause()
    fun turnOff()
}

data class VeilInfo(
    val app: TargetApp,
    val scrolls: Int,
    val scrollsMax: Int,
    val minutes: Int,
    val minutesMax: Int,
    val pausesLeft: Int,
    /** On sait mener à ses messages depuis l'écran de blocage. */
    val inbox: Boolean = true,
) {
    val scrollsLeft get() = (scrollsMax - scrolls).coerceAtLeast(0)
    val minutesLeft get() = (minutesMax - minutes).coerceAtLeast(0)
}

/** L'écran qui recouvre le scroll. Il laisse la barre d'onglets libre pour aller aux messages. */
class Veil(private val service: AccessibilityService, private val actions: VeilActions) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val audio = service.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setOnAudioFocusChangeListener {}
        .build()

    /** Une seule fenêtre, dont on change le contenu : la refaire laisserait passer le doigt un instant. */
    private var frame: FrameLayout? = null
    private var shown: Any? = null
    private var place = Rect()
    private var silenced = false
    private var muted = false

    val isVisible: Boolean get() = frame != null

    fun show(decision: Decision, info: VeilInfo, place: Rect) =
        show(decision, place) { content(service, decision, info, actions, handler) }

    fun showOffSwitch(place: Rect) = show(OFF_SWITCH, place) { offSwitch(service, actions) }

    /** Une appli s'ouvre : on ferme tout de suite, et on dira pourquoi quand on saura ce qu'elle affiche. */
    fun curtain() = show(CURTAIN, wholeScreen()) { curtain(service) }

    private fun wholeScreen(): Rect =
        if (Build.VERSION.SDK_INT >= 30) Rect(windows.maximumWindowMetrics.bounds)
        else @Suppress("DEPRECATION") Point().also(windows.defaultDisplay::getRealSize).let { Rect(0, 0, it.x, it.y) }

    private fun show(what: Any, place: Rect, make: () -> View) {
        val old = frame
        if (old != null && this.place != place) windows.updateViewLayout(old, params(place))
        this.place = Rect(place)
        if (old != null && shown == what) return
        handler.removeCallbacksAndMessages(null)
        shown = what
        fun fill(frame: FrameLayout) {
            frame.removeAllViews()
            frame.addView(make(), MATCH_PARENT, MATCH_PARENT)
        }
        if (old != null) fill(old)
        else {
            // Un mur vide arrive plus vite qu'un écran complet, et il arrête déjà le doigt.
            val new = FrameLayout(service).apply { setBackgroundColor(service.getColor(R.color.wall)) }
            frame = new
            windows.addView(new, params(place))
            handler.post { fill(new) }
        }
        if (what is Decision) silence() else unsilence()
    }

    /** Coupe le son de la vidéo qui continue dessous. */
    private fun silence() {
        if (silenced) return
        silenced = true
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED && !audio.isStreamMute(AudioManager.STREAM_MUSIC)) {
            // Les Android récents refusent cette demande à une appli sans fenêtre à elle : on coupe le volume.
            runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0) }
            muted = true
        }
    }

    private fun unsilence() {
        if (!silenced) return
        silenced = false
        audio.abandonAudioFocusRequest(focus)
        if (muted) runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
        muted = false
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        frame?.let(windows::removeViewImmediate)
        unsilence()
        frame = null
        shown = null
    }

    private fun params(place: Rect) = WindowManager.LayoutParams(
        place.width(),
        place.height(),
        place.left,
        place.top,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.OPAQUE,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        title = "Scrouleau"
    }

    companion object {
        private const val OFF_SWITCH = "off"
        private const val CURTAIN = "curtain"

        /** Le chat attend que l'appli se montre. Le sol arrive avec le texte. */
        fun curtain(c: Context): View = object : View(c) {
            private val cat = CatHead(this)

            override fun onDraw(canvas: Canvas) {
                val size = context.dp(150)
                cat.draw(canvas, (width - size) / 2f, height * 0.4f, size)
            }
        }.apply {
            setBackgroundColor(c.getColor(R.color.wall))
            isClickable = true
        }

        /** Par-dessus la page d'Android qui éteint ou désinstalle l'appli. */
        fun offSwitch(c: Context, actions: VeilActions): View {
            val words = c.column(24)
            words.say("Tu veux éteindre Scrouleau ?", "Tu as demandé que ce soit pénible. Une pause suffit souvent, et elle s'arrête toute seule.")
            words.add(c.button("Laisser Scrouleau allumé", true, wall = true) { actions.leave() }, top = 22)
            words.add(c.button("Faire une pause", false, wall = true) { actions.askPause() }, top = 10)
            words.add(c.link("L'éteindre quand même", wall = true) { actions.turnOff() }, top = 4, width = WRAP_CONTENT).center()
            return c.poster(R.drawable.cat_back, words).apply { isClickable = true }
        }

        /** Séparé de la fenêtre pour pouvoir le tester et le photographier. */
        fun content(service: Context, decision: Decision, info: VeilInfo, actions: VeilActions, handler: Handler): View {
            val night = decision is Decision.Blocked && decision.reason == BlockReason.NIGHT
            val c = if (night) dark(service) else service
            val words = c.column(24)
            val picture = when (decision) {
                is Decision.Gate -> gate(c, words, decision, info, actions, handler)
                is Decision.Blocked -> blocked(c, words, decision, info, actions)
                else -> R.drawable.cat_end
            }
            return c.poster(picture, words).apply { isClickable = true }
        }

        /** La nuit, toujours la version sombre, même si le téléphone est en clair. */
        private fun dark(c: Context): Context = c.createConfigurationContext(
            Configuration(c.resources.configuration).apply {
                uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or Configuration.UI_MODE_NIGHT_YES
            },
        )

        private fun gate(
            c: Context, words: LinearLayout, d: Decision.Gate, info: VeilInfo, actions: VeilActions, handler: Handler,
        ): Int {
            val left = "Il te reste ${plural(info.scrollsLeft, "scroll")} et ${info.minutesLeft} min aujourd'hui."
            words.say(
                if (d.afterFriend) info.app.gift() else "Tu veux scroller ?",
                if (d.afterFriend) "La suite, c'est du scroll. $left" else left,
            )
            words.add(
                if (d.afterFriend) c.button("Retour à la conversation", true, wall = true) { actions.goBack() }
                else c.button("Non merci, je sors", true, wall = true) { actions.leave() },
                top = 22,
            )
            val go = words.add(c.button("", false, wall = true) { actions.acceptGate() }, top = 10)
            if (!d.afterFriend && !info.app.isMostlyFree && info.inbox) {
                words.add(c.link("Aller à mes messages", wall = true) { actions.goToMessages() }, top = 4, width = WRAP_CONTENT).center()
            }

            fun tick(seconds: Int) {
                // Un lecteur d'écran annonce la fin de l'attente, pas chaque seconde.
                if (seconds == 0) go.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                go.text = unbroken(if (seconds > 0) "Scroller (attends $seconds s)" else "Scroller")
                go.setEnabledLook(seconds == 0, dim = 0.75f)
                if (seconds > 0) handler.postDelayed({ tick(seconds - 1) }, 1_000)
            }
            tick(d.seconds)
            return if (d.afterFriend) R.drawable.cat_gift else R.drawable.cat_pull
        }

        private fun blocked(c: Context, words: LinearLayout, d: Decision.Blocked, info: VeilInfo, actions: VeilActions): Int {
            val at = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(d.until))
            val (picture, title, detail) = when (d.reason) {
                BlockReason.SCROLLS -> Triple(R.drawable.cat_end, "Fin du rouleau", "Tu as fait tes ${info.scrollsMax} scrolls du jour. Ça repart à $at.")
                BlockReason.MINUTES -> Triple(R.drawable.cat_end, "Fin du rouleau", "Tu as passé tes ${info.minutesMax} min du jour. Ça repart à $at.")
                BlockReason.NIGHT -> Triple(R.drawable.cat_sleep, "Fermé pour la\u00A0nuit", "Le scroll rouvre à $at. Tes messages restent ouverts.")
                BlockReason.BREAK -> Triple(R.drawable.cat_back, "Fais une coupure", "Tu scrolles depuis un moment. Tu pourras reprendre à $at.")
            }
            if (d.afterFriend) words.say(info.app.gift(), "La suite, c'est du scroll. $detail") else words.say(title, detail)
            val stays = d.afterFriend || info.app.isMostlyFree || info.inbox
            if (stays) words.add(
                when {
                    d.afterFriend -> c.button("Retour à la conversation", true, wall = true) { actions.goBack() }
                    info.app.isMostlyFree -> c.button("Retour à ${info.app.label}", true, wall = true) { actions.goBack() }
                    else -> c.button("Aller à mes messages", true, wall = true) { actions.goToMessages() }
                },
                top = 22,
            )
            words.add(c.button("Quitter ${info.app.label}", !stays, wall = true) { actions.leave() }, top = if (stays) 10 else 22)
            if (info.pausesLeft > 0) {
                words.add(
                    c.link("Demander une pause (${plural(info.pausesLeft, "restante")})", wall = true) { actions.askPause() },
                    top = 4, width = WRAP_CONTENT,
                ).center()
            }
            return if (d.afterFriend) R.drawable.cat_gift else picture
        }

        private fun TargetApp.gift() = if (isVideo) "C'était la vidéo de ton pote" else "C'était le post de ton pote"

        private fun LinearLayout.say(title: String, detail: String) {
            add(context.title(title, 42f, R.color.on_wall))
            add(context.text(detail, 18f, R.color.on_wall), top = 10)
        }
    }
}
