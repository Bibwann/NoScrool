package app.noscrool.guard

import android.view.accessibility.AccessibilityEvent
import app.noscrool.core.Decision
import app.noscrool.core.Screen
import app.noscrool.core.ScreenSnapshot

/**
 * Note les identifiants techniques des écrans pendant deux minutes, pour réparer la détection
 * quand une appli change. Pas de texte, à part le nom des onglets sélectionnés.
 */
object Diagnostic {
    private const val DURATION_MS = 2 * 60_000L
    private const val MAX_SCREENS = 40
    private var until = 0L
    private val screens = LinkedHashMap<String, String>()
    private val scrolls = LinkedHashSet<String>()

    fun start(now: Long) {
        until = now + DURATION_MS
        screens.clear()
        scrolls.clear()
    }

    fun isRunning(now: Long) = now < until

    val isEmpty: Boolean get() = screens.isEmpty()

    fun report(): String = (screens.values + scrolls.joinToString("\n", "défilements:\n")).joinToString("\n\n")

    /** La forme des évènements de défilement : sans elle, on ne sait pas pourquoi un scroll n'est pas compté. */
    fun recordScroll(now: Long, e: AccessibilityEvent) {
        if (!isRunning(now) || scrolls.size >= MAX_SCREENS) return
        scrolls += "${e.packageName} ${e.className} index:${e.fromIndex >= 0} pas:${e.scrollDeltaY.coerceIn(-1, 1)} position:${e.scrollY > 0}"
    }

    fun record(now: Long, s: ScreenSnapshot, screen: Screen, decision: Decision) {
        if (!isRunning(now) || screens.size >= MAX_SCREENS) return
        val key = "${s.app}|${s.activity}|$screen|${s.selectedIds}|${s.selectedLabels}|${s.shape}|${s.field}|${s.media}"
        screens.getOrPut(key) {
            buildString {
                appendLine("${s.app.label} → ${screen.surface}${if (screen.viaTab) " (onglet)" else ""}, $decision")
                appendLine("activité: ${s.activity ?: "?"}")
                appendLine("pager plein écran: ${s.fullScreenPager}, champ: ${s.field}, ${s.shape}")
                appendLine("sélectionnés: ${s.selectedIds.sorted()} ${s.selectedLabels.sorted()}")
                if (s.media.isNotEmpty()) appendLine("grandes vues: ${s.media.joinToString(" ")}")
                append("ids: ${s.ids.sorted().joinToString(" ")}")
            }
        }
    }
}
