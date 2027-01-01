package app.noscrool.guard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import app.noscrool.Edition
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.Decision
import app.noscrool.core.Kind
import app.noscrool.core.OffSwitch
import app.noscrool.core.ScreenClassifier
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
import kotlin.math.abs

/** Regarde quelle partie de l'appli est affichée, compte les scrolls, et pose l'écran de blocage. */
class GuardService : AccessibilityService(), VeilActions {
    private val handler = Handler(Looper.getMainLooper())
    private val engine by lazy { Engine.get(this) }
    private val guard get() = engine.guard
    private val counters = TargetApp.entries.associateWith { SwipeCounter() }
    private val swipes get() = counters.getValue(app ?: TargetApp.INSTAGRAM)
    private val sight = Sight()
    private lateinit var veil: Veil
    private lateinit var tally: Tally

    /** Lire l'écran, c'est attendre la réponse de l'appli affichée. À part, pour que le blocage n'attende jamais. */
    private val reader = HandlerThread("lecture").apply { start() }
    private val readerHandler = Handler(reader.looper)
    private var reading = false
    private var readAgain = false

    /** Change à chaque changement d'appli : une lecture commencée avant ne vaut plus rien. */
    private var visit = 0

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
    private var screenOn = true

    /** L'écran d'attente est affiché : en sortir, par n'importe quel bouton, c'est renoncer. */
    private var atGate = false

    /** Tu viens d'allumer le service : la page de réglages sous tes yeux n'est pas une tentative de l'éteindre. */
    private var justTurnedOn = false
    private var askedAt = 0L

    private var lastRead = 0L
    private var lastFull = 0L
    private var readMs = 0L
    private var lastTick = 0L
    private var lastSave = 0L
    private val knownActivities = HashMap<String, Boolean>()
    private var keyboards = emptySet<String>()

