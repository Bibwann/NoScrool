package app.noscrool.core

/**
 * Reconnaît les pages d'Android où l'on peut éteindre, arrêter ou désinstaller l'appli.
 * Le verrou y pose un écran qui fait réfléchir. Il ne lit que les pages de réglages, jamais d'autres applis.
 */
object OffSwitch {
    private val PAGES = listOf("settings", "packageinstaller", "permissioncontroller", "securitycenter", "safecenter", "systemmanager")
    private val OTHERS = setOf("com.samsung.accessibility", "com.samsung.android.lool")
    private val DANGER = listOf(
        "desinstaller", "uninstall", "forcer l'arret", "forcer la fermeture", "force stop", "force close",
        // Effacer les données remettrait le quota et les réglages à zéro.
        "effacer les donnees", "supprimer les donnees", "effacer l'espace de stockage", "vider l'espace de stockage",
        "clear storage", "clear data", "delete data",
    )

    fun mayBeOn(pkg: String?): Boolean = pkg != null && (pkg in OTHERS || PAGES.any { it in pkg })

    /** @param description le texte que toutes les marques affichent au-dessus du bouton d'accessibilité. */
    fun isHere(texts: Collection<String>, label: String, description: String): Boolean {
        val seen = texts.map(::plain)
        val start = plain(description).take(40)
        if (seen.any { start in it }) return true
        val name = plain(label)
        return seen.any { name in it } && seen.any { text -> DANGER.any { it in text } }
    }

    private fun plain(text: String): String = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase().replace('’', '\'')
}
