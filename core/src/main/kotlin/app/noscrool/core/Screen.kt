package app.noscrool.core

enum class TargetApp(val label: String, val packages: Set<String>) {
    INSTAGRAM("Instagram", setOf("com.instagram.android", "com.instagram.lite")),
    TIKTOK("TikTok", setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go")),
    YOUTUBE("YouTube", setOf("com.google.android.youtube"));

    companion object {
        fun of(pkg: String?): TargetApp? = entries.firstOrNull { pkg in it.packages }
    }
}

enum class Surface(val scrolls: Boolean) {
    /** Vidéos plein écran : Reels, Shorts, TikTok. */
    REELS(true),

    /** Fil d'accueil Instagram. */
    FEED(true),

    /** Grille Explorer d'Instagram et les posts ouverts depuis cette grille. */
    EXPLORE(true),

    /** Liste de conversations ou conversation ouverte. */
    MESSAGES(false),

    /** Tout le reste : profil, story, vidéo YouTube normale, recherche... */
    OTHER(false),
}

/**
 * @param viaTab l'écran a été ouvert par la barre d'onglets, donc ce n'est pas une vidéo
 * envoyée par quelqu'un.
 */
data class Screen(val surface: Surface, val viaTab: Boolean = false)

/** Ce que le service lit à l'écran. Jamais le contenu des messages. */
data class ScreenSnapshot(
    val app: TargetApp,
    /** Classe de la dernière activité ouverte dans l'appli, si connue. */
    val activity: String? = null,
    /** Identifiants de vues visibles, sans le préfixe "package:id/". */
    val ids: Set<String> = emptySet(),
    /** Identifiants des vues sélectionnées (onglets). */
    val selectedIds: Set<String> = emptySet(),
    /** Libellés des vues sélectionnées, en minuscules. */
    val selectedLabels: Set<String> = emptySet(),
    /** Une liste à défilement vertical occupe presque tout l'écran. */
    val fullScreenPager: Boolean = false,
    /** Instagram Lite, dont les écrans ne portent pas ces identifiants. */
    val lite: Boolean = false,
)

/**
 * Reconnaît l'écran affiché. C'est LE fichier à modifier quand une appli change ses écrans :
 * le mode diagnostic (Réglages) donne les identifiants à mettre ici.
 */
object ScreenClassifier {
    fun classify(s: ScreenSnapshot): Screen = when (s.app) {
        TargetApp.INSTAGRAM -> instagram(s)
        TargetApp.YOUTUBE -> youtube(s)
        TargetApp.TIKTOK -> tiktok(s)
    }

    private val IG_REELS = setOf(
        "clips_viewer_view_pager", "root_clips_layout", "clips_swipe_refresh_container",
    )
    private val IG_MESSAGES = listOf(
        "direct_thread", "direct_inbox", "row_thread_composer", "inbox_refreshable_thread_list",
        "thread_message_list", "row_inbox",
    )
    private val IG_PROFILE = listOf("profile_header", "row_profile_header")
    private val IG_SEARCHING = listOf("row_search_")
    private const val IG_POST = "row_feed_"

    private fun instagram(s: ScreenSnapshot): Screen {
        // Impossible d'y distinguer les messages du reste : toute l'appli compte comme du scroll.
        if (s.lite) return Screen(Surface.REELS, viaTab = true)
        val reelsTab = "clips_tab" in s.selectedIds
        // Avant les messages : le lecteur ouvert depuis une conversation garde une barre de réponse.
        if (s.ids.any { it in IG_REELS }) return Screen(Surface.REELS, viaTab = reelsTab)
        if (s.hasPrefix(IG_MESSAGES) || "direct_tab" in s.selectedIds) return Screen(Surface.MESSAGES)
        if (reelsTab) return Screen(Surface.REELS, viaTab = true)
        if (s.hasPrefix(IG_PROFILE)) return Screen(Surface.OTHER)

        val posts = s.ids.any { it.startsWith(IG_POST) }
        if ("search_tab" in s.selectedIds) {
            val searching = s.hasPrefix(IG_SEARCHING)
            val grid = s.ids.any { it == "grid_card_layout_container" || it.startsWith("explore_") }
            return if (!searching && (posts || grid)) Screen(Surface.EXPLORE, viaTab = true)
            else Screen(Surface.OTHER)
        }
        // Un bouton retour = un post ou un profil précis, pas le fil d'accueil.
        if ("feed_tab" in s.selectedIds && "action_bar_button_back" !in s.ids) {
            return Screen(Surface.FEED, viaTab = true)
        }
        return Screen(Surface.OTHER)
    }

    private val YT_SHORTS = setOf(
        "reel_recycler", "reel_player_page_container", "reel_watch_fragment_root",
        "reel_progress_bar", "reel_player_underlay",
    )

    private fun youtube(s: ScreenSnapshot): Screen =
        if (s.ids.any { it in YT_SHORTS }) Screen(Surface.REELS, viaTab = "shorts" in s.selectedLabels)
        else Screen(Surface.OTHER)

    // TikTok brouille ses identifiants à chaque version : on se fie aux noms d'activités
    // et aux libellés d'onglets (français et anglais).
    private val TT_MESSAGES = setOf("inbox", "messages", "message", "boîte de réception", "activité")
    private val TT_PROFILE = setOf("profile", "profil")

    private fun tiktok(s: ScreenSnapshot): Screen {
        val activity = s.activity.orEmpty().lowercase()
        if (".im." in activity || "chat" in activity) return Screen(Surface.MESSAGES)
        if ("detail" in activity) {
            return Screen(if (s.fullScreenPager) Surface.REELS else Surface.OTHER)
        }
        if (s.hasLabel(TT_MESSAGES)) return Screen(Surface.MESSAGES)
        if (s.hasLabel(TT_PROFILE)) return Screen(Surface.OTHER)
        return if (s.fullScreenPager) Screen(Surface.REELS, viaTab = true) else Screen(Surface.OTHER)
    }

    /** Vrai si le libellé d'un onglet TikTok est celui de la messagerie ("Inbox, 3 new"...). */
    fun isMessagesLabel(label: String): Boolean = matches(label.trim().lowercase(), TT_MESSAGES)

    private fun matches(label: String, names: Set<String>) =
        names.any { label == it || label.startsWith("$it,") || label.startsWith("$it ") }

    private fun ScreenSnapshot.hasLabel(names: Set<String>) = selectedLabels.any { matches(it, names) }

    private fun ScreenSnapshot.hasPrefix(prefixes: List<String>) =
        ids.any { id -> prefixes.any { id.startsWith(it) } }
}
