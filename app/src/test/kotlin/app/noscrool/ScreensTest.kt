package app.noscrool

import android.content.ComponentName
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.TextView
import app.noscrool.core.AppUse
import app.noscrool.core.BlockReason
import app.noscrool.core.DayStats
import app.noscrool.core.Decision
import app.noscrool.core.TargetApp
import app.noscrool.guard.GuardService
import app.noscrool.guard.Veil
import app.noscrool.guard.VeilActions
import app.noscrool.guard.VeilInfo
import app.noscrool.ui.children
import app.noscrool.ui.healthPage
import app.noscrool.ui.AgreeActivity
import app.noscrool.ui.LegalActivity
import app.noscrool.ui.MainActivity
import app.noscrool.ui.OffActivity
import app.noscrool.ui.PauseActivity
import app.noscrool.ui.RollHeader
import app.noscrool.ui.legalPage
import app.noscrool.ui.openAccessibility
import app.noscrool.ui.settingsPage
import app.noscrool.ui.todayPage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/**
 * Construit chaque écran avec des données. Avec SCREENSHOTS=dossier, enregistre aussi les images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "fr-w393dp-h851dp-xxhdpi")
class ScreensTest {
    private val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
    private val calls = mutableListOf<String>()
    private val actions = object : VeilActions {
        override fun acceptGate() { calls += "accept" }
        override fun goToMessages() { calls += "messages" }
        override fun goBack() { calls += "back" }
        override fun leave() { calls += "leave" }
        override fun askPause() { calls += "pause" }
        override fun turnOff() { calls += "off" }
    }

    private fun install(vararg apps: TargetApp) = apps.forEach { app ->
        shadowOf(activity.packageManager).installPackage(PackageInfo().apply { packageName = app.packages.first() })
    }

    @Test
    fun `une mise a jour propose les nouvelles applis, et ne force rien`() {
        install(TargetApp.INSTAGRAM, TargetApp.YOUTUBE, TargetApp.SNAPCHAT, TargetApp.FACEBOOK, TargetApp.X)
        val store = Store(activity)
        store.agreedAt = 1
        store.appsSeen = 0
        Engine.get(activity).store.agreedAt = 1
        Settings.Secure.putString(
            activity.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ComponentName(activity, GuardService::class.java).flattenToString(),
        )
        val e = engine()
        val page = shot("nouvelles-applis", activity.todayPage(e))
        page.find("Les limiter aussi").performClick()
        assertTrue(TargetApp.SNAPCHAT in e.guard.settings.apps)
        assertFalse(texts(shot("nouvelles-applis-oui", activity.todayPage(e))).any { it.text.startsWith("Les limiter") })
        val before = texts(shot("reglages-applis", activity.settingsPage(e)))
        assertTrue(before.any { it.text == "Facebook" } && before.none { it.text == "Reddit" })
        activity.allApps = true
        assertTrue(texts(shot("reglages-toutes", activity.settingsPage(e))).any { it.text == "Reddit" })
    }

    @Test
    fun `regarder les onglets touches demande un oui`() {
        val store = Engine.get(activity).store
        store.agreedAt = 1
        Settings.Secure.putString(
            activity.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ComponentName(activity, GuardService::class.java).flattenToString(),
        )
        val e = engine()
        e.store.appsSeen = TargetApp.entries.size
        e.store.taps = 0
        shot("onglets", activity.todayPage(e)).find("D’accord").performClick()
        assertEquals(1, e.store.taps)
        e.store.taps = 0
        activity.todayPage(e).find("Non merci").performClick()
        assertEquals(2, e.store.taps)
        assertFalse(texts(shot("onglets-non", activity.todayPage(e))).any { it.text.startsWith("Fermer plus vite") })
    }

    @Test
    fun `chaque appli a une sortie qui lui va`() {
        val until = LocalDate.now().plusDays(1).atTime(7, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun words(app: TargetApp, inbox: Boolean, d: Decision) = texts(
            shot("bloque-${app.name.lowercase()}", Veil.content(activity, d, VeilInfo(app, 60, 60, 19, 30, 2, inbox), actions, Handler(Looper.getMainLooper())), 2100),
        ).map { it.text.toString() }
        val end = Decision.Blocked(BlockReason.SCROLLS, until, false)
        assertTrue("Retour à Snapchat" in words(TargetApp.SNAPCHAT, true, end))
        assertTrue("Aller à mes messages" in words(TargetApp.X, true, end))
        val pins = words(TargetApp.PINTEREST, false, end)
        assertTrue("Quitter Pinterest" in pins && "Aller à mes messages" !in pins)
        assertTrue(words(TargetApp.REDDIT, true, Decision.Gate(8, true)).any { it.startsWith("C’était le post") })
    }

    /** Le moteur est partagé par toute l'appli, donc aussi d'un test à l'autre. */
    @After
    fun forgetAgreement() {
        Engine.get(activity).store.agreedAt = 0
    }

    private fun engine(): Engine {
        val store = Store(activity)
        val real = Engine(store)
        val today = real.day()
        activity.getSharedPreferences("noscrool", 0).edit().putLong("firstDay", today.minusDays(20).toEpochDay()).apply()
        listOf(62, 55, 71, 48, 50, 44, 52, 41, 35, 52, 28, 22, 31, 19, 14).forEachIndexed { i, minutes ->
            store.save(
                DayStats(
                    today.minusDays(14L - i),
                    mapOf(
                        TargetApp.INSTAGRAM to AppUse(minutes, minutes * 36_000L),
                        TargetApp.TIKTOK to AppUse(minutes / 2, minutes * 24_000L),
                    ),
                    nightMillis = if (i == 9) 600_000 else 0, friendVideos = 4, gatesShown = 9, gatesDeclined = 4,
                ),
            )
        }
        return Engine(store)
    }

    private fun shot(name: String, view: View, height: Int? = null): View {
        val d = activity.resources.displayMetrics
        view.measure(
            MeasureSpec.makeMeasureSpec(d.widthPixels, MeasureSpec.EXACTLY),
            height?.let { MeasureSpec.makeMeasureSpec(it, MeasureSpec.EXACTLY) } ?: MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        System.getenv("SCREENSHOTS")?.let { dir ->
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { drawColor(activity.getColor(R.color.wall)); view.draw(this) }
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
        return view
    }

    private fun texts(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> view.children.flatMap(::texts)
        else -> emptyList()
    }

    private fun View.find(start: String) = texts(this).first { it.text.startsWith(start) }

    private fun pages(suffix: String) {
        val e = engine()
        val today = shot("aujourdhui$suffix", activity.todayPage(e))
        assertEquals("39", today.find("39").text)
        listOf(0f, 0.35f, 1f).forEach { used -> shot("rouleau$suffix-$used", RollHeader(activity).apply { this.used = used }) }
        Settings.Secure.putString(
            activity.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ComponentName(activity, GuardService::class.java).flattenToString(),
        )
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        shot("accueil$suffix", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0), 2400)
        shot("sante$suffix", activity.healthPage(e))
        shot("reglages$suffix", activity.settingsPage(e))
    }

    @Test
    fun pagesClair() = pages("")

    @Test
    @Config(qualifiers = "+night")
    fun pagesSombre() = pages("-sombre")

    private fun veil(name: String, d: Decision, scrolls: Int = 60): View =
        shot(name, Veil.content(activity, d, VeilInfo(TargetApp.INSTAGRAM, scrolls, 60, 19, 30, 2), actions, Handler(Looper.getMainLooper())), 2100)

    @Test
    fun `l'attente se debloque apres le compte a rebours`() {
        val v = veil("attente", Decision.Gate(8, false), scrolls = 21)
        val go = v.find("Scroller (")
        go.performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))
        assertFalse(go.isEnabled)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(go.isEnabled)
        go.performClick()
        v.find("Non merci").performClick()
        assertTrue(calls.contains("accept") && calls.last() == "leave")
    }

    @Test
    fun `le blocage mene aux messages`() {
        // Demain 7 h : ces images servent aussi à la fiche du Play Store.
        val until = LocalDate.now().plusDays(1).atTime(7, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        veil("bloque", Decision.Blocked(BlockReason.SCROLLS, until, false)).find("Aller à mes messages").performClick()
        veil("nuit", Decision.Blocked(BlockReason.NIGHT, until, false))
        veil("bloque-pote", Decision.Blocked(BlockReason.SCROLLS, until, true)).find("Retour à la conversation").performClick()
        assertEquals(listOf("messages", "back"), calls)
    }

    @Test
    fun `le verrou laisse toujours une sortie`() {
        val v = shot("verrou", Veil.offSwitch(activity, actions), 2400)
        v.find("Laisser").performClick()
        v.find("L’éteindre").performClick()
        assertEquals(listOf("leave", "off"), calls)
    }

    @Test
    fun `eteindre demande l'attente ou le rouleau, puis la phrase exacte`() {
        val off = Robolectric.buildActivity(OffActivity::class.java).setup().get()
        fun screen() = off.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        shot("eteindre-1", screen(), 2400)
        screen().find("Je ne peux pas").performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(181))
        shot("eteindre-2", screen(), 2400)
        val button = screen().find("Éteindre")
        val field = texts(screen()).first { it is EditText }
        field.text = "je coupe noscrool"
        assertFalse(button.isEnabled)
        field.text = OffActivity.SENTENCE
        assertTrue(button.isEnabled)
        button.performClick()
        assertTrue(Engine.get(off).store.offAt > 0)
        shot("eteindre-3", screen(), 2400)
    }

    /** Un mot coupé au milieu, c'est « Conseill / é » : illisible. */
    private fun noBrokenWord(view: View) = texts(view).filter { it.visibility == View.VISIBLE && it.layout != null }.forEach { t ->
        for (i in 0 until t.layout.lineCount - 1) {
            val end = t.layout.getLineEnd(i)
            assertFalse("mot coupé : ${t.text}", t.text[end - 1].isLetterOrDigit() && t.text[end].isLetterOrDigit())
        }
    }

    @Test
    fun `en grand texte, aucun mot n'est coupe`() {
        RuntimeEnvironment.setFontScale(1.3f)
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val e = engine()
        noBrokenWord(shot("grand-accueil", home.todayPage(e)))
        noBrokenWord(shot("grand-reglages", home.settingsPage(e)))
        noBrokenWord(shot("grand-sante", home.healthPage(e)))
        val until = System.currentTimeMillis()
        val info = VeilInfo(TargetApp.INSTAGRAM, 60, 60, 19, 30, 2)
        val hands = Handler(Looper.getMainLooper())
        noBrokenWord(shot("grand-attente", Veil.content(home, Decision.Gate(8, false), info, actions, hands), 2100))
        noBrokenWord(shot("grand-bloque", Veil.content(home, Decision.Blocked(BlockReason.SCROLLS, until, false), info, actions, hands), 2100))
        noBrokenWord(shot("grand-verrou", Veil.offSwitch(home, actions), 2400))

        val off = Robolectric.buildActivity(OffActivity::class.java).setup().get()
        fun screen() = off.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        screen().find("Je ne peux pas").performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        noBrokenWord(shot("grand-attendre", screen(), 2400))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(161))
        noBrokenWord(shot("grand-phrase", screen(), 2400))

        val pause = Robolectric.buildActivity(PauseActivity::class.java).setup().get()
        noBrokenWord(shot("grand-pause", pause.findViewById<ViewGroup>(android.R.id.content).getChildAt(0), 2400))
    }

    @Test
    fun `l'accessibilite n'est demandee qu'apres un accord`() {
        fun next() = shadowOf(activity).nextStartedActivity
        activity.openAccessibility()
        assertEquals(AgreeActivity::class.java.name, next().component?.className)

        val ask = Robolectric.buildActivity(AgreeActivity::class.java).setup().get()
        val page = ask.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        shot("accord", page, 2400)
        page.find("J’accepte").performClick()
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(ask).nextStartedActivity.action)

        activity.openAccessibility()
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, next().action)
    }

    @Test
    fun `les textes legaux s'affichent sans restes de Markdown`() {
        LegalActivity.Page.entries.forEach { page ->
            val sheet = shot("legal-${page.name.lowercase()}", activity.legalPage(page))
            assertTrue(texts(sheet).size > 5)
            texts(sheet).forEach { t -> listOf("**", "](", "# ", "`").forEach { assertFalse("${page.file} : ${t.text}", it in t.text) } }
        }
    }

    @Test
    fun `l'appli s'ecarte des barres du systeme`() {
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
        root.dispatchApplyWindowInsets(
            WindowInsets.Builder().setInsets(WindowInsets.Type.systemBars(), Insets.of(0, 90, 0, 60)).build(),
        )
        assertEquals(90, root.paddingTop)
        assertEquals("la barre d'onglets passe sous la navigation", 60, root.children.last().paddingBottom)
        shot("bords", root, 2400)
    }
}
