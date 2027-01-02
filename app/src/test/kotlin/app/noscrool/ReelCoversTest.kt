package app.noscrool

import android.graphics.Rect
import android.os.Looper
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import app.noscrool.guard.GuardService
import app.noscrool.guard.ReelCovers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWindowManagerImpl

/** Un seul calque pour tous les Reels cachés : il laisse passer le doigt et s'arrête avant la barre d'onglets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-w393dp-h851dp-xxhdpi")
class ReelCoversTest {
    private val service = Robolectric.buildService(GuardService::class.java).get()
    private val windows = Shadow.extract<ShadowWindowManagerImpl>(service.getSystemService(WindowManager::class.java))
    private val covers = ReelCovers(service)

    @Test
    fun `un seul calque que le doigt traverse, quel que soit le nombre de reels`() {
        covers.place(emptyList())
        assertEquals("rien à cacher, rien à poser", 0, windows.views.size)
        covers.place(listOf(Rect(0, 300, 1080, 1400)))
        val layer = windows.views.single()
        assertNotEquals(0, (layer.layoutParams as LayoutParams).flags and LayoutParams.FLAG_NOT_TOUCHABLE)
        covers.place(listOf(Rect(0, 100, 1080, 900), Rect(0, 1500, 1080, 2300)))
        assertEquals("redessiné, pas refait", layer, windows.views.single())
        assertEquals(listOf(Rect(0, 100, 1080, 900), Rect(0, 1500, 1080, 2300)), covers.hidden)
        covers.place(emptyList())
        assertEquals(emptyList<Rect>(), covers.hidden)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `une video et son cadre ne font qu'un cache`() {
        covers.place(listOf(Rect(0, 400, 1080, 1700), Rect(0, 300, 1080, 1750)))
        assertEquals(listOf(Rect(0, 300, 1080, 1750)), covers.hidden)
    }
}
