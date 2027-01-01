package app.noscrool.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import app.noscrool.R
import app.noscrool.Usage
import app.noscrool.guard.GuardService

/**
 * Un droit d'Android, son état réel, et comment le donner.
 * @param isNeeded sans lui, le blocage peut s'éteindre ou mal compter. Les autres sont facultatifs.
 */
class Right(val name: String, val why: String, val isGiven: Boolean, val isNeeded: Boolean, val give: () -> Unit)

@SuppressLint("BatteryLife") // appli personnelle : c'est le droit qui évite que le téléphone coupe le blocage
fun Activity.rights(): List<Right> {
    fun go(action: String, aboutMe: Boolean = true) {
        val intent = Intent(action)
        if (aboutMe) intent.data = Uri.parse("package:$packageName")
        // Certaines marques n'ont pas la page directe.
        runCatching { startActivity(intent) }.onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
    return listOf(
        Right(
            "Accessibilité", "Pour voir quel écran est ouvert et poser le blocage.",
            GuardService.isEnabled(this), isNeeded = true,
        ) { go(Settings.ACTION_ACCESSIBILITY_SETTINGS, aboutMe = false) },
        Right(
            "Batterie sans limite", "Sinon ton téléphone peut éteindre le blocage au bout de quelques heures.",
            getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName), isNeeded = true,
        ) { go(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) },
        Right(
            "Temps d'utilisation", "Pour vérifier ton vrai temps, et voir ce qui passe quand le blocage est éteint.",
            Usage.isAllowed(this), isNeeded = true,
        ) { go(Settings.ACTION_USAGE_ACCESS_SETTINGS) },
        Right(
            "Notifications", "Facultatif. Pour te prévenir si le blocage s'est éteint.",
            Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            isNeeded = false,
        ) { if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0) },
        Right(
            "Installer des applis", "Facultatif. Pour que NoScrool se mette à jour tout seul.",
            packageManager.canRequestPackageInstalls(), isNeeded = false,
        ) { go(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES) },
    )
}

/** @param first la liste ouvre la page : elle prend le grand titre. */
fun Activity.rightsList(sheet: Sheet, first: Boolean) = with(sheet) {
    add(title("Droits", if (first) 40f else 25f), top = if (first) 0 else 22)
    rights().forEachIndexed { i, right ->
        add(
            row().apply {
                add(
                    column().apply {
                        add(text(right.name, 17f, voice = Voice.STRONG))
                        add(text(right.why, 16f, R.color.muted), top = 1)
                    },
                    width = 0, weight = 1f,
                )
                if (right.isGiven) {
                    add(text("Donné", 16f, voice = Voice.STRONG), top = 14, width = android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                } else {
                    val give = button("Donner", true) { right.give() }
                    give.contentDescription = "Donner le droit ${right.name}"
                    give.minHeight = dp(48)
                    add(give, top = 14, width = android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
                }
            },
            top = if (i == 0) 12 else 18,
        )
    }
}
