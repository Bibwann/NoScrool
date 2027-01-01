package app.noscrool

import android.app.Application
import app.noscrool.update.UpdateJob

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        UpdateJob.schedule(this)
    }
}
