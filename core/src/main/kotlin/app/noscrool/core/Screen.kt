package app.noscrool.core

enum class Surface(val scrolls: Boolean) {
    /** Vidéos plein écran : Reels, Shorts, TikTok, Spotlight. */
    REELS(true),

    /** Fil d'accueil : Instagram, X, Reddit... */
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
 * envoyée par quelqu'un. Pour les messages : c'est la liste, pas une conversation ouverte.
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
    /** Des vidéos plein écran qui s'enchaînent. */
    val fullScreenPager: Boolean = false,
    /** Instagram Lite et Facebook Lite, dont les écrans ne disent rien d'eux. */
    val lite: Boolean = false,
    /** Ce qui suit ne sert qu'aux applis lues à leur forme. */
    val shape: Shape = Shape(),
    /** Un champ où écrire, en bas de l'écran. */
    val field: Field? = null,
    /** Les grandes vues du fil Instagram, pour le diagnostic : identifiant et premier mot de leur description. */
    val media: Set<String> = emptySet(),
)

/** À quoi sert le champ du bas : sans ça, une conversation et un post se ressemblent. */
enum class Field { MESSAGE, COMMENT }

data class Shape(
    /** Une liste qui défile de haut en bas occupe le gros de l'écran. */
    val list: Boolean = false,
    /** Un élément de cette liste remplit l'écran à lui seul : c'est une vidéo, pas un fil. */
    val fullPage: Boolean = false,
    /** Un bouton retour : on a ouvert quelque chose de précis. */
    val back: Boolean = false,
    /** Ce bouton est posé sur la liste, comme sur une vidéo, et pas dans une barre au-dessus. */
    val backOver: Boolean = false,
    /** Tu es en train d'écrire. */
    val typing: Boolean = false,
    /** Titre de l'écran, s'il fait partie de ceux qu'on connaît. Les autres ne sont pas gardés. */
    val title: String? = null,
)

/**
 * Reconnaît l'écran affiché. C'est LE fichier à modifier quand une appli change ses écrans :
 * le mode diagnostic (Réglages) donne les identifiants à mettre ici.
 */
object ScreenClassifier {
    /** @return null si rien n'est reconnu : écran inconnu, ou transition entre deux écrans */
    fun classify(s: ScreenSnapshot): Screen? = when (s.app) {
        TargetApp.INSTAGRAM -> instagram(s)
        TargetApp.YOUTUBE -> youtube(s)
        TargetApp.TIKTOK -> tiktok(s)
        TargetApp.SNAPCHAT -> snapchat(s)
        else -> shaped(s)
    }

    /** Où mène un onglet, d'après son identifiant ou son nom. Null si on ne sait pas. */
    fun tab(app: TargetApp, id: String?, label: String): Screen? = when (app) {
        TargetApp.INSTAGRAM -> when (id) {
            "feed_tab" -> Screen(Surface.FEED, viaTab = true)
            "search_tab" -> Screen(Surface.EXPLORE, viaTab = true)
            "clips_tab" -> Screen(Surface.REELS, viaTab = true)
            "direct_tab" -> Screen(Surface.MESSAGES, viaTab = true)
            "profile_tab" -> Screen(Surface.OTHER)
            else -> null
        }
        TargetApp.YOUTUBE -> when {
            matches(label, setOf("shorts")) -> Screen(Surface.REELS, viaTab = true)
            matches(label, HOME + PROFILE + YT_TABS) -> Screen(Surface.OTHER)
            else -> null
        }
        TargetApp.TIKTOK -> when {
            matches(label, TT_INBOX) -> Screen(Surface.MESSAGES, viaTab = true)
            matches(label, PROFILE) -> Screen(Surface.OTHER)
            matches(label, HOME + TT_FRIENDS) -> Screen(Surface.REELS, viaTab = true)
            else -> null
        }
        TargetApp.SNAPCHAT -> when {
            id == SC_INBOX || matches(label, MESSAGES) -> Screen(Surface.MESSAGES, viaTab = true)
            matches(label, setOf("spotlight")) || id == "ngs_spotlight_icon_container" -> Screen(Surface.REELS, viaTab = true)
            id?.startsWith("ngs_") == true -> Screen(Surface.OTHER)
            else -> null
        }
        else -> when {
            matches(label, MESSAGES) -> Screen(Surface.MESSAGES, viaTab = true)
            matches(label, OWN_PLACES) -> Screen(Surface.OTHER)
            matches(label, CLIPS_TAB) -> Screen(Surface.REELS, viaTab = true)
            matches(label, HOME) -> Screen(if (app.kind == Kind.CLIPS) Surface.REELS else Surface.FEED, viaTab = true).takeIf { app.kind != Kind.WATCH }
            else -> null
        }
    }

