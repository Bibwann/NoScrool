package app.noscrool

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import app.noscrool.core.Glimpse
import app.noscrool.core.TargetApp
import app.noscrool.core.foregroundTime

/** Le temps d'écran mesuré par Android, pour vérifier le nôtre. Demande l'« accès aux données d'utilisation ». */
object Usage {
    fun isAllowed(context: Context): Boolean = context.getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

    fun millis(context: Context, apps: Set<TargetApp>, from: Long, to: Long): Long {
        if (to <= from || !isAllowed(context)) return 0
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(from, to) ?: return 0
        val event = UsageEvents.Event()
        val seen = ArrayList<Glimpse>()
        while (events.getNextEvent(event)) {
            val app = TargetApp.of(event.packageName)?.takeIf { it in apps } ?: continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> seen += Glimpse(app, event.timeStamp, true)
                UsageEvents.Event.ACTIVITY_PAUSED -> seen += Glimpse(app, event.timeStamp, false)
            }
        }
        return foregroundTime(seen, from, to).values.sum()
    }
}
