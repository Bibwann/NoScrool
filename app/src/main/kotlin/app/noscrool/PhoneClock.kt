package app.noscrool

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import app.noscrool.core.ClockReading
import app.noscrool.core.ClockAnchor
import app.noscrool.core.TrustedClock
import kotlin.math.abs

/** L'heure du téléphone, sauf si quelqu'un l'a avancée à la main pour récupérer des scrolls. */
class PhoneClock(private val context: Context, private val store: Store) {
    /** Écart entre l'heure affichée et le temps depuis le démarrage : il ne bouge que si l'on change l'heure. */
    private var gap: Long? = null
    private var fix = 0L

    fun now(): Long {
        val wall = System.currentTimeMillis()
        val uptime = SystemClock.elapsedRealtime()
        val before = gap
        if (before == null || abs(wall - uptime - before) > JUMP_MS) {
            gap = wall - uptime
            val boot = setting(Settings.Global.BOOT_COUNT)
            val time = TrustedClock.now(
                ClockReading(wall, uptime, boot, automatic = setting(Settings.Global.AUTO_TIME) == 1, network = networkTime()),
                store.clockAnchor,
            )
            store.clockAnchor = ClockAnchor(time, uptime, boot)
            fix = time - wall
        }
        return wall + fix
    }

    private fun setting(name: String) = Settings.Global.getInt(context.contentResolver, name, 0)

    private fun networkTime(): Long? =
        if (Build.VERSION.SDK_INT < 33) null else runCatching { SystemClock.currentNetworkTimeClock().millis() }.getOrNull()

    private companion object {
        const val JUMP_MS = 2_000L
    }
}
