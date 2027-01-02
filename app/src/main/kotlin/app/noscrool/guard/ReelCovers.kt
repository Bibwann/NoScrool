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
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import app.noscrool.BuildConfig
import app.noscrool.ui.HiddenReel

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
     * Deux fils, qui n'attendent jamais le blocage. L'un redemande à chaque image où en sont les vidéos connues
     * et les dessine. L'autre en cherche de nouvelles, ce qui est bien plus long et ne doit pas arrêter le premier.
     */
    private val drawing = HandlerThread("reels").apply { start() }
    private val searching = HandlerThread("cherche").apply { start() }
    private val painter = Handler(drawing.looper)
    private val seeker = Handler(searching.looper)

    @Volatile private var active = false
    @Volatile private var movedAt = 0L
    @Volatile private var bottom = Int.MAX_VALUE

    // Tout ce qui suit n'est touché que par le fil qui dessine.
    private var layer: Layer? = null
    private var tracked = emptyList<Track>()
    /** Le bas de l'en-tête du fil, relu à chaque recherche : il ne vaut pas une question par image. */
    private var under: Int? = null
    private var turn = 0

    /** Une vidéo suivie, et où elle était à l'image d'avant : de quoi deviner où elle va. */
    private class Track(val node: AccessibilityNodeInfo) {
        var last: Rect? = null
        var at = 0L

        /** Pas encore regardée, ou à l'écran au dernier regard. */
        var seen = true
    }

    private val follow = object : Runnable {
        override fun run() {
            if (!active) return
            runCatching { place(places(SystemClock.elapsedRealtime())) }
            painter.postDelayed(this, if (isFollowing) FRAME_MS else IDLE_MS)
        }
    }

    private val search = object : Runnable {
        override fun run() {
            if (!active) return
            // L'appli occupée ne répond pas toujours : on garde alors ce qu'on suivait.
            runCatching { service.rootInActiveWindow?.let(ScreenReader::feedReels) }.getOrNull()?.let { found ->
                painter.post { keep(found) }
            }
            seeker.postDelayed(this, if (isFollowing) SEARCH_MS else SEARCH_IDLE_MS)
        }
    }

    /** @param limit le haut de la barre d'onglets, qui reste libre */
    fun start(limit: Int) {
        bottom = limit
        if (active) return
        active = true
        painter.post(follow)
        seeker.post(search)
    }

    /** Les caches affichés sont en train de suivre un doigt. */
    val isFollowing: Boolean get() = active && SystemClock.elapsedRealtime() - movedAt < MOVING_MS

    /** Le fil bouge : on suit image par image, et on cherche tout de suite ce qui arrive. */
    fun onScroll() {
        if (!active) return
        val resting = !isFollowing
        movedAt = SystemClock.elapsedRealtime()
        painter.removeCallbacks(follow)
        painter.post(follow)
        if (resting) {
            seeker.removeCallbacks(search)
            seeker.post(search)
        }
    }

    fun stop() {
        if (!active) return
        active = false
        painter.removeCallbacks(follow)
        seeker.removeCallbacks(search)
        painter.post {
            // Rallumé entre-temps : le calque reste.
            if (active) return@post
            tracked = emptyList()
            under = null
            remove()
        }
    }

    fun destroy() {
        stop()
        // Ce qui est déjà demandé, dont le retrait du calque, passe avant l'arrêt.
        drawing.quitSafely()
        searching.quitSafely()
    }

    private fun keep(found: ScreenReader.FeedReels) {
        if (!active) return
        under = found.header?.takeIf { it.isVisibleToUser }?.let { Rect().also(it::getBoundsInScreen).bottom }
        val old = tracked.associateBy { it.node }
        tracked = found.reels.map { old[it] ?: Track(it) }
        painter.removeCallbacks(follow)
        painter.post(follow)
    }

    private fun places(now: Long): List<Rect> {
        val screen = service.resources.displayMetrics
        // Chaque question prend du temps à une appli qui défile : on suit les vidéos à l'écran, et une seule des
        // autres à chaque fois, à tour de rôle, pour la voir arriver.
        val hidden = tracked.filterNot { it.seen }
        val next = if (hidden.isEmpty()) null else hidden[turn++ % hidden.size]
        return tracked.mapNotNull { track ->
            if (!track.seen && track !== next) return@mapNotNull null
            val box = Rect()
            track.seen = track.node.refresh() && track.node.isVisibleToUser
            if (track.seen) track.node.getBoundsInScreen(box)
            if (box.width() < screen.widthPixels * 6 / 10 || box.height() <= 0) {
                track.last = null
                return@mapNotNull null
            }
            val place = Rect(box)
            track.last?.let { old ->
                if (old != box) {
                    // Même sans évènement de l'appli, ce qui bouge est suivi image par image.
                    movedAt = now
                    // Le temps d'être dessiné, la vidéo a encore avancé : on couvre aussi là où elle arrive.
                    val ahead = LEAD_MS.toFloat() / (now - track.at).coerceAtLeast(FRAME_MS)
                    val most = screen.heightPixels / 8
                    val top = box.top + ((box.top - old.top) * ahead).toInt().coerceIn(-most, most)
                    val bottom = box.bottom + ((box.bottom - old.bottom) * ahead).toInt().coerceIn(-most, most)
                    place.union(box.left, top, box.right, bottom)
                }
            }
            track.last = box
            track.at = now
            // Sous l'en-tête du fil, la vidéo ne se voit pas : le cache ne passe pas par-dessus.
            under?.let { place.top = maxOf(place.top, it) }
            place
        }
    }

    /** Toujours depuis le fil qui dessine : celui qui a ajouté la fenêtre est le seul à pouvoir la toucher. */
    fun place(places: List<Rect>) {
        val shown = merged(places.mapNotNull { Rect(it).apply { bottom = minOf(bottom, this@ReelCovers.bottom) }.takeIf { r -> r.height() > 0 } })
        val layer = layer ?: if (shown.isEmpty()) return else add()
        if (layer.places == shown) return
        if (BuildConfig.DEBUG) Log.i("SCR", "cache ${shown.map { "${it.top}-${it.bottom}" }}")
        layer.places = shown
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
        windows.addView(it, params())
        layer = it
    }

    private fun remove() {
        layer?.let(windows::removeViewImmediate)
        layer = null
    }

    private class Layer(context: Context) : View(context) {
        var places: List<Rect> = emptyList()
        private val cover = HiddenReel(context)
        private val origin = IntArray(2)

        override fun onDraw(canvas: Canvas) {
            // La fenêtre ne commence pas toujours tout en haut de l'écran.
            getLocationOnScreen(origin)
            for (place in places) {
                cover.setBounds(place.left - origin[0], place.top - origin[1], place.right - origin[0], place.bottom - origin[1])
                cover.draw(canvas)
            }
        }
    }

    private fun params() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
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
        const val FRAME_MS = 12L
        const val IDLE_MS = 60L
        const val SEARCH_MS = 90L
        const val SEARCH_IDLE_MS = 300L
        const val MOVING_MS = 900L

        /** Ce qui sépare à peu près la mesure de l'image à l'écran. */
        const val LEAD_MS = 48L
    }
}
