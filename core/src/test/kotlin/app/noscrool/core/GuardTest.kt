package app.noscrool.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val ZONE: ZoneId = ZoneId.of("Europe/Paris")
private const val IG = "com.instagram.android"
private const val TT = "com.zhiliaoapp.musically"
private const val YT = "com.google.android.youtube"
private const val LAUNCHER = "com.sec.android.app.launcher"
private const val WHATSAPP = "com.whatsapp"

private val REELS_TAB = Screen(Surface.REELS, viaTab = true)
private val REELS = Screen(Surface.REELS)
private val FEED = Screen(Surface.FEED, viaTab = true)
private val DM = Screen(Surface.MESSAGES)
private val INBOX = Screen(Surface.MESSAGES, viaTab = true)
private val OTHER = Screen(Surface.OTHER)

private fun at(hour: Int, minute: Int = 0, day: Int = 15): Long =
    LocalDateTime.of(2027, 1, day, hour, minute).atZone(ZONE).toInstant().toEpochMilli()

private class Phone(settings: Settings = Settings(limitFeed = true, gateSeconds = 0), var now: Long = at(15)) {
    val guard = Guard({ ZONE }, settings, DayStats(Day.of(now, ZONE)))

    fun open(pkg: String) = guard.onForeground(now, pkg)
    fun see(screen: Screen) = guard.onScreen(now, screen)
    fun swipe(): Decision { now += 2_000; return guard.onSwipe(now) }
    fun watch(seconds: Int): Decision {
        var d: Decision = Decision.Idle
        repeat(seconds) { now += 1_000; d = guard.onTick(now, 1_000) }
        return d
    }
    fun wait(minutes: Int) { now += minutes * 60_000L }
}

