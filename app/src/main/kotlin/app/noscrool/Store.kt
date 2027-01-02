package app.noscrool

import android.content.Context
import android.content.SharedPreferences
import app.noscrool.core.AppUse
import app.noscrool.core.ClockAnchor
import app.noscrool.core.DayStats
import app.noscrool.core.Pause
import app.noscrool.core.Settings
import app.noscrool.core.TargetApp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/** Tout est gardé sur le téléphone : réglages, et un compteur par jour. */
class Store(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("noscrool", Context.MODE_PRIVATE)

    var settings: Settings
        get() = read("settings")?.let(::settingsOf) ?: Settings()
        set(value) = write("settings", value.json())

    /** Réglages plus souples demandés, et le jour où ils s'appliquent. */
    var pending: Pair<Settings, LocalDate>?
        get() = read("pending")?.let { settingsOf(it) to LocalDate.ofEpochDay(it.getLong("day")) }
        set(value) = write("pending", value?.let { (s, day) -> s.json().put("day", day.toEpochDay()) })

    /** Le jour d'installation est incomplet : il ne compte pas dans les moyennes. */
    fun firstDay(today: LocalDate): LocalDate {
        if (!prefs.contains("firstDay")) prefs.edit().putLong("firstDay", today.toEpochDay()).apply()
        return LocalDate.ofEpochDay(prefs.getLong("firstDay", today.toEpochDay()))
    }

    var pause: Pause?
        get() = read("pause")?.let { Pause(it.getLong("until"), it.getBoolean("entered"), it.getLong("leftAt")) }
        set(value) = write(
            "pause",
            value?.let { JSONObject().put("until", it.until).put("entered", it.entered).put("leftAt", it.leftAt) },
        )

    /** Fuseau qui fixe l'heure du changement de journée, et moment où le nouveau prendra le relais (0 = pas de nouveau). */
    var zone: ZoneId?
        get() = prefs.getString("zone", null)?.let { runCatching { ZoneId.of(it) }.getOrNull() }
        set(value) = prefs.edit().putString("zone", value?.id).apply()

    var zoneChangeAt: Long
        get() = prefs.getLong("zoneChangeAt", 0)
        set(value) = prefs.edit().putLong("zoneChangeAt", value).apply()

    /** Dernière heure sûre, voir [PhoneClock]. */
    var clockAnchor: ClockAnchor?
        get() = read("clock")?.let { ClockAnchor(it.getLong("time"), it.getLong("uptime"), it.getInt("boot")) }
        set(value) = write("clock", value?.let { JSONObject().put("time", it.time).put("uptime", it.uptime).put("boot", it.boot) })

    /** Quand tu as accepté ce que l'appli lit à l'écran. 0 = pas encore. */
    var agreedAt: Long
        get() = prefs.getLong("agreedAt", 0)
        set(value) = prefs.edit().putLong("agreedAt", value).apply()

    /** Nombre d'applis surveillables que l'appli connaissait à ton dernier accord. 0 = avant qu'on le note. */
    var appsSeen: Int
        get() = prefs.getInt("appsSeen", 0)
        set(value) = prefs.edit().putInt("appsSeen", value).apply()

    /** Voir quel onglet tu touches, pour fermer avant que l'écran change. 0 = pas encore demandé, 1 = oui, 2 = non. */
    var taps: Int
        get() = prefs.getInt("taps", 0)
        set(value) = prefs.edit().putInt("taps", value).apply()

    /** Dernier signe de vie du blocage. 0 = jamais allumé. */
    var aliveAt: Long
        get() = prefs.getLong("aliveAt", 0)
        set(value) = prefs.edit().putLong("aliveAt", value).apply()

    /** Moment où tu as éteint l'appli toi-même. 0 = pas éteinte exprès. */
    var offAt: Long
        get() = prefs.getLong("offAt", 0)
        set(value) = prefs.edit().putLong("offAt", value).apply()

    /** Fois où tu as assoupli les réglages : le rouleau à dérouler s'allonge. */
    var loosenCount: Int
        get() = prefs.getInt("loosenCount", 0)
        set(value) = prefs.edit().putInt("loosenCount", value).apply()

    var adminUntil: Long
        get() = prefs.getLong("adminUntil", 0)
        set(value) = prefs.edit().putLong("adminUntil", value).apply()

    /** Nombre d'extinctions : chaque fois, le rouleau à dérouler est plus long. */
    var offCount: Int
        get() = prefs.getInt("offCount", 0)
        set(value) = prefs.edit().putInt("offCount", value).apply()

    /** Dernier rappel envoyé quand le blocage est éteint. */
    var remindedAt: Long
        get() = prefs.getLong("remindedAt", 0)
        set(value) = prefs.edit().putLong("remindedAt", value).apply()

    fun day(day: LocalDate): DayStats? = read(dayKey(day))?.let { statsOf(day, it) }

    fun save(stats: DayStats) = write(dayKey(stats.day), stats.json())

    /** Efface les jours trop anciens, même si l'appli n'a pas tourné entre-temps. */
    fun forgetOld(today: LocalDate) {
        val oldest = today.minusDays(KEEP_DAYS).toEpochDay()
        val old = prefs.all.keys.filter { key -> key.startsWith(DAY) && key.removePrefix(DAY).toLong() <= oldest }
        if (old.isNotEmpty()) prefs.edit().apply { old.forEach(::remove) }.apply()
    }

    /** Jours terminés où l'appli tournait, du plus ancien au plus récent. Le jour d'installation est incomplet. */
    fun history(today: LocalDate, days: Long = 14): List<DayStats> {
        val first = firstDay(today)
        return (days downTo 1).map { today.minusDays(it) }.filter { it > first }.mapNotNull(::day)
    }

    private fun dayKey(day: LocalDate) = "$DAY${day.toEpochDay()}"

    private fun read(key: String): JSONObject? =
        prefs.getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun write(key: String, value: JSONObject?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value.toString()) }.apply()
    }

    private companion object {
        const val KEEP_DAYS = 90L
        const val DAY = "day:"

        fun Settings.json(): JSONObject = JSONObject()
            .put("scrollsPerDay", scrollsPerDay)
            .put("minutesPerDay", minutesPerDay)
            .put("sessionMinutes", sessionMinutes)
            .put("breakMinutes", breakMinutes)
            .put("gateSeconds", gateSeconds)
            .put("nightEnabled", nightEnabled)
            .put("nightStart", nightStart)
            .put("nightEnd", nightEnd)
            .put("pausesPerDay", pausesPerDay)
            .put("apps", JSONArray(apps.map { it.name }))
            .put("limitWholeFeed", limitFeed)
            .put("hideFeedReels", hideFeedReels)
            .put("limitExplore", limitExplore)
            .put("limitWeb", limitWeb)
            .put("counter", counter)
            .put("lock", lock)

        fun settingsOf(j: JSONObject): Settings {
            val d = Settings()
            return Settings(
                scrollsPerDay = j.optInt("scrollsPerDay", d.scrollsPerDay),
                minutesPerDay = j.optInt("minutesPerDay", d.minutesPerDay),
                sessionMinutes = j.optInt("sessionMinutes", d.sessionMinutes),
                breakMinutes = j.optInt("breakMinutes", d.breakMinutes),
                gateSeconds = j.optInt("gateSeconds", d.gateSeconds),
                nightEnabled = j.optBoolean("nightEnabled", d.nightEnabled),
                nightStart = j.optInt("nightStart", d.nightStart),
                nightEnd = j.optInt("nightEnd", d.nightEnd),
                pausesPerDay = j.optInt("pausesPerDay", d.pausesPerDay),
                apps = j.optJSONArray("apps")?.let { a ->
                    TargetApp.entries.filter { app -> (0 until a.length()).any { a.getString(it) == app.name } }.toSet()
                } ?: d.apps,
                limitFeed = j.optBoolean("limitWholeFeed", d.limitFeed),
                hideFeedReels = j.optBoolean("hideFeedReels", d.hideFeedReels),
                limitExplore = j.optBoolean("limitExplore", d.limitExplore),
                limitWeb = j.optBoolean("limitWeb", d.limitWeb),
                counter = j.optBoolean("counter", d.counter),
                lock = j.optBoolean("lock", d.lock),
            )
        }

        fun DayStats.json(): JSONObject = JSONObject()
            .put("apps", JSONObject().also { o ->
                perApp.forEach { (app, use) -> o.put(app.name, JSONArray(listOf(use.scrolls, use.millis))) }
            })
            .put("pausedScrolls", pausedScrolls)
            .put("pausedMillis", pausedMillis)
            .put("nightMillis", nightMillis)
            .put("dawnMillis", dawnMillis)
            .put("friendVideos", friendVideos)
            .put("gatesShown", gatesShown)
            .put("gatesDeclined", gatesDeclined)
            .put("blocks", blocks)
            .put("pauses", pauses)
            .put("unguardedMillis", unguardedMillis)

        fun statsOf(day: LocalDate, j: JSONObject): DayStats = DayStats(
            day = day,
            perApp = j.optJSONObject("apps")?.let { o ->
                TargetApp.entries.mapNotNull { app ->
                    o.optJSONArray(app.name)?.let { app to AppUse(it.getInt(0), it.getLong(1)) }
                }.toMap()
            }.orEmpty(),
            pausedScrolls = j.optInt("pausedScrolls"),
            pausedMillis = j.optLong("pausedMillis"),
            nightMillis = j.optLong("nightMillis"),
            dawnMillis = j.optLong("dawnMillis"),
            friendVideos = j.optInt("friendVideos"),
            gatesShown = j.optInt("gatesShown"),
            gatesDeclined = j.optInt("gatesDeclined"),
            blocks = j.optInt("blocks"),
            pauses = j.optInt("pauses"),
            unguardedMillis = j.optLong("unguardedMillis"),
        )
    }
}
