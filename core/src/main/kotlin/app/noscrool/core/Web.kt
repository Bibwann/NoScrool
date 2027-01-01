package app.noscrool.core

/** Une page d'un des trois sites, ouverte dans un navigateur. */
data class WebPage(val app: TargetApp, val screen: Screen, /** Ce qui change quand on passe à la vidéo suivante. */ val video: String? = null)

/**
 * Reconnaît TikTok, Instagram et YouTube dans un navigateur, à partir de la barre d'adresse seulement.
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
            else -> null
        }
    }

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
