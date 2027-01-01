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
import app.noscrool.core.OffSwitch
import app.noscrool.core.ScreenClassifier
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
    private val swipes = SwipeCounter()
    private lateinit var veil: Veil

    private var pkg: String? = null
    private var app: TargetApp? = null
    private var activity: String? = null
    private var surface = Surface.OTHER

    /** La page ouverte dans le navigateur, si c'est un des trois sites. */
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
                val target = TargetApp.of(from) != null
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
                TargetApp.of(from) != null && rootInActiveWindow?.packageName?.toString() == from -> foreground(from)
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
        app = TargetApp.of(new)
        activity = null
        surface = Surface.OTHER
        read = null
        web = null
        typing = false
        guard.onForeground(now(), new)
        if (!OffSwitch.mayBeOn(new)) justTurnedOn = false
        settle()
        save()
    }

    /** La fenêtre active, ou l'appli surveillée qui continue dans l'autre moitié d'un écran partagé. */
    private fun visibleRoot(): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        val name = active?.packageName?.toString()
        return if (active != null && watched(active) || OffSwitch.mayBeOn(name)) active else beside() ?: active
    }

    /** Une appli surveillée, ou un navigateur ouvert sur un des trois sites. */
    private fun watched(root: AccessibilityNodeInfo): Boolean {
        val name = root.packageName?.toString()
        if (TargetApp.of(name) != null) return true
        if (!guard.settings.limitWeb || !Web.isBrowser(name)) return false
        val bar = ScreenReader.addressBar(root) ?: return name == pkg && web != null
        return bar.text?.let(Web::page) != null
    }

    /** @return vrai si une appli surveillée est encore visible à côté : c'est elle qui compte. */
    private fun followBeside(): Boolean {
        foreground(beside()?.packageName?.toString() ?: return false)
        refreshSoon()
        return true
    }

    private fun beside(): AccessibilityNodeInfo? {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
        if (apps.size < 2) return null
        fun AccessibilityWindowInfo.box() = Rect().also(::getBoundsInScreen)
        return apps.firstNotNullOfOrNull { w ->
            val box = w.box()
            val shared = apps.any { it.id != w.id && !Rect.intersects(it.box(), box) }
            val covered = apps.any { it.layer > w.layer && it.box().contains(box.centerX(), box.centerY()) }
            if (shared && !covered) w.root?.takeIf(::watched) else null
        }
    }

    private fun settle() {
        if (app != null) return watch()
        rest()
        if (locks() || onWeb()) listen(QUIET or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    private fun onWeb() = guard.settings.limitWeb && Web.isBrowser(pkg)

    private fun locks() = Edition.GUARDS_SETTINGS && guard.settings.lock && !justTurnedOn && OffSwitch.mayBeOn(pkg)

    /** Dans les réglages d'Android, sur la page qui éteint ou désinstalle NoScrool : on propose d'abord de rester. */
    private fun checkOffSwitch() {
        if (!screenOn || !locks()) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        if (OffSwitch.isHere(ScreenReader.texts(root), getString(R.string.app_name), getString(R.string.service_description))) {
            veil.showOffSwitch(Rect().also(root::getBoundsInScreen))
        } else veil.hide()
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
        veil.hide()
        listen(QUIET)
    }

    private fun listen(types: Int) {
        val info = serviceInfo ?: return
        if (info.eventTypes == types) return
        info.eventTypes = types
        // Regroupés, les évènements d'un défilement continu se remplacent l'un l'autre et la distance se perd.
        info.notificationTimeout = if (types == DETAILED) 0 else QUIET_TIMEOUT_MS
        serviceInfo = info
    }

    private fun refreshSoon() {
        val wait = lastRead + READ_GAP_MS - SystemClock.elapsedRealtime()
        if (wait <= 0) refresh()
        else if (!handler.hasCallbacks(lateRefresh)) handler.postDelayed(lateRefresh, wait)
    }

    private fun refresh() {
        handler.removeCallbacks(lateRefresh)
        if (!screenOn) return
        val root = visibleRoot() ?: return
        val current = root.packageName?.toString() ?: return
        // Volet de notifications, clavier... : on garde l'état en cours.
        if (current == SYSTEM_UI || current in keyboards || current == packageName) return
        foreground(current)
        if (onWeb()) return refreshWeb(root)
        val app = app ?: return
        lastRead = SystemClock.elapsedRealtime()

        val read = ScreenReader.read(root, app, activity).also { read = it }
        val screen = ScreenClassifier.classify(read.snapshot)
        val now = now()
        if (screen.surface != surface) {
            surface = screen.surface
            swipes.onEnter(SystemClock.uptimeMillis())
        }
        val decision = guard.onScreen(now, screen)
        Diagnostic.record(now, read.snapshot, screen, decision)
        render(decision)
    }

    private fun refreshWeb(root: AccessibilityNodeInfo) {
        lastRead = SystemClock.elapsedRealtime()
        val bar = ScreenReader.addressBar(root)
        typing = bar != null && bar.text == null
        if (typing) return veil.hide()
        val before = web
        // La barre se cache quand on descend dans la page : on est toujours sur la même.
        val page = if (bar == null) before else Web.page(bar.text.orEmpty())
        web = page
        if (app != page?.app) {
            app = page?.app
            settle()
        }
        page?.let { read = ScreenReader.readWeb(root, it.app, bar?.place) }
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
        val video = surface == Surface.REELS
        // Dans un navigateur, l'adresse dit quand la vidéo change. Si elle est cachée, c'est la distance.
        if (video && onWeb() && web?.video != null) return
        if (video && !onWeb() && !ScreenReader.isVideoPager(event, read?.window?.height() ?: return)) return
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
        if (app == null || visibleRoot()?.packageName?.toString() != pkg) return
        render(guard.onTick(now(), elapsed.coerceAtMost(2 * TICK_MS)))
        if (SystemClock.elapsedRealtime() - lastSave > SAVE_EVERY_MS) {
            lastSave = SystemClock.elapsedRealtime()
            save()
        }
    }

    private fun render(decision: Decision) {
        val app = app
        atGate = decision is Decision.Gate
        if (app == null || typing || (decision !is Decision.Gate && decision !is Decision.Blocked)) return veil.hide()
        val today = guard.today
        val settings = guard.settings
        val info = VeilInfo(
            app,
            scrolls = today.quotaScrolls,
            scrollsMax = settings.scrollsPerDay,
            minutes = (today.quotaMillis / 60_000).toInt(),
            minutesMax = settings.minutesPerDay,
            pausesLeft = guard.pauseOffer(now()).left,
        )
        val read = read ?: return
        // Sans barre d'onglets, on couvre jusqu'en bas : une bande libre suffirait pour scroller.
        val place = Rect(read.window)
        read.tabsTop?.let { place.bottom = it }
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
        // Lecteur ouvert en plein écran : pas d'onglet à toucher.
        val inbox = when (app) {
            TargetApp.INSTAGRAM -> INSTAGRAM_INBOX
            TargetApp.TIKTOK -> TIKTOK_INBOX.takeIf { onWeb() }
            else -> null
        } ?: return goBack()
        // Instagram Lite mélange messages et scroll : on passe par l'appli normale, sinon par le site.
        val targets = if (pkg == INSTAGRAM_LITE) listOf(INSTAGRAM, browser()) else listOf(pkg)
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
        if (::veil.isInitialized) veil.hide()
        engine.busy = false
        if (running === this) save()
        running = null
        super.onDestroy()
    }

    private fun now() = engine.now()

    companion object {
        private const val TICK_MS = 1_000L
        private const val READ_GAP_MS = 500L
        private const val SAVE_EVERY_MS = 10_000L
        private const val ASK_AGAIN_MS = 30_000L
        private val OFF_SWITCH_CHECKS = listOf(250L, 700L, 1_600L)
        private const val SYSTEM_UI = "com.android.systemui"
        private const val INSTAGRAM = "com.instagram.android"
        private const val INSTAGRAM_LITE = "com.instagram.lite"
        private const val TIKTOK_INBOX = "https://www.tiktok.com/messages"
        private const val INSTAGRAM_INBOX = "https://www.instagram.com/direct/inbox/"
        private const val QUIET_TIMEOUT_MS = 100L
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
