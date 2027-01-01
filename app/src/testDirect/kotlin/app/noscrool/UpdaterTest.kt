package app.noscrool

import app.noscrool.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdaterTest {
    /** Même forme que le update.json écrit par .github/workflows/release.yml. */
    @Test
    fun `lit la fiche publiee par GitHub Actions`() {
        val r = Updater.parse("""{"build":7,"name":"1.7","apk":"https://github.com/x/y/releases/download/v1.7/Scrouleau.apk","sha256":"ABCD"}""")
        assertEquals(Updater.Release(7, "1.7", "https://github.com/x/y/releases/download/v1.7/Scrouleau.apk", "abcd"), r)
    }
}
