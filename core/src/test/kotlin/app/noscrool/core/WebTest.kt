package app.noscrool.core

import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebTest {
    private fun surface(address: String) = Web.page(address)?.screen?.surface

    @Test
    fun `reconnait les pages a scroller`() {
        assertEquals(Surface.REELS, surface("tiktok.com"))
        assertEquals(Surface.REELS, surface("https://www.tiktok.com/foryou?lang=fr"))
        assertEquals(Surface.REELS, surface("www.tiktok.com/fr/explore"))
        assertEquals(Surface.REELS, surface("m.youtube.com/shorts/AbC-12"))
        assertEquals(Surface.REELS, surface("instagram.com/reels/"))
        assertEquals(Surface.EXPLORE, surface("instagram.com/explore"))
        assertEquals(Surface.FEED, surface("instagram.com"))
        assertEquals(Surface.REELS, surface("www.tiktok.com. Rechercher ou saisir une adresse"), "Firefox")
    }

    @Test
    fun `laisse passer le reste`() {
        assertEquals(Surface.MESSAGES, surface("www.instagram.com/direct/t/123"))
        assertEquals(Surface.MESSAGES, surface("tiktok.com/messages?lang=fr"))
        assertEquals(Surface.OTHER, surface("m.youtube.com/watch?v=abc"))
        assertEquals(Surface.OTHER, surface("youtube.com"))
        assertEquals(Surface.OTHER, surface("instagram.com/un_pote/"))
        assertEquals(Surface.OTHER, surface("vm.tiktok.com/ZNabc/"))
        listOf("lemonde.fr/tiktok.com", "nottiktok.com", "tiktok.com.exemple.fr", "tiktok recettes", "", "Nouvel onglet").forEach {
            assertNull(Web.page(it), it)
        }
    }

    @Test
    fun `reconnait les autres sites`() {
        listOf(
            "x.com/home", "twitter.com", "www.facebook.com", "reddit.com/r/france/", "fr.pinterest.com/pin/123", "www.linkedin.com/feed/",
            "bsky.app", "threads.com", "9gag.com/gag/abc", "www.tumblr.com/dashboard", "xiaohongshu.com/explore",
        ).forEach { assertEquals(Surface.FEED, surface(it), it) }
        listOf("facebook.com/reel/42", "www.facebook.com/reels/", "snapchat.com/spotlight/abc").forEach { assertEquals(Surface.REELS, surface(it), it) }
        listOf("x.com/messages/12", "facebook.com/messages/t/1", "web.snapchat.com", "linkedin.com/messaging/", "reddit.com/chat").forEach {
            assertEquals(Surface.MESSAGES, surface(it), it)
        }
        listOf("x.com/pote/status/12", "reddit.com/r/france/comments/abc/titre", "reddit.com/r/france/s/abc", "facebook.com/groups/12", "linkedin.com", "snapchat.com/add/pote").forEach {
            assertEquals(Surface.OTHER, surface(it), it)
        }
        listOf("netflix.com", "fox.com", "lemonde.fr").forEach { assertNull(Web.page(it), it) }
        assertEquals("42", Web.page("facebook.com/reel/42")?.video)
    }

    @Test
    fun `une adresse n'est pas une recherche`() {
        assertTrue(Web.isAddress("lemonde.fr"))
        assertTrue(Web.isAddress("https://exemple.org/a?b=c"))
        assertFalse(Web.isAddress("recette crêpes"))
        assertFalse(Web.isAddress("Rechercher ou saisir une URL"))
    }

    @Test
    fun `garde l'identifiant exact de la video`() {
        assertEquals("AbC-12", Web.page("https://M.youtube.com/shorts/AbC-12?feature=share")?.video)
        assertEquals("7301", Web.page("www.tiktok.com/@Pote/video/7301?_r=1")?.video)
    }

    @Test
    fun `dans le navigateur, la video d'un pote passe et la suivante non`() {
        val zone = ZoneId.of("Europe/Paris")
        var now = LocalDate.of(2027, 1, 15).atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
        val guard = Guard({ zone }, Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0), DayStats(Day.of(now, zone)))
        guard.onForeground(now, "com.whatsapp")
        now += 5_000
        guard.onForeground(now, "com.android.chrome")
        assertEquals(Decision.Idle, guard.onWebPage(now, null))
        now += 2_000
        assertEquals(Decision.FriendVideo, guard.onWebPage(now, Web.page("tiktok.com/@pote/video/1")))
        assertIs<Decision.Blocked>(guard.onSwipe(now + 5_000))

        guard.onForeground(now + 60_000, "launcher")
        guard.onForeground(now + 70_000, "com.android.chrome")
        assertIs<Decision.Blocked>(guard.onWebPage(now + 70_000, Web.page("tiktok.com")))
        assertEquals(Decision.Idle, guard.onWebPage(now + 80_000, Web.page("lemonde.fr")))
        assertEquals(Decision.Idle, guard.onWebPage(now + 90_000, Web.page("instagram.com/direct/inbox")))
    }
}

class WebFriendTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val start = LocalDate.of(2027, 1, 15).atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
    private val guard = Guard({ zone }, Settings(limitFeed = true, gateSeconds = 0, scrollsPerDay = 0), DayStats(Day.of(start, zone)))

    private fun linkFrom(messenger: String): Long {
        guard.onForeground(start, messenger)
        guard.onForeground(start + 5_000, "com.sec.android.app.sbrowser")
        return start + 6_000
    }

    @Test
    fun `un navigateur qui ne montre que le nom du site laisse passer la video du pote`() {
        listOf("tiktok.com", "instagram.com").forEach { site ->
            guard.onForeground(start, "launcher")
            assertEquals(Decision.FriendVideo, guard.onWebPage(linkFrom("com.whatsapp"), Web.page(site)), site)
        }
    }

    @Test
    fun `mais pas plus de 3 minutes, car la suivante ne se voit pas forcement`() {
        val t = linkFrom("com.whatsapp")
        val page = Web.page("tiktok.com")
        guard.onWebPage(t, page)
        assertEquals(Decision.FriendVideo, guard.onTick(t + 170_000, 170_000))
        assertIs<Decision.Blocked>(guard.onTick(t + 181_000, 11_000))
    }

    @Test
    fun `sans messagerie juste avant, rien n'est offert`() {
        assertIs<Decision.Blocked>(guard.onWebPage(linkFrom("launcher"), Web.page("tiktok.com")))
    }
}

class TrustedClockTest {
    private val anchor = ClockAnchor(time = 1_000_000, uptime = 500, boot = 7)

    @Test
    fun `avancer la date a la main ne change pas l'heure sure`() {
        val tomorrow = ClockReading(wall = 90_000_000, uptime = 2_500, boot = 7, automatic = false)
        assertEquals(1_002_000, TrustedClock.now(tomorrow, anchor))
    }

    @Test
    fun `l'heure du reseau est toujours crue`() {
        assertEquals(42, TrustedClock.now(ClockReading(90_000_000, 2_500, 7, automatic = false, network = 42), anchor))
        assertEquals(90_000_000, TrustedClock.now(ClockReading(90_000_000, 2_500, 7, automatic = true), anchor))
    }

    @Test
    fun `apres un redemarrage, on repart de l'heure du telephone`() {
        assertEquals(90_000_000, TrustedClock.now(ClockReading(90_000_000, 100, 8, automatic = false), anchor))
    }
}