class GuardTest {
    @Test
    fun `le quota de scrolls bloque puis se recharge le lendemain`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 3))
        p.open(IG)
        assertEquals(Decision.Scrolling, p.see(REELS_TAB))
        assertEquals(Decision.Scrolling, p.swipe())
        assertEquals(Decision.Scrolling, p.swipe())
        val d = assertIs<Decision.Blocked>(p.swipe())
        assertEquals(BlockReason.SCROLLS, d.reason)
        assertEquals(at(7, day = 16), d.until, "rechargé à 4 h, mais la nuit dure jusqu'à 7 h")

        p.swipe()
        assertEquals(3, p.guard.today.scrolls, "un swipe sous l'écran de blocage ne compte pas")
        assertEquals(1, p.guard.today.blocks)

        p.now = at(9, day = 16)
        assertEquals(Decision.Scrolling, p.see(REELS_TAB))
        assertEquals(0, p.guard.today.scrolls)
    }

    @Test
    fun `le quota est commun aux trois applis`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 2))
        p.open(IG); p.see(REELS_TAB); p.swipe()
        p.open(LAUNCHER)
        p.open(TT); p.see(REELS_TAB); p.swipe()
        p.open(LAUNCHER)
        p.open(YT)
        assertIs<Decision.Blocked>(p.see(REELS_TAB))
    }

    @Test
    fun `les messages restent ouverts quota epuise et la nuit`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 1))
        p.open(IG); p.see(REELS_TAB); p.swipe()
        assertIs<Decision.Blocked>(p.see(FEED))
        assertEquals(Decision.Idle, p.see(DM))
        p.now = at(23, 30)
        assertEquals(Decision.Idle, p.see(DM))
        assertEquals(BlockReason.NIGHT, assertIs<Decision.Blocked>(p.see(REELS_TAB)).reason)
    }

    @Test
    fun `la video d'un pote passe meme quota epuise mais pas la suivante`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 1))
        p.open(IG); p.see(REELS_TAB); p.swipe()

        p.see(DM)
        assertEquals(Decision.FriendVideo, p.see(REELS))
        assertEquals(Decision.FriendVideo, p.watch(40))
        assertTrue(assertIs<Decision.Blocked>(p.swipe()).afterFriend)

        p.see(DM)
        assertEquals(Decision.FriendVideo, p.see(REELS), "la vidéo suivante envoyée par le pote passe aussi")
        assertEquals(2, p.guard.today.friendVideos)
        assertEquals(1, p.guard.today.scrolls)
        assertEquals(0, p.guard.today.millis)
    }

    @Test
    fun `depasser la video d'un pote avec du quota demande confirmation`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 5))
        p.open(IG); p.see(DM); p.see(REELS)
        assertEquals(Decision.Gate(5, afterFriend = true), p.swipe())
        assertEquals(Decision.Scrolling, p.guard.acceptGate(p.now))
    }

    @Test
    fun `voir le profil de l'auteur ne fait pas perdre la video du pote`() {
        val p = Phone()
        p.open(IG); p.see(DM); p.see(REELS); p.see(OTHER)
        assertEquals(Decision.FriendVideo, p.see(REELS))
        assertEquals(1, p.guard.today.friendVideos)
    }

    @Test
    fun `par le profil, on ne peut pas enchainer d'autres videos`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0))
        fun detour() { p.now += 5_000; p.see(OTHER); p.now += 5_000 }
        p.open(IG); p.see(DM)
        assertEquals(Decision.FriendVideo, p.see(REELS))
        detour()
        assertEquals(Decision.FriendVideo, p.see(REELS))
        detour()
        assertTrue(assertIs<Decision.Blocked>(p.see(REELS)).afterFriend)
        p.see(DM)
        assertEquals(Decision.FriendVideo, p.see(REELS), "depuis la conversation, elle repasse")
    }

    @Test
    fun `un ecran mal lu un instant ne compte pas comme une sortie`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0))
        p.open(IG); p.see(DM); p.see(REELS)
        repeat(5) { p.see(OTHER); p.now += 500; assertEquals(Decision.FriendVideo, p.see(REELS)) }
    }

    @Test
    fun `scroller puis repasser par WhatsApp ne rend pas l'onglet gratuit`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0))
        fun fromWhatsApp(screen: Screen): Decision { p.open(WHATSAPP); p.now += 3_000; p.open(TT); return p.see(screen) }
        assertEquals(Decision.FriendVideo, fromWhatsApp(REELS_TAB))
        assertEquals(Decision.FriendVideo, fromWhatsApp(REELS_TAB), "sans scroller, chaque lien passe")
        assertIs<Decision.Blocked>(p.swipe())
        assertIs<Decision.Blocked>(fromWhatsApp(REELS_TAB))
        assertEquals(Decision.FriendVideo, fromWhatsApp(REELS), "un vrai lien s'ouvre hors de l'onglet")
        p.wait(6)
        assertEquals(Decision.FriendVideo, fromWhatsApp(REELS_TAB))
    }

    @Test
    fun `verrouiller le telephone garde la video du pote`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0))
        p.open(IG); p.see(DM); p.see(REELS)
        p.guard.onScreenPower(p.now, on = false); p.wait(5)
        p.guard.onScreenPower(p.now, on = true)
        assertEquals(Decision.FriendVideo, p.see(REELS))
    }

    @Test
    fun `passer des messages a l'onglet Reels n'est pas une video de pote`() {
        val p = Phone()
        p.open(IG); p.see(DM)
        assertEquals(Decision.Scrolling, p.see(REELS_TAB))
        p.see(DM); p.see(FEED)
        assertEquals(Decision.Scrolling, p.see(REELS))
    }

    @Test
    fun `l'onglet Reels touche depuis la liste des messages n'offre rien, meme lu trop tot`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0))
        p.open(IG); p.see(DM); p.see(INBOX)
        // La vidéo est là avant que l'onglet soit marqué comme choisi.
        assertIs<Decision.Blocked>(p.see(REELS))
        assertIs<Decision.Blocked>(p.see(REELS_TAB))
        assertEquals(0, p.guard.today.friendVideos)
    }

    @Test
    fun `la video d'un pote ne reste pas gratuite plus de 10 minutes`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0))
        p.open(IG); p.see(DM); p.see(REELS)
        assertEquals(Decision.FriendVideo, p.watch(600))
        assertIs<Decision.Blocked>(p.watch(1))
        p.see(DM)
        assertEquals(Decision.FriendVideo, p.see(REELS), "la suivante repart de zéro")
        assertEquals(Decision.FriendVideo, p.watch(100))
    }

    @Test
    fun `une appli s'ouvre fermee si son premier ecran le serait`() {
        fun Phone.closed(pkg: String): Boolean { open(pkg); return guard.opensClosed(now) }
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0))
        assertTrue(p.closed(IG))
        assertTrue(p.closed(TT))
        assertFalse(p.closed(YT), "l'accueil de YouTube est libre")
        p.open(WHATSAPP)
        assertFalse(p.closed(IG), "un lien reçu s'ouvre sans attendre")
        assertEquals(0, p.guard.today.blocks, "rien n'est compté")

        assertFalse(Phone().closed(IG), "il reste du quota")
        assertTrue(Phone(Settings(limitFeed = true, gateSeconds = 8)).closed(IG), "l'attente n'a pas été faite")
        assertFalse(Phone(Settings(gateSeconds = 0, scrollsPerDay = 0, limitFeed = false)).closed(IG))
    }

    @Test
    fun `un lien recu sur WhatsApp passe, l'appli ouverte depuis l'accueil non`() {
        val p = Phone()
        p.open(WHATSAPP); p.open(TT)
        assertEquals(Decision.FriendVideo, p.see(REELS_TAB))

        p.open(WHATSAPP); p.open(IG)
        p.see(FEED) // le fil apparaît un instant au démarrage
        p.now += 1_500
        assertEquals(Decision.FriendVideo, p.see(REELS))

        p.open(WHATSAPP); p.open(LAUNCHER); p.open(YT)
        assertEquals(Decision.Scrolling, p.see(REELS))

        p.open(WHATSAPP); p.open(YT); p.see(OTHER)
        p.now += 60_000
        assertEquals(Decision.Scrolling, p.see(REELS), "trop tard, ce n'est plus le lien")
    }

    @Test
    fun `un lien TikTok recu dans les messages Instagram passe`() {
        val p = Phone()
        p.open(IG); p.see(DM); p.open(TT)
        assertEquals(Decision.FriendVideo, p.see(REELS))
    }

    @Test
    fun `l'attente est demandee une fois puis memorisee`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 8))
        p.open(IG)
        assertEquals(Decision.Gate(8, afterFriend = false), p.see(REELS_TAB))
        p.watch(10)
        assertEquals(0, p.guard.today.millis, "l'attente ne mange pas le quota")
        p.guard.acceptGate(p.now)
        p.watch(5)
        p.see(DM); p.wait(2)
        assertEquals(Decision.Scrolling, p.see(REELS_TAB))
        p.see(DM); p.wait(4)
        assertIs<Decision.Gate>(p.see(REELS_TAB))
        assertEquals(2, p.guard.today.gatesShown)
    }

    @Test
    fun `une session trop longue impose une coupure`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, sessionMinutes = 10, breakMinutes = 15))
        p.open(TT); p.see(REELS_TAB)
        assertEquals(Decision.Scrolling, p.watch(599))
        assertEquals(BlockReason.BREAK, assertIs<Decision.Blocked>(p.watch(1)).reason)
        p.wait(14)
        assertIs<Decision.Blocked>(p.see(REELS_TAB))
        p.wait(2)
        assertEquals(Decision.Scrolling, p.see(REELS_TAB))
    }

    @Test
    fun `par defaut le fil Instagram est libre, seuls ses Reels sont caches`() {
        assertTrue(Settings().hideFeedReels)
        val p = Phone(Settings(gateSeconds = 0, scrollsPerDay = 0))
        p.open(IG)
        assertFalse(p.guard.opensClosed(p.now))
        assertEquals(Decision.Idle, p.see(FEED))
        assertIs<Decision.Blocked>(p.see(REELS_TAB))
    }

    @Test
    fun `le quota de minutes bloque`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, minutesPerDay = 5))
        p.open(IG); p.see(FEED)
        assertEquals(Decision.Scrolling, p.watch(299))
        assertEquals(BlockReason.MINUTES, assertIs<Decision.Blocked>(p.watch(1)).reason)
        assertEquals(5, p.guard.today.minutes)
    }

    @Test
    fun `une pause leve le blocage sans toucher au quota et finit seule`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 1))
        p.open(IG); p.see(REELS_TAB); p.swipe()
        assertTrue(p.guard.startPause(p.now, 5))
        assertEquals(Decision.Paused, p.swipe())
        assertEquals(Decision.Paused, p.watch(60))
        assertEquals(1, p.guard.today.quotaScrolls)
        assertEquals(2, p.guard.today.scrolls)
        p.wait(5)
        assertIs<Decision.Blocked>(p.see(REELS_TAB))
    }

    @Test
    fun `quitter les applis plus de deux minutes ferme la pause`() {
        val p = Phone()
        p.open(LAUNCHER)
        p.guard.startPause(p.now, 15)
        p.wait(4)
        assertTrue(p.guard.isPaused(p.now), "elle attend que tu arrives dans l'appli")
        p.open(IG); p.see(REELS_TAB)
        p.open(WHATSAPP); p.wait(1); p.open(IG)
        assertTrue(p.guard.isPaused(p.now))
        p.guard.onScreenPower(p.now, on = false); p.wait(3)
        assertFalse(p.guard.isPaused(p.now))
        p.guard.onScreenPower(p.now, on = true)
        assertFalse(p.guard.isPaused(p.now), "revenir ne la rouvre pas")
    }

    @Test
    fun `les pauses sont limitees et de plus en plus lentes`() {
        val p = Phone(Settings(pausesPerDay = 3))
        val waits = List(3) { p.guard.pauseOffer(p.now).waitSeconds.also { p.guard.startPause(p.now, 5) } }
        assertEquals(listOf(10, 30, 60), waits)
        assertFalse(p.guard.startPause(p.now, 5))
        p.now = at(23)
        assertEquals(listOf(5), p.guard.pauseOffer(p.now).durations)
    }

    @Test
    fun `a minuit le quota ne se recharge pas`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 1, nightEnabled = false), now = at(23, 50))
        p.open(TT); p.see(REELS_TAB); p.swipe()
        p.now = at(0, 30, day = 16)
        assertEquals(at(4, day = 16), assertIs<Decision.Blocked>(p.see(REELS_TAB)).until)
        assertTrue(p.guard.today.nightMillis == 0L)
        p.now = at(4, 1, day = 16)
        assertEquals(Decision.Scrolling, p.see(REELS_TAB))
    }

    @Test
    fun `une appli decochee est ignoree`() {
        val p = Phone(Settings(gateSeconds = 0, apps = setOf(TargetApp.TIKTOK), limitFeed = false))
        p.open(IG)
        assertEquals(Decision.Idle, p.see(REELS_TAB))
    }
}

