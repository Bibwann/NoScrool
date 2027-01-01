package app.noscrool.core

/** Une page d'un des sites surveillés, ouverte dans un navigateur. */
data class WebPage(val app: TargetApp, val screen: Screen, /** Ce qui change quand on passe à la vidéo suivante. */ val video: String? = null)

/**
 * Reconnaît les sites à scroll dans un navigateur, à partir de la barre d'adresse seulement.
 * Le contenu des pages n'est jamais lu, et les autres adresses sont oubliées aussitôt.
 */
object Web {
    private val BROWSERS = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary", "org.chromium.chrome",
        "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus", "org.mozilla.klar",
        "com.brave.browser", "com.microsoft.emmx", "com.opera.browser", "com.opera.mini.native", "com.opera.gx",
        "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.ecosia.android", "com.mi.globalbrowser",
        "com.kiwibrowser.browser", "com.huawei.browser", "com.heytap.browser",
    )

    fun isBrowser(pkg: String?): Boolean = pkg in BROWSERS

    private val ADDRESS = Regex("""^(?:https?://)?((?:[\w-]+\.)+[a-z]{2,})(?::\d+)?(/\S*)?(?=$|[\s.,?#])""")

    /** Texte d'une barre d'adresse, et pas d'une recherche ou d'un bouton. */
    fun isAddress(text: String): Boolean = ADDRESS.containsMatchIn(text.trim().lowercase())

    fun page(address: String): WebPage? {
        val text = address.trim()
        // Les identifiants de vidéos sont sensibles à la casse, pas le reste.
        val found = ADDRESS.find(text.lowercase()) ?: return null
        val host = found.groupValues[1]
        val path = text.drop(found.range.first + found.value.length - found.groupValues[2].length).take(found.groupValues[2].length)
            .substringBefore('?').substringBefore('#').split('/').filter { it.isNotEmpty() }
        return when {
            host.isSite("tiktok.com") -> tiktok(host, path)
            host.isSite("instagram.com") -> instagram(path)
            host.isSite("youtube.com") -> youtube(path)
            else -> SITES.firstOrNull { site -> site.hosts.any { host.isSite(it) } }?.let { site ->
                val screen = if (host.startsWith("web.snapchat") || path.firstOrNull() in INBOXES) Screen(Surface.MESSAGES) else site.read(path)
                WebPage(site.app, screen, path.lastOrNull().takeIf { screen.surface == Surface.REELS && path.size > 1 })
            }
        }
    }

    private class Site(val app: TargetApp, vararg val hosts: String, val read: (List<String>) -> Screen)

    /** Un site dont l'accueil est un fil. [feeds] : les autres pages qui en sont un. Le reste est libre. */
    private fun feed(vararg feeds: String): (List<String>) -> Screen = { path ->
        when (path.firstOrNull()) {
            // Certains navigateurs ne montrent que le nom du site : ce peut être l'envoi d'un pote.
            null -> Screen(Surface.FEED)
            in feeds -> if (path.size == 1) Screen(Surface.FEED, viaTab = true) else Screen(Surface.OTHER)
            else -> Screen(Surface.OTHER)
        }
    }

    private val INBOXES = setOf("messages", "messaging", "message", "chat", "im", "messenger")

    private val SITES = listOf(
        Site(TargetApp.SNAPCHAT, "snapchat.com") { Screen(if (it.firstOrNull() == "spotlight") Surface.REELS else Surface.OTHER) },
        Site(TargetApp.FACEBOOK, "facebook.com") { path ->
            when (path.firstOrNull()) {
                "reel" -> Screen(Surface.REELS)
                "reels" -> Screen(Surface.REELS, viaTab = true)
                "watch" -> Screen(Surface.FEED)
                else -> feed("home.php")(path)
            }
        },
        Site(TargetApp.X, "x.com", "twitter.com", read = feed("home", "explore")),
        Site(TargetApp.THREADS, "threads.com", "threads.net", read = feed("for_you", "following")),
        Site(TargetApp.REDDIT, "reddit.com") { path ->
            when {
                path.isEmpty() -> Screen(Surface.FEED)
                // Une communauté est un fil, un post ouvert non.
                path[0] == "r" -> if ("comments" in path || "s" in path.drop(2)) Screen(Surface.OTHER) else Screen(Surface.FEED, viaTab = true)
                path[0] in setOf("best", "hot", "new", "top", "rising") -> Screen(Surface.FEED, viaTab = true)
                else -> Screen(Surface.OTHER)
            }
        },
        // Sous chaque épingle, il y en a d'autres, sans fin.
        Site(TargetApp.PINTEREST, "pinterest.com", "pinterest.fr", "pinterest.ca", "pinterest.co.uk", "pinterest.de", "pinterest.es", "pinterest.it", "pinterest.ch", "pinterest.pt") { path ->
            if (path.firstOrNull() == "pin") Screen(Surface.FEED) else feed("ideas", "today")(path)
        },
        // L'accueil est une page de connexion.
        Site(TargetApp.LINKEDIN, "linkedin.com") { if (it.isEmpty()) Screen(Surface.OTHER) else feed("feed")(it) },
        Site(TargetApp.BLUESKY, "bsky.app", read = feed("search", "feeds")),
        Site(TargetApp.MASTODON, "mastodon.social", read = feed("home", "explore", "public")),
        Site(TargetApp.TUMBLR, "tumblr.com", read = feed("dashboard", "explore")),
        Site(TargetApp.NINEGAG, "9gag.com") { if (it.firstOrNull() == "gag") Screen(Surface.FEED) else Screen(Surface.FEED, viaTab = it.isNotEmpty()) },
        Site(TargetApp.LEMON8, "lemon8-app.com", read = feed()),
        Site(TargetApp.REDNOTE, "xiaohongshu.com", "rednote.com") { if (it.size > 1) Screen(Surface.OTHER) else feed("explore")(it) },
        Site(TargetApp.KWAI, "kwai.com", read = feed("discover")),
        Site(TargetApp.LIKEE, "likee.video", read = feed("explore")),
        Site(TargetApp.DOUYIN, "douyin.com", read = feed("discover", "recommend")),
        Site(TargetApp.IMGUR, "imgur.com", read = feed()),
        Site(TargetApp.QUORA, "quora.com", read = feed("following")),
        Site(TargetApp.VK, "vk.com", read = feed("feed")),
        Site(TargetApp.WEIBO, "weibo.com", "weibo.cn", read = feed("home")),
    )

    private fun tiktok(host: String, path: List<String>): WebPage {
        val video = path.indexOf("video").takeIf { it >= 0 }?.let { path.getOrNull(it + 1) }
        val screen = when {
            video != null -> Screen(Surface.REELS)
            path.firstOrNull() == "messages" -> Screen(Surface.MESSAGES)
            // Un lien court (vm.tiktok.com/...) mène à une vidéo précise : on attend la vraie adresse.
            host.startsWith("vm.") || host.startsWith("vt.") || path.firstOrNull() == "t" -> Screen(Surface.OTHER)
            // Certains navigateurs ne montrent que le nom du site : ce peut être la vidéo d'un pote.
            path.isEmpty() -> Screen(Surface.REELS)
            path.first() in TT_FEEDS || path.getOrNull(1) in TT_FEEDS -> Screen(Surface.REELS, viaTab = true)
            else -> Screen(Surface.OTHER)
        }
        return WebPage(TargetApp.TIKTOK, screen, video)
    }

    private val TT_FEEDS = setOf("foryou", "following", "explore", "friends", "live")

    private fun instagram(path: List<String>): WebPage = when (path.firstOrNull()) {
        // Là aussi, ce peut être la vidéo d'un pote.
        null -> WebPage(TargetApp.INSTAGRAM, Screen(Surface.FEED))
        "direct" -> WebPage(TargetApp.INSTAGRAM, Screen(Surface.MESSAGES))
        "reels" -> WebPage(TargetApp.INSTAGRAM, Screen(Surface.REELS, viaTab = true), path.getOrNull(1))
        "reel" -> WebPage(TargetApp.INSTAGRAM, Screen(Surface.REELS), path.getOrNull(1))
        "explore" -> WebPage(TargetApp.INSTAGRAM, Screen(Surface.EXPLORE, viaTab = true))
        else -> WebPage(TargetApp.INSTAGRAM, Screen(Surface.OTHER))
    }

    private fun youtube(path: List<String>): WebPage =
        if (path.firstOrNull() == "shorts") WebPage(TargetApp.YOUTUBE, Screen(Surface.REELS), path.getOrNull(1))
        else WebPage(TargetApp.YOUTUBE, Screen(Surface.OTHER))

    private fun String.isSite(site: String) = this == site || endsWith(".$site")
}
