package app.noscrool.core

import java.time.LocalDate
import java.time.ZoneId

enum class BlockReason { SCROLLS, MINUTES, NIGHT, BREAK }

sealed interface Decision {
    /** Rien à limiter sur cet écran. */
    data object Idle : Decision

    /** Blocage en pause. */
    data object Paused : Decision

    /** Vidéo envoyée par un pote : gratuite, jusqu'au premier swipe. */
    data object FriendVideo : Decision

    /** Scroll autorisé, décompté du quota. */
    data object Scrolling : Decision

    /** Attente avant de scroller. [afterFriend] : tu viens de dépasser la vidéo d'un pote. */
    data class Gate(val seconds: Int, val afterFriend: Boolean) : Decision

    data class Blocked(val reason: BlockReason, val until: Long, val afterFriend: Boolean) : Decision
}

/**
 * Décide, à partir de ce qui est à l'écran, si le scroll passe ou non.
 * Aucune dépendance Android : tout est testable sur la JVM. À n'utiliser que depuis un seul thread.
 */
class Guard(
    /** Relu à chaque fois : le fuseau change en voyage. */
    private val currentZone: () -> ZoneId,
    var settings: Settings,
    today: DayStats,
    pause: Pause? = null,
    /** Changement de jour : range l'ancien et rend le nouveau, déjà entamé si l'heure du téléphone a reculé. */
    private val turnPage: (DayStats, LocalDate) -> DayStats = { _, day -> DayStats(day) },
) {
    var today: DayStats = today
        private set
    var pause: Pause? = pause
        private set

    private val zone: ZoneId get() = currentZone()
    private var pkg: String? = null
    private var app: TargetApp? = null
    private var screen = Screen(Surface.OTHER)

    /** Le dernier endroit parlant était une conversation. */
    private var fromMessages = false

    /** Jusqu'à quand l'arrivée depuis une messagerie vaut "vidéo d'un pote". */
    private var friendLinkUntil = 0L
    private var friend = false
    private var friendMillis = 0L
    private var friendLimit = FRIEND_MS
    private var afterFriend = false

    /** Vidéo arrivée par un lien d'une autre appli, et dernier moment où tu as scrollé après une comme ça. */
    private var byLink = false
    private var passedLinkAt = Long.MIN_VALUE / 2

    /** Sorties de la vidéo d'un pote vers un profil ou un son, d'où l'on peut ouvrir d'autres vidéos. */
    private var leftFriendAt = 0L
    private var detours = 0

    private var gateOpen = false
    private var lastScrollingAt = 0L
    private var sessionMillis = 0L
    private var breakUntil = 0L
    private var last: Decision = Decision.Idle

    /** L'appli au premier plan a changé. */
    fun onForeground(now: Long, newPkg: String) {
        friendLimit = FRIEND_MS
        if (newPkg == pkg) return
        val wasTalking = when {
            app != null -> fromMessages || pkg in MESSENGERS && !screen.surface.scrolls
            // Une appli que tu ne surveilles pas n'est pas lue : on ne sait pas si c'était une conversation.
            else -> pkg in MESSENGERS || TargetApp.of(pkg)?.inbox != null
        }
        pkg = newPkg
        app = settings.watched(newPkg)
        friendLinkUntil = if (wasTalking) now + FRIEND_LINK_MS else 0L
        fromMessages = false
        friend = false
        afterFriend = false
        leftFriendAt = 0L
        screen = Screen(Surface.OTHER)
        movePause(now, inside = app != null)
    }

    /** L'écran s'éteint ou se rallume sur la même appli : la vidéo d'un pote reste celle d'un pote. */
    fun onScreenPower(now: Long, on: Boolean) = movePause(now, inside = on && app != null)

    private fun movePause(now: Long, inside: Boolean) {
        pause = pause?.takeIf { it.isActive(now) }?.let { if (inside) it.inside() else it.outside(now) }
    }

    /** Dans un navigateur, l'appli surveillée dépend de la page ouverte. */
    fun onWebPage(now: Long, page: WebPage?): Decision {
        friendLimit = FRIEND_WEB_MS
        if (app != page?.app) {
            app = page?.app
            friend = false
            afterFriend = false
            screen = Screen(Surface.OTHER)
            movePause(now, inside = app != null)
        }
        return onScreen(now, page?.screen ?: Screen(Surface.OTHER))
    }

    /**
     * L'appli s'ouvre et on ne voit pas encore ce qu'elle affiche : faut-il fermer en attendant ?
     * Sinon le temps qu'elle charge serait du scroll gratuit. Ne compte rien.
     */
    fun opensClosed(now: Long): Boolean {
        val app = app ?: return false
        val first = app.opensOn ?: return false
        return now >= friendLinkUntil && settings.watches(app, first) && isShut(now)
    }

    /** Le scroll est-il fermé en ce moment dans cette appli, où que tu sois dedans ? Ne compte rien. */
    fun isShut(now: Long): Boolean {
        if (app == null) return false
        roll(now)
        return !isPaused(now) && (blockReason(now) != null || gateIsShut(now))
    }

    fun onScreen(now: Long, new: Screen): Decision {
        if (new != screen) {
            screen = new
            when (new.surface) {
                Surface.MESSAGES -> {
                    // Depuis la liste, un doigt sur l'onglet Reels ressemble à une vidéo reçue : il faut une conversation.
                    fromMessages = !new.viaTab
                    friendLinkUntil = 0L
                    friend = false
                    afterFriend = false
                }

                Surface.REELS -> if (friend && !new.viaTab) backToFriend(now) else {
                    val sent = fromMessages && !new.viaTab
                    // Scroller, repasser par WhatsApp et revenir sur l'onglet ne rend pas la suivante gratuite.
                    val again = new.viaTab && now - passedLinkAt < LINK_AGAIN_MS
                    byLink = !sent && now < friendLinkUntil && !again
                    friend = sent || byLink
                    if (friend) gift(now)
                    leftFriendAt = 0L
                    detours = 0
                    fromMessages = false
                    friendLinkUntil = 0L
                }

                // Instagram affiche parfois le fil une fraction de seconde avant d'ouvrir un lien.
                Surface.FEED, Surface.EXPLORE -> if (now >= friendLinkUntil) {
                    fromMessages = false
                    friend = false
                    afterFriend = false
                } else if (!new.viaTab) {
                    // Page web dont on ne voit que le nom du site, ouverte depuis une conversation.
                    friend = true
                    gift(now)
                    friendLinkUntil = 0L
                }

                Surface.OTHER -> if (friend) leftFriendAt = now
            }
        }
        return decide(now)
    }

    private fun gift(now: Long) {
        friendMillis = 0
        today = roll(now).copy(friendVideos = today.friendVideos + 1)
    }

    /** Aller voir le profil et revenir, c'est permis une fois. Ensuite, rien ne dit que c'est encore la même vidéo. */
    private fun backToFriend(now: Long) {
        val away = leftFriendAt != 0L && now - leftFriendAt > BLINK_MS
        leftFriendAt = 0L
        if (away && ++detours > MAX_DETOURS) {
            friend = false
            afterFriend = true
        }
    }

    fun onSwipe(now: Long): Decision {
        when (decide(now)) {
            Decision.FriendVideo -> {
                if (byLink) passedLinkAt = now
                friend = false
                afterFriend = true
            }

            Decision.Scrolling -> count(now, scrolls = 1)
            Decision.Paused -> count(now, scrolls = 1, paused = true)
            else -> Unit
        }
        return decide(now)
    }

    /** À appeler régulièrement tant qu'une appli surveillée est à l'écran. */
    fun onTick(now: Long, elapsed: Long): Decision {
        when (decide(now)) {
            Decision.Scrolling -> {
                if (now - lastScrollingAt > settings.breakMinutes * 60_000L) sessionMillis = 0
                lastScrollingAt = now
                count(now, millis = elapsed)
                sessionMillis += elapsed
                if (sessionMillis >= settings.sessionMinutes * 60_000L) {
                    sessionMillis = 0
                    breakUntil = now + settings.breakMinutes * 60_000L
                }
            }

            Decision.Paused -> count(now, millis = elapsed, paused = true)

            // Une appli ne dit pas toujours qu'on est passé à la vidéo suivante : le cadeau a une fin.
            Decision.FriendVideo -> {
                friendMillis += elapsed
                if (friendMillis > friendLimit) {
                    friend = false
                    afterFriend = true
                }
            }

            else -> Unit
        }
        return decide(now)
    }

    fun acceptGate(now: Long): Decision {
        gateOpen = true
        afterFriend = false
        lastScrollingAt = now
        return decide(now)
    }

    fun declineGate(now: Long) {
        today = roll(now).copy(gatesDeclined = today.gatesDeclined + 1)
    }

    fun pauseOffer(now: Long): PauseOffer =
        PauseOffer.of(settings, roll(now).pauses, settings.isNight(now, zone))

    fun isPaused(now: Long): Boolean = pause?.isActive(now) == true

    /** @return false s'il ne reste plus de pause aujourd'hui. */
    fun startPause(now: Long, minutes: Int): Boolean {
        val offer = pauseOffer(now)
        if (!offer.available || minutes !in offer.durations) return false
        pause = Pause(until = now + minutes * 60_000L)
        today = today.copy(pauses = today.pauses + 1)
        return true
    }

    fun stopPause() {
        pause = null
    }

    /** Le blocage vient de se rallumer : ce qui a été regardé pendant qu'il était éteint. */
    fun addUnguarded(now: Long, millis: Long) {
        today = roll(now).run { copy(unguardedMillis = unguardedMillis + millis) }
    }

    /** Mode admin : repart d'une autre journée, sans attente ni coupure en cours. */
    fun restart(now: Long, stats: DayStats) {
        today = stats.copy(day = Day.of(now, zone))
        pause = null
        gateOpen = false
        breakUntil = 0L
        sessionMillis = 0L
    }

    /** Statistiques du jour, remises à zéro si la journée a changé. */
    fun roll(now: Long): DayStats {
        val day = Day.of(now, zone)
        if (day != today.day) today = turnPage(today, day)
        return today
    }

    private fun count(now: Long, scrolls: Int = 0, millis: Long = 0, paused: Boolean = false) {
        today = today.add(app ?: return, scrolls, millis, paused, night = settings.inNightHours(now, zone), dawn = now - Day.start(now, zone) < HALF_DAY_MS)
    }

    private fun decide(now: Long): Decision {
        roll(now)
        val d = evaluate(now)
        if (d is Decision.Gate && last !is Decision.Gate) today = today.copy(gatesShown = today.gatesShown + 1)
        if (d is Decision.Blocked && last !is Decision.Blocked) today = today.copy(blocks = today.blocks + 1)
        last = d
        return d
    }

    private fun evaluate(now: Long): Decision {
        val app = app ?: return Decision.Idle
        if (!settings.watches(app, screen.surface)) return Decision.Idle
        if (isPaused(now)) return Decision.Paused
        if (friend) return Decision.FriendVideo

        blockReason(now)?.let { (reason, until) -> return Decision.Blocked(reason, until, afterFriend) }

        val shut = gateIsShut(now)
        return if (afterFriend || shut) Decision.Gate(settings.gateSeconds, afterFriend) else Decision.Scrolling
    }

    private fun gateIsShut(now: Long): Boolean {
        if (gateOpen && now - lastScrollingAt > GATE_MEMORY_MS) gateOpen = false
        return !gateOpen && settings.gateSeconds > 0
    }

    private fun blockReason(now: Long): Pair<BlockReason, Long>? = when {
        settings.isNight(now, zone) -> BlockReason.NIGHT to settings.nightEndsAt(now, zone)
        today.quotaScrolls >= settings.scrollsPerDay -> BlockReason.SCROLLS to quotaBackAt(now)
        today.quotaMillis >= settings.minutesPerDay * 60_000L -> BlockReason.MINUTES to quotaBackAt(now)
        now < breakUntil -> BlockReason.BREAK to breakUntil
        else -> null
    }

    /** Le quota se recharge à 4 h, mais le scroll ne rouvre qu'à la fin de la nuit. */
    private fun quotaBackAt(now: Long): Long {
        val start = Day.nextStart(now, zone)
        return if (settings.isNight(start, zone)) settings.nightEndsAt(start, zone) else start
    }

    companion object {
        /** Après l'attente, tu peux aller répondre à un message et revenir sans la refaire. */
        const val GATE_MEMORY_MS = 3 * 60_000L
        private const val HALF_DAY_MS = 12 * 3_600_000L
        const val FRIEND_LINK_MS = 8_000L
        private const val FRIEND_MS = 10 * 60_000L

        /** Un site montre encore moins bien quand la vidéo change. */
        private const val FRIEND_WEB_MS = 3 * 60_000L
        private const val LINK_AGAIN_MS = 5 * 60_000L

        /** Un écran mal lu une fraction de seconde n'est pas une sortie. */
        private const val BLINK_MS = 1_500L
        private const val MAX_DETOURS = 1

        /** Un lien ouvert depuis ces applis compte comme une vidéo de pote. */
        val MESSENGERS = setOf(
            "com.whatsapp", "com.whatsapp.w4b", "com.facebook.orca", "com.discord",
            "org.telegram.messenger", "org.thoughtcrime.securesms", "com.snapchat.android",
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.beeper.android",
        )
    }
}