class SettingsTest {
    private val base = Settings(scrollsPerDay = 60, minutesPerDay = 30)

    @Test
    fun `plus strict tout de suite, plus souple demain`() {
        val now = base.tightenedBy(base.copy(scrollsPerDay = 200, minutesPerDay = 15, gateSeconds = 0, apps = emptySet()))
        assertEquals(60, now.scrollsPerDay)
        assertEquals(15, now.minutesPerDay)
        assertEquals(8, now.gateSeconds)
        assertEquals(base.apps, now.apps)
    }

    @Test
    fun `la nuit ne peut que s'allonger tout de suite`() {
        val longer = base.copy(nightStart = 21 * 60, nightEnd = 8 * 60)
        assertEquals(21 * 60, base.tightenedBy(longer).nightStart)
        val shifted = base.copy(nightStart = 23 * 60 + 30, nightEnd = 9 * 60)
        assertEquals(base.nightStart, base.tightenedBy(shifted).nightStart)
        assertTrue(base.tightenedBy(base.copy(nightEnabled = false)).nightEnabled)
        assertTrue(base.copy(nightEnabled = false).tightenedBy(base).nightEnabled)
    }

    @Test
    fun `bornes de la nuit`() {
        assertFalse(base.isNight(at(22, 29), ZONE))
        assertTrue(base.isNight(at(22, 30), ZONE))
        assertTrue(base.isNight(at(3), ZONE))
        assertFalse(base.isNight(at(7), ZONE))
        assertEquals(at(7, day = 16), base.nightEndsAt(at(23), ZONE))
        assertEquals(at(7), base.nightEndsAt(at(2), ZONE))
    }
}

