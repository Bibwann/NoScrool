package app.noscrool

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.View.MeasureSpec
import android.widget.TextView
import app.noscrool.core.AppUse
import app.noscrool.core.BlockReason
import app.noscrool.core.DayStats
import app.noscrool.core.Decision
import app.noscrool.core.TargetApp
import app.noscrool.guard.Veil
import app.noscrool.guard.VeilActions
import app.noscrool.guard.VeilInfo
import app.noscrool.ui.children
import app.noscrool.ui.healthPage
import app.noscrool.ui.MainActivity
import app.noscrool.ui.settingsPage
import app.noscrool.ui.todayPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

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
        override fun declineGate() { calls += "decline" }
        override fun goToMessages() { calls += "messages" }
        override fun goBack() { calls += "back" }
        override fun leave() { calls += "leave" }
        override fun askPause() { calls += "pause" }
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
            Canvas(b).apply { drawColor(activity.getColor(R.color.bg)); view.draw(this) }
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
        return view
    }

    private fun texts(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is android.view.ViewGroup -> view.children.flatMap(::texts)
        else -> emptyList()
    }

    private fun View.find(start: String) = texts(this).first { it.text.startsWith(start) }

    private fun pages(suffix: String) {
        val e = engine()
        val today = shot("aujourdhui$suffix", activity.todayPage(e))
        assertEquals("39", today.find("39").text)
        shot("sante$suffix", activity.healthPage(e))
        shot("reglages$suffix", activity.settingsPage(e))
    }

    @Test
    fun pagesClair() = pages("")

    @Test
    @Config(qualifiers = "+night")
    fun pagesSombre() = pages("-sombre")

    private fun veil(name: String, d: Decision): View =
        shot(name, Veil.content(activity, d, VeilInfo(TargetApp.INSTAGRAM, 24, 11, 2), actions, Handler(Looper.getMainLooper())), 2100)

    @Test
    fun `l'attente se debloque apres le compte a rebours`() {
        val v = veil("attente", Decision.Gate(8, false))
        val go = v.find("Scroller")
        go.performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))
        assertFalse(go.isEnabled)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(go.isEnabled)
        go.performClick()
        v.find("Non merci").performClick()
        assertTrue(calls.contains("accept") && calls.last() == "decline")
    }

    @Test
    fun `le blocage mene aux messages`() {
        val until = System.currentTimeMillis()
        veil("bloque", Decision.Blocked(BlockReason.SCROLLS, until, false)).find("Aller à mes messages").performClick()
        veil("bloque-pote", Decision.Blocked(BlockReason.NIGHT, until, true)).find("Retour à la conversation").performClick()
        assertEquals(listOf("messages", "back"), calls)
    }
}
