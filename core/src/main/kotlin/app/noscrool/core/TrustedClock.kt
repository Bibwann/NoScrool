package app.noscrool.core

/**
 * @param wall l'heure affichée par le téléphone
 * @param uptime temps depuis le démarrage : on ne peut pas le régler
 * @param boot numéro du démarrage
 * @param automatic l'heure vient du réseau, et pas d'un réglage à la main
 * @param network l'heure du réseau, si Android la connaît
 */
data class ClockReading(val wall: Long, val uptime: Long, val boot: Int, val automatic: Boolean, val network: Long? = null)

/** Une heure sûre, et le moment du démarrage en cours où elle a été notée. */
data class ClockAnchor(val time: Long, val uptime: Long, val boot: Int)

/** Avancer la date à la main ne donne pas le quota de demain : l'heure continue depuis la dernière heure sûre. */
object TrustedClock {
    fun now(reading: ClockReading, last: ClockAnchor?): Long = when {
        reading.network != null -> reading.network
        reading.automatic -> reading.wall
        last != null && last.boot == reading.boot -> last.time + (reading.uptime - last.uptime)
        else -> reading.wall
    }
}
