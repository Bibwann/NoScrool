package app.noscrool

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import app.noscrool.admin.Trace
import app.noscrool.admin.adminPanel
import app.noscrool.admin.knock
import app.noscrool.ui.Right
import app.noscrool.ui.add
import app.noscrool.ui.button
import app.noscrool.ui.column
import app.noscrool.ui.setEnabledLook
import app.noscrool.ui.text
import app.noscrool.update.UpdateJob
import app.noscrool.update.Updater

/** Version directe, installée depuis GitHub : complète, et se met à jour toute seule. */
object Edition {
    /** Poser un écran sur les pages d'Android qui éteignent ou désinstallent l'appli. */
    const val GUARDS_SETTINGS = true

    /** Provisoire, pour débuguer. À retirer, avec le dossier admin, avant une vraie sortie. */
    const val ADMIN = true

    fun admin(activity: Activity, engine: Engine, render: () -> Unit): View? = if (engine.admin) adminPanel(activity, engine, render) else null

    fun hideAdminBehind(view: View, engine: Engine, render: () -> Unit) = knock(view, engine, render)

    fun trace(service: Context, text: String?) = Trace.show(service, text)

    fun start(context: Context) = UpdateJob.schedule(context)

    @SuppressLint("BatteryLife") // sans ce droit, beaucoup de téléphones coupent le blocage
    fun batteryRequest(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))

    fun rights(activity: Activity): List<Right> = listOf(
        Right(
            "Installer des applis", "Facultatif. Pour que Scrouleau se mette à jour tout seul.",
            activity.packageManager.canRequestPackageInstalls(), isNeeded = false,
        ) { askInstalls(activity) },
    )

    private fun askInstalls(activity: Activity) =
        activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))

    fun updates(activity: Activity): View? = activity.column().apply {
        val status = add(activity.text("Version ${BuildConfig.VERSION_NAME}. ${Updater.lastStatus(activity)}", 17f))
        if (!activity.packageManager.canRequestPackageInstalls()) {
            add(activity.text("Autorise Scrouleau à installer des applis pour qu'il se mette à jour tout seul.", 17f), top = 6)
            add(activity.button("Autoriser", true) { askInstalls(activity) }, top = 12)
            return@apply
        }
        add(
            activity.button("Chercher une mise à jour", false) { v ->
                v.setEnabledLook(false)
                status.text = "Recherche en cours…"
                Updater.run(activity) { result ->
                    activity.runOnUiThread {
                        status.text = "Version ${BuildConfig.VERSION_NAME}. $result"
                        v.setEnabledLook(true)
                    }
                }
            },
            top = 12,
        )
    }
}
