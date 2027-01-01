package app.noscrool.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecksTest {
    private val about = "Reconnaît l'écran affiché dans Instagram, TikTok et YouTube pour compter et bloquer le scroll."
    private fun here(vararg texts: String) = OffSwitch.isHere(texts.toList(), "Scrouleau", about)

    @Test
    fun `le verrou reconnait les pages qui eteignent l'appli`() {
        assertTrue("page du service", here("Scrouleau", "Utiliser Scrouleau", "$about N'enregistre que des compteurs."))
        assertTrue("infos de l'appli", here("Infos sur l’appli", "Scrouleau", "Ouvrir", "Désinstaller", "Forcer l’arrêt"))
        assertTrue("stockage de l'appli", here("Stockage", "Scrouleau", "Effacer les données", "Vider le cache"))
        assertTrue("en anglais", here("App info", "Scrouleau", "Uninstall", "Force stop"))
        assertTrue("dialogue", here("Scrouleau", "Voulez-vous désinstaller cette application ?"))
    }

    @Test
    fun `le verrou laisse tranquille le reste des reglages`() {
        assertFalse("liste des services", here("Accessibilité", "TalkBack", "Scrouleau", "Activé"))
        assertFalse("une autre appli", here("Infos sur l'appli", "Spotify", "Désinstaller", "Forcer l'arrêt"))
        assertFalse("mise à jour", here("Scrouleau", "Voulez-vous mettre à jour cette application ?"))
        assertFalse("batterie", here("Laisser l'application Scrouleau fonctionner en arrière-plan ?", "Autoriser"))
        assertTrue(OffSwitch.mayBeOn("com.android.settings"))
        assertTrue(OffSwitch.mayBeOn("com.google.android.packageinstaller"))
        assertFalse(OffSwitch.mayBeOn("com.whatsapp"))
        assertFalse(OffSwitch.mayBeOn(null))
    }

    @Test
    fun `le temps reel additionne les passages au premier plan`() {
        val ig = TargetApp.INSTAGRAM
        val seen = listOf(
            Glimpse(ig, 150, false), // déjà ouverte au début
            Glimpse(ig, 200, true), Glimpse(ig, 260, false), Glimpse(ig, 261, true), Glimpse(ig, 300, false),
            Glimpse(TargetApp.TIKTOK, 900, true), // encore ouverte à la fin
        )
        assertEquals(mapOf(ig to 50L + 60 + 39, TargetApp.TIKTOK to 100L), foregroundTime(seen, 100, 1_000))
        assertEquals(emptyMap<TargetApp, Long>(), foregroundTime(emptyList(), 0, 10))
    }
}
