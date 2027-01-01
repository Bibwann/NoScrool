package app.noscrool.guard

import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.noscrool.core.ScreenClassifier
import app.noscrool.core.ScreenSnapshot
import app.noscrool.core.TargetApp
import app.noscrool.core.Web

/**
 * @param window place de l'appli à l'écran : une moitié seulement en écran partagé
 * @param tabsTop haut de la barre d'onglets, pour la laisser accessible sous l'écran de blocage
 * @param searchBottom bas de la barre de recherche ou d'adresse, idem
 * @param storiesBottom bas de la rangée de stories, idem
 * @param messages bouton qui mène aux messages
 * @param page de quoi reconnaître la vidéo affichée au centre, quand elles s'enchaînent
 */
class ScreenRead(
    val snapshot: ScreenSnapshot,
    val window: Rect,
    val tabsTop: Int?,
    val searchBottom: Int?,
    val storiesBottom: Int?,
    val messages: AccessibilityNodeInfo?,
    val page: Int? = null,
)

object ScreenReader {
    private const val MAX_NODES = 900
    private val TABS = setOf(
        "tab_bar", "feed_tab", "clips_tab", "search_tab", "direct_tab", "profile_tab", // Instagram
        "pivot_bar", "bottom_bar_container", // YouTube
    )
    private val MESSAGES = setOf("direct_tab", "action_bar_inbox_button")

    /** Ce qui annonce du scroll : un lecteur, ou un onglet s'il est choisi. */
    private val PLAYERS = mapOf(
        TargetApp.INSTAGRAM to listOf("clips_viewer_view_pager"),
        TargetApp.YOUTUBE to listOf("reel_recycler", "reel_player_page_container"),
    )
    private val SCROLLING_TABS = mapOf(TargetApp.INSTAGRAM to listOf("clips_tab", "feed_tab", "search_tab"))

    /** Bien plus léger que [read] : demande seulement si un écran à scroll vient d'arriver. */
    fun mayScroll(root: AccessibilityNodeInfo, app: TargetApp): Boolean {
        fun find(id: String) = root.findAccessibilityNodeInfosByViewId("${root.packageName}:id/$id").orEmpty().filter { it.isVisibleToUser }
        return PLAYERS[app].orEmpty().any { find(it).isNotEmpty() } ||
            SCROLLING_TABS[app].orEmpty().any { id -> find(id).any { it.isSelected } }
    }

    /** Textes affichés. Sert uniquement dans les réglages d'Android, pour le verrou. */
    fun texts(root: AccessibilityNodeInfo): List<String> {
        val found = ArrayList<String>()
        val queue = ArrayDeque(listOf(root))
        var seen = 0
        while (queue.isNotEmpty() && seen++ < MAX_NODES) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser) {
                node.text?.let { found += it.toString() }
                node.contentDescription?.let { found += it.toString() }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return found
    }

    /** @param text l'adresse, ou null si elle est en cours de saisie */
    class AddressBar(val text: String?, val place: Rect)

