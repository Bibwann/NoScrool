package app.noscrool.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import app.noscrool.R

/** Résultat de l'installation. Si Android veut une confirmation, on la demande par notification. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Updater.setStatus(context, "Mise à jour installée.")
            PackageInstaller.STATUS_PENDING_USER_ACTION -> confirm(context, intent)
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "code $status"
                Updater.setStatus(context, "Échec de l'installation : $message")
            }
        }
    }

    private fun confirm(context: Context, intent: Intent) {
        val ask: Intent = (
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
            ) ?: return
        Updater.setStatus(context, "Mise à jour prête : confirme l'installation.")
        ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Marche si l'appli est ouverte ; sinon Android l'ignore et la notification prend le relais.
        runCatching { context.startActivity(ask) }

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Mises à jour", NotificationManager.IMPORTANCE_LOW),
        )
        manager.notify(
            1,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle("Mise à jour de Scrouleau prête")
                .setContentText("Touche pour l'installer.")
                .setContentIntent(
                    PendingIntent.getActivity(context, 0, ask, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
                .setAutoCancel(true)
                .build(),
        )
    }

    private companion object {
        const val CHANNEL = "updates"
    }
}