class SwipeCounterTest {
    private fun run(vararg events: Triple<Long, Int, Int>, pager: Boolean = true): Int {
        val c = SwipeCounter().apply { onEnter(0) }
        return events.count { (t, from, to) -> c.onScrollEvent(t, pager, from, to) }
    }

    @Test
    fun `une rafale compte pour un`() {
        assertEquals(2, run(Triple(1000, -1, -1), Triple(1050, -1, -1), Triple(1100, -1, -1), Triple(2000, -1, -1), pager = false))
    }

    @Test
    fun `le positionnement a l'ouverture ne compte pas`() {
        assertEquals(0, run(Triple(100, 0, 0), Triple(300, 0, 0)))
    }

    @Test
    fun `avec des index, des swipes colles comptent chacun`() {
        assertEquals(
            3,
            run(Triple(100, 0, 0), Triple(1000, 0, 1), Triple(1100, 1, 1), Triple(1200, 1, 2), Triple(1300, 2, 2), Triple(1400, 3, 3)),
        )
    }

    @Test
    fun `revenir au meme index ne compte pas`() {
        assertEquals(0, run(Triple(100, 0, 0), Triple(1000, 0, 1), Triple(1200, 0, 0)))
    }

    @Test
    fun `des coups de pouce enchaines dans un fil se comptent a la distance`() {
        val c = SwipeCounter().apply { onEnter(0) }
        fun fling(from: Long, screens: Float) = (0 until 10).count { c.onScrollEvent(from + it * 50, false, screens = screens / 10) }
        assertEquals(1, fling(1_000, 2.5f), "un seul coup de pouce, même fort")
        assertEquals(1, fling(1_500, 2.5f), "le suivant, sans pause")
        assertEquals(1, fling(3_000, 1f), "après une pause")
    }

