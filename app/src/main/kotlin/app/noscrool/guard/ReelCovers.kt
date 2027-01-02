package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import app.noscrool.BuildConfig
import app.noscrool.core.Motion
import app.noscrool.ui.HiddenReel
import app.noscrool.ui.dp
import app.noscrool.ui.leaveOut

/**
 * Les vidéos glissées dans le fil, cachées une par une. Le cache laisse passer le doigt : tu scrolles comme
 * d'habitude, et il suit la vidéo. La toucher ouvre le lecteur, que le blocage ferme.
 *
 * Tous les caches sont dessinés sur un seul calque transparent posé sur l'écran. Déplacer une fenêtre par
 * cache prendrait plusieurs images à chaque fois, et Android l'anime en prime.
 */
class ReelCovers(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)

    /**
     * Trois fils, qui n'attendent jamais le blocage. L'un redemande sans arrêt où en sont les vidéos connues,
     * et attend l'appli à chaque fois. Un autre en cherche de nouvelles, ce qui est bien plus long. Le dernier
     * dessine à chaque image de l'écran, en devinant où elles sont entre deux réponses.
     */
    private val drawing = HandlerThread("reels").apply { start() }
    private val measuring = HandlerThread("mesure").apply { start() }
    private val searching = HandlerThread("cherche").apply { start() }
    private val painter = Handler(drawing.looper)
    private val meter = Handler(measuring.looper)
    private val seeker = Handler(searching.looper)

    @Volatile private var active = false
    @Volatile private var movedAt = 0L
    @Volatile private var bottom = Int.MAX_VALUE

    /** Le menu flottant, à ne pas recouvrir. */
    @Volatile private var bar: Rect? = null

    // Touché seulement par le fil qui mesure.
    private var tracked = emptyList<Track>()
    private var turn = 0

    // Tout ce qui suit n'est touché que par le fil qui dessine.
    private var layer: Layer? = null
    private val moving = LinkedHashMap<Track, Cover>()

    /** Le bas de l'en-tête du fil, relu à chaque recherche : il ne vaut pas une question par image. */
    private var under: Int? = null
    private var awaitsFrame = false

    private class Track(val node: AccessibilityNodeInfo) {
        /** Pas encore regardée, ou à l'écran au dernier regard. */
        var seen = true
    }

    private class Cover(var left: Int, var right: Int, val top: Motion, val bottom: Motion)

    private val measure = object : Runnable {
        override fun run() {
            if (!active) return
            runCatching { look() }
            meter.postDelayed(this, if (isFollowing) MEASURE_MS else IDLE_MS)
        }
    }

    private val frame = Choreographer.FrameCallback { nanos ->
        awaitsFrame = false
        if (active) draw(nanos / 1_000_000)
    }

    private val search = object : Runnable {
        override fun run() {
            if (!active) return
            // L'appli occupée ne répond pas toujours : on garde alors ce qu'on suivait.
            runCatching { service.rootInActiveWindow?.let(ScreenReader::feedReels) }.getOrNull()?.let { found ->
                val header = found.header?.takeIf { it.isVisibleToUser }?.let { Rect().also(it::getBoundsInScreen).bottom }
                painter.post { under = header }
                meter.post { keep(found.reels) }
            }
            seeker.postDelayed(this, if (isFollowing) SEARCH_MS else SEARCH_IDLE_MS)
        }
    }

    /**
     * @param limit le haut de la barre d'onglets, qui reste libre, ou le bas de l'écran si elle flotte
     * @param floating le menu flottant, autour duquel on couvre
     */
    fun start(limit: Int, floating: Rect? = null) {
        bottom = limit
        bar = floating
        if (active) return
        active = true
        meter.post(measure)
        seeker.post(search)
    }

    /** Les caches affichés sont en train de suivre un doigt. */
    val isFollowing: Boolean get() = active && SystemClock.elapsedRealtime() - movedAt < MOVING_MS

    /** Le fil bouge : on suit image par image, et on cherche tout de suite ce qui arrive. */
    fun onScroll() {
        if (!active) return
        val resting = !isFollowing
        movedAt = SystemClock.elapsedRealtime()
        meter.removeCallbacks(measure)
        meter.post(measure)
        if (resting) {
            seeker.removeCallbacks(search)
            seeker.post(search)
        }
    }

    fun stop() {
        if (!active) return
        active = false
        meter.removeCallbacks(measure)
        seeker.removeCallbacks(search)
        meter.post { if (!active) tracked = emptyList() }
        painter.post {
            // Rallumé entre-temps : le calque reste.
            if (active) return@post
            moving.clear()
            under = null
            remove()
        }
    }

    fun destroy() {
        stop()
        // Ce qui est déjà demandé, dont le retrait du calque, passe avant l'arrêt.
        measuring.quitSafely()
        searching.quitSafely()
        drawing.quitSafely()
    }

    private fun keep(reels: List<AccessibilityNodeInfo>) {
        if (!active) return
        val old = tracked.associateBy { it.node }
        tracked = reels.map { old[it] ?: Track(it) }
        meter.removeCallbacks(measure)
        meter.post(measure)
    }

    private fun look() {
        // Chaque question prend du temps à une appli qui défile : on suit les vidéos à l'écran, et une seule des
        // autres à chaque fois, à tour de rôle, pour la voir arriver.
        val hidden = tracked.filterNot { it.seen }
        val next = if (hidden.isEmpty()) null else hidden[turn++ % hidden.size]
        val known = tracked
        val seen = known.mapNotNull { track ->
            if (!track.seen && track !== next) return@mapNotNull null
            val box = Rect()
            val asked = SystemClock.uptimeMillis()
            track.seen = track.node.refresh() && track.node.isVisibleToUser
            if (track.seen) track.node.getBoundsInScreen(box)
            // La réponse date du milieu de l'attente, à peu près.
            Triple(track, box, (asked + SystemClock.uptimeMillis()) / 2)
        }
        painter.post { take(known, seen) }
    }

    private fun take(known: List<Track>, seen: List<Triple<Track, Rect, Long>>) {
        if (!active) return
        val screen = service.resources.displayMetrics
        moving.keys.retainAll(known.toHashSet())
        for ((track, box, at) in seen) {
            if (box.width() < screen.widthPixels * 6 / 10 || box.height() <= 0) {
                moving.remove(track)
                continue
            }
            val cover = moving[track]
            if (cover == null) {
                val most = screen.heightPixels / 8
                moving[track] = Cover(box.left, box.right, Motion(box.top, at, most), Motion(box.bottom, at, most))
                continue
            }
            cover.left = box.left
            cover.right = box.right
            cover.top.seen(box.top, at)
            cover.bottom.seen(box.bottom, at)
        }
        nextFrame()
    }

    private fun nextFrame() {
        if (awaitsFrame) return
        awaitsFrame = true
        Choreographer.getInstance().postFrameCallback(frame)
    }

    /**
     * Tant que quelque chose bouge, le calque est redessiné à chaque image de l'écran.
     *
     * @param now l'heure de l'image : calculer toujours au même moment évite qu'elle tremble
     */
    private fun draw(now: Long) {
        // L'appli et le cache mettent à peu près aussi longtemps à s'afficher : une petite marge suffit.
        val then = now + LEAD_MS
        place(moving.values.map { cover ->
            val top = minOf(cover.top.at(now), cover.top.at(then))
            // Sous l'en-tête du fil, la vidéo ne se voit pas : le cache ne passe pas par-dessus.
            Rect(cover.left, under?.let { maxOf(top, it) } ?: top, cover.right, maxOf(cover.bottom.at(now), cover.bottom.at(then)))
        })
        if (moving.values.none { it.top.isMoving(now) || it.bottom.isMoving(now) }) return
        // Même sans évènement de l'appli, ce qui bouge est suivi de près.
        movedAt = SystemClock.elapsedRealtime()
        nextFrame()
    }

    /** Toujours depuis le fil qui dessine : celui qui a ajouté la fenêtre est le seul à pouvoir la toucher. */
    fun place(places: List<Rect>) {
        val shown = merged(places.mapNotNull { Rect(it).apply { bottom = minOf(bottom, this@ReelCovers.bottom) }.takeIf { r -> r.height() > 0 } })
        val layer = layer ?: if (shown.isEmpty()) return else add()
        if (layer.places == shown) return
        if (BuildConfig.DEBUG) Log.i("SCR", "cache ${shown.map { "${it.top}-${it.bottom}" }}")
        layer.places = shown
        layer.bar = bar
        layer.invalidate()
    }

    /** Une vidéo et son cadre donnent deux places l'une sur l'autre : un seul cache, un seul logo. */
    private fun merged(places: List<Rect>): List<Rect> {
        val all = ArrayList<Rect>()
        for (place in places.sortedBy { it.top }) {
            val last = all.lastOrNull()
            if (last != null && Rect.intersects(last, place)) last.union(place) else all += place
        }
        return all
    }

    /** Ce qui est couvert en ce moment, en coordonnées d'écran. */
    val hidden: List<Rect> get() = layer?.places.orEmpty()

    private fun add(): Layer = Layer(service).also {
        // Le doigt qui se pose réveille le suivi, sans attendre que l'appli dise qu'elle défile.
        it.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) onScroll()
            false
        }
        windows.addView(it, params())
        layer = it
    }

    private fun remove() {
        layer?.let(windows::removeViewImmediate)
        layer = null
    }

    private class Layer(context: Context) : View(context) {
        var places: List<Rect> = emptyList()
        init {
            // Un petit changement ne doit pas faire ralentir l'écran pendant qu'on suit un doigt.
            if (Build.VERSION.SDK_INT >= 35) requestedFrameRate = REQUESTED_FRAME_RATE_CATEGORY_HIGH
        }

        var bar: Rect? = null
        private val cover = HiddenReel(context)
        private val origin = IntArray(2)

        override fun onDraw(canvas: Canvas) {
            // La fenêtre ne commence pas toujours tout en haut de l'écran.
            getLocationOnScreen(origin)
            canvas.save()
            bar?.let { canvas.leaveOut(Rect(it).apply { offset(-origin[0], -origin[1]) }, context.dp(2)) }
            for (place in places) {
                cover.setBounds(place.left - origin[0], place.top - origin[1], place.right - origin[0], place.bottom - origin[1])
                cover.draw(canvas)
            }
            canvas.restore()
        }
    }

    private fun params() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        title = "Scrouleau reel"
    }

    private companion object {
        const val MEASURE_MS = 6L
        const val IDLE_MS = 32L
        const val SEARCH_MS = 90L
        const val SEARCH_IDLE_MS = 300L
        const val MOVING_MS = 900L

        /** Ce qui sépare à peu près la mesure de l'image à l'écran. */
        const val LEAD_MS = 16L
    }
}
