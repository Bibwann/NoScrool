package app.noscrool.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Les applis lues à leurs onglets et à leur forme, sans identifiants. */
class ShapeTest {
    private val tabFeed = Screen(Surface.FEED, viaTab = true)
    private val free = Screen(Surface.OTHER)

    private fun see(
        app: TargetApp, tab: String? = null, title: String? = null, list: Boolean = true, fullPage: Boolean = false, back: Boolean = false,
        over: Boolean = false, typing: Boolean = false, field: Field? = null, pager: Boolean = false, activity: String? = null, lite: Boolean = false,
    ) = ScreenClassifier.classify(
        ScreenSnapshot(
            app, activity, selectedLabels = setOfNotNull(tab), fullScreenPager = pager, lite = lite,
            shape = Shape(list, fullPage, back || over, over, typing, title), field = field,
        ),
    )

    @Test
    fun `le fil est un fil, meme quand les onglets se cachent`() {
        assertEquals(tabFeed, see(TargetApp.X, tab = "accueil. nouveaux éléments"))
        assertEquals(tabFeed, see(TargetApp.X))
        assertEquals(tabFeed, see(TargetApp.FACEBOOK, tab = "accueil, onglet 1 sur 6"))
        assertEquals(tabFeed, see(TargetApp.REDDIT, tab = "home"))
        assertEquals(tabFeed, see(TargetApp.FACEBOOK, lite = true, list = false))
        assertNull(see(TargetApp.X, list = false), "rien d'affiché pour l'instant")
    }

    @Test
    fun `les messages passent, quel que soit l'indice`() {
        val inbox = Screen(Surface.MESSAGES, viaTab = true)
        val talk = Screen(Surface.MESSAGES)
        assertEquals(inbox, see(TargetApp.X, tab = "messages, 3 non lus"))
        assertEquals(inbox, see(TargetApp.BLUESKY, title = "chats"))
        assertEquals(inbox, see(TargetApp.LINKEDIN, tab = "home", title = "messagerie"))
        assertEquals(talk, see(TargetApp.X, back = true, field = Field.MESSAGE))
        assertEquals(talk, see(TargetApp.REDDIT, back = true, field = Field.MESSAGE, typing = true))
        assertEquals(talk, see(TargetApp.TUMBLR, activity = "com.tumblr.messenger.ConversationActivity"))
        assertEquals(tabFeed, see(TargetApp.X, activity = "com.chatty.MainActivity"), "seul le nom de l'écran compte")
    }

    @Test
    fun `un post ouvert, un profil et les notifications sont libres`() {
        assertEquals(free, see(TargetApp.X, back = true))
        assertEquals(free, see(TargetApp.REDDIT, back = true, field = Field.COMMENT))
        assertEquals(free, see(TargetApp.THREADS, tab = "profil"))
        assertEquals(free, see(TargetApp.FACEBOOK, tab = "marketplace, tab 4 of 6"))
        assertEquals(free, see(TargetApp.PINTEREST, title = "notifications"))
        assertEquals(free, see(TargetApp.X, typing = true))
    }

    @Test
    fun `certaines pages ouvertes sont encore un fil`() {
        val page = Screen(Surface.FEED)
        listOf(TargetApp.PINTEREST, TargetApp.REDDIT, TargetApp.NINEGAG).forEach { assertEquals(page, see(it, back = true), it.label) }
    }

    @Test
    fun `les videos plein ecran`() {
        val tab = Screen(Surface.REELS, viaTab = true)
        val opened = Screen(Surface.REELS)
        assertEquals(opened, see(TargetApp.X, pager = true, back = true))
        assertEquals(opened, see(TargetApp.X, pager = true, back = true, field = Field.MESSAGE), "barre de réponse sous la vidéo d'un pote")
        assertEquals(tab, see(TargetApp.FACEBOOK, tab = "reels, tab 2 of 6", fullPage = true))
        assertEquals(opened, see(TargetApp.FACEBOOK, fullPage = true, over = true, field = Field.COMMENT))
        assertEquals(opened, see(TargetApp.X, fullPage = true, over = true))
        assertEquals(tabFeed, see(TargetApp.FACEBOOK, tab = "home, tab 1 of 6", fullPage = true), "une grande photo dans le fil")
        assertEquals(tab, see(TargetApp.KWAI, fullPage = true))
        assertEquals(tab, see(TargetApp.TWITCH, pager = true))
    }

    @Test
    fun `une grande photo ne transforme pas une page en video`() {
        assertEquals(Screen(Surface.MESSAGES), see(TargetApp.X, fullPage = true, over = true, field = Field.MESSAGE), "dans une conversation")
        assertEquals(Screen(Surface.MESSAGES), see(TargetApp.KWAI, fullPage = true, field = Field.MESSAGE), "même dans une appli de vidéos")
        assertEquals(free, see(TargetApp.X, fullPage = true, back = true), "dans un post")
        assertEquals(free, see(TargetApp.X, fullPage = true, over = true, field = Field.COMMENT), "dans un post avec sa barre de réponse")
    }

    @Test
    fun `un direct ou une video longue ne comptent pas`() {
        listOf(TargetApp.TWITCH, TargetApp.BILIBILI, TargetApp.DAILYMOTION).forEach { assertEquals(free, see(it), it.label) }
    }

    @Test
    fun `dans Snapchat, seul Spotlight compte`() {
        fun snap(vararg ids: String, selected: String? = null, field: Field? = null) = ScreenClassifier.classify(
            ScreenSnapshot(TargetApp.SNAPCHAT, ids = ids.toSet(), selectedIds = setOfNotNull(selected), field = field),
        )
        assertEquals(Screen(Surface.REELS, viaTab = true), snap("spotlight_container", "ngs_spotlight_icon_container"))
        assertEquals(Screen(Surface.REELS), snap("spotlight_container"), "ouvert depuis une conversation")
        assertEquals(Screen(Surface.MESSAGES, viaTab = true), snap("ngs_chat_icon_container", selected = "ngs_chat_icon_container"))
        assertEquals(Screen(Surface.MESSAGES), snap("whatever", field = Field.MESSAGE))
        assertEquals(free, snap("camera_capture_button"))
        assertNull(snap())
    }

    @Test
    fun `les mots reconnus, en francais et en anglais`() {
        listOf("Messages", "Inbox, 3 new", "Chat", "Messagerie").forEach { assertTrue(ScreenClassifier.isMessagesLabel(it), it) }
        listOf("Chateau", "Message de Léa", "Accueil").drop(0).forEach {
            assertEquals(it == "Message de Léa", ScreenClassifier.isMessagesLabel(it), it)
        }
        listOf("Back", "Retour", "Revenir en haut de la page", "Navigate up").forEach { assertTrue(ScreenClassifier.isBack(it), it) }
        assertFalse(ScreenClassifier.isBack("Background"))
        listOf("Ajouter un commentaire…", "Join the conversation", "Post your reply", "Répondre à Léa").forEach {
            assertTrue(ScreenClassifier.isCommentBar(it), it)
        }
        assertFalse(ScreenClassifier.isCommentBar("Écris un message"))
        assertNull(ScreenClassifier.title("Léa"), "le nom d'un pote n'est jamais gardé")
        assertNull(ScreenClassifier.title("Messages de Léa"))
        assertEquals("messages", ScreenClassifier.title("Messages"))
    }
}
