package app.noscrool.core

/**
 * Ce que ton geste annonce, avant que l'écran le montre. Une appli met un moment à changer d'écran :
 * pendant ce temps, relire l'ancien ne veut pas dire que tu y es resté.
 */
class Forecast {
    private var from = Surface.OTHER
    private var until = Long.MIN_VALUE
    private var limit = Long.MIN_VALUE

    /** Où tu vas, null si on sait seulement que tu pars. */
    var to: Surface? = null
        private set

    fun expect(now: Long, from: Surface, to: Surface?) {
        if (from == to) return clear()
        this.from = from
        this.to = to
        until = now + PATIENCE_MS
        limit = now + LIMIT_MS
    }

    fun clear() {
        limit = Long.MIN_VALUE
    }

    fun isOpen(now: Long): Boolean = now < limit

    /** Tu vas vers du scroll : on arrête le doigt avant même de voir l'écran. */
    fun goesToScroll(now: Long): Boolean = isOpen(now) && to?.scrolls == true

    /** Tu quittes le scroll : on s'efface déjà. */
    fun leavesScroll(now: Long): Boolean = isOpen(now) && from.scrolls && to?.scrolls != true

    /**
     * @param read ce que l'écran montrait, null si rien n'est reconnu
     * @param askedAt quand on l'a demandé : une appli occupée répond tard, et décrit alors un écran déjà passé
     * @return true tant que l'écran n'a pas encore bougé. Dès qu'il bouge, c'est lui qu'on croit.
     */
    fun holds(now: Long, read: Screen?, askedAt: Long = now): Boolean {
        if (!isOpen(now)) return false
        if ((read == null || read.surface == from) && askedAt < until) return true
        clear()
        return false
    }

    companion object {
        /** Passé ce délai, si l'écran d'avant est toujours là, c'est que le geste n'a rien donné. */
        const val PATIENCE_MS = 700L

        /** L'appli ne répond plus : on n'attend pas sa réponse plus longtemps. */
        const val LIMIT_MS = 3_000L
    }
}
