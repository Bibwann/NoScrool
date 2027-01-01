package app.noscrool.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import app.noscrool.Edition
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.Usage
import app.noscrool.guard.GuardService

/**
 * Un droit d'Android, son état réel, et comment le donner.
 * @param isNeeded sans lui, le blocage peut s'éteindre ou mal compter. Les autres sont facultatifs.
 */
class Right(val name: String, val why: String, val isGiven: Boolean, val isNeeded: Boolean, val give: () -> Unit)

fun Activity.rights(): List<Right> {
    fun go(intent: Intent) {
        // Certaines marques n'ont pas la page directe.
        runCatching { startActivity(intent) }.onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
    return listOf(
        Right(
            "Accessibilité", "Pour voir quel écran est ouvert et poser le blocage.",
            GuardService.isEnabled(this), isNeeded = true,
        ) { openAccessibility() },
        Right(
            "Batterie sans limite", "Sinon ton téléphone peut éteindre le blocage au bout de quelques heures.",
            getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName), isNeeded = true,
        ) { go(Edition.batteryRequest(this)) },
        Right(
            "Temps d'utilisation", "Pour vérifier ton vrai temps, et voir ce qui passe quand le blocage est éteint.",
            Usage.isAllowed(this), isNeeded = true,
        ) { go(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName"))) },
        Right(
            "Notifications", "Facultatif. Pour te prévenir si le blocage s'est éteint.",
            Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            isNeeded = false,
        ) { if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0) },
    ) + Edition.rights(this)
}

/** L'accessibilité donne un accès large à l'écran : on explique d'abord à quoi elle sert, une fois. */
fun Activity.openAccessibility() = startActivity(
    if (Engine.get(this).store.agreedAt == 0L) Intent(this, AgreeActivity::class.java) else Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
)

/** @param first la liste ouvre la page : elle prend le grand titre. */
fun Activity.rightsList(sheet: Sheet, first: Boolean) = with(sheet) {
    add(heading("Droits", R.drawable.st_cle, if (first) 40f else 25f), top = if (first) 0 else 22)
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