    /** La description d'une vidéo du fil : « Reel de… », « Vidéo Reels… ». */
    fun isReelPost(label: String): Boolean = REEL_POST.containsMatchIn(label.trim().lowercase())

    private val REEL_POST = Regex("^((vidéo|video) )?reels?\\b|\\breels? (de|by|par) ")

    /** Le nom d'un onglet sans ce qui change : "Messages, 3 nouveaux" reste "messages". */
    fun tabName(label: String): String = label.trim().lowercase().takeWhile { it.isLetter() || it == ' ' || it == '\'' || it == '’' }.trim()

    /** De quoi voir si un écran inconnu a fini de changer. Null s'il a l'air de charger : vide, ou des onglets sans contenu. */
    fun print(s: ScreenSnapshot): Int? = when {
        s.ids.isEmpty() && s.selectedLabels.isEmpty() && s.field == null && s.shape == Shape() -> null
        s.app.kind != Kind.KNOWN && s.selectedLabels.isNotEmpty() && !s.shape.list -> null
        else -> listOf(s.ids, s.selectedIds, s.selectedLabels, s.shape, s.field, s.activity).hashCode()
    }

    /** Les vues qui disent qu'un lecteur de Reels est là. */
    val IG_REELS = setOf(
        "clips_viewer_view_pager", "root_clips_layout", "clips_swipe_refresh_container",
    )
    private val IG_THREAD = listOf("direct_thread", "row_thread_composer", "thread_message_list")
    private val IG_INBOX = listOf("direct_inbox", "inbox_refreshable_thread_list", "row_inbox")
    private val IG_TABS = setOf("tab_bar", "feed_tab", "clips_tab", "search_tab", "direct_tab", "profile_tab")
    private val IG_STORY = listOf("reel_viewer_")
    private val IG_PROFILE = listOf("profile_header", "row_profile_header")
    private val IG_SEARCHING = listOf("row_search_")
    private const val IG_POST = "row_feed_"

    private fun instagram(s: ScreenSnapshot): Screen? {
        // Impossible d'y distinguer les messages du reste : toute l'appli compte comme du scroll.
        if (s.lite) return Screen(Surface.REELS, viaTab = true)
        val reelsTab = "clips_tab" in s.selectedIds
        // Avant les messages : le lecteur ouvert depuis une conversation garde une barre de réponse.
        if (s.ids.any { it in IG_REELS }) return Screen(Surface.REELS, viaTab = reelsTab)
        val tabs = s.ids.any { it in IG_TABS }
        if (s.hasPrefix(IG_THREAD)) return Screen(Surface.MESSAGES)
        // La liste garde les onglets sous le doigt : ce qui s'ouvre ensuite ne vient pas forcément d'un pote.
        if (s.hasPrefix(IG_INBOX) || "direct_tab" in s.selectedIds) return Screen(Surface.MESSAGES, viaTab = tabs)
        if (reelsTab) return Screen(Surface.REELS, viaTab = true)
        if (s.hasPrefix(IG_STORY) || s.hasPrefix(IG_PROFILE)) return Screen(Surface.OTHER)

        val posts = s.ids.any { it.startsWith(IG_POST) }
        if ("search_tab" in s.selectedIds) {
            val searching = s.hasPrefix(IG_SEARCHING)
            val grid = s.ids.any { it == "grid_card_layout_container" || it.startsWith("explore_") }
            return if (!searching && (posts || grid)) Screen(Surface.EXPLORE, viaTab = true)
            else Screen(Surface.OTHER)
        }
        // Un bouton retour = un post ou un profil précis, pas le fil d'accueil.
        val back = IG_BACK in s.ids
        if ("feed_tab" in s.selectedIds) return if (back) Screen(Surface.OTHER) else Screen(Surface.FEED, viaTab = true)
        if ("profile_tab" in s.selectedIds) return Screen(Surface.OTHER)
        // Le fil cache la barre d'onglets quand on descend.
        if (posts && !back && !tabs) return Screen(Surface.FEED, viaTab = true)
        return null
    }

