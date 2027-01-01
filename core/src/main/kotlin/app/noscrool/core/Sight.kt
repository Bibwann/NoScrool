package app.noscrool.core

/**
 * Entre deux écrans, une appli passe par des états où rien n'est reconnu. Les croire lèverait le blocage
 * à chaque changement d'onglet : on garde ce qu'on savait, un court instant.
 */
class Sight {
    private var last: Screen? = null
    private var doubtSince: Long? = null
    private var patience = HOLD_MS

    fun onAppOpened(now: Long) {
        last = null
        doubtSince = now
        patience = OPENING_MS
    }

    /**
     * @param read ce que l'écran montre, null si rien n'est reconnu
     * @return ce qu'il faut croire, null si l'appli s'ouvre à peine et que rien ne s'est encore montré
     */
    fun see(now: Long, read: Screen?): Screen? {
        if (read != null) {
            last = read
            doubtSince = null
            patience = HOLD_MS
            return read
        }
        val since = doubtSince ?: now.also { doubtSince = it }
        if (now - since >= patience) last = Screen(Surface.OTHER)
        return last
    }

    /** Rien de sûr en ce moment : il faut relire vite. */
    val doubts: Boolean get() = doubtSince != null && last?.surface != Surface.OTHER

    companion object {
        const val HOLD_MS = 900L

        /** Le temps qu'une appli lancée à froid affiche quelque chose. */
        const val OPENING_MS = 3_000L
    }
}
