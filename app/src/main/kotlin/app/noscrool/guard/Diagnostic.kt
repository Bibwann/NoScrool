package app.noscrool.guard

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

    fun start(now: Long) {
        until = now + DURATION_MS
        screens.clear()
    }

    fun isRunning(now: Long) = now < until

    val isEmpty: Boolean get() = screens.isEmpty()

    fun report(): String = screens.values.joinToString("\n\n")

    fun record(now: Long, s: ScreenSnapshot, screen: Screen, decision: Decision) {
        if (!isRunning(now) || screens.size >= MAX_SCREENS) return
        val key = "${s.app}|${s.activity}|$screen|${s.selectedIds}|${s.selectedLabels}"
        screens.getOrPut(key) {
            buildString {
                appendLine("${s.app.label} → ${screen.surface}${if (screen.viaTab) " (onglet)" else ""}, ${decision::class.simpleName}")
                appendLine("activité: ${s.activity ?: "?"}")
                appendLine("pager plein écran: ${s.fullScreenPager}")
                appendLine("sélectionnés: ${s.selectedIds.sorted()} ${s.selectedLabels.sorted()}")
                append("ids: ${s.ids.sorted().joinToString(" ")}")
            }
        }
    }
}
