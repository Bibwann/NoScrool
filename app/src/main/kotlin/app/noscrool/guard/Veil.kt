package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.noscrool.BuildConfig
import app.noscrool.R
import app.noscrool.core.BlockReason
import app.noscrool.core.Decision
import app.noscrool.core.TargetApp
import app.noscrool.ui.add
import app.noscrool.ui.button
import app.noscrool.ui.center
import app.noscrool.ui.column
import app.noscrool.ui.dp
import app.noscrool.ui.link
import app.noscrool.ui.moves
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

/**
 * L'écran qui recouvre le scroll. Il laisse la barre d'onglets libre pour aller aux messages.
 *
 * Trois états : ouvert, retenu (rien ne se voit, mais le doigt est arrêté) et posé. Arrêter le doigt est immédiat,
 * l'image peut alors prendre le temps d'arriver et de repartir en douceur.
 */
class Veil(private val service: AccessibilityService, private val actions: VeilActions) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val audio = service.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setOnAudioFocusChangeListener {}
        .build()

    /** Une seule fenêtre, gardée tant qu'elle peut servir : en refaire une prend du temps, et laisse passer le doigt. */
    private var frame: FrameLayout? = null
    private var layout: WindowManager.LayoutParams? = null

    /** Ce qui est dessiné dans la fenêtre, encore là pendant qu'il s'efface. */
    private var sheet: View? = null
    private var drawn: Any? = null
    private var drawing: Runnable? = null
    private var shown: Any? = null
    private var silenced = false
    private var muted = false

    /** La fenêtre s'en va dès que l'image est effacée. Sinon, elle attend ici. */
    private var leaving = false
    private var waitsAt: Rect? = null

    /** Le doigt est arrêté, que ça se voie ou non. */
    var stops = false
        private set

    val isVisible: Boolean get() = shown != null

    /** @param next tu viens de swiper : l'écran arrive d'en bas, à la place de la vidéo suivante */
    fun show(decision: Decision, info: VeilInfo, place: Rect, next: Boolean = false) =
        show(decision, place, next) { content(service, decision, info, actions, handler) }

    fun showOffSwitch(place: Rect) = show(OFF_SWITCH, place) { offSwitch(service, actions) }

    private fun show(what: Any, place: Rect, next: Boolean = false, make: () -> View) {
        setWindow(place, stops = true)
        if (shown == what) return
        val arrives = shown == null
        shown = what
        // Il s'effaçait à peine : il revient, sans repartir de zéro.
        sheet?.takeIf { drawn == what }?.let {
            if (what is Decision) silence()
            return it.settle()
        }
        // Le doigt n'est arrêté qu'à la prochaine image. Dessiner tout de suite la retarderait : ça attend son tour.
        drawing?.let(handler::removeCallbacks)
        drawing = Runnable {
            drawing = null
            dropSheet()
            val new = make()
            sheet = new
            drawn = what
            frame?.addView(new, MATCH_PARENT, MATCH_PARENT)
            if (arrives && moves()) new.enter(next, place.height())
            if (what is Decision) silence() else unsilence()
        }.also(handler::post)
    }

    /** On ne sait pas encore ce que l'appli va montrer : le doigt attend, l'image non. */
    fun hold(place: Rect) {
        setWindow(place, stops = true)
        vanish()
    }

    /**
     * Le doigt passe tout de suite, l'image finit de s'effacer.
     * La fenêtre attend alors la prochaine fermeture, invisible et déjà à sa place : il n'y aura plus qu'à arrêter le doigt.
     */
    fun open(place: Rect) {
        leaving = false
        waitsAt = place
        vanish()
        setWindow(place.takeIf { sheet == null }, stops = false)
    }

    /** Plus rien à fermer par ici. */
    fun close() {
        if (frame == null) return
        leaving = true
        vanish()
        if (sheet == null) drop() else setWindow(null, stops = false)
    }

    /** Sans attendre la fin du mouvement : le service s'arrête. */
    fun drop() {
        dropSheet()
        frame?.let(windows::removeViewImmediate)
        unsilence()
        frame = null
        layout = null
        shown = null
        stops = false
        leaving = false
        say("partie")
    }

    private fun setWindow(place: Rect?, stops: Boolean) {
        if (this.stops != stops) say(if (stops) "ferme" else "ouvre")
        this.stops = stops
        if (stops) leaving = false
        val old = layout
        if (old == null) {
            val first = params(place ?: return)
            if (!stops) {
                first.flags = first.flags or NOT_TOUCHABLE
                first.alpha = 0f
            }
            layout = first
            frame = FrameLayout(service).apply { isClickable = true }.also { windows.addView(it, first) }
            return
        }
        val flags = if (stops) old.flags and NOT_TOUCHABLE.inv() else old.flags or NOT_TOUCHABLE
        // Vide et ouverte, la fenêtre ne doit rien coûter : invisible, l'écran ne la dessine plus.
        val alpha = if (stops || sheet != null) 1f else 0f
        val at = place ?: Rect(old.x, old.y, old.x + old.width, old.y + old.height)
        if (flags == old.flags && alpha == old.alpha && at.left == old.x && at.top == old.y && at.width() == old.width && at.height() == old.height) return
        old.flags = flags
        old.alpha = alpha
        old.x = at.left
        old.y = at.top
        old.width = at.width()
        old.height = at.height()
        windows.updateViewLayout(frame, old)
    }

    private fun View.enter(next: Boolean, height: Int) {
        if (next) translationY = height.toFloat() else alpha = 0f
        settle()
    }

    private fun View.settle() {
        animate().alpha(1f).translationY(0f).setDuration(if (translationY != 0f) SLIDE_MS else FADE_MS)
            .setInterpolator(DecelerateInterpolator(1.6f)).withLayer().withEndAction { say("montre") }.start()
    }

    private fun vanish() {
        if (shown == null) return
        shown = null
        drawing?.let(handler::removeCallbacks)
        drawing = null
        unsilence()
        val old = sheet ?: return
        if (!moves()) return gone()
        old.animate().alpha(0f).setDuration(FADE_MS).setInterpolator(LinearInterpolator()).withLayer().withEndAction(::gone).start()
    }

    private fun gone() {
        dropSheet()
        say("effacée")
        if (leaving) drop() else if (!stops) setWindow(waitsAt, stops = false)
    }

    private fun dropSheet() {
        handler.removeCallbacksAndMessages(null)
        drawing = null
        sheet?.let {
            it.animate().withEndAction(null).cancel()
            frame?.removeView(it)
        }
        sheet = null
        drawn = null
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

    private fun params(place: Rect) = WindowManager.LayoutParams(
        place.width(),
        place.height(),
        place.left,
        place.top,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        title = "Scrouleau"
    }

    /** Pour mesurer les délais pendant les essais. Rien de tout ça dans la version publiée. */
    private fun say(state: String) {
        if (BuildConfig.DEBUG) Log.i("SCR", state)
    }

    companion object {
        private const val OFF_SWITCH = "off"
        private const val NOT_TOUCHABLE = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        private const val FADE_MS = 130L
        private const val SLIDE_MS = 230L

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