    @Test
    fun `des videos enchainees sans index se comptent une par une`() {
        val c = SwipeCounter().apply { onEnter(0) }
        assertEquals(3, (0 until 30).count { c.onScrollEvent(1_000L + it * 50, true, screens = 0.1f) })
    }

    /** Vidéos posées une par une : l'appli donne la première et la dernière visibles, et la distance. */
    private fun pager() = SwipeCounter().apply {
        onEnter(0)
        onScrollEvent(1_000, true, 0, 0)
    }

    @Test
    fun `la video suivante compte sans attendre qu'elle se cale`() {
        val c = pager()
        assertFalse(c.onScrollEvent(3_000, true, 0, 1, 0.3f))
        assertFalse(c.onScrollEvent(3_100, true, 0, 1, 0.3f))
        assertTrue(c.onScrollEvent(3_200, true, 0, 1, 0.3f))
        assertFalse(c.onScrollEvent(3_300, true, 1, 1, 0.1f), "elle se cale : déjà comptée")
        assertTrue(c.onScrollEvent(5_000, true, 2, 2, 1f), "trop rapide pour avoir été vue en chemin")
    }

    @Test
    fun `le tout premier scroll compte, meme sans avoir vu la premiere video posee`() {
        val c = SwipeCounter().apply { onEnter(0) }
        val first = listOf(0.35f to 1, 0.4f to 1, 0.25f to 0)
        assertEquals(1, first.withIndex().count { (i, e) -> c.onScrollEvent(2_000L + i * 100, true, if (e.second == 0) 1 else 0, 1, e.first) })
        val back = SwipeCounter().apply { onEnter(0) }
        assertFalse(back.onScrollEvent(2_000, true, 4, 5, -0.3f))
        assertTrue(back.onScrollEvent(2_100, true, 4, 4, -0.7f), "vers le haut aussi")
        val opening = SwipeCounter().apply { onEnter(0) }
        assertFalse(opening.onScrollEvent(100, true, 0, 1, 0.5f))
        assertFalse(opening.onScrollEvent(300, true, 1, 1, 0.5f), "l'appli se place toute seule")
    }

