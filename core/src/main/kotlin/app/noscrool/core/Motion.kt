package app.noscrool.core

/**
 * Le bord d'une vidéo qui défile. Les mesures arrivent en retard, par à-coups, et ne tombent jamais au même
 * moment de l'image : la vitesse est ajustée sur les dernières, pas sur les deux dernières, pour ne pas trembler.
 *
 * @param most l'écart maximal entre ce qu'on devine et la dernière mesure
 */
class Motion(position: Int, at: Long, private val most: Int) {
    private class Sample(val at: Long, val position: Int)

    private val samples = ArrayDeque(listOf(Sample(at, position)))
    private var changedAt = at

    fun seen(new: Int, at: Long) {
        val last = samples.last().position
        if (new != last) changedAt = at
        // Un saut n'est pas une vitesse : on repart de là.
        if (kotlin.math.abs(new - last) > most * 3) samples.clear()
        samples.addLast(Sample(at, new))
        while (samples.size > KEPT && at - samples.first().at > WINDOW_MS) samples.removeFirst()
    }

    fun at(time: Long): Int {
        val last = samples.last()
        if (isStill()) return last.position
        val meanAt = samples.sumOf { (it.at - last.at).toDouble() } / samples.size
        val meanPosition = samples.sumOf { it.position.toDouble() } / samples.size
        var spread = 0.0
        var slope = 0.0
        for (s in samples) {
            val d = s.at - last.at - meanAt
            spread += d * d
            slope += d * (s.position - meanPosition)
        }
        if (spread == 0.0) return last.position
        // Au-delà de l'horizon, la vitesse ne dit plus rien.
        val ahead = (time - last.at).coerceAtMost(HORIZON_MS) - meanAt
        return (meanPosition + slope / spread * ahead).toInt().coerceIn(last.position - most, last.position + most)
    }

    fun isMoving(now: Long): Boolean = !isStill() && now - samples.last().at < HORIZON_MS

    /** Deux regards sur la même image donnent la même place : ce n'est un arrêt qu'au bout d'un moment. */
    private fun isStill() = samples.size < KEPT || samples.last().at - changedAt >= STILL_MS

    private companion object {
        const val KEPT = 3
        const val WINDOW_MS = 60L
        const val STILL_MS = 45L
        const val HORIZON_MS = 80L
    }
}
