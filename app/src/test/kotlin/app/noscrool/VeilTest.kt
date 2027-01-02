package app.noscrool

import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import app.noscrool.core.BlockReason
import app.noscrool.core.Decision
import app.noscrool.guard.GuardService
import app.noscrool.guard.Veil
import app.noscrool.guard.VeilActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.time.Duration

/** Le doigt s'arrête et repart tout de suite, l'image suit en douceur, et la fenêtre reste la même. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-w393dp-h851dp-xxhdpi")
class VeilTest {
    private val service = Robolectric.buildService(GuardService::class.java).get()
    private val windows = Shadow.extract<ShadowWindowManagerImpl>(service.getSystemService(WindowManager::class.java))
    private val veil = Veil(service, object : VeilActions {
        override fun acceptGate() = Unit
        override fun leave() = Unit
        override fun askPause() = Unit
        override fun turnOff() = Unit
    })
    private val above = Rect(0, 0, 1179, 2300)
    private val end = Decision.Blocked(BlockReason.SCROLLS, 0, false)

    private val frame: View get() = windows.views.single()
    private val layout get() = frame.layoutParams as LayoutParams
    private val passes get() = layout.flags and LayoutParams.FLAG_NOT_TOUCHABLE != 0
    private val sheets get() = (frame as ViewGroup).childCount
    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun `la fenetre attend, invisible, et le doigt la traverse`() {
        veil.open(above)
        assertTrue(passes)
        assertEquals(0f, layout.alpha)
        assertFalse(veil.stops)
    }

    @Test
    fun `retenir arrete le doigt sans rien montrer`() {
        veil.open(above)
        val waiting = frame
        veil.hold(above)
        assertSame("la même fenêtre, sans en refaire une", waiting, frame)
        assertFalse(passes)
        assertTrue(veil.stops)
        assertFalse(veil.isVisible)
        assertEquals(0, sheets)
    }

    @Test
    fun `le doigt est arrete avant que l'image soit dessinee`() {
        veil.open(above)
        veil.show(end, false, above)
        assertFalse(passes)
        assertEquals("dessiner prend du temps", 0, sheets)
        later(0)
        assertEquals(1, sheets)
        veil.open(above)
        later(1_000)
        veil.show(end, false, above)
        veil.open(above)
        later(1_000)
        assertEquals("parti avant d'être dessiné", 0, sheets)
    }

    @Test
    fun `ouvrir libere le doigt avant que l'image soit partie`() {
        veil.show(end, false, above)
        later(1_000)
        assertTrue(veil.isVisible && !passes)
        veil.open(above)
        assertTrue("le doigt passe déjà", passes)
        assertEquals("l'image s'efface encore", 1, sheets)
        assertEquals(1f, layout.alpha)
        later(1_000)
        assertEquals(0, sheets)
        assertEquals(0f, layout.alpha)
    }

    @Test
    fun `revenir pendant qu'elle s'efface reprend la meme image`() {
        veil.show(end, false, above)
        later(1_000)
        val sheet = (frame as ViewGroup).getChildAt(0)
        veil.open(above)
        veil.show(end, false, above)
        later(1_000)
        assertSame(sheet, (frame as ViewGroup).getChildAt(0))
        assertEquals(1f, sheet.alpha)
        assertTrue(veil.stops)
    }

    @Test
    fun `le logo des videos arrive et part d'un coup, sans se redessiner quand la raison arrive`() {
        veil.cover(above)
        later(0)
        assertFalse(passes)
        val logo = (frame as ViewGroup).getChildAt(0)
        assertEquals(1f, logo.alpha)
        veil.show(end, true, above)
        later(0)
        assertSame(logo, (frame as ViewGroup).getChildAt(0))
        veil.open(above)
        assertEquals("rien à effacer en douceur", 0, sheets)
    }

    @Test
    fun `l'ecran qui retient d'eteindre arrive et s'en va`() {
        veil.showOffSwitch(above)
        later(1_000)
        assertTrue(veil.isVisible && !passes)
        assertEquals(1, sheets)
        veil.close()
        later(1_000)
        assertTrue(windows.views.isEmpty())
    }

    @Test
    fun `quitter l'appli ne laisse aucune fenetre`() {
        veil.show(end, false, above)
        later(1_000)
        veil.close()
        assertTrue(passes)
        later(1_000)
        assertTrue(windows.views.isEmpty())
        veil.open(above)
        veil.close()
        assertTrue("rien à effacer : tout de suite", windows.views.isEmpty())
    }
}
