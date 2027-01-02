package app.noscrool

import android.graphics.Rect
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
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWindowManagerImpl

/** Les caches suivent les Reels du fil, laissent passer le doigt et s'arrêtent avant la barre d'onglets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-w393dp-h851dp-xxhdpi")
class ReelCoversTest {
    private val service = Robolectric.buildService(GuardService::class.java).get()
    private val windows = Shadow.extract<ShadowWindowManagerImpl>(service.getSystemService(WindowManager::class.java))
    private val covers = ReelCovers(service)
    private val layouts get() = windows.views.map { it.layoutParams as LayoutParams }

    @Test
    fun `un cache par reel, qui le suit et laisse passer le doigt`() {
        covers.place(listOf(Rect(0, 300, 1080, 1400)))
        assertEquals(1, windows.views.size)
        assertNotEquals(0, layouts[0].flags and LayoutParams.FLAG_NOT_TOUCHABLE)
        val first = windows.views[0]
        covers.place(listOf(Rect(0, 100, 1080, 1200), Rect(0, 1500, 1080, 2300)))
        assertEquals(first, windows.views[0])
        assertEquals(100, layouts[0].y)
        assertEquals(2, windows.views.size)
        covers.place(emptyList())
        assertEquals(0, windows.views.size)
    }
}
