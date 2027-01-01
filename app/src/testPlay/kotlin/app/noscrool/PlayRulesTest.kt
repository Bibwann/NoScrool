package app.noscrool

import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ce que le Play Store interdit ne doit pas revenir par accident. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayRulesTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `aucun droit refuse par le Play Store`() {
        val asked = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        listOf("INTERNET", "REQUEST_INSTALL_PACKAGES", "UPDATE_PACKAGES_WITHOUT_USER_ACTION", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS").forEach {
            assertFalse(it, "android.permission.$it" in asked)
        }
        assertTrue("android.permission.PACKAGE_USAGE_STATS" in asked)
    }

    @Test
    fun `ne gene ni la desactivation ni la desinstallation`() = assertFalse(Edition.GUARDS_SETTINGS)

    @Test
    fun `vise la version d'Android exigee`() = assertEquals(36, context.applicationInfo.targetSdkVersion)
}
