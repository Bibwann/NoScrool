package app.noscrool.core

/**
 * Entre deux écrans, une appli passe par des états où rien n'est reconnu. Les croire lèverait le blocage
 * à chaque changement d'onglet : on garde ce qu'on savait, un court instant.
 */
class Sight {
    private var last: Screen? = null
    private var doubtSince: Long? = null
    private var patience = HOLD_MS

    /** À quoi ressemble l'écran inconnu, et depuis quand il ne change plus. */
    private var print: Int? = null
    private var stillSince = 0L
    private var still = STILL_MS

    fun onAppOpened(now: Long) {
        last = null
        doubtSince = now
        patience = OPENING_MS
        still = OPENING_STILL_MS
        print = null
        stillSince = now
    }

    /**
     * @param read ce que l'écran montre, null si rien n'est reconnu
     * @param print de quoi voir si un écran inconnu bouge encore, null s'il est visiblement en train de charger
     * @return ce qu'il faut croire, null si l'appli s'ouvre à peine et que rien ne s'est encore montré
     */
    fun see(now: Long, read: Screen?, print: Int? = null): Screen? {
        if (read != null) {
            last = read
            doubtSince = null
            patience = HOLD_MS
            still = STILL_MS
            return read
        }
        val since = doubtSince ?: now.also {
            doubtSince = it
            this.print = null
        }
        if (print == null || print != this.print) stillSince = now
        this.print = print
        // Un écran qui a fini de changer n'est pas une transition : c'est juste un écran qu'on ne connaît pas.
        if (now - since >= patience || now - stillSince >= still) last = Screen(Surface.OTHER)
        return last
    }

    /** Rien de sûr en ce moment : il faut relire vite. */
    val doubts: Boolean get() = doubtSince != null && last?.surface != Surface.OTHER

    companion object {
        const val HOLD_MS = 900L
        const val STILL_MS = 300L

        /** Le temps qu'une appli lancée à froid affiche quelque chose. */
        const val OPENING_MS = 3_000L
        const val OPENING_STILL_MS = 700L
    }
}
