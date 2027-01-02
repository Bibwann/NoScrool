package app.noscrool.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForecastTest {
    private val forecast = Forecast()
    private val dm = Screen(Surface.MESSAGES, viaTab = true)
    private val reels = Screen(Surface.REELS, viaTab = true)

    @Test
    fun `toucher un onglet a scroll arrete le doigt jusqu'a ce que l'ecran change`() {
        forecast.expect(0, Surface.MESSAGES, Surface.REELS)
        assertTrue(forecast.goesToScroll(1))
        assertTrue(forecast.holds(100, dm), "l'ancien écran est encore là")
        assertTrue(forecast.holds(150, null), "entre les deux")
        assertFalse(forecast.holds(200, reels))
        assertFalse(forecast.goesToScroll(201), "c'est l'écran qu'on croit maintenant")
    }

    @Test
    fun `quitter le scroll efface le blocage avant que l'appli ait bouge`() {
        forecast.expect(0, Surface.REELS, null)
        assertTrue(forecast.leavesScroll(1))
        assertTrue(forecast.holds(300, reels))
        assertFalse(forecast.holds(Forecast.PATIENCE_MS, reels), "toujours là : le geste n'a rien donné")
        assertFalse(forecast.leavesScroll(Forecast.PATIENCE_MS))
    }

    @Test
    fun `une reponse en retard decrit un ecran deja passe`() {
        forecast.expect(0, Surface.MESSAGES, Surface.REELS)
        val late = Forecast.PATIENCE_MS + 400
        assertTrue(forecast.holds(late, dm, askedAt = 100), "demandé juste après le geste")
        assertTrue(forecast.goesToScroll(late))
        assertFalse(forecast.holds(late, dm, askedAt = Forecast.PATIENCE_MS))
    }

    @Test
    fun `une appli qui ne repond plus n'arrete pas le doigt pour toujours`() {
        forecast.expect(0, Surface.MESSAGES, Surface.REELS)
        assertFalse(forecast.goesToScroll(Forecast.LIMIT_MS))
    }

    @Test
    fun `arriver ailleurs que prevu, c'est l'ecran qui a raison`() {
        forecast.expect(0, Surface.MESSAGES, Surface.FEED)
        assertFalse(forecast.holds(50, Screen(Surface.OTHER)))
        assertFalse(forecast.isOpen(51))
    }

    @Test
    fun `retoucher l'onglet ou l'on est deja n'annonce rien`() {
        forecast.expect(0, Surface.FEED, Surface.FEED)
        assertFalse(forecast.isOpen(1))
    }

    @Test
    fun `chaque onglet mene quelque part`() {
        fun tab(app: TargetApp, id: String?, label: String) = ScreenClassifier.tab(app, id, label)?.surface
        assertEquals(Surface.REELS, tab(TargetApp.INSTAGRAM, "clips_tab", "reels"))
        assertEquals(Surface.MESSAGES, tab(TargetApp.INSTAGRAM, "direct_tab", "messages"))
        assertNull(tab(TargetApp.INSTAGRAM, "row_feed_button_like", "j'aime"))
        assertEquals(Surface.REELS, tab(TargetApp.YOUTUBE, null, "shorts"))
        assertEquals(Surface.OTHER, tab(TargetApp.YOUTUBE, null, "accueil"))
        assertEquals(Surface.REELS, tab(TargetApp.TIKTOK, null, "accueil"))
        assertEquals(Surface.MESSAGES, tab(TargetApp.TIKTOK, null, "boîte de réception"))
        assertEquals(Surface.REELS, tab(TargetApp.SNAPCHAT, "ngs_spotlight_icon_container", "spotlight"))
        assertEquals(Surface.OTHER, tab(TargetApp.SNAPCHAT, "ngs_camera_icon_container", "caméra"))
        assertEquals(Surface.FEED, tab(TargetApp.X, null, "accueil"))
        assertEquals(Surface.OTHER, tab(TargetApp.X, null, "notifications, 3 nouvelles"))
        assertEquals(Surface.REELS, tab(TargetApp.KWAI, null, "accueil"))
        assertNull(tab(TargetApp.TWITCH, null, "accueil"), "on n'y limite que les vidéos verticales")
    }

    @Test
    fun `un coup d'oeil dit la meme chose que la lecture complete, ou rien`() {
        val marks = listOf("clips_viewer_view_pager", ScreenClassifier.IG_BACK, "clips_tab", "feed_tab", "search_tab", "direct_tab", "profile_tab")
        var sure = 0
        for (mask in 0 until (1 shl marks.size)) {
            val seen = marks.filterIndexedTo(HashSet()) { i, _ -> mask shr i and 1 == 1 }
            // Un seul onglet est choisi à la fois.
            if (seen.count { it.endsWith("_tab") } > 1) continue
            val guess = ScreenClassifier.glance(TargetApp.INSTAGRAM, seen) ?: continue
            sure++
            assertEquals(ScreenClassifier.classify(ScreenSnapshot(TargetApp.INSTAGRAM, null, seen, seen)), guess, "$seen")
        }
        assertTrue(sure > 5)
        assertNull(ScreenClassifier.glance(TargetApp.INSTAGRAM, setOf("search_tab")), "la grille ou une recherche : il faut lire")
        assertNull(ScreenClassifier.glance(TargetApp.YOUTUBE, setOf("reel_recycler")))
    }

    @Test
    fun `un ecran vide est en train de charger`() {
        assertNull(ScreenClassifier.print(ScreenSnapshot(TargetApp.X, "com.twitter.android.MainActivity")))
        assertNull(ScreenClassifier.print(ScreenSnapshot(TargetApp.INSTAGRAM, "com.instagram.mainactivity.MainActivity")))
        assertNull(ScreenClassifier.print(ScreenSnapshot(TargetApp.X, null, selectedLabels = setOf("accueil"))), "ses onglets, pas encore son fil")
        assertTrue(ScreenClassifier.print(ScreenSnapshot(TargetApp.INSTAGRAM, null, setOf("camera_root"))) != null)
    }

    @Test
    fun `une video du fil se reconnait a sa description`() {
        listOf("Reel de lea", "Reel by lea, 12 likes", "Vidéo Reels", "lea's reel. Reel de lea").forEach { assertTrue(ScreenClassifier.isReelPost(it), it) }
        listOf("Photo de lea", "Carrousel de lea", "Irréelle", "Reeling in").forEach { assertFalse(ScreenClassifier.isReelPost(it), it) }
    }

    @Test
    fun `le compteur de messages ne change pas le nom de l'onglet`() {
        assertEquals("messages", ScreenClassifier.tabName("Messages, 3 nouveaux"))
        assertEquals("rechercher et explorer", ScreenClassifier.tabName(" Rechercher et explorer "))
    }
}

class SealTest {
    private val seal = Seal()

    @Test
    fun `l'elan d'avant le blocage n'est pas une triche`() {
        seal.onShut(0)
        for (t in 16L..900L step 16) assertFalse(seal.onMove(t, 0, 60))
        assertFalse(seal.isOn(900))
    }

    @Test
    fun `defiler depuis une bande libre la ferme`() {
        seal.onShut(0)
        assertTrue(seal.onMove(1_000, 0, 30))
        assertTrue(seal.isOn(1_001))
        assertTrue(seal.onMove(1_016, 0, 30), "tant que ça bouge, ça reste fermé")
        assertFalse(seal.isOn(1_016 + Seal.SEAL_MS))
    }

    @Test
    fun `passer les stories sur le cote reste permis`() {
        seal.onShut(0)
        assertFalse(seal.onMove(1_000, 80, 0))
        assertFalse(seal.onMove(1_016, 80, 3))
    }

    @Test
    fun `rien a fermer quand c'est ouvert`() {
        assertFalse(seal.onMove(1_000, 0, 90))
        seal.onShut(2_000)
        seal.onOpen()
        assertFalse(seal.onMove(3_000, 0, 90))
    }
}
