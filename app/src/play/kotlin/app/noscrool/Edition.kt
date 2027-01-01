package app.noscrool

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.View
import app.noscrool.ui.Right

/**
 * Version du Play Store. Ses règles interdisent de se mettre à jour soi-même, et d'utiliser l'accessibilité
 * pour gêner la désactivation ou la désinstallation. Elle n'a pas non plus accès à internet.
 */
object Edition {
    const val GUARDS_SETTINGS = false

    fun start(context: Context) = Unit

    fun batteryRequest(context: Context): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    fun rights(activity: Activity): List<Right> = emptyList()

    fun updates(activity: Activity): View? = null
}