    /** La barre d'adresse d'un navigateur. Ne descend jamais dans la page web. */
    fun addressBar(root: AccessibilityNodeInfo): AddressBar? {
        val queue = ArrayDeque(listOf(root))
        var seen = 0
        while (queue.isNotEmpty() && seen++ < MAX_NODES) {
            val node = queue.removeFirst()
            if (node.className?.contains("WebView") == true) continue
            if (node.isVisibleToUser) {
                val typing = node.isEditable && node.isFocused
                val text = listOfNotNull(node.text, node.contentDescription).map { it.toString() }.firstOrNull(Web::isAddress)
                if (typing || text != null) return AddressBar(text.takeIf { !typing }, Rect().also(node::getBoundsInScreen))
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return null
    }

    /** Navigateur : on laisse la barre d'adresse libre, en haut ou en bas, pour pouvoir partir. */
    fun readWeb(screen: Rect, app: TargetApp, address: Rect?): ScreenRead {
        val onTop = address != null && address.centerY() < screen.centerY()
        return ScreenRead(
            ScreenSnapshot(app), screen,
            tabsTop = address?.top?.takeIf { !onTop }, searchBottom = address?.bottom?.takeIf { onTop },
            storiesBottom = null, messages = null,
        )
    }

    fun read(root: AccessibilityNodeInfo, app: TargetApp, activity: String?): ScreenRead {
        val screen = Rect().also(root::getBoundsInScreen)
        val ids = HashSet<String>()
        val selectedIds = HashSet<String>()
        val selectedLabels = HashSet<String>()
        var pager: AccessibilityNodeInfo? = null
        var tabsTop: Int? = null
        var searchBottom: Int? = null
        var storiesBottom: Int? = null
        var messages: AccessibilityNodeInfo? = null
        val box = Rect()

        fun tab(top: Int) {
            // Une vraie barre d'onglets est collée en bas.
            if (top > screen.top + screen.height() * 3 / 4) tabsTop = minOf(tabsTop ?: top, top)
        }

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var seen = 0
        while (queue.isNotEmpty() && seen++ < MAX_NODES) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser) {
                val id = node.shortId()
                node.getBoundsInScreen(box)
                if (id != null) {
                    ids += id
                    if (node.isSelected) selectedIds += id
                    if (id in TABS) tab(box.top)
                    if (id in MESSAGES) messages = node
                    if (id == "action_bar_search_edit_text") searchBottom = box.bottom
                }
                if (app == TargetApp.INSTAGRAM && storiesBottom == null && isStories(node, id, box, screen)) storiesBottom = box.bottom
                // Les libellés ne servent qu'à reconnaître les onglets de TikTok et YouTube.
                if (app != TargetApp.INSTAGRAM) {
                    val label = node.label()
                    if (label != null) {
                        if (node.isSelected) selectedLabels += label.lowercase().take(24)
                        if (app == TargetApp.TIKTOK && ScreenClassifier.isMessagesLabel(label) &&
                            box.top > screen.top + screen.height() * 4 / 5
                        ) {
                            messages = node
                            tab(box.top)
                        }
                    }
                }
                val tall = box.height() >= screen.height() * 6 / 10
                if (pager == null && tall && (id in VIDEO_PAGERS || node.isScrollable && isPagerClass(node.className))) pager = node
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }

        return ScreenRead(
            ScreenSnapshot(app, activity, ids, selectedIds, selectedLabels, pager != null, lite = root.packageName?.endsWith(".lite") == true),
            screen, tabsTop, searchBottom, storiesBottom, messages, pager?.let(::pageOf),
        )
    }

    /** Chaque vidéo a sa propre vue dans la pile : quand celle du centre change, tu es passé à une autre. */
    private fun pageOf(pager: AccessibilityNodeInfo): Int? {
        val box = Rect().also(pager::getBoundsInScreen)
        val x = box.centerX()
        val y = box.centerY()
        var node = pager
        repeat(3) {
            val page = (0 until node.childCount).firstNotNullOfOrNull { i ->
                node.getChild(i)?.takeIf { child -> child.getBoundsInScreen(box).let { box.contains(x, y) } }
            } ?: return null
            // La pile est parfois rangée dans une autre vue.
            val isStack = page.isScrollable || isPagerClass(page.className) || page.className?.contains("RecyclerView") == true
            if (!isStack) return page.hashCode()
            node = page
        }
        return null
    }

    /** La rangée de stories : une bande basse qui défile sur le côté, tout en haut. Reconnue à sa forme si son nom change. */
    private fun isStories(node: AccessibilityNodeInfo, id: String?, box: Rect, screen: Rect): Boolean {
        val isStrip = box.height() in screen.height() * 5 / 100..screen.height() * 25 / 100 &&
            box.top < screen.top + screen.height() * 25 / 100 && box.width() >= screen.width() * 9 / 10
        if (!isStrip) return false
        if (id?.startsWith("reels_tray") == true) return true
        val list = node.className?.let { "RecyclerView" in it || "HorizontalScrollView" in it } == true
        return list && node.isScrollable
    }

    /** Le défilement vient-il du lecteur vidéo, et pas des commentaires ou d'une liste à côté ? */
    fun isVideoPager(event: AccessibilityEvent, screenHeight: Int): Boolean {
        val node = event.source ?: return isPagerClass(event.className)
        if (node.shortId() in VIDEO_PAGERS) return true
        val box = Rect().also(node::getBoundsInScreen)
        return if (isPagerClass(node.className)) box.height() >= screenHeight * 6 / 10
        else node.className?.contains("RecyclerView") == true && box.height() >= screenHeight * 8 / 10
    }

    private val VIDEO_PAGERS = setOf("clips_viewer_view_pager", "reel_recycler")

    private fun isPagerClass(name: CharSequence?) = name?.contains("ViewPager") == true

    private fun AccessibilityNodeInfo.shortId(): String? = viewIdResourceName?.substringAfter(":id/")

    private fun AccessibilityNodeInfo.label(): String? =
        (contentDescription ?: text)?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 60 }
}
