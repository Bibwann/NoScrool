package app.noscrool.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import app.noscrool.Edition
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.core.TargetApp
import app.noscrool.guard.GuardService
import app.noscrool.names

/** Ce que l'appli lit à l'écran, dit clairement avant d'ouvrir les réglages d'accessibilité. */
class AgreeActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val words = column(24).apply {
            add(title("Ce que Scrouleau regarde", 36f, R.color.on_wall))
            add(say("Il utilise le service d'accessibilité d'Android pour voir :"), top = 10)
            seen().forEach { add(say("•  $it"), top = 6) }
            add(say("Ça sert à compter tes scrolls et à poser l'écran de blocage. Il garde des compteurs par jour, sur ton téléphone. Tes messages et tes écrans ne sont ni enregistrés, ni envoyés, ni partagés."), top = 12)
            add(
                button("J'accepte", true, wall = true) {
                    Engine.get(context).run {
                        store.agreedAt = now()
                        store.appsSeen = TargetApp.entries.size
                        store.taps = 1
                    }
                    // Déjà coché dans Android : il n'y a plus rien à faire là-bas.
                    startActivity(
                        if (GuardService.isAllowed(context)) Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        else Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                    )
                    finish()
                },
                top = 20,
            )
            add(
                button("Non merci", false, wall = true) {
                    Engine.get(context).run { store.offAt = now() }
                    GuardService.running?.disableSelf()
                    finish()
                },
                top = 10,
            )
            add(link("Confidentialité", wall = true) { startActivity(LegalActivity.open(context, LegalActivity.Page.PRIVACY)) }, top = 4, width = WRAP_CONTENT).center()
        }
        setContentView(poster(R.drawable.cat_pull, words).fitBars(words))
    }

    private fun seen() = listOfNotNull(
        "quel écran est ouvert dans les applis à scroll, quand tu fais défiler et quel onglet tu touches : ${TargetApp.entries.names()} (toutes dans Confidentialité)",
        "l'adresse affichée dans ton navigateur, pour y reconnaître leurs sites",
        if (Edition.GUARDS_SETTINGS) "dans les réglages d'Android, si la page ouverte sert à éteindre Scrouleau" else null,
    )

    private fun say(value: String) = text(value, 17f, R.color.on_wall)
}
