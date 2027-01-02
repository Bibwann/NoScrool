package app.noscrool.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Settings(
    val scrollsPerDay: Int = 60,
    val minutesPerDay: Int = 30,
    val sessionMinutes: Int = 10,
    val breakMinutes: Int = 15,
    /** Attente avant de commencer à scroller. 0 = désactivé. */
    val gateSeconds: Int = 8,
    val nightEnabled: Boolean = true,
    val nightStart: Int = 22 * 60 + 30,
    val nightEnd: Int = 7 * 60,
    val pausesPerDay: Int = 3,
    val apps: Set<TargetApp> = TargetApp.entries.toSet(),
    val limitFeed: Boolean = false,
    val limitExplore: Boolean = true,
    /** Fil libre, mais les Reels qui y sont glissés sont cachés. */
    val hideFeedReels: Boolean = true,
    /** Les mêmes sites dans un navigateur. */
    val limitWeb: Boolean = true,
    /** Le petit rouleau qui dit combien il reste, pendant que tu scrolles. */
    val counter: Boolean = true,
    /** Éteindre l'appli demande un effort, même en passant par les réglages d'Android. */
    val lock: Boolean = true,
) {
    /** L'appli de ce paquet, si tu as choisi de la surveiller. Les autres ne sont pas lues du tout. */
    fun watched(pkg: String?): TargetApp? = TargetApp.of(pkg)?.takeIf { it in apps }

    fun watches(app: TargetApp, surface: Surface): Boolean = app in apps && when (surface) {
        Surface.REELS -> true
        Surface.FEED -> limitFeed || app != TargetApp.INSTAGRAM
        Surface.EXPLORE -> limitExplore || app != TargetApp.INSTAGRAM
        Surface.MESSAGES, Surface.OTHER -> false
    }

    fun isNight(now: Long, zone: ZoneId): Boolean = nightEnabled && inNightHours(now, zone)

    /** Même si le blocage de nuit est coupé, pour que le bilan santé reste juste. */
    fun inNightHours(now: Long, zone: ZoneId): Boolean {
        val t = Instant.ofEpochMilli(now).atZone(zone).toLocalTime()
        val m = t.hour * 60 + t.minute
        return if (nightStart <= nightEnd) m in nightStart until nightEnd else m >= nightStart || m < nightEnd
    }

    fun nightEndsAt(now: Long, zone: ZoneId): Long {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        val end = t.toLocalDate().atTime(nightEnd / 60, nightEnd % 60).atZone(zone)
        return (if (end.isAfter(t)) end else end.plusDays(1)).toInstant().toEpochMilli()
    }

    /** Durée de la plage nocturne en minutes, 0 si désactivée. */
    private val nightLength: Int
        get() = if (!nightEnabled) 0 else Math.floorMod(nightEnd - nightStart, DAY_MINUTES)

    private fun nightCovers(other: Settings): Boolean {
        if (!other.nightEnabled) return true
        if (!nightEnabled) return false
        val offset = Math.floorMod(other.nightStart - nightStart, DAY_MINUTES)
        return offset + other.nightLength <= nightLength
    }

    /**
     * Ce qui est plus strict dans [wanted] s'applique tout de suite, ce qui est plus souple attend
     * demain. Sinon il suffirait de monter le quota au moment où il bloque.
     */
    fun tightenedBy(wanted: Settings): Settings {
        val night = if (wanted.nightCovers(this)) wanted else this
        return Settings(
            scrollsPerDay = minOf(scrollsPerDay, wanted.scrollsPerDay),
            minutesPerDay = minOf(minutesPerDay, wanted.minutesPerDay),
            sessionMinutes = minOf(sessionMinutes, wanted.sessionMinutes),
            breakMinutes = maxOf(breakMinutes, wanted.breakMinutes),
            gateSeconds = maxOf(gateSeconds, wanted.gateSeconds),
            nightEnabled = night.nightEnabled,
            nightStart = night.nightStart,
            nightEnd = night.nightEnd,
            pausesPerDay = minOf(pausesPerDay, wanted.pausesPerDay),
            apps = apps + wanted.apps,
            limitFeed = limitFeed || wanted.limitFeed,
            limitExplore = limitExplore || wanted.limitExplore,
            hideFeedReels = hideFeedReels || wanted.hideFeedReels,
            limitWeb = limitWeb || wanted.limitWeb,
            counter = wanted.counter,
            lock = lock || wanted.lock,
        )
    }

    companion object {
        private const val DAY_MINUTES = 24 * 60

        /** 10 min/jour : la dose par appli de l'essai Hunt 2018. */
        val STRICT = Settings(scrollsPerDay = 20, minutesPerDay = 10, sessionMinutes = 5, gateSeconds = 15, pausesPerDay = 2)

        /** 30 min/jour au total : la dose globale du même essai. */
        val RECOMMENDED = Settings()

        val SOFT = Settings(scrollsPerDay = 120, minutesPerDay = 60, sessionMinutes = 15, breakMinutes = 10, gateSeconds = 5)
    }
}

/** La journée change à 4 h du matin : à minuit, le quota ne se recharge pas pour la nuit. */
object Day {
    private const val START_HOUR = 4L

    fun of(now: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(now).atZone(zone).minusHours(START_HOUR).toLocalDate()

    fun start(now: Long, zone: ZoneId): Long =
        of(now, zone).atTime(START_HOUR.toInt(), 0).atZone(zone).toInstant().toEpochMilli()

    fun nextStart(now: Long, zone: ZoneId): Long =
        of(now, zone).plusDays(1).atTime(START_HOUR.toInt(), 0).atZone(zone).toInstant().toEpochMilli()
}