    @Test
    fun `hesiter entre deux videos ne compte pas`() {
        val c = pager()
        assertFalse(c.onScrollEvent(3_000, true, 0, 1, 0.4f))
        assertFalse(c.onScrollEvent(3_100, true, 0, 1, -0.4f))
        assertFalse(c.onScrollEvent(3_200, true, 0, 0))
        assertFalse(c.onScrollEvent(5_000, true, 0, 1, 0.4f), "on repart de zéro")
    }

    @Test
    fun `des videos enchainees sans se caler comptent toutes`() {
        val c = pager()
        assertEquals(3, (0 until 30).count { c.onScrollEvent(3_000L + it * 50, true, it / 10, it / 10 + 1, 0.1f) })
        assertFalse(c.onScrollEvent(4_500, true, 3, 3))
    }
}

class SwipeByPageTest {
    private val c = SwipeCounter().apply { onEnter(0) }

    @Test
    fun `une appli muette est suivie a ses pages`() {
        assertFalse(c.onPage(2_000, 1), "la première page est celle où l'on arrive")
        assertFalse(c.onPage(2_200, 1))
        assertFalse(c.onPage(2_300, null), "illisible un instant")
        assertTrue(c.onPage(2_500, 2))
        assertTrue(c.onPage(4_000, 1))
    }

    @Test
    fun `une video deja comptee ne l'est pas deux fois`() {
        c.onPage(900, 1)
        c.onMove(2_000)
        assertTrue(c.onScrollEvent(2_000, true, 0, 1))
        assertFalse(c.onPage(2_200, 2))
        assertTrue(c.onPage(2_900, 3), "celle-ci n'a pas été annoncée")
    }

    @Test
    fun `une video reconnue avant de se caler ne compte pas deux fois`() {
        c.onScrollEvent(1_000, true, 0, 0)
        c.onPage(1_100, 1)
        c.onMove(3_000)
        assertFalse(c.onScrollEvent(3_000, true, 0, 1, 0.5f))
        assertTrue(c.onPage(3_050, 2), "vue au centre de l'écran")
        assertFalse(c.onScrollEvent(3_150, true, 1, 1, 0.5f))
        assertTrue(c.onScrollEvent(5_000, true, 2, 2, 1f))
    }

    @Test
    fun `une page remplacee sans doigt sur l'ecran n'est pas un scroll`() {
        c.onPage(900, 1)
        c.onMove(1_000)
        assertFalse(c.onPage(20_000, 2))
    }
}

class SightTest {
    private val sight = Sight()

    @Test
    fun `entre deux onglets, on garde ce qu'on savait`() {
        assertEquals(FEED, sight.see(0, FEED))
        assertEquals(FEED, sight.see(100, null))
        assertEquals(FEED, sight.see(900, null))
        assertEquals(REELS_TAB, sight.see(1_000, REELS_TAB))
    }

    @Test
    fun `mais pas longtemps`() {
        sight.see(0, FEED)
        sight.see(100, null)
        assertTrue(sight.doubts)
        assertEquals(OTHER, sight.see(100 + Sight.HOLD_MS, null))
        assertFalse(sight.doubts)
    }

    @Test
    fun `une appli qui s'ouvre a plus de temps`() {
        sight.onAppOpened(0)
        assertEquals(null, sight.see(2_000, null))
        assertEquals(OTHER, sight.see(3_000, null))
    }

    @Test
    fun `un ecran inconnu qui ne bouge plus est cru plus vite`() {
        sight.see(0, FEED)
        assertEquals(FEED, sight.see(100, null, print = 1), "il vient d'arriver")
        assertEquals(FEED, sight.see(300, null, print = 2), "il change encore")
        assertEquals(FEED, sight.see(400, null, print = 2))
        assertEquals(OTHER, sight.see(300 + Sight.STILL_MS, null, print = 2))
    }

