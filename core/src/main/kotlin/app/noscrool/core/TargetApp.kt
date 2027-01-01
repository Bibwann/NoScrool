package app.noscrool.core

/** Comment une appli se scrolle, et donc comment la lire. */
enum class Kind {
    /** Ses écrans ont une lecture à part, d'après leurs identifiants. */
    KNOWN,

    /** Un fil, et des pages où l'on s'arrête : un post, un profil. */
    FEED,

    /** Un fil sans fond : chaque page ouverte en propose d'autres. */
    DEEP,

    /** Des vidéos verticales, et presque rien d'autre. */
    CLIPS,

    /** Des directs ou des vidéos longues : seul leur fil de vidéos verticales compte. */
    WATCH,
}

/**
 * Les applis surveillées. Une nouvelle s'ajoute à la fin : l'ordre dit lesquelles sont arrivées après ton accord.
 * Son paquet va aussi dans AndroidManifest.xml, et son site dans [Web].
 *
 * @param inbox adresse de ses messages, s'il y en a
 */
enum class TargetApp(val label: String, val packages: Set<String>, val kind: Kind, val inbox: String? = null) {
    INSTAGRAM("Instagram", setOf("com.instagram.android", "com.instagram.lite"), Kind.KNOWN, "https://www.instagram.com/direct/inbox/"),
    TIKTOK("TikTok", setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"), Kind.KNOWN, "https://www.tiktok.com/messages"),
    YOUTUBE("YouTube", setOf("com.google.android.youtube", "app.revanced.android.youtube"), Kind.KNOWN),

    SNAPCHAT("Snapchat", setOf("com.snapchat.android"), Kind.KNOWN),
    FACEBOOK("Facebook", setOf("com.facebook.katana", "com.facebook.lite"), Kind.FEED, "https://www.facebook.com/messages/"),
    X("X", setOf("com.twitter.android", "com.twitter.android.lite"), Kind.FEED, "https://x.com/messages"),
    THREADS("Threads", setOf("com.instagram.barcelona"), Kind.FEED),
    REDDIT("Reddit", setOf("com.reddit.frontpage"), Kind.DEEP, "https://www.reddit.com/chat/"),
    PINTEREST("Pinterest", setOf("com.pinterest", "com.pinterest.twa"), Kind.DEEP),
    TWITCH("Twitch", setOf("tv.twitch.android.app"), Kind.WATCH),
    LINKEDIN("LinkedIn", setOf("com.linkedin.android"), Kind.FEED, "https://www.linkedin.com/messaging/"),
    BLUESKY("Bluesky", setOf("xyz.blueskyweb.app"), Kind.FEED, "https://bsky.app/messages"),
    MASTODON("Mastodon", setOf("org.joinmastodon.android", "com.keylesspalace.tusky"), Kind.FEED),
    TUMBLR("Tumblr", setOf("com.tumblr"), Kind.DEEP),
    NINEGAG("9GAG", setOf("com.ninegag.android.app"), Kind.DEEP),
    LEMON8("Lemon8", setOf("com.bd.nproject"), Kind.DEEP),
    REDNOTE("RedNote", setOf("com.xingin.xhs"), Kind.DEEP),
    KWAI("Kwai", setOf("com.kwai.video", "com.kwai.bulldog", "com.smile.gifmaker"), Kind.CLIPS),
    LIKEE("Likee", setOf("video.like", "video.like.lite"), Kind.CLIPS),
    TRILLER("Triller", setOf("co.triller.droid"), Kind.CLIPS),
    DOUYIN("Douyin", setOf("com.ss.android.ugc.aweme", "com.ss.android.ugc.aweme.lite"), Kind.CLIPS),
    BILIBILI("Bilibili", setOf("tv.danmaku.bili", "com.bstar.intl"), Kind.WATCH),
    DAILYMOTION("Dailymotion", setOf("com.dailymotion.dailymotion"), Kind.WATCH),
    IMGUR("Imgur", setOf("com.imgur.mobile"), Kind.DEEP),
    QUORA("Quora", setOf("com.quora.android"), Kind.FEED),
    VK("VK", setOf("com.vkontakte.android"), Kind.FEED, "https://vk.com/im"),
    WEIBO("Weibo", setOf("com.sina.weibo"), Kind.FEED);

    /** Ce que l'appli montre en s'ouvrant, si ça se scrolle. */
    val opensOn: Surface?
        get() = when (kind) {
            Kind.KNOWN -> when (this) {
                INSTAGRAM -> Surface.FEED
                TIKTOK -> Surface.REELS
                else -> null
            }
            Kind.FEED, Kind.DEEP -> Surface.FEED
            Kind.CLIPS -> Surface.REELS
            Kind.WATCH -> null
        }

    /** On y fait surtout autre chose que scroller : l'écran de blocage ramène à l'appli au lieu d'en sortir. */
    val isMostlyFree: Boolean get() = this == YOUTUBE || this == SNAPCHAT || kind == Kind.WATCH

    /** Ce que s'y envoient les potes. */
    val isVideo: Boolean get() = kind == Kind.KNOWN || kind == Kind.CLIPS || kind == Kind.WATCH || this == FACEBOOK

    companion object {
        /** Les seules applis surveillées jusqu'à la version 1.15. */
        const val FIRST = 3

        fun of(pkg: String?): TargetApp? = entries.firstOrNull { pkg in it.packages }
    }
}
