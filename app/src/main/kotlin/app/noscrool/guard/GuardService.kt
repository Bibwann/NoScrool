package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import app.noscrool.Edition
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.Decision
import app.noscrool.core.Forecast
import app.noscrool.core.Kind
import app.noscrool.core.OffSwitch
import app.noscrool.core.Screen
import app.noscrool.core.ScreenClassifier
import app.noscrool.core.Seal
import app.noscrool.core.Settings
import app.noscrool.core.Sight
import app.noscrool.core.Surface
import app.noscrool.core.SwipeCounter
import app.noscrool.core.TargetApp
import app.noscrool.core.Web
import app.noscrool.core.WebPage
import app.noscrool.ui.AgreeActivity
import app.noscrool.ui.OffActivity
import app.noscrool.ui.PauseActivity

/** Regarde quelle partie de l'appli est affichée, compte les scrolls, et pose l'écran de blocage. */
class GuardService : AccessibilityService(), VeilActions {
    private val handler = Handler(Looper.getMainLooper())
    private val engine by lazy { Engine.get(this) }
    private val guard get() = engine.guard
    private val counters = TargetApp.entries.associateWith { SwipeCounter() }
    private val swipes get() = counters.getValue(app ?: TargetApp.INSTAGRAM)
    private val sight = Sight()
    private val forecast = Forecast()
    private val seal = Seal()
    private lateinit var veil: Veil
    private lateinit var tally: Tally
    private lateinit var covers: ReelCovers

    /** Lire l'écran, c'est attendre la réponse de l'appli affichée. À part, pour que le blocage n'attende jamais. */
    private val reader = HandlerThread("lecture").apply { start() }
    private val readerHandler = Handler(reader.looper)
    private var reading = false
    private var readAgain = false
    private var lateAt = 0L

    /** Change à chaque changement d'appli : une lecture commencée avant ne vaut plus rien. */
    private var visit = 0

    /** Change à chaque geste qui mène ailleurs : ce que montrait l'écran juste avant ne vaut plus rien. */
    @Volatile private var moment = 0

    /** Les repères vus à la dernière lecture. */
    private var marks: Set<String>? = null

    /** Le nom affiché des applis surveillées, pour les reconnaître avant qu'elles répondent. */
    private var titles = emptyMap<String, String>()
    private var titledFor: Set<TargetApp>? = null

    /** La dernière lecture a bien trouvé l'appli devant, et pas le volet de notifications. */
    private var inFront = false
    private var decision: Decision = Decision.Idle

    private var pkg: String? = null
    private var app: TargetApp? = null
    private var activity: String? = null
    private var surface = Surface.OTHER

    /** La page ouverte dans le navigateur, si c'est un des sites surveillés. */
    private var web: WebPage? = null
    private var webScrollY = 0

    /** Tu écris une adresse : les suggestions du navigateur recouvrent la page. */
    private var typing = false
    private var read: ScreenRead? = null

    /** Où mènent les onglets de l'appli. Gardé quand la barre se cache. */
    private var tabs = emptyMap<String, Screen>()
    private var screenOn = true

    /** L'écran d'attente est affiché : en sortir, par n'importe quel bouton, c'est renoncer. */
    private var atGate = false

    /** Tu viens d'allumer le service : la page de réglages sous tes yeux n'est pas une tentative de l'éteindre. */
    private var justTurnedOn = false
    private var askedAt = 0L

    private var lastRead = 0L
    private var lastFull = 0L
    private var readMs = 0L

    /** Il vient de se passer quelque chose : on relit l'écran aussi vite que possible jusque-là. */
    private var hurryUntil = 0L

    private var whole: Rect? = null

    /** La vidéo d'un pote commence à défiler : le doigt est arrêté jusque-là, le temps de voir si elle est passée. */
    private var heldUntil = 0L
    private var lastTick = 0L
    private var lastSave = 0L
    private val knownActivities = HashMap<String, Boolean>()
    private var keyboards = emptySet<String>()

    /** L'écran d'accueil du téléphone, d'où s'ouvrent les applis. */
    private var home: String? = null

