package app.noscrool.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import app.noscrool.Engine

/** Cherche une mise à jour deux fois par jour. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        // L'installation redémarre l'appli : pas pendant que tu es dans Instagram et compagnie.
        if (Engine.get(this).busy) {
            Handler(Looper.getMainLooper()).post { jobFinished(params, true) }
            return true
        }
        Updater.run(this) { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val ID = 1
        private const val EVERY_MS = 12 * 60 * 60_000L

        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(ID) != null) return
            jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, UpdateJob::class.java))
                    .setPeriodic(EVERY_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