    @Test
    fun `un ecran qui charge n'est jamais fini`() {
        sight.see(0, FEED)
        for (t in 100L..900L step 100) assertEquals(FEED, sight.see(t, null, print = null), "à $t ms")
    }

    @Test
    fun `a l'ouverture, un ecran inconnu et fixe rend la main`() {
        sight.onAppOpened(0)
        assertEquals(null, sight.see(100, null, print = 5))
        assertEquals(null, sight.see(700, null, print = 5))
        assertEquals(OTHER, sight.see(100 + Sight.OPENING_STILL_MS, null, print = 5))
    }
}

class ScreenClassifierTest {
    private fun ig(vararg ids: String, tab: String? = null) =
        ScreenClassifier.classify(ScreenSnapshot(TargetApp.INSTAGRAM, ids = ids.toSet(), selectedIds = setOfNotNull(tab)))

    private fun tt(activity: String = "com.ss.android.ugc.aweme.splash.SplashActivity", label: String? = null, pager: Boolean = true) =
        ScreenClassifier.classify(ScreenSnapshot(TargetApp.TIKTOK, activity, selectedLabels = setOfNotNull(label), fullScreenPager = pager))

    @Test
    fun instagram() {
        assertEquals(REELS_TAB, ig("clips_viewer_view_pager", tab = "clips_tab"))
        assertEquals(REELS, ig("clips_viewer_view_pager", "row_thread_composer_edittext"))
        assertEquals(DM, ig("direct_thread_header", "row_thread_composer_edittext"))
        assertEquals(DM, ig("whatever", tab = "direct_tab"))
        assertEquals(FEED, ig("row_feed_button_like", tab = "feed_tab"))
        assertEquals(OTHER, ig("row_feed_button_like", "action_bar_button_back", tab = "feed_tab"))
        assertEquals(OTHER, ig("profile_header_bio_text", tab = "profile_tab"))
        assertEquals(OTHER, ig("reel_viewer_root"), "les stories ne sont pas du scroll infini")
        assertEquals(Surface.EXPLORE, ig("grid_card_layout_container", tab = "search_tab")?.surface)
        assertEquals(OTHER, ig("row_search_user_container", tab = "search_tab"))
        assertEquals(INBOX, ig("direct_inbox_list", "tab_bar", tab = "direct_tab"))
        assertEquals(FEED, ig("row_feed_button_like"), "le fil cache la barre d'onglets quand on descend")
        assertEquals(null, ig("loading_spinner"))
    }

    @Test
    fun youtube() {
        fun yt(vararg ids: String) = ScreenClassifier.classify(ScreenSnapshot(TargetApp.YOUTUBE, ids = ids.toSet()))
        assertEquals(REELS, yt("reel_recycler"))
        assertEquals(OTHER, yt("watch_player", "results"))
        assertEquals(null, yt(), "rien d'affiché encore")
    }

    @Test
    fun tiktok() {
        assertEquals(REELS_TAB, tt(label = "accueil"))
        assertEquals(DM, tt(label = "boîte de réception, 3 nouvelles"))
        assertEquals(OTHER, tt(label = "profil"))
        assertEquals(null, tt(pager = false), "entre deux écrans")
        assertEquals(REELS_TAB, tt(label = "accueil", pager = false), "lecteur non reconnu")
        assertEquals(REELS_TAB, tt(label = "pour toi", pager = false))
        assertEquals(OTHER, tt(label = "profil", pager = false))
        assertEquals(DM, tt(activity = "com.ss.android.ugc.aweme.im.sdk.chat.ChatRoomActivity", pager = false))
        assertEquals(REELS, tt(activity = "com.ss.android.ugc.aweme.detail.ui.DetailActivity"))
    }
}

class HealthReportTest {
    private val d0 = LocalDate.of(2027, 1, 1)
    private fun day(i: Int, min: Int, night: Int = 0) = DayStats(d0.plusDays(i.toLong()), nightMillis = night * 60_000L)
        .copy(perApp = mapOf(TargetApp.TIKTOK to AppUse(min * 3, min * 60_000L)))