    private val tick = object : Runnable {
        override fun run() {
            tick()
            // tick() a pu changer d'appli, et donc relancer ou arrêter le minuteur.
            handler.removeCallbacks(this)
            if (app != null && screenOn) handler.postDelayed(this, TICK_MS)
        }
    }
    private val lateRefresh = Runnable { refresh() }
    private val repaint = Runnable { paint() }

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action != Intent.ACTION_SCREEN_OFF
            guard.onScreenPower(now(), screenOn)
            if (screenOn) settle() else rest()
            save()
        }
    }

    override fun onServiceConnected() {
        veil = Veil(this, this)
        tally = Tally(this)
        covers = ReelCovers(this)
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        registerReceiver(power, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
        home = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
        keyboards = getSystemService(InputMethodManager::class.java).inputMethodList.map { it.packageName }.toSet()
        running = this
        justTurnedOn = true
        countUnguarded()
        if (engine.store.agreedAt != 0L) rootInActiveWindow?.packageName?.let { foreground(it.toString()) }
        save()
    }

    /** Ce qui s'est passé pendant que le blocage était éteint : Android l'a vu, pas nous. */
    private fun countUnguarded() {
        val now = now()
        engine.store.offAt = 0
        guard.addUnguarded(now, engine.unguardedSince(this, now))
    }

    private fun save() {
        engine.store.aliveAt = now()
        engine.save()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Allumé dans Android sans avoir lu à quoi ça sert : on ne regarde rien avant ton accord.
        if (engine.store.agreedAt == 0L) return askAgreement(event)
        // Écran partagé : tu as touché l'autre moitié, ou changé leur taille.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (app == null && !OffSwitch.mayBeOn(pkg) && followBeside()) return
            if (event.windowChanges and NEW_FRONT != 0) onNewFront()
            return
        }
        val from = event.packageName?.toString() ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (from == SYSTEM_UI || from in keyboards) return
                val target = guard.settings.watched(from) != null
                // Nos propres fenêtres de blocage ne comptent pas comme "l'appli a changé".
                val isActivity = (target || from == packageName) && isActivity(from, event.className?.toString())
                if (from == packageName && !isActivity) return
                if (!target && !OffSwitch.mayBeOn(from) && followBeside()) return
                foreground(from)
                moment++
                if (isActivity) activity = event.className.toString()
                if (target || onWeb()) {
                    hurry()
                    return refresh()
                }
                checkOffSwitch()
                // La page finit de s'afficher après l'évènement, et une page fixe n'en envoie pas d'autre.
                OFF_SWITCH_CHECKS.forEach { handler.postDelayed(::checkOffSwitch, it) }
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> when {
                from == pkg -> if (app != null || onWeb()) refreshSoon() else checkOffSwitch()
                // Écran partagé avec les réglages : tu es repassé sur la vidéo.
                guard.settings.watched(from) != null && rootInActiveWindow?.packageName?.toString() == from -> foreground(from)
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (from == pkg) onScrolled(event)
            AccessibilityEvent.TYPE_VIEW_CLICKED -> if (from == pkg) onClicked(event)
        }
    }

    /** Revient à chaque ouverture d'une appli surveillée : raté une fois, le blocage resterait éteint sans que tu le saches. */
    private fun askAgreement(event: AccessibilityEvent) {
        if (!screenOn || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val now = SystemClock.elapsedRealtime()
        val again = TargetApp.of(event.packageName?.toString()) != null && now - askedAt > ASK_AGAIN_MS
        if ((askedAt == 0L || again) && open(Intent(this, AgreeActivity::class.java))) askedAt = now
    }

    /**
     * Une autre fenêtre passe devant. Android annonce ça tout de suite, mais ne dit le nom de l'appli que bien plus tard :
     * on le devine à son titre, puis on vérifie.
     */
    private fun onNewFront() {
        if (!screenOn) return
        if (titledFor != guard.settings.apps) {
            titledFor = guard.settings.apps
            titles = guard.settings.apps.flatMap { it.packages }.mapNotNull { name ->
                runCatching { packageManager.getApplicationInfo(name, 0).loadLabel(packageManager).toString() to name }.getOrNull()
            }.toMap()
        }
        val front = windows.firstOrNull { it.isActive && it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        front?.title?.let { titles[it.toString()] }?.let(::foreground)
        readerHandler.postAtFrontOfQueue {
            val name = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull() ?: return@postAtFrontOfQueue
            handler.post {
                if (name == pkg || name == SYSTEM_UI || name in keyboards || name == packageName) return@post
                foreground(name)
                if (app != null || onWeb()) refresh()
            }
        }
    }

    private fun foreground(new: String) {
        if (new == pkg) return
        pkg = new
        visit++
        moment++
        marks = null
        inFront = false
        decision = Decision.Idle
        app = guard.settings.watched(new)
        activity = null
        surface = Surface.OTHER
        read = null
        tabs = emptyMap()
        web = null
        typing = false
        forecast.clear()
        heldUntil = 0
        seal.onOpen()
        guard.onForeground(now(), new)
        if (!OffSwitch.mayBeOn(new)) justTurnedOn = false
        if (app != null) {
            sight.onAppOpened(SystemClock.elapsedRealtime())
            hurry()
            waitClosed()
        }
        settle()
        save()
    }

    /** L'appli charge. Si son premier écran doit être bloqué, le doigt attend déjà. */
    private fun waitClosed() {
        if (!guard.opensClosed(now())) return veil.open(wholeScreen())
        veil.hold(wholeScreen())
        if (isSplit()) veil.open(wholeScreen())
    }

    /** Tout l'écran, sauf les boutons d'Android. Avec les gestes il n'y en a pas, et ils passent au travers. */
    private fun wholeScreen(): Rect = Rect(
        whole ?: Rect().also { all ->
            val windows = getSystemService(WindowManager::class.java)
            if (Build.VERSION.SDK_INT >= 30) {
                all.set(windows.maximumWindowMetrics.bounds)
                all.bottom -= windows.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.tappableElement()).bottom
            } else {
                val size = Point()
                @Suppress("DEPRECATION") windows.defaultDisplay.getRealSize(size)
                all.set(0, 0, size.x, size.y)
            }
            whole = all
        },
    )

    /** Écran tourné ou plié, boutons d'Android remplacés par les gestes : on remesure. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        whole = null
    }

    private fun Rect.above(limit: Int?) = apply { if (limit != null && limit > top) bottom = minOf(bottom, limit) }

    private fun hurry() {
        hurryUntil = SystemClock.elapsedRealtime() + HURRY_MS
    }

    /** Ton geste dit où tu vas. L'appli, elle, mettra un moment à le montrer. */
    private fun expect(to: Surface?) {
        hurry()
        moment++
        if (!veil.stops && !guard.isShut(now())) return
        // Un écran que tu as laissé libre, comme le fil Instagram, est une destination comme une autre.
        val free = to != null && to != surface && to.scrolls && app?.let { !guard.settings.watches(it, to) } == true
        forecast.expect(SystemClock.elapsedRealtime(), surface, if (free) Surface.OTHER else to)
        paint()
        refreshSoon()
        handler.removeCallbacks(repaint)
        handler.postDelayed(repaint, Forecast.LIMIT_MS + 20)
    }

    private fun onClicked(event: AccessibilityEvent) {
        if (app == null) return
        val label = event.contentDescription ?: event.text.firstOrNull { !it.isNullOrBlank() }
        var to = label?.let { tabs[ScreenClassifier.tabName(it.toString())] }
        // Même nom plus haut dans la page (le « Shorts » d'une chaîne) : ce n'est pas l'onglet.
        if (to?.surface == Surface.REELS && app == TargetApp.YOUTUBE && !isAtBottom(event)) to = null
        if (to != null) expect(to.surface) else hurry()
        refreshSoon()
    }

    private fun isAtBottom(event: AccessibilityEvent): Boolean {
        val box = Rect().also { event.source?.getBoundsInScreen(it) ?: return true }
        return box.top > wholeScreen().height() * 4 / 5
    }

    /** La fenêtre active, ou l'appli surveillée qui continue dans l'autre moitié d'un écran partagé. */
    private fun visibleRoot(ask: Ask): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        val name = active?.packageName?.toString()
        return if (active != null && watched(active, ask) || OffSwitch.mayBeOn(name)) active else beside(ask) ?: active
    }

    /** Ce qu'il faut savoir pour lire l'écran hors du fil principal. */
    private class Ask(
        val visit: Int, val moment: Int, val pkg: String?, val activity: String?, val settings: Settings, val onPage: Boolean,
        /** Les repères de la dernière fois, et si la lecture complète qui allait avec est encore valable. */
        val marks: Set<String>?, val fresh: Boolean,
    )

    private fun ask(): Ask {
        val fresh = app != null && !sight.doubts && !readsSlowly() && !onWeb() && SystemClock.elapsedRealtime() - lastFull <= FULL_GAP_MS
        return Ask(visit, moment, pkg, activity, guard.settings, onPage = web != null, marks, fresh)
    }

    /**
     * @param read null dans une appli surveillée si rien n'a changé depuis la lecture complète d'avant
     * @param guess ce qu'un coup d'œil a suffi à reconnaître, si tout n'a pas été lu
     */
    private class Seen(
        val pkg: String, val read: ScreenRead? = null, val page: PageRead? = null,
        val marks: Set<String>? = null, val guess: Screen? = null,
    )

    private class PageRead(val bar: ScreenReader.AddressBar?, val window: Rect)

    private fun look(ask: Ask): Seen? {
        val root = visibleRoot(ask) ?: return null
        val name = root.packageName?.toString() ?: return null
        val target = ask.settings.watched(name)
        return when {
            target != null -> {
                val same = name == ask.pkg
                if (same && ask.fresh && ask.marks != null && ScreenReader.stillShows(root, target, ask.marks)) return Seen(name)
                val activity = ask.activity.takeIf { same }
                val glance = if (target.kind == Kind.KNOWN && target != TargetApp.TIKTOK) ScreenReader.glance(root, target) else null
                val changed = !same || glance?.marks != ask.marks
                val guess = if (changed && glance != null) ScreenClassifier.glance(target, glance.marks) else null
                if (guess != null) Seen(name, glance?.toRead(root, target, activity), marks = glance?.marks, guess = guess)
                else Seen(name, ScreenReader.read(root, target, activity) { moment != ask.moment }, marks = glance?.marks)
            }
            ask.settings.limitWeb && Web.isBrowser(name) -> Seen(name, page = PageRead(ScreenReader.addressBar(root), Rect().also(root::getBoundsInScreen)))
            else -> Seen(name)
        }
    }

    /** Une appli surveillée, ou un navigateur ouvert sur un des sites. */
    private fun watched(root: AccessibilityNodeInfo, ask: Ask): Boolean {
        val name = root.packageName?.toString()
        if (ask.settings.watched(name) != null) return true
        if (!ask.settings.limitWeb || !Web.isBrowser(name)) return false
        val bar = ScreenReader.addressBar(root) ?: return name == ask.pkg && ask.onPage
        return bar.text?.let(Web::page)?.takeIf { it.app in ask.settings.apps } != null
    }

    /** @return vrai si une appli surveillée est encore visible à côté : c'est elle qui compte. */
    private fun followBeside(): Boolean {
        foreground(beside(ask())?.packageName?.toString() ?: return false)
        refreshSoon()
        return true
    }

    private fun beside(ask: Ask): AccessibilityNodeInfo? = halves().firstNotNullOfOrNull { w -> w.root?.takeIf { watched(it, ask) } }

    private fun isSplit() = halves().isNotEmpty()

    /** Les applis visibles côte à côte, s'il y en a. */
    private fun halves(): List<AccessibilityWindowInfo> {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
        if (apps.size < 2) return emptyList()
        fun AccessibilityWindowInfo.box() = Rect().also(::getBoundsInScreen)
        return apps.filter { w ->
            val box = w.box()
            val shared = apps.any { it.id != w.id && !Rect.intersects(it.box(), box) }
            shared && apps.none { it.layer > w.layer && it.box().contains(box.centerX(), box.centerY()) }
        }
    }

    private fun settle() {
        if (app != null) return watch()
        rest()
        if (locks() || onWeb()) listen(QUIET or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    private fun onWeb() = guard.settings.limitWeb && Web.isBrowser(pkg)

    private fun locks() = Edition.GUARDS_SETTINGS && guard.settings.lock && !justTurnedOn && OffSwitch.mayBeOn(pkg)

    /** Dans les réglages d'Android, sur la page qui éteint ou désinstalle Scrouleau : on propose d'abord de rester. */
    private fun checkOffSwitch() {
        if (!screenOn || !locks()) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        if (OffSwitch.isHere(ScreenReader.texts(root), getString(R.string.app_name), getString(R.string.service_description))) {
            veil.showOffSwitch(Rect().also(root::getBoundsInScreen))
        } else veil.close()
    }

    private fun clear() {
        covers.stop()
        if (screenOn && (onWeb() || pkg != null && pkg == home)) veil.open(wholeScreen()) else veil.close()
        tally.hide()
        Edition.trace(this, null)
    }

    /** Écoute détaillée seulement dans les applis surveillées : ailleurs, on ne reçoit presque rien. */
    private fun watch() {
        if (app == null) return
        engine.busy = true
        listen(if (engine.store.taps == 1) DETAILED or AccessibilityEvent.TYPE_VIEW_CLICKED else DETAILED)
        handler.removeCallbacks(tick)
        lastTick = SystemClock.elapsedRealtime()
        handler.post(tick)
    }

    private fun rest() {
        engine.busy = false
        handler.removeCallbacks(tick)
        handler.removeCallbacks(lateRefresh)
        clear()
        listen(QUIET)
    }

    private fun listen(types: Int) {
        val info = serviceInfo ?: return
        if (info.eventTypes == types) return
        info.eventTypes = types
        // Regroupés, les évènements d'un défilement continu se remplacent l'un l'autre et la distance se perd.
        // Ailleurs, chaque milliseconde compte pour voir arriver une appli : seul le contenu des pages est regroupé.
        info.notificationTimeout = if (types and DETAILED == DETAILED || types == QUIET) 0 else PAGES_TIMEOUT_MS
        serviceInfo = info
    }

    private fun refreshSoon() {
        val wait = lastRead + gap() - SystemClock.elapsedRealtime()
        if (wait <= 0) return refresh()
        val at = SystemClock.uptimeMillis() + wait
        if (handler.hasCallbacks(lateRefresh)) {
            if (lateAt <= at) return
            // Prévue pour plus tard, mais maintenant ça presse.
            handler.removeCallbacks(lateRefresh)
        }
        lateAt = at
        handler.postAtTime(lateRefresh, at)
    }

    /** Pas d'identifiant à demander pour aller vite : il faut relire tout l'écran. */
    private fun readsSlowly() = app.let { it == TargetApp.TIKTOK || it != null && it.kind != Kind.KNOWN }

    /** Lire fait travailler l'appli affichée : souvent quand il peut se passer quelque chose, moins pendant un scroll déjà compté. */
    private fun gap(): Long = when {
        sight.doubts || SystemClock.elapsedRealtime() < hurryUntil -> 40
        // Suivre les Reels cachés passe avant : une lecture complète les ferait attendre.
        covers.isFollowing -> FULL_GAP_MS * 2
        onWeb() || readsSlowly() || decision == Decision.FriendVideo -> if (guard.isShut(now())) 150 else 250
        // Fermé, chaque instant où l'on n'a pas vu l'écran changer se voit.
        guard.isShut(now()) -> 80
        surface.scrolls -> FULL_GAP_MS
        else -> 120
    }

    private fun refresh() {
        handler.removeCallbacks(lateRefresh)
        if (!screenOn) return
        if (reading) {
            readAgain = true
            return
        }
        reading = true
        val ask = ask()
        readerHandler.post {
            // L'appli lue peut disparaître pendant la lecture.
            val start = SystemClock.elapsedRealtime()
            val seen = runCatching { look(ask) }.getOrNull()
            val took = SystemClock.elapsedRealtime() - start
            handler.post {
                readMs = took
                onRead(ask, seen, start)
            }
        }
    }

    private fun onRead(ask: Ask, seen: Seen?, askedAt: Long) {
        reading = false
        lastRead = SystemClock.elapsedRealtime()
        if (ask.visit != visit || ask.moment != moment) readAgain = true
        else if (screenOn) {
            if (seen != null) take(seen, askedAt) else if (app != null && !onWeb()) believe(null, askedAt)
            if (forecast.isOpen(SystemClock.elapsedRealtime())) readAgain = true
        }
        if (readAgain) {
            readAgain = false
            refreshSoon()
        }
    }

    private fun take(seen: Seen, askedAt: Long) {
        // Volet de notifications, clavier... : on garde l'état en cours.
        inFront = seen.pkg != SYSTEM_UI && seen.pkg !in keyboards && seen.pkg != packageName
        if (!inFront) return
        foreground(seen.pkg)
        inFront = true
        if (seen.page != null) return takePage(seen.page)
        if (app != null && seen.read != null) {
            marks = seen.marks
            if (seen.guess == null) lastFull = SystemClock.elapsedRealtime() else {
                lastFull = 0
                readAgain = true
            }
            believe(seen.read, askedAt, seen.guess)
        }
    }

    private fun believe(new: ScreenRead?, askedAt: Long, guess: Screen? = null) {
        if (new != null) read = new
        if (new != null && new.tabs.isNotEmpty()) tabs = new.tabs
        val seen = guess ?: new?.let { ScreenClassifier.classify(it.snapshot) }
        if (forecast.holds(SystemClock.elapsedRealtime(), seen, askedAt)) return paint()
        val print = new?.let { ScreenClassifier.print(it.snapshot) }
        val screen = sight.see(SystemClock.elapsedRealtime(), seen, print) ?: return waitClosed()
        val now = now()
        if (screen.surface != surface) {
            surface = screen.surface
            swipes.onEnter(SystemClock.uptimeMillis())
        }
        val decision = guard.onScreen(now, screen)
        if (new != null && guess == null) Diagnostic.record(now, new.snapshot, screen, decision)
        val next = surface == Surface.REELS && swipes.onPage(SystemClock.uptimeMillis(), new?.page) && !veil.isVisible
        render(if (next) guard.onSwipe(now) else decision, swiped = next)
    }

    private fun takePage(seen: PageRead) {
        val bar = seen.bar
        typing = bar != null && bar.text == null
        if (typing) return clear()
        val before = web
        // La barre se cache quand on descend dans la page : on est toujours sur la même.
        val page = if (bar == null) before else Web.page(bar.text.orEmpty())?.takeIf { it.app in guard.settings.apps }
        web = page
        if (app != page?.app) {
            app = page?.app
            settle()
        }
        page?.let { read = ScreenReader.readWeb(seen.window, it.app, bar?.place) }
        val new = page?.screen?.surface ?: Surface.OTHER
        if (new != surface) {
            surface = new
            swipes.onEnter(SystemClock.uptimeMillis())
        }
        val decision = guard.onWebPage(now(), page)
        // Sur ces sites, passer à la vidéo suivante change l'adresse.
        val next = page?.video != null && before?.video != null && before.app == page.app && before.video != page.video
        render(if (next) guard.onSwipe(now()) else decision, swiped = next)
    }

    private fun onScrolled(event: AccessibilityEvent) {
        covers.onScroll()
        if (veil.stops && SystemClock.elapsedRealtime() >= heldUntil) {
            // Fermé, et pourtant ça défile : un doigt a trouvé une bande libre.
            if (veil.isVisible && !onWeb() && seal.onMove(event.eventTime, event.scrollDeltaX, event.scrollDeltaY)) paint()
            return
        }
        if (!surface.scrolls) return
        // Les carrousels et les stories défilent à l'horizontale.
        if (event.scrollDeltaX != 0 && event.scrollDeltaY == 0) return
        swipes.onMove(event.eventTime)
        Diagnostic.recordScroll(now(), event)
        val video = surface == Surface.REELS
        // Dans un navigateur, l'adresse dit quand la vidéo change. Si elle est cachée, c'est la distance.
        if (video && onWeb() && web?.video != null) return
        if (video && !onWeb() && !ScreenReader.isVideoPager(event, app, read?.window?.height() ?: return)) return
        if (video && decision == Decision.FriendVideo && guard.isShut(now())) holdAfterFriend()
        val screens = distance(event).toFloat() / (read?.window?.height()?.takeIf { it > 0 } ?: return)
        if (swipes.onScrollEvent(event.eventTime, video, event.fromIndex, event.toIndex, screens)) render(guard.onSwipe(now()), swiped = true)
    }

    /** Plus rien n'est ouvert après la vidéo d'un pote : un deuxième swipe, même très rapide, ne doit pas passer. */
    private fun holdAfterFriend() {
        heldUntil = SystemClock.elapsedRealtime() + HELD_MS
        paint()
        handler.removeCallbacks(repaint)
        handler.postDelayed(repaint, HELD_MS + 20)
    }

    /** Les pages web donnent leur position, pas leur déplacement. */
    private fun distance(event: AccessibilityEvent): Int {
        if (!onWeb()) return event.scrollDeltaY
        return (event.scrollY - webScrollY).also { webScrollY = event.scrollY }
    }

    private fun tick() {
        val elapsed = SystemClock.elapsedRealtime().let { t -> (t - lastTick).also { lastTick = t } }
        engine.refresh()
        refresh()
        if (app == null || !inFront) return
        render(guard.onTick(now(), elapsed.coerceAtMost(2 * TICK_MS)))
        if (SystemClock.elapsedRealtime() - lastSave > SAVE_EVERY_MS) {
            lastSave = SystemClock.elapsedRealtime()
            save()
        }
    }

    private fun render(decision: Decision, swiped: Boolean = false) {
        this.decision = decision
        atGate = decision is Decision.Gate
        paint(swiped)
    }

    private fun paint(swiped: Boolean = false) {
        val app = app
        if (app == null || typing) return clear()
        val decision = decision
        Edition.trace(this, if (engine.admin) "$surface, $decision, lu en $readMs ms" else null)
        val today = guard.today
        val settings = guard.settings
        val info = VeilInfo(
            app,
            scrolls = today.quotaScrolls,
            scrollsMax = settings.scrollsPerDay,
            minutes = (today.quotaMillis / 60_000).toInt(),
            minutesMax = settings.minutesPerDay,
            pausesLeft = guard.pauseOffer(now()).left,
            inbox = app == TargetApp.INSTAGRAM || app == TargetApp.TIKTOK || app.inbox != null || read?.messages != null,
        )
        val read = read ?: return
        val shut = decision is Decision.Gate || decision is Decision.Blocked
        val now = SystemClock.elapsedRealtime()
        when {
            shut && !forecast.leavesScroll(now) -> {
                if (!veil.isVisible) seal.onShut(SystemClock.uptimeMillis())
                veil.show(decision, info, placeOver(read), next = swiped)
            }
            shut || forecast.goesToScroll(now) || now < heldUntil -> veil.hold(placeOver(read))
            else -> {
                seal.onOpen()
                veil.open(placeOver(read))
            }
        }
        // Après : arrêter le doigt n'attend rien.
        if (decision == Decision.Scrolling && settings.counter) tally.show(info, read.window) else tally.hide()
        val hides = app == TargetApp.INSTAGRAM && surface == Surface.FEED && !onWeb() && !shut &&
            settings.hideFeedReels && !settings.limitFeed && decision != Decision.Paused && !forecast.isOpen(now)
        if (hides) covers.start(read.tabsTop ?: wholeScreen().bottom) else covers.stop()
    }

    /** La place à couvrir. Sans barre d'onglets, jusqu'en bas : une bande libre suffirait pour scroller. */
    private fun placeOver(read: ScreenRead): Rect {
        val place = Rect(read.window).above(wholeScreen().bottom)
        place.above(read.tabsTop)
        read.topTabsBottom?.let { place.top = it }
        // Les onglets restent libres quoi qu'il arrive : c'est par là qu'on rejoint ses messages.
        if (seal.isOn(SystemClock.uptimeMillis())) return place
        // La recherche et les stories de tes potes restent accessibles.
        if (onWeb()) read.searchBottom?.let { place.top = it }
        else when (surface) {
            Surface.EXPLORE -> read.searchBottom
            Surface.FEED -> read.storiesBottom
            else -> null
        }?.let { place.top = it }
        return place
    }

    // --- Boutons de l'écran de blocage

    override fun acceptGate() = render(guard.acceptGate(now()))

    private fun turnAway() {
        if (atGate) guard.declineGate(now())
        atGate = false
    }

    override fun leave() {
        turnAway()
        performGlobalAction(GLOBAL_ACTION_HOME)
        expect(null)
    }

    override fun goBack() {
        turnAway()
        performGlobalAction(GLOBAL_ACTION_BACK)
        expect(null)
    }

    override fun goToMessages() {
        turnAway()
        expect(Surface.MESSAGES)
        if (pkg != INSTAGRAM_LITE && read?.messages?.click() == true) return
        // Les messages de Facebook ont leur propre appli.
        if (app == TargetApp.FACEBOOK && packageManager.getLaunchIntentForPackage(MESSENGER)?.let(::open) == true) return
        // Lecteur ouvert en plein écran : pas d'onglet à toucher. TikTok n'ouvre pas ses messages par une adresse.
        val inbox = app?.inbox?.takeIf { app != TargetApp.TIKTOK || onWeb() } ?: return goBack()
        val targets = when {
            // Instagram Lite mélange messages et scroll : on passe par l'appli normale, sinon par le site.
            pkg == INSTAGRAM_LITE -> listOf(INSTAGRAM, browser())
            app == TargetApp.FACEBOOK && !onWeb() -> listOf(browser())
            else -> listOf(pkg)
        }
        if (targets.filterNotNull().none { open(Intent(Intent.ACTION_VIEW, Uri.parse(inbox)).setPackage(it)) }) goBack()
    }

    private fun browser(): String? = packageManager
        .resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName

    override fun askPause() {
        open(Intent(this, PauseActivity::class.java).putExtra(PauseActivity.RETURN_TO, pkg))
    }

    override fun turnOff() {
        open(Intent(this, OffActivity::class.java))
    }

    private fun open(intent: Intent): Boolean =
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    private fun AccessibilityNodeInfo.click(): Boolean {
        var node: AccessibilityNodeInfo? = this
        while (node != null && !node.isClickable) node = node.parent
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    /** Les menus et boîtes de dialogue envoient le même évènement qu'une activité. */
    private fun isActivity(pkg: String, name: String?): Boolean = name != null && knownActivities.getOrPut("$pkg/$name") {
        try {
            packageManager.getActivityInfo(ComponentName(pkg, name), 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        runCatching { unregisterReceiver(power) }
        handler.removeCallbacksAndMessages(null)
        reader.quitSafely()
        if (::veil.isInitialized) {
            clear()
            veil.drop()
            covers.destroy()
        }
        engine.busy = false
        if (running === this) save()
        running = null
        super.onDestroy()
    }

    private fun now() = engine.now()

    companion object {
        private const val TICK_MS = 1_000L
        private const val FULL_GAP_MS = 500L
        private const val HURRY_MS = 900L
        private const val HELD_MS = 600L
        private const val SAVE_EVERY_MS = 10_000L
        private const val ASK_AGAIN_MS = 30_000L
        private val OFF_SWITCH_CHECKS = listOf(250L, 700L, 1_600L)
        private const val SYSTEM_UI = "com.android.systemui"
        private const val INSTAGRAM = "com.instagram.android"
        private const val INSTAGRAM_LITE = "com.instagram.lite"
        private const val MESSENGER = "com.facebook.orca"
        private const val PAGES_TIMEOUT_MS = 100L
        private const val NEW_FRONT = AccessibilityEvent.WINDOWS_CHANGE_ACTIVE or AccessibilityEvent.WINDOWS_CHANGE_FOCUSED
        private const val QUIET = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
        private const val DETAILED = QUIET or
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
            AccessibilityEvent.TYPE_VIEW_SCROLLED

        /** Le service réellement en marche. Il peut être coché dans les réglages et pourtant planté. */
        var running: GuardService? = null
            private set

        fun isEnabled(context: Context): Boolean = Engine.get(context).store.agreedAt != 0L && isAllowed(context)

        /** Coché dans les réglages d'Android. Sans ton accord, le service ne fait rien. */
        fun isAllowed(context: Context): Boolean {
            val enabled = android.provider.Settings.Secure.getString(
                context.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            val me = ComponentName(context, GuardService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
