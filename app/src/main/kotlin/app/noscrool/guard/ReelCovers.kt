package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import app.noscrool.BuildConfig
import app.noscrool.R
import app.noscrool.ui.dp
import app.noscrool.ui.text

/**
 * Les Reels glissés dans le fil, cachés un par un. Le cache laisse passer le doigt : tu scrolles comme d'habitude,
 * et il suit la vidéo. Le toucher ouvre le lecteur, que le blocage ferme.
 */
class ReelCovers(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)

    /**
     * Suivre un doigt demande de relire très souvent. Les caches ont donc leur propre fil, qui les dessine aussi :
     * ils n'attendent jamais la fin d'une lecture du blocage.
     */
    private val thread = HandlerThread("reels").apply { start() }
    private val worker = Handler(thread.looper)

    private val covers = ArrayList<Pair<View, WindowManager.LayoutParams>>()
    @Volatile private var active = false
    @Volatile private var movedAt = 0L
    @Volatile private var bottom = Int.MAX_VALUE
    @Volatile private var found = emptyList<AccessibilityNodeInfo>()
    @Volatile private var searchedAt = 0L

    private val follow = object : Runnable {
        override fun run() {
            if (!active) return
            val now = SystemClock.elapsedRealtime()
            val moving = now - movedAt < MOVING_MS
            val places = runCatching { places(now, moving) }.getOrDefault(emptyList())
            if (active) place(places)
            worker.postDelayed(this, if (moving) FRAME_MS else IDLE_MS)
        }
    }

    /** @param limit le haut de la barre d'onglets, qui reste libre */
    fun start(limit: Int) {
        bottom = limit
        if (active) return
        active = true
        // Ce qu'on suivait date d'avant : on repart d'une recherche.
        worker.post {
            found = emptyList()
            searchedAt = 0
        }
        worker.post(follow)
    }

    /** Les caches affichés sont en train de suivre un doigt. */
    val isFollowing: Boolean get() = active && SystemClock.elapsedRealtime() - movedAt < MOVING_MS

    /** Le fil bouge : on suit image par image, en commençant par ceux qu'on connaît déjà. */
    fun onScroll() {
        if (!active) return
        if (!isFollowing && found.isNotEmpty()) searchedAt = SystemClock.elapsedRealtime()
        movedAt = SystemClock.elapsedRealtime()
        worker.removeCallbacks(follow)
        worker.post(follow)
    }

    fun stop() {
        if (!active) return
        active = false
        worker.removeCallbacks(follow)
        worker.post { place(emptyList()) }
    }

    fun destroy() {
        stop()
        // Ce qui est déjà demandé, dont le retrait des caches, passe avant l'arrêt.
        thread.quitSafely()
    }

    /** Chercher coûte plus cher que de redemander où en sont ceux qu'on suit : on cherche moins souvent. */
    private fun places(now: Long, moving: Boolean): List<Rect> {
        // En mouvement, redemander où en est un Reel va bien plus vite que de relire le fil pour les trouver.
        // Même sans Reel en vue, on ne cherche pas à chaque image : ça ferait ramer le fil.
        if (now - searchedAt >= if (moving) SEARCH_MS else IDLE_MS) {
            searchedAt = now
            found = service.rootInActiveWindow?.let(ScreenReader::feedReels).orEmpty()
        } else found = found.filter { it.refresh() }
        return found.filter { it.isVisibleToUser }.map { Rect().also(it::getBoundsInScreen) }
    }

    /** Toujours depuis le même fil : celui qui a ajouté une fenêtre est le seul à pouvoir la déplacer. */
    fun place(places: List<Rect>) {
        val shown = places.mapNotNull { Rect(it).apply { bottom = minOf(bottom, this@ReelCovers.bottom) }.takeIf { r -> r.height() > 0 } }
        if (BuildConfig.DEBUG) Log.i("SCR", "cache ${shown.map { it.top }}")
        while (covers.size > shown.size) windows.removeViewImmediate(covers.removeAt(covers.lastIndex).first)
        shown.forEachIndexed { i, r ->
            val cover = covers.getOrNull(i)
            if (cover == null) {
                val view = view()
                val params = params(r)
                windows.addView(view, params)
                covers.add(view to params)
            } else {
                val p = cover.second
                if (p.x == r.left && p.y == r.top && p.width == r.width() && p.height == r.height()) return@forEachIndexed
                p.x = r.left
                p.y = r.top
                p.width = r.width()
                p.height = r.height()
                windows.updateViewLayout(cover.first, p)
            }
        }
    }

    private fun view(): View = LinearLayout(service).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(service.getColor(R.color.wall))
        addView(service.text("Reel caché", 22f, R.color.on_wall), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        setPadding(context.dp(16), 0, context.dp(16), 0)
    }

    private fun params(r: Rect) = WindowManager.LayoutParams(
        r.width(), r.height(), r.left, r.top,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        title = "Scrouleau reel"
    }

    private companion object {
        const val FRAME_MS = 16L
        const val SEARCH_MS = 200L
        const val IDLE_MS = 250L
        const val MOVING_MS = 900L
    }
}
