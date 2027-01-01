package app.noscrool.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import app.noscrool.BuildConfig
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Met l'appli à jour depuis les Releases GitHub.
 * Android refuse tout APK qui n'est pas signé avec la même clé que l'appli installée.
 */
object Updater {
    private const val LATEST = "https://github.com/${BuildConfig.REPO}/releases/latest/download/update.json"
    private val worker = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean()

    data class Release(val build: Int, val name: String, val apk: String, val sha256: String)

    fun parse(json: String): Release = JSONObject(json).let {
        Release(it.getInt("build"), it.getString("name"), it.getString("apk"), it.getString("sha256").lowercase())
    }

    fun lastStatus(context: Context): String = prefs(context).getString("status", null).orEmpty()

    fun setStatus(context: Context, status: String) = prefs(context).edit().putString("status", status).apply()

    /** [done] est appelé hors du thread principal, avec une phrase à afficher. */
    fun run(context: Context, done: (String) -> Unit) {
        val app = context.applicationContext
        if (!running.compareAndSet(false, true)) return done("Recherche déjà en cours.")
        worker.execute {
            val status = try {
                update(app)
            } catch (e: Exception) {
                if (e is NoRelease) "Aucune version publiée pour l'instant." else "Échec de la mise à jour : ${e.message}"
            } finally {
                running.set(false)
            }
            setStatus(app, status)
            done(status)
        }
    }

    private fun update(context: Context): String {
        val release = parse(connect(LATEST).run { inputStream.bufferedReader().use { it.readText() } })
        if (release.build <= BuildConfig.VERSION_CODE) return "Tu es à jour."
        if (!context.packageManager.canRequestPackageInstalls()) return "La version ${release.name} est prête, autorise l'installation."
        install(context, release)
        return "Installation de la version ${release.name}…"
    }

    private fun install(context: Context, release: Release) {
        val installer = context.packageManager.packageInstaller
        // Une session ratée laisserait un APK traîner.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                val digest = MessageDigest.getInstance("SHA-256")
                session.openWrite("Scrouleau.apk", 0, -1).use { out ->
                    connect(release.apk).inputStream.use { it.copyTo(DigestOutputStream(out, digest)) }
                    session.fsync(out)
                }
                val sum = digest.digest().joinToString("") { "%02x".format(it) }
                if (sum != release.sha256) throw IOException("fichier téléchargé incomplet")
                session.commit(resultSender(context, id))
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    private fun resultSender(context: Context, id: Int) = PendingIntent.getBroadcast(
        context, id, Intent(context, InstallReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
    ).intentSender

    private class NoRelease : IOException()

    private fun connect(url: String): HttpURLConnection {
        require(url.startsWith("https://")) { "adresse non sécurisée" }
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.useCaches = false
        when (val code = c.responseCode) {
            200 -> return c
            404 -> throw NoRelease()
            else -> throw IOException("réponse $code du serveur")
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
}