    /** Ce que quelques repères suffisent à dire, sans lire tout l'écran. Null s'il faut tout lire. */
    fun glance(app: TargetApp, marks: Set<String>): Screen? = when {
        app != TargetApp.INSTAGRAM -> null
        marks.any { it in IG_REELS } -> Screen(Surface.REELS, viaTab = "clips_tab" in marks)
        "clips_tab" in marks -> Screen(Surface.REELS, viaTab = true)
        "direct_tab" in marks -> Screen(Surface.MESSAGES, viaTab = true)
        "feed_tab" in marks && IG_BACK !in marks -> Screen(Surface.FEED, viaTab = true)
        "profile_tab" in marks -> Screen(Surface.OTHER)
        else -> null
    }

    const val IG_BACK = "action_bar_button_back"

    private val YT_SHORTS = setOf(
        "reel_recycler", "reel_player_page_container", "reel_watch_fragment_root",
        "reel_progress_bar", "reel_player_underlay",
    )

    private fun youtube(s: ScreenSnapshot): Screen? = when {
        s.ids.any { it in YT_SHORTS } -> Screen(Surface.REELS, viaTab = "shorts" in s.selectedLabels)
        // L'onglet est choisi, le lecteur arrive.
        "shorts" in s.selectedLabels -> Screen(Surface.REELS, viaTab = true)
        s.ids.isEmpty() -> null
        else -> Screen(Surface.OTHER)
    }

    // TikTok brouille ses identifiants à chaque version : on se fie aux noms d'activités
    // et aux libellés d'onglets (français et anglais).
    private val MESSAGES = setOf(
        "inbox", "messages", "message", "messaging", "messagerie", "boîte de réception", "chat", "chats", "discussions", "conversations",
    )
    private val TT_INBOX = MESSAGES + "activité"
    private val TT_FRIENDS = setOf("friends", "ami(e)s", "amis")
    private val TT_FEED = TT_FRIENDS + setOf("home", "accueil", "for you", "pour toi")
    private val YT_TABS = setOf("subscriptions", "abonnements", "you", "vous", "library", "bibliothèque")
    private val HOME = setOf(
        "home", "accueil", "for you", "pour toi", "pour vous", "search", "recherche", "rechercher", "explore", "explorer", "discover", "découvrir",
    )
    private val PROFILE = setOf("profile", "profil")

    private fun tiktok(s: ScreenSnapshot): Screen? {
        val activity = s.activity.orEmpty().lowercase()
        if (".im." in activity || "chat" in activity) return Screen(Surface.MESSAGES)
        if ("detail" in activity) {
            return if (s.fullScreenPager) Screen(Surface.REELS) else null
        }
        if (s.hasLabel(TT_INBOX)) return Screen(Surface.MESSAGES)
        if (s.hasLabel(PROFILE)) return Screen(Surface.OTHER)
        // Le lecteur change de nom d'une version à l'autre : l'onglet du fil sélectionné suffit.
        return if (s.fullScreenPager || s.hasLabel(TT_FEED)) Screen(Surface.REELS, viaTab = true) else null
    }

    /** Snapchat garde sa barre d'onglets sous Spotlight, sauf quand la vidéo vient d'une conversation. */
    private fun snapchat(s: ScreenSnapshot): Screen? = when {
        SPOTLIGHT in s.ids -> Screen(Surface.REELS, viaTab = s.hasPrefix(SC_TABS))
        s.field == Field.MESSAGE || s.hasPrefix(SC_CHAT) -> Screen(Surface.MESSAGES)
        SC_INBOX in s.selectedIds || s.hasLabel(MESSAGES) -> Screen(Surface.MESSAGES, viaTab = true)
        s.ids.isEmpty() -> null
        else -> Screen(Surface.OTHER)
    }