    private val tick = object : Runnable {
        override fun run() {
            tick()
            // tick() a pu changer d'appli, et donc relancer ou arrêter le minuteur.
            handler.removeCallbacks(this)
            if (app != null && screenOn) handler.postDelayed(this, TICK_MS)
        }
    }
    private val lateRefresh = Runnable { refresh() }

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
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        registerReceiver(power, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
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
            if (app == null && !OffSwitch.mayBeOn(pkg)) followBeside()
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
                if (isActivity) activity = event.className.toString()
                if (target || onWeb()) return refresh()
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
        }
    }

    /** Revient à chaque ouverture d'une appli surveillée : raté une fois, le blocage resterait éteint sans que tu le saches. */
    private fun askAgreement(event: AccessibilityEvent) {
        if (!screenOn || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val now = SystemClock.elapsedRealtime()
        val again = TargetApp.of(event.packageName?.toString()) != null && now - askedAt > ASK_AGAIN_MS
        if ((askedAt == 0L || again) && open(Intent(this, AgreeActivity::class.java))) askedAt = now
    }

    private fun foreground(new: String) {
        if (new == pkg) return
        pkg = new
        visit++
        inFront = false
        decision = Decision.Idle
        app = guard.settings.watched(new)
        activity = null
        surface = Surface.OTHER
        read = null
        web = null
        typing = false
        guard.onForeground(now(), new)
        if (!OffSwitch.mayBeOn(new)) justTurnedOn = false
        if (app != null) {
            sight.onAppOpened(SystemClock.elapsedRealtime())
            waitClosed()
        }
        settle()
        save()
    }

    /** L'appli charge. Si son premier écran doit être bloqué, on ferme déjà. */
    private fun waitClosed() {
        if (guard.opensClosed(now()) && !isSplit()) veil.curtain() else veil.hide()
    }

    /** La fenêtre active, ou l'appli surveillée qui continue dans l'autre moitié d'un écran partagé. */
    private fun visibleRoot(ask: Ask): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        val name = active?.packageName?.toString()
        return if (active != null && watched(active, ask) || OffSwitch.mayBeOn(name)) active else beside(ask) ?: active
    }

    /** Ce qu'il faut savoir pour lire l'écran hors du fil principal. */
    private class Ask(val visit: Int, val pkg: String?, val activity: String?, val settings: Settings, val onPage: Boolean, val full: Boolean)

    private fun ask(): Ask {
        val sure = app != null && !surface.scrolls && !sight.doubts && !readsSlowly() && !onWeb()
        return Ask(
            visit, pkg, activity, guard.settings, onPage = web != null,
            full = !sure || SystemClock.elapsedRealtime() - lastFull > FULL_GAP_MS,
        )
    }

    /** @param read null dans une appli surveillée si rien n'a changé depuis la lecture complète d'avant */
    private class Seen(val pkg: String, val read: ScreenRead? = null, val page: PageRead? = null)
    private class PageRead(val bar: ScreenReader.AddressBar?, val window: Rect)

    private fun look(ask: Ask): Seen? {
        val root = visibleRoot(ask) ?: return null
        val name = root.packageName?.toString() ?: return null
        val target = ask.settings.watched(name)
        return when {
            target != null -> {
                val same = name == ask.pkg
                if (same && !ask.full && !ScreenReader.mayScroll(root, target)) Seen(name)
                else Seen(name, ScreenReader.read(root, target, ask.activity.takeIf { same }))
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
        } else veil.hide()
    }

    private fun clear() {
        veil.hide()
        tally.hide()
        Edition.trace(this, null)
    }

    /** Écoute détaillée seulement dans les applis surveillées : ailleurs, on ne reçoit presque rien. */
    private fun watch() {
        if (app == null) return
        engine.busy = true
        listen(DETAILED)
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
        info.notificationTimeout = if (types == DETAILED || types == QUIET) 0 else PAGES_TIMEOUT_MS
        serviceInfo = info
    }

    private fun refreshSoon() {
        val wait = lastRead + gap() - SystemClock.elapsedRealtime()
        if (wait <= 0) refresh()
        else if (!handler.hasCallbacks(lateRefresh)) handler.postDelayed(lateRefresh, wait)
    }

    /** Pas d'identifiant à demander pour aller vite : il faut relire tout l'écran. */
    private fun readsSlowly() = app.let { it == TargetApp.TIKTOK || it != null && it.kind != Kind.KNOWN }

    /** Lire fait travailler l'appli affichée : souvent quand il peut se passer quelque chose, moins pendant un scroll déjà compté. */
    private fun gap(): Long = when {
        sight.doubts -> 80
        veil.isVisible || onWeb() || readsSlowly() || decision == Decision.FriendVideo -> 250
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
                onRead(ask, seen)
            }
        }
    }

    private fun onRead(ask: Ask, seen: Seen?) {
        reading = false
        lastRead = SystemClock.elapsedRealtime()
        if (ask.visit != visit) readAgain = true
        else if (screenOn) {
            if (seen != null) take(seen) else if (app != null && !onWeb()) believe(null)
        }
        if (readAgain) {
            readAgain = false
            refreshSoon()
        }
    }

    private fun take(seen: Seen) {
        // Volet de notifications, clavier... : on garde l'état en cours.
        inFront = seen.pkg != SYSTEM_UI && seen.pkg !in keyboards && seen.pkg != packageName
        if (!inFront) return
        foreground(seen.pkg)
        inFront = true
        if (seen.page != null) return takePage(seen.page)
        if (app != null && seen.read != null) {
            lastFull = SystemClock.elapsedRealtime()
            believe(seen.read)
        }
    }

    private fun believe(new: ScreenRead?) {
        if (new != null) read = new
        val screen = sight.see(SystemClock.elapsedRealtime(), new?.let { ScreenClassifier.classify(it.snapshot) }) ?: return waitClosed()
        val now = now()
        if (screen.surface != surface) {
            surface = screen.surface
            swipes.onEnter(SystemClock.uptimeMillis())
        }
        val decision = guard.onScreen(now, screen)
        if (new != null) Diagnostic.record(now, new.snapshot, screen, decision)
        val next = surface == Surface.REELS && swipes.onPage(SystemClock.uptimeMillis(), new?.page) && !veil.isVisible
        render(if (next) guard.onSwipe(now) else decision)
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
        render(if (next) guard.onSwipe(now()) else decision)
    }

    private fun onScrolled(event: AccessibilityEvent) {
        if (!surface.scrolls || veil.isVisible) return
        // Les carrousels et les stories défilent à l'horizontale.
        if (event.scrollDeltaX != 0 && event.scrollDeltaY == 0) return
        swipes.onMove(event.eventTime)
        Diagnostic.recordScroll(now(), event)
        val video = surface == Surface.REELS
        // Dans un navigateur, l'adresse dit quand la vidéo change. Si elle est cachée, c'est la distance.
        if (video && onWeb() && web?.video != null) return
        if (video && !onWeb() && !ScreenReader.isVideoPager(event, app, read?.window?.height() ?: return)) return
        val screens = distance(event).toFloat() / (read?.window?.height()?.takeIf { it > 0 } ?: return)
        if (swipes.onScrollEvent(event.eventTime, video, event.fromIndex, event.toIndex, screens)) render(guard.onSwipe(now()))
    }

    /** Les pages web donnent leur position, pas leur déplacement. */
    private fun distance(event: AccessibilityEvent): Int {
        if (!onWeb()) return abs(event.scrollDeltaY)
        return abs(event.scrollY - webScrollY).also { webScrollY = event.scrollY }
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

    private fun render(decision: Decision) {
        this.decision = decision
        val app = app
        atGate = decision is Decision.Gate
        if (app == null || typing) return clear()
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
        if (decision == Decision.Scrolling && settings.counter) tally.show(info, read.window) else tally.hide()
        if (decision !is Decision.Gate && decision !is Decision.Blocked) return veil.hide()
        // Sans barre d'onglets, on couvre jusqu'en bas : une bande libre suffirait pour scroller.
        val place = Rect(read.window)
        read.tabsTop?.let { place.bottom = it }
        read.topTabsBottom?.let { place.top = it }
        // La recherche et les stories de tes potes restent accessibles.
        if (onWeb()) read.searchBottom?.let { place.top = it }
        else when (surface) {
            Surface.EXPLORE -> read.searchBottom
            Surface.FEED -> read.storiesBottom
            else -> null
        }?.let { place.top = it }
        veil.show(decision, info, place)
    }

    // --- Boutons de l'écran de blocage

    override fun acceptGate() = render(guard.acceptGate(now()))

    private fun turnAway() {
        if (atGate) guard.declineGate(now())
        atGate = false
    }

    override fun leave() {
        turnAway()
        veil.hide()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    override fun goBack() {
        turnAway()
        veil.hide()
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    override fun goToMessages() {
        turnAway()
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
        if (::veil.isInitialized) clear()
        engine.busy = false
        if (running === this) save()
        running = null
        super.onDestroy()
    }

    private fun now() = engine.now()

    companion object {
        private const val TICK_MS = 1_000L
        private const val FULL_GAP_MS = 500L
        private const val SAVE_EVERY_MS = 10_000L
        private const val ASK_AGAIN_MS = 30_000L
        private val OFF_SWITCH_CHECKS = listOf(250L, 700L, 1_600L)
        private const val SYSTEM_UI = "com.android.systemui"
        private const val INSTAGRAM = "com.instagram.android"
        private const val INSTAGRAM_LITE = "com.instagram.lite"
        private const val MESSENGER = "com.facebook.orca"
        private const val PAGES_TIMEOUT_MS = 100L
        private const val QUIET = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
        private const val DETAILED = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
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
