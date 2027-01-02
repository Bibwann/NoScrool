package app.noscrool.guard

import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import app.noscrool.core.Field
import app.noscrool.core.Kind
import app.noscrool.core.Screen
import app.noscrool.core.ScreenClassifier
import app.noscrool.core.ScreenSnapshot
import app.noscrool.core.Shape
import app.noscrool.core.TargetApp
import app.noscrool.core.Web

/**
 * @param window place de l'appli à l'écran : une moitié seulement en écran partagé
 * @param tabsTop haut de la barre d'onglets, pour la laisser accessible sous l'écran de blocage
 * @param searchBottom bas de la barre de recherche ou d'adresse, idem
 * @param storiesBottom bas de la rangée de stories, idem
 * @param topTabsBottom bas d'une barre d'onglets placée en haut, idem
 * @param messages bouton qui mène aux messages
 * @param tabs où mène chaque onglet, par son nom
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
    val topTabsBottom: Int? = null,
    val tabs: Map<String, Screen> = emptyMap(),
)

object ScreenReader {
    private const val MAX_NODES = 900

    /** Dans une liste, les premiers niveaux suffisent. Le détail de chaque post ne sert à rien et coûte cher à demander. */
    private const val MAX_LISTED = 60

    /** Sous cette hauteur, en centièmes de l'écran, commence au plus tôt une barre d'onglets et de navigation. */
    private const val TABS_FROM = 82
    private val TABS = setOf(
        "tab_bar", "feed_tab", "clips_tab", "search_tab", "direct_tab", "profile_tab", // Instagram
        "pivot_bar", "bottom_bar_container", // YouTube
        ScreenClassifier.SC_INBOX, // Snapchat
    )
    private val MESSAGES = setOf("direct_tab", "action_bar_inbox_button", ScreenClassifier.SC_INBOX)

    /** Ce qui distingue les écrans entre eux : un lecteur, un bouton retour, ou l'onglet choisi. */
    private val PRESENT = mapOf(
        TargetApp.INSTAGRAM to listOf("clips_viewer_view_pager", ScreenClassifier.IG_BACK),
        TargetApp.YOUTUBE to listOf("reel_recycler", "reel_player_page_container"),
        TargetApp.SNAPCHAT to listOf(ScreenClassifier.SPOTLIGHT, ScreenClassifier.SC_INBOX),
    )
    private val CHOSEN = mapOf(TargetApp.INSTAGRAM to listOf("clips_tab", "feed_tab", "search_tab", "direct_tab", "profile_tab"))

    /** @param tabsTop comme dans [ScreenRead] */
    class Glance(val marks: Set<String>, val tabsTop: Int?, val messages: AccessibilityNodeInfo?) {
        /** Assez pour poser le blocage. Les détails viennent avec la lecture complète. */
        fun toRead(root: AccessibilityNodeInfo, app: TargetApp, activity: String?) = ScreenRead(
            ScreenSnapshot(app, activity, ids = marks, selectedIds = marks), Rect().also(root::getBoundsInScreen),
            tabsTop, searchBottom = null, storiesBottom = null, messages = messages,
        )
    }

    /**
     * Quelques questions au lieu de centaines : de quoi savoir si on a changé d'écran depuis la dernière fois.
     * Chaque question attend que l'appli réponde, et elle répond mal quand tu swipes sans arrêt.
     */
    fun glance(root: AccessibilityNodeInfo, app: TargetApp): Glance {
        val marks = PRESENT[app].orEmpty().filterTo(HashSet()) { root.find(it).isNotEmpty() }
        val screen = Rect().also(root::getBoundsInScreen)
        val box = Rect()
        var tabsTop: Int? = null
        var messages: AccessibilityNodeInfo? = null
        for (id in CHOSEN[app].orEmpty()) for (tab in root.find(id)) {
            if (tab.isSelected) marks += id
            if (id in MESSAGES) messages = tab
            tab.getBoundsInScreen(box)
            if (isLow(box.top, screen)) tabsTop = minOf(tabsTop ?: box.top, box.top)
        }
        return Glance(marks, tabsTop, messages)
    }

    /** Toujours les mêmes repères ? Encore moins de questions, le cas de loin le plus courant. */
    fun stillShows(root: AccessibilityNodeInfo, app: TargetApp, marks: Set<String>): Boolean =
        CHOSEN[app].orEmpty().filter(marks::contains).all { id -> root.find(id).any { it.isSelected } } &&
            PRESENT[app].orEmpty().all { root.find(it).isNotEmpty() == it in marks }

    private fun AccessibilityNodeInfo.find(id: String) =
        findAccessibilityNodeInfosByViewId("$packageName:id/$id").orEmpty().filter { it.isVisibleToUser }

    /** Une vraie barre d'onglets est collée en bas. Plus haute, on pourrait y swiper. */
    private fun isLow(top: Int, screen: Rect) = top > screen.top + screen.height() * TABS_FROM / 100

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

    /** @param isStale vrai si un geste a changé la donne depuis : inutile de finir. Rend alors null. */
    fun read(root: AccessibilityNodeInfo, app: TargetApp, activity: String?, isStale: () -> Boolean = { false }): ScreenRead? =
        if (app.kind == Kind.KNOWN) readIds(root, app, activity, isStale) else readShape(root, app, activity, isStale)

    private fun readIds(root: AccessibilityNodeInfo, app: TargetApp, activity: String?, isStale: () -> Boolean): ScreenRead? {
        val screen = Rect().also(root::getBoundsInScreen)
        val ids = HashSet<String>()
        val selectedIds = HashSet<String>()
        val selectedLabels = HashSet<String>()
        var pager: AccessibilityNodeInfo? = null
        var tabsTop: Int? = null
        var searchBottom: Int? = null
        var storiesBottom: Int? = null
        var messages: AccessibilityNodeInfo? = null
        var field: Field? = null
        val tabs = HashMap<String, Screen>()
        val media = LinkedHashSet<String>()
        val box = Rect()

        fun tab(top: Int) {
            if (isLow(top, screen)) tabsTop = minOf(tabsTop ?: top, top)
        }

        val queue = ArrayDeque(listOf(root to false))
        var seen = 0
        var listed = 0
        while (queue.isNotEmpty() && seen++ < MAX_NODES) {
            if (isStale()) return null
            val (node, inList) = queue.removeFirst()
            if (inList && ++listed > MAX_LISTED) continue
            var isList = false
            if (node.isVisibleToUser) {
                node.getBoundsInScreen(box)
                isList = node.isScrollable && box.height() >= screen.height() / 2 && !isSideways(node)
                // Snapchat prépare Spotlight en miniature sur d'autres écrans.
                val id = node.shortId()?.takeIf { it != ScreenClassifier.SPOTLIGHT || box.height() >= screen.height() * 4 / 10 }
                if (id != null) {
                    ids += id
                    if (node.isSelected) selectedIds += id
                    if (id in TABS) tab(box.top)
                    if (id in MESSAGES) messages = node
                    if (id == "action_bar_search_edit_text") searchBottom = box.bottom
                }
                if (app == TargetApp.INSTAGRAM && storiesBottom == null && isStories(node, id, box, screen)) storiesBottom = box.bottom
                if (app == TargetApp.SNAPCHAT && field == null) field = fieldOf(node, box, screen)
                if (box.top > screen.top + screen.height() * 4 / 5) node.label()?.let { tabs.learn(app, id, it) }
                // Le premier mot seulement : la suite peut être le nom de quelqu'un.
                if (app == TargetApp.INSTAGRAM && media.size < 12 && box.width() >= screen.width() * 6 / 10 && box.height() >= screen.height() / 8) {
                    node.contentDescription?.let { media += "${id ?: "?"}:${it.toString().trim().substringBefore(' ').take(12)}" }
                }
                // Les libellés ne servent qu'à reconnaître les onglets.
                if (app != TargetApp.INSTAGRAM) {
                    val label = node.label()
                    if (label != null) {
                        // YouTube : le « Shorts » d'une chaîne montre des vignettes, seul celui d'en bas lance la vidéo.
                        if (node.isSelected && (app != TargetApp.YOUTUBE || isLow(box.top, screen))) selectedLabels += label.lowercase().take(24)
                        val inbox = when (app) {
                            TargetApp.TIKTOK -> ScreenClassifier.isTikTokInbox(label)
                            TargetApp.SNAPCHAT -> ScreenClassifier.isMessagesLabel(label)
                            else -> false
                        }
                        if (inbox && box.top > screen.top + screen.height() * 4 / 5) {
                            messages = node
                            tab(box.top)
                        }
                    }
                }
                val tall = box.height() >= screen.height() * 6 / 10
                if (pager == null && tall && (id in VIDEO_PAGERS || node.isScrollable && isPagerClass(node.className))) pager = node
                if (pager == null && id == ScreenClassifier.SPOTLIGHT) pager = node
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it to (inList || isList)) }
        }

        return ScreenRead(
            ScreenSnapshot(app, activity, ids, selectedIds, selectedLabels, pager != null, lite = isLite(root), field = field, media = media),
            screen, tabsTop, searchBottom, storiesBottom, messages, pager?.let(::pageOf), tabs = tabs,
        )
    }

    /** Les vidéos du fil qui sont des Reels : grandes, et qui se disent Reel ou clip. */
    fun feedReels(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val screen = Rect().also(root::getBoundsInScreen)
        // Sous des commentaires ouverts, le fil reste là : le cache passerait par-dessus.
        if (root.findAccessibilityNodeInfosByViewId("${root.packageName}:id/bottom_sheet_container").orEmpty().any { it.isVisibleToUser }) return emptyList()
        val found = ArrayList<AccessibilityNodeInfo>()
        val boxes = ArrayList<Rect>()
        val byId = FEED_REELS.asSequence().flatMap { root.findAccessibilityNodeInfosByViewId("${root.packageName}:id/$it").orEmpty() }
        val byName = root.findAccessibilityNodeInfosByText("reel").orEmpty().asSequence()
            .filter { node -> node.contentDescription?.let { ScreenClassifier.isReelPost(it.toString()) } == true }
        for (node in byId + byName) {
            if (!node.isVisibleToUser) continue
            val box = Rect().also(node::getBoundsInScreen)
            // Une légende ou la rangée des stories parlent aussi de reels, en tout petit.
            if (box.width() < screen.width() * 6 / 10 || box.height() < screen.height() / 12) continue
            if (boxes.any { Rect.intersects(it, box) }) continue
            found += node
            boxes += box
        }
        return found
    }

    private val FEED_REELS = listOf("clips_video_container", "clips_media_component", "clips_single_media_component")

    private fun HashMap<String, Screen>.learn(app: TargetApp, id: String?, label: String) {
        ScreenClassifier.tab(app, id, label.lowercase())?.let { put(ScreenClassifier.tabName(label), it) }
    }

    private fun isLite(root: AccessibilityNodeInfo) = root.packageName?.endsWith(".lite") == true

    /**
     * Pour les applis qui cachent leurs identifiants. Rien de ce qui défile n'est lu, à part sa taille :
     * seulement ce qu'il y a autour, c'est-à-dire les onglets, le titre, le bouton retour et le champ du bas.
     */
    private fun readShape(root: AccessibilityNodeInfo, app: TargetApp, activity: String?, isStale: () -> Boolean): ScreenRead? {
        val screen = Rect().also(root::getBoundsInScreen)
        val ids = HashSet<String>()
        val selected = HashSet<String>()
        var list: AccessibilityNodeInfo? = null
        var pager: AccessibilityNodeInfo? = null
        var tabsTop: Int? = null
        var topTabs: Int? = null
        var messages: AccessibilityNodeInfo? = null
        var title: String? = null
        var field: Field? = null
        var back: Int? = null
        var typing = false
        val tabs = HashMap<String, Screen>()
        val box = Rect()

        val queue = ArrayDeque(listOf(root to false))
        var seen = 0
        var listed = 0
        while (queue.isNotEmpty() && seen++ < MAX_NODES) {
            if (isStale()) return null
            val (node, inList) = queue.removeFirst()
            if (inList && ++listed > MAX_LISTED) continue
            var vertical = false
            if (node.isVisibleToUser) {
                node.getBoundsInScreen(box)
                node.shortId()?.let(ids::add)
                if (node.isEditable && node.isFocused) typing = true
                if (node.isScrollable) {
                    val pages = turnsPages(node)
                    vertical = pages || !isSideways(node)
                    if (vertical && box.height() >= screen.height() / 2) {
                        if (pages && pager == null && box.height() >= screen.height() * 6 / 10) pager = node
                        if (list == null) list = node
                    }
                }
                if (!inList && !vertical) {
                    if (field == null) field = fieldOf(node, box, screen)
                    val label = node.label()
                    if (label != null) {
                        val high = box.centerY() < screen.top + screen.height() * 15 / 100
                        val low = box.top > screen.top + screen.height() * 4 / 5
                        if (node.isSelected) {
                            selected += label.lowercase().take(24)
                            barAround(node, screen)?.let { bar ->
                                if (low) tabsTop = minOf(tabsTop ?: bar.top, bar.top)
                                else if (high && app == TargetApp.FACEBOOK) topTabs = maxOf(topTabs ?: bar.bottom, bar.bottom)
                            }
                        }
                        if (low || high && app == TargetApp.FACEBOOK) tabs.learn(app, null, label)
                        if (node.isClickable || node.isSelected) {
                            if (high && ScreenClassifier.isBack(label)) back = box.centerY()
                            if ((high || low) && ScreenClassifier.isMessagesLabel(label)) {
                                messages = node
                                if (low) barAround(node, screen)?.let { tabsTop = minOf(tabsTop ?: it.top, it.top) }
                            }
                        } else if (high && title == null) title = ScreenClassifier.title(label)
                        if (field == null && low && ScreenClassifier.isCommentBar(label)) field = Field.COMMENT
                    }
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it to (inList || vertical)) }
        }

        val fullPage = list?.let { fillsScreen(it, screen) } == true
        val backOver = list != null && back != null && Rect().also(list::getBoundsInScreen).top < back
        return ScreenRead(
            ScreenSnapshot(
                app, activity, ids, selectedLabels = selected, fullScreenPager = pager != null, lite = isLite(root),
                shape = Shape(list != null, fullPage, back != null, backOver, typing, title), field = field,
            ),
            screen, tabsTop, searchBottom = null, storiesBottom = null, messages = messages,
            page = (pager ?: list.takeIf { fullPage })?.let(::pageOf), topTabsBottom = topTabs, tabs = tabs,
        )
    }

    /** La bande qui contient cet onglet, d'un bord à l'autre. */
    private fun barAround(tab: AccessibilityNodeInfo, screen: Rect): Rect? {
        var node: AccessibilityNodeInfo? = tab
        val box = Rect()
        repeat(5) {
            node?.getBoundsInScreen(box) ?: return null
            if (box.height() > screen.height() * 15 / 100) return null
            if (box.width() >= screen.width() * 9 / 10) return box
            node = node?.parent
        }
        return null
    }

    /** Un champ où écrire, en bas. Son texte d'aide dit si c'est un commentaire, ce que tu écris n'est pas lu. */
    private fun fieldOf(node: AccessibilityNodeInfo, box: Rect, screen: Rect): Field? = when {
        !node.isEditable || box.centerY() < screen.top + screen.height() * 45 / 100 -> null
        node.hintText?.let { ScreenClassifier.isCommentBar(it.toString()) } == true -> Field.COMMENT
        else -> Field.MESSAGE
    }

    /** Des pages qui se tournent de haut en bas, comme les Reels. */
    private fun turnsPages(node: AccessibilityNodeInfo): Boolean {
        if (node.actionList.any { it == AccessibilityAction.ACTION_PAGE_DOWN || it == AccessibilityAction.ACTION_PAGE_UP }) return true
        val grid = node.collectionInfo ?: return false
        return isPagerClass(node.className) && grid.rowCount > grid.columnCount
    }

    private fun isSideways(node: AccessibilityNodeInfo): Boolean {
        if (isPagerClass(node.className) || node.className?.contains("Horizontal") == true) return true
        node.collectionInfo?.let { if (it.rowCount in 0..1 && it.columnCount > 1) return true }
        val actions = node.actionList
        val sideways = actions.any {
            it == AccessibilityAction.ACTION_SCROLL_LEFT || it == AccessibilityAction.ACTION_SCROLL_RIGHT ||
                it == AccessibilityAction.ACTION_PAGE_LEFT || it == AccessibilityAction.ACTION_PAGE_RIGHT
        }
        return sideways && actions.none { it == AccessibilityAction.ACTION_SCROLL_UP || it == AccessibilityAction.ACTION_SCROLL_DOWN }
    }

    /** L'élément du centre occupe l'écran à lui seul. */
    private fun fillsScreen(list: AccessibilityNodeInfo, screen: Rect): Boolean {
        // Une page qui défile d'un bloc n'a qu'un enfant, aussi grand qu'elle.
        if (list.className?.contains("ScrollView") == true) return false
        val box = Rect().also(list::getBoundsInScreen)
        val most = screen.height() * 8 / 10
        if (box.height() < most) return false
        val y = box.centerY()
        return (0 until list.childCount).any { i ->
            val child = list.getChild(i) ?: return@any false
            child.getBoundsInScreen(box)
            box.height() >= most && y in box.top..box.bottom
        }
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
    fun isVideoPager(event: AccessibilityEvent, app: TargetApp?, screenHeight: Int): Boolean {
        // Demander de quelle vue il s'agit attend la réponse de l'appli, occupée à défiler : on s'en passe quand on peut.
        if (isPagerClass(event.className) && event.scrollDeltaX == 0 && event.scrollDeltaY != 0) return true
        val node = event.source ?: return isPagerClass(event.className)
        if (node.shortId() in VIDEO_PAGERS) return true
        val box = Rect().also(node::getBoundsInScreen)
        return if (isPagerClass(node.className)) box.height() >= screenHeight * 6 / 10
        else (app?.kind != Kind.KNOWN || node.className?.contains("RecyclerView") == true) && box.height() >= screenHeight * 8 / 10
    }

    private val VIDEO_PAGERS = setOf("clips_viewer_view_pager", "reel_recycler")

    private fun isPagerClass(name: CharSequence?) = name?.contains("ViewPager") == true

    private fun AccessibilityNodeInfo.shortId(): String? = viewIdResourceName?.substringAfter(":id/")

    private fun AccessibilityNodeInfo.label(): String? =
        (contentDescription ?: text)?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 60 }
}
