package app.noscrool

import android.content.Context
import android.content.pm.PackageManager
import app.noscrool.core.TargetApp

/** Les applis surveillables présentes sur ce téléphone. Leurs paquets sont déclarés dans le manifeste. */
fun Context.installedApps(): List<TargetApp> = TargetApp.entries.filter { app -> app.packages.any(::has) }

private fun Context.has(pkg: String): Boolean = try {
    packageManager.getPackageInfo(pkg, 0)
    true
} catch (_: PackageManager.NameNotFoundException) {
    false
}

/** « Snapchat, Facebook et 3 autres » : les plus connues d'abord. */
fun List<TargetApp>.names(most: Int = 6): String {
    val shown = take(if (size > most) most else size).map { it.label }
    val last = if (size > most) "${size - most} autres" else shown.last()
    val first = if (size > most) shown else shown.dropLast(1)
    return if (first.isEmpty()) last else "${first.joinToString(", ")} et $last"
}
