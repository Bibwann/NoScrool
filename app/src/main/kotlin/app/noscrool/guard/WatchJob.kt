package app.noscrool.guard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.ui.MainActivity

/** Vérifie que le blocage est toujours allumé. Certains téléphones éteignent les services sans prévenir. */
class WatchJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        check(this, System.currentTimeMillis())
        return false
    }

    override fun onStopJob(params: JobParameters) = false

    companion object {
        private const val ID = 2
        private const val EVERY_MS = 30 * 60_000L
        private const val DAY_MS = 24 * 60 * 60_000L
        private const val CHANNEL = "guard"
        private const val NOTE = 2

        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(ID) != null) return
            jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, WatchJob::class.java)).setPeriodic(EVERY_MS).setPersisted(true).build(),
            )
        }

        /** Éteint exprès : un rappel par jour. Éteint par le téléphone : un rappel à chaque vérification. */
        fun check(context: Context, now: Long) {
            val store = Engine.get(context).store
            val notes = context.getSystemService(NotificationManager::class.java)
            if (GuardService.isEnabled(context)) return notes.cancel(NOTE)
            if (store.aliveAt == 0L) return // jamais allumé
            val chosen = store.offAt != 0L
            if (chosen && now - maxOf(store.offAt, store.remindedAt) < DAY_MS) return
            store.remindedAt = now
            notes.createNotificationChannel(NotificationChannel(CHANNEL, "Blocage éteint", NotificationManager.IMPORTANCE_DEFAULT))
            notes.notify(
                NOTE,
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_status)
                    .setContentTitle(if (chosen) "On rallume NoScrool ?" else "NoScrool est éteint")
                    .setContentText(if (chosen) "Tu l’as éteint. Touche pour le rallumer." else "Le scroll n’est plus bloqué. Touche pour le rallumer.")
                    .setContentIntent(
                        PendingIntent.getActivity(
                            context, 0, Intent(context, MainActivity::class.java),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}
