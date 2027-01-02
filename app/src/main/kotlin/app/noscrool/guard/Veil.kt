package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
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
import app.noscrool.BuildConfig
import app.noscrool.R
import app.noscrool.core.Decision
import app.noscrool.ui.Countdown
import app.noscrool.ui.HiddenReel
import app.noscrool.ui.add
import app.noscrool.ui.button
import app.noscrool.ui.center
import app.noscrool.ui.column
import app.noscrool.ui.dp
import app.noscrool.ui.leaveOut
import app.noscrool.ui.link
import app.noscrool.ui.moves
import app.noscrool.ui.poster
import app.noscrool.ui.title

interface VeilActions {
    fun acceptGate()
    fun leave()
    fun askPause()
    fun turnOff()
}

/** Ce qu'il reste aujourd'hui, pour le petit rouleau. */
data class VeilInfo(val scrolls: Int, val scrollsMax: Int, val minutes: Int, val minutesMax: Int) {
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

    /** Le menu flottant de l'appli, s'il y en a un : on couvre aussi autour de lui. */
    var bar: Rect? = null

    /** Le bas de l'écran, barre de navigation exclue. */
    var floor = 0
    private var skirt: View? = null
    private var skirted: Rect? = null

    /**
     * Sous le voile, une bande que le doigt traverse : le voile s'arrête au-dessus du menu pour qu'on puisse
     * le toucher, mais la vidéo se voyait autour.
     */
    private fun dress(place: Rect) {
        val menu = bar ?: return undress()
        val band = Rect(place.left, place.bottom, place.right, floor)
        if (band.height() <= 0) return undress()
        val wanted = Rect(menu).apply { offset(-band.left, -band.top) }
        if (skirt != null && skirted == Rect(band).apply { union(wanted) }) return
        undress()
        val view = object : View(service) {
            override fun onDraw(canvas: Canvas) {
                canvas.leaveOut(wanted, context.dp(2))
                canvas.drawColor(context.getColor(R.color.floor))
            }
        }
        val params = params(band).apply { flags = flags or NOT_TOUCHABLE }
        params.title = "Scrouleau menu"
        windows.addView(view, params)
        skirt = view
        skirted = Rect(band).apply { union(wanted) }
    }

    private fun undress() {
        skirt?.let(windows::removeViewImmediate)
        skirt = null
    }

    /** Ce qui est affiché ne bouge pas : ça arrive et ça part d'un coup. */
    private var instant = false

    /**
     * @param video c'est un lecteur de vidéos : ça arrive et ça part d'un coup
     * @param next tu viens de swiper : l'écran arrive d'en bas, à la place de la vidéo suivante
     */
    fun show(decision: Decision, video: Boolean, place: Rect, next: Boolean = false) {
        // Tous les blocages se ressemblent : le logo ne se redessine pas quand la raison change.
        val what: Any = if (decision is Decision.Gate) decision else HIDDEN
        show(what, place, next, video) { content(service, decision, actions, handler) }
    }

    /** Tu touches l'onglet des vidéos, et elles sont fermées : le logo les attend. */
    fun cover(place: Rect) = show(HIDDEN, place, plain = true) { hidden(service) }

    fun showOffSwitch(place: Rect) = show(OFF_SWITCH, place) { offSwitch(service, actions) }

    private fun show(what: Any, place: Rect, next: Boolean = false, plain: Boolean = false, make: () -> View) {
        setWindow(place, stops = true)
        if (what != OFF_SWITCH) dress(place) else undress()
        if (shown == what) return
        val arrives = shown == null
        shown = what
        // Il s'effaçait à peine : il revient, sans repartir de zéro.
        sheet?.takeIf { drawn == what }?.let {
            if (what != OFF_SWITCH) silence()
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
            instant = plain
            frame?.addView(new, MATCH_PARENT, MATCH_PARENT)
            if (arrives && !plain && moves()) new.enter(next, place.height())
            if (what != OFF_SWITCH) silence() else unsilence()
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
        undress()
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
        undress()
        if (shown == null) return
        shown = null
        drawing?.let(handler::removeCallbacks)
        drawing = null
        unsilence()
        val old = sheet ?: return
        if (instant || !moves()) return gone()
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
        // Sans quoi Android fait glisser la fenêtre à chaque fois qu'on la déplace.
        if (Build.VERSION.SDK_INT >= 34) setCanPlayMoveAnimation(false)
        title = "Scrouleau"
    }

    /** Pour mesurer les délais pendant les essais. Rien de tout ça dans la version publiée. */
    private fun say(state: String) {
        if (BuildConfig.DEBUG) Log.i("SCR", state)
    }

    companion object {
        private const val OFF_SWITCH = "off"
        private const val HIDDEN = "cache"
        private const val NOT_TOUCHABLE = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        private const val FADE_MS = 130L
        private const val SLIDE_MS = 230L

        /** Par-dessus la page d'Android qui éteint ou désinstalle l'appli. */
        fun offSwitch(c: Context, actions: VeilActions): View {
            val words = c.column(24)
            words.add(c.title("Éteindre ?", 42f, R.color.on_wall))
            words.add(c.button("Laisser allumé", true, wall = true) { actions.leave() }, top = 22)
            words.add(c.button("Pause", false, wall = true) { actions.askPause() }, top = 10)
            words.add(c.link("L'éteindre quand même", wall = true) { actions.turnOff() }, top = 4, width = WRAP_CONTENT).center()
            return c.poster(R.drawable.cat_back, words).apply { isClickable = true }
        }

        /** Partout pareil : le logo, et les secondes quand il faut attendre. Sans un mot. */
        fun content(c: Context, decision: Decision, actions: VeilActions, handler: Handler): View =
            hidden(c, (decision as? Decision.Gate)?.let { Countdown(c, it.seconds, handler, actions::acceptGate) })

        /**
         * Le logo à la place de ce qui est fermé, sans un mot.
         * @param timer l'attente avant de scroller, posée en bas
         */
        fun hidden(c: Context, timer: View? = null): View = FrameLayout(c).apply {
            background = HiddenReel(c)
            isClickable = true
            contentDescription = "Caché par Scrouleau"
            if (timer == null) return@apply
            val low = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            low.bottomMargin = c.dp(56)
            addView(timer, low)
        }
    }
}
