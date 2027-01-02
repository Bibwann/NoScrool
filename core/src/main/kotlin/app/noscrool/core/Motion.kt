package app.noscrool.core

/**
 * Le bord d'une vidéo qui défile. Les mesures arrivent en retard et par à-coups : entre deux, on devine
 * où il est d'après sa vitesse, pour dessiner quelque chose à chaque image.
 *
 * @param most l'écart maximal entre ce qu'on devine et la dernière mesure
 */
class Motion(private var position: Int, at: Long, private val most: Int) {
    private var changedAt = at
    private var seenAt = at

    /** En pixels par milliseconde. */
    private var speed = 0f

    fun seen(new: Int, at: Long) {
        if (new != position) {
            // Parti de l'arrêt, le mouvement date d'après le dernier regard, pas du dernier changement.
            val since = if (speed == 0f) seenAt else changedAt
            val now = (new - position).toFloat() / (at - since).coerceAtLeast(FRAME_MS)
            speed = when {
                // Un saut n'est pas une vitesse.
                kotlin.math.abs(new - position) > most * 3 -> 0f
                now * speed > 0 -> (now + speed) / 2
                else -> now
            }
            position = new
            changedAt = at
        } else if (at - changedAt >= STILL_MS) speed = 0f
        seenAt = at
    }

    fun at(time: Long): Int =
        position + (speed * (time - changedAt).coerceIn(0, HORIZON_MS)).toInt().coerceIn(-most, most)

    fun isMoving(now: Long): Boolean = speed != 0f && now - changedAt < HORIZON_MS

    private companion object {
        const val FRAME_MS = 8L

        /** Sans changement depuis ce temps, c'est arrêté. Plus court, deux regards sur la même image suffiraient. */
        const val STILL_MS = 60L

        /** Au-delà, la vitesse ne dit plus rien. */
        const val HORIZON_MS = 120L
    }
}