    @Test
    fun `sans historique, pas d'analyse inventee`() {
        assertEquals(Level.INFO, HealthReport.of(emptyList()).single().level)
    }

    @Test
    fun `niveaux selon la moyenne`() {
        fun level(min: Int) = HealthReport.of(List(7) { day(it, min) }).first().level
        assertEquals(Level.GOOD, level(30))
        assertEquals(Level.WATCH, level(45))
        assertEquals(Level.HIGH, level(90))
    }

    @Test
    fun `nuit et tendance`() {
        val report = HealthReport.of(List(7) { day(it, 50) } + List(7) { day(7 + it, 30, if (it < 2) 12 else 0) })
        assertTrue(report.any { it.title == "Scroll la nuit : 2 nuits sur 7" && "12 min" in it.detail })
        assertTrue(report.any { it.title == "20 min de moins par jour" && it.level == Level.GOOD })
    }

    @Test
    fun `pas de faux reconfort quand le blocage etait eteint`() {
        val report = HealthReport.of(List(7) { day(it, 0).copy(unguardedMillis = 30 * 60_000L) })
        assertEquals("Bilan incomplet", report.first().title)
        assertTrue("210 min" in report.first().detail)
        assertTrue(report.none { it.level == Level.GOOD })
    }

    @Test
    fun `une nuit a cheval sur 4 h ne compte qu'une fois, et une minute ne compte pas`() {
        val late = HealthReport.of(List(7) { day(it, 20, if (it == 2) 8 else 0).copy(dawnMillis = if (it == 3) 7 * 60_000L else 0) })
        assertTrue(late.any { it.title == "Scroll la nuit : 1 nuit sur 7" && "15 min" in it.detail })
        val quick = HealthReport.of(List(7) { day(it, 20, 1) })
        assertTrue(quick.any { it.title == "Presque rien la nuit" && it.level == Level.GOOD })
    }

    @Test
    fun `le quota est commun a toutes les applis`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 3))
        p.open("com.twitter.android")
        assertEquals(Decision.Scrolling, p.see(Screen(Surface.FEED, viaTab = true)))
        p.swipe()
        p.open("com.snapchat.android")
        assertEquals(Decision.Idle, p.see(Screen(Surface.MESSAGES, viaTab = true)))
        p.see(REELS_TAB)
        p.swipe()
        p.open("com.reddit.frontpage")
        p.see(Screen(Surface.FEED, viaTab = true))
        assertIs<Decision.Blocked>(p.swipe())
        assertEquals(mapOf(TargetApp.X to 1, TargetApp.SNAPCHAT to 1, TargetApp.REDDIT to 1), p.guard.today.perApp.mapValues { it.value.scrolls })
    }

    @Test
    fun `les options d'Instagram ne touchent pas les autres fils`() {
        val s = Settings(limitFeed = false, limitExplore = false)
        assertFalse(s.watches(TargetApp.INSTAGRAM, Surface.FEED))
        assertTrue(s.watches(TargetApp.X, Surface.FEED))
    }

    @Test
    fun `un lien recu dans Snapchat passe, sauf en sortant de Spotlight`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0))
        p.open("com.snapchat.android")
        p.see(OTHER)
        p.open(TT)
        assertEquals(Decision.FriendVideo, p.see(Screen(Surface.REELS)))

        p.open("com.snapchat.android")
        p.see(REELS_TAB)
        p.open(TT)
        assertIs<Decision.Blocked>(p.see(Screen(Surface.REELS)))
    }

    @Test
    fun `une appli decochee n'est pas lue, et ses liens restent ceux d'un pote`() {
        val p = Phone(Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0, apps = setOf(TargetApp.TIKTOK)))
        p.open(IG)
        assertEquals(Decision.Idle, p.see(REELS_TAB))
        p.open(TT)
        assertEquals(Decision.FriendVideo, p.see(Screen(Surface.REELS)))
    }
}
