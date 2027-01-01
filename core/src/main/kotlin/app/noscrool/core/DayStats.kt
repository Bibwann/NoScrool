package app.noscrool.core

import java.time.LocalDate

data class AppUse(val scrolls: Int = 0, val millis: Long = 0)

data class DayStats(
    val day: LocalDate,
    val perApp: Map<TargetApp, AppUse> = emptyMap(),
    /** Partie de [perApp] faite pendant une pause volontaire. */
    val pausedScrolls: Int = 0,
    val pausedMillis: Long = 0,
    /** Scroll après l'heure du coucher. */
    val nightMillis: Long = 0,
    /** Scroll avant l'heure du lever : il appartient à la nuit commencée la veille. */
    val dawnMillis: Long = 0,
    /** Vidéos envoyées par des potes : gratuites. */
    val friendVideos: Int = 0,
    val gatesShown: Int = 0,
    /** Fois où tu as renoncé devant l'écran d'attente. */
    val gatesDeclined: Int = 0,
    val blocks: Int = 0,
    val pauses: Int = 0,
    /** Temps dans les applis pendant que le blocage était éteint, d'après Android. */
    val unguardedMillis: Long = 0,
) {
    val scrolls: Int get() = perApp.values.sumOf { it.scrolls }
    val millis: Long get() = perApp.values.sumOf { it.millis }
    val minutes: Int get() = (millis / 60_000).toInt()

    /** Ce qui compte pour le quota : les pauses sont déjà limitées à part. */
    val quotaScrolls: Int get() = scrolls - pausedScrolls
    val quotaMillis: Long get() = millis - pausedMillis

    fun add(app: TargetApp, scrolls: Int = 0, millis: Long = 0, paused: Boolean = false, night: Boolean = false, dawn: Boolean = false): DayStats {
        val use = perApp[app] ?: AppUse()
        return copy(
            perApp = perApp + (app to AppUse(use.scrolls + scrolls, use.millis + millis)),
            pausedScrolls = pausedScrolls + if (paused) scrolls else 0,
            pausedMillis = pausedMillis + if (paused) millis else 0,
            nightMillis = nightMillis + if (night && !dawn) millis else 0,
            dawnMillis = dawnMillis + if (night && dawn) millis else 0,
        )
    }
}
