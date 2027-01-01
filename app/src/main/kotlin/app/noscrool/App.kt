package app.noscrool

import android.app.Application
import app.noscrool.guard.WatchJob

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Edition.start(this)
        WatchJob.schedule(this)
    }
}