    const val SPOTLIGHT = "spotlight_container"
    const val SC_INBOX = "ngs_chat_icon_container"
    private val SC_TABS = listOf("ngs_")
    private val SC_CHAT = listOf("chat_input", "chat_message")

    /** Là où l'on gère ses affaires au lieu de scroller. */
    private val OWN_PLACES = PROFILE + setOf(
        "notifications", "account", "compte", "you", "vous", "menu", "settings", "paramètres", "marketplace",
        "activity", "activité", "jobs", "emplois", "offres d'emploi", "my network", "réseau", "library", "bibliothèque",
        "saved", "enregistrements", "friends", "ami(e)s", "amis",
    )
    private val CLIPS_TAB = setOf("reels", "video", "vidéo", "videos", "vidéos", "watch", "shorts", "clips")
    private val CHAT_ACTIVITY = listOf("messag", "chat", "inbox", "conversation")
    private val COMMENT = listOf("comment", "join the conversation", "la conversation", "reply", "répon")
    private val BACK = setOf("back", "go back", "navigate up", "retour", "revenir", "close", "fermer")

    /**
     * Les autres applis cachent leurs identifiants ou les changent : on se fie aux onglets, au titre et à la forme
     * de l'écran. Dans le doute, une longue liste est un fil, et une conversation reste une conversation.
     */
    private fun shaped(s: ScreenSnapshot): Screen? {
        if (s.lite) return Screen(Surface.FEED, viaTab = true)
        val kind = s.app.kind
        val shape = s.shape
        val places = listOfNotNull(shape.title) + s.selectedLabels
        val clips = Screen(Surface.REELS, viaTab = !shape.back)
        // Avant les messages : une vidéo ouverte depuis une conversation garde une barre de réponse.
        if (s.fullScreenPager) return clips

        val activity = s.activity.orEmpty().substringAfterLast('.').lowercase()
        if (s.field == Field.MESSAGE || CHAT_ACTIVITY.any { it in activity }) return Screen(Surface.MESSAGES)
        if (places.any { matches(it, MESSAGES) }) return Screen(Surface.MESSAGES, viaTab = true)
        // Après les messages : une grande photo dans une conversation remplit aussi l'écran.
        val commented = s.field == Field.COMMENT && s.app != TargetApp.FACEBOOK
        val isVideo = kind == Kind.CLIPS || kind == Kind.WATCH || places.any { matches(it, CLIPS_TAB) } || shape.backOver && !commented
        if (shape.fullPage && isVideo) return clips
        if (!shape.list) return null
        return when {
            kind == Kind.WATCH || shape.typing || s.field == Field.COMMENT -> Screen(Surface.OTHER)
            places.any { matches(it, OWN_PLACES) } -> Screen(Surface.OTHER)
            shape.back && kind != Kind.DEEP -> Screen(Surface.OTHER)
            else -> Screen(Surface.FEED, viaTab = !shape.back)
        }
    }

    /** Vrai si le libellé d'un onglet est celui de la messagerie ("Inbox, 3 new"...). */
    fun isMessagesLabel(label: String): Boolean = matches(label.trim().lowercase(), MESSAGES)

    fun isTikTokInbox(label: String): Boolean = matches(label.trim().lowercase(), TT_INBOX)

    /** Le titre d'un écran connu, ou null : le nom de la personne à qui tu parles ne sort jamais d'ici. */
    fun title(label: String): String? = label.trim().lowercase().let { l -> (MESSAGES + OWN_PLACES).firstOrNull { it == l } }

    fun isBack(label: String): Boolean = matches(label.trim().lowercase(), BACK)

    fun isCommentBar(label: String): Boolean = label.lowercase().let { l -> COMMENT.any { it in l } }

    private fun matches(label: String, names: Set<String>) =
        names.any { label.startsWith(it) && label.getOrNull(it.length)?.isLetterOrDigit() != true }

    private fun ScreenSnapshot.hasLabel(names: Set<String>) = selectedLabels.any { matches(it, names) }

    private fun ScreenSnapshot.hasPrefix(prefixes: List<String>) =
        ids.any { id -> prefixes.any { id.startsWith(it) } }
}
