package app.noscrool

import android.content.Context
import app.noscrool.core.Day
import app.noscrool.core.DayStats
import app.noscrool.core.Guard
import app.noscrool.core.Settings
import app.noscrool.core.TargetApp
import java.time.LocalDate
import java.time.ZoneId

/** L'état partagé entre le service qui bloque et l'interface. À utiliser depuis le thread principal. */
class Engine(
    val store: Store,
    private val clock: () -> Long = System::currentTimeMillis,
    private val phoneZone: () -> ZoneId = ZoneId::systemDefault,
) {
    private var zone: ZoneId = store.zone ?: phoneZone().also { store.zone = it }
    val guard: Guard

    /** Une appli surveillée est à l'écran : ce n'est pas le moment d'installer une mise à jour. */
    var busy = false

    init {
        val now = now()
        val day = Day.of(now, zone)
        meetNewApps()
        store.firstDay(day)
        store.forgetOld(day)
        guard = Guard({ zone }, store.settings, store.day(day) ?: DayStats(day), store.pause) { old, new ->
            store.save(old)
            store.forgetOld(new)
            store.day(new) ?: DayStats(new)
        }
        refresh(now)
    }

    /** Ton accord ne couvre que les applis citées ce jour-là : celles arrivées depuis attendent un oui. */
    private fun meetNewApps() {
        if (store.appsSeen != 0) return
        val agreed = store.agreedAt != 0L
        fun Settings.fit() = copy(
            apps = TargetApp.entries.filter { if (it.ordinal < TargetApp.FIRST) it in apps else !agreed }.toSet(),
        )
        store.settings = store.settings.fit()
        store.pending = store.pending?.let { (wanted, from) -> wanted.fit() to from }
        store.appsSeen = if (agreed) TargetApp.FIRST else TargetApp.entries.size
    }

    /** Les applis ajoutées depuis ton accord, et pas encore choisies. */
    fun newApps(): List<TargetApp> =
        if (store.agreedAt == 0L) emptyList() else TargetApp.entries.drop(store.appsSeen).filter { it !in wanted.apps }

    fun answerNewApps(yes: Boolean) {
        if (yes) request(wanted.copy(apps = wanted.apps + newApps()))
        store.appsSeen = TargetApp.entries.size
    }

    /** L'heure qui fait foi pour le quota, la nuit et les pauses. */
    fun now(): Long = clock()

    fun day(now: Long = now()): LocalDate = Day.of(now, zone)

    fun today(now: Long = now()): DayStats = guard.roll(now)

    /** Suit les changements de fuseau et de jour : applique les réglages assouplis quand leur jour est arrivé. */
    fun refresh(now: Long = now()) {
        followZone(now)
        val (wanted, from) = store.pending ?: return
        if (day(now) < from) return
        store.settings = wanted
        store.pending = null
        guard.settings = wanted
    }

    /** Changer de fuseau ne recharge pas le quota : le nouveau ne compte qu'à la fin de la journée entamée. */
    private fun followZone(now: Long) {
        val actual = phoneZone()
        val at = store.zoneChangeAt
        when {
            actual == zone -> if (at != 0L) store.zoneChangeAt = 0
            at == 0L -> store.zoneChangeAt = Day.nextStart(now, zone)
            now >= at -> {
                zone = actual
                store.zone = actual
                store.zoneChangeAt = 0
            }
        }
    }

    /** Ce que l'utilisateur a demandé, même si une partie n'arrive que demain. */
    val wanted: Settings get() = store.pending?.first ?: guard.settings

    /** Réglages plus souples choisis mais pas encore gagnés au rouleau. */
    var draft: Settings? = null

    /** Mode de débogage de la version directe. Il s'éteint tout seul. */
    val admin: Boolean get() = Edition.ADMIN && store.adminUntil > now()

    /** Juste après l'accord, le temps de s'installer, tout s'applique sans attendre. */
    private fun isFree(now: Long) = admin || store.agreedAt == 0L || now - store.agreedAt < FREE_MS

    /** Plus souple que ce qui est déjà accordé : il va falloir dérouler. */
    fun asksEffort(wanted: Settings, now: Long = now()): Boolean =
        guard.settings.lock && !isFree(now) && this.wanted.tightenedBy(wanted) != wanted

    fun request(wanted: Settings, now: Long = now()) {
        val current = if (isFree(now)) wanted else guard.settings.tightenedBy(wanted)
        store.settings = current
        store.pending = if (current == wanted) null else wanted to day(now).plusDays(1)
        guard.settings = current
        draft = null
    }

    fun save(now: Long = now()) {
        store.save(guard.roll(now))
        store.pause = guard.pause
    }

    /** Temps passé aujourd'hui dans les applis depuis le dernier signe de vie du blocage. */
    fun unguardedSince(context: Context, now: Long = now()): Long =
        if (store.aliveAt == 0L) 0 else Usage.millis(context, guard.settings.apps, maxOf(store.aliveAt, Day.start(now, zone)), now)

    /** Temps total dans les applis aujourd'hui, messages et vidéos normales compris. */
    fun totalToday(context: Context, now: Long = now()): Long =
        Usage.millis(context, guard.settings.apps, Day.start(now, zone), now)

    companion object {
        private const val FREE_MS = 30 * 60_000L
        private var instance: Engine? = null

        fun get(context: Context): Engine =
            instance ?: context.applicationContext.let { app ->
                val store = Store(app)
                Engine(store, PhoneClock(app, store)::now).also { instance = it }
            }
    }
}
