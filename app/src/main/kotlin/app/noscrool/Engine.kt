package app.noscrool

import android.content.Context
import app.noscrool.core.Day
import app.noscrool.core.DayStats
import app.noscrool.core.Guard
import app.noscrool.core.Settings
import java.time.LocalDate
import java.time.ZoneId

/** L'état partagé entre le service qui bloque et l'interface. À utiliser depuis le thread principal. */
class Engine(val store: Store, private val currentZone: () -> ZoneId = ZoneId::systemDefault) {
    private val zone: ZoneId get() = currentZone()
    val guard: Guard

    /** Une appli surveillée est à l'écran : ce n'est pas le moment d'installer une mise à jour. */
    var busy = false

    init {
        val now = System.currentTimeMillis()
        val day = Day.of(now, zone)
        store.firstDay(day)
        guard = Guard(currentZone, store.settings, store.day(day) ?: DayStats(day), store.pause) { old, new ->
            store.save(old)
            store.day(new) ?: DayStats(new)
        }
        refresh(now)
    }

    fun day(now: Long = System.currentTimeMillis()): LocalDate = Day.of(now, zone)

    fun today(now: Long = System.currentTimeMillis()): DayStats = guard.roll(now)

    /** Applique les réglages assouplis quand leur jour est arrivé. */
    fun refresh(now: Long = System.currentTimeMillis()) {
        val (wanted, from) = store.pending ?: return
        if (day(now) < from) return
        store.settings = wanted
        store.pending = null
        guard.settings = wanted
    }

    /** Ce que l'utilisateur a demandé, même si une partie n'arrive que demain. */
    val wanted: Settings get() = store.pending?.first ?: guard.settings

    fun request(wanted: Settings, now: Long = System.currentTimeMillis()) {
        val today = day(now)
        val current = if (today == store.firstDay(today)) wanted else guard.settings.tightenedBy(wanted)
        store.settings = current
        store.pending = if (current == wanted) null else wanted to today.plusDays(1)
        guard.settings = current
    }

    fun save(now: Long = System.currentTimeMillis()) {
        store.save(guard.roll(now))
        store.pause = guard.pause
    }

    /** Temps passé aujourd'hui dans les applis depuis le dernier signe de vie du blocage. */
    fun unguardedSince(context: Context, now: Long = System.currentTimeMillis()): Long =
        if (store.aliveAt == 0L) 0 else Usage.millis(context, maxOf(store.aliveAt, Day.start(now, zone)), now)

    /** Temps total dans les applis aujourd'hui, messages et vidéos normales compris. */
    fun totalToday(context: Context, now: Long = System.currentTimeMillis()): Long =
        Usage.millis(context, Day.start(now, zone), now)

    companion object {
        private var instance: Engine? = null

        fun get(context: Context): Engine =
            instance ?: Engine(Store(context.applicationContext)).also { instance = it }
    }
}
