package app.noscrool.core

enum class PauseReason(val label: String) {
    FRIEND("Un pote m'a envoyé un truc"),
    SEARCH("Je cherche quelque chose de précis"),
    BORED("Je m'ennuie"),
    OTHER("Autre chose"),
}

/** Une pause du blocage. Elle se ferme à l'heure prévue, ou dès que tu as quitté les applis. */
data class Pause(
    val until: Long,
    val entered: Boolean = false,
    val leftAt: Long = 0,
) {
    fun isActive(now: Long): Boolean =
        now < until && !(entered && leftAt > 0 && now - leftAt > LEAVE_GRACE_MS)

    fun inside(): Pause = if (entered && leftAt == 0L) this else copy(entered = true, leftAt = 0)
    fun outside(now: Long): Pause = if (entered && leftAt == 0L) copy(leftAt = now) else this

    companion object {
        const val LEAVE_GRACE_MS = 2 * 60_000L
    }
}

/** Plus tu demandes de pauses, plus il faut attendre. La nuit : 5 minutes, pas plus. */
data class PauseOffer(val left: Int, val waitSeconds: Int, val durations: List<Int>) {
    val available: Boolean get() = left > 0

    companion object {
        fun of(settings: Settings, pausesUsed: Int, night: Boolean): PauseOffer = PauseOffer(
            left = (settings.pausesPerDay - pausesUsed).coerceAtLeast(0),
            waitSeconds = when (pausesUsed) {
                0 -> 10
                1 -> 30
                else -> 60
            },
            durations = if (night) listOf(5) else listOf(5, 10, 15),
        )
    }
}
