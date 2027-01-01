package app.noscrool

import android.content.Context
import app.noscrool.core.AppUse
import app.noscrool.core.DayStats
import app.noscrool.core.Settings
import app.noscrool.core.TargetApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EngineTest {
    private lateinit var store: Store
    private val zone = ZoneId.of("Europe/Paris")
    private val dayMs = 24 * 3_600_000L

    @Before
    fun setUp() {
        store = Store(RuntimeEnvironment.getApplication() as Context)
    }

    @Test
    fun `les statistiques et reglages survivent a un redemarrage`() {
        val day = LocalDate.of(2027, 1, 10)
        val stats = DayStats(
            day, mapOf(TargetApp.TIKTOK to AppUse(12, 345_000), TargetApp.INSTAGRAM to AppUse(3, 9_000)),
            pausedScrolls = 2, pausedMillis = 1_000, nightMillis = 5_000, friendVideos = 4,
            gatesShown = 6, gatesDeclined = 3, blocks = 1, pauses = 1,
        )
        store.save(stats)
        assertEquals(stats, store.day(day))

        val settings = Settings.STRICT.copy(apps = setOf(TargetApp.YOUTUBE), limitFeed = false, nightStart = 1_200)
        store.settings = settings
        assertEquals(settings, store.settings)
    }

    @Test
    fun `l'historique ignore le jour d'installation et les jours sans l'appli`() {
        val first = LocalDate.of(2027, 1, 1)
        store.firstDay(first)
        listOf(0L, 1L, 3L).forEach { store.save(DayStats(first.plusDays(it))) }
        assertEquals(listOf(first.plusDays(1), first.plusDays(3)), store.history(first.plusDays(4)).map { it.day })
    }

    @Test
    fun `apres l'installation, assouplir attend le lendemain`() {
        val now = System.currentTimeMillis()
        val engine = Engine(store) { zone }
        store.agreedAt = now
        engine.request(Settings.STRICT, now)
        assertEquals("juste après l'accord, tout est libre", Settings.STRICT, engine.guard.settings)
        assertFalse(engine.asksEffort(Settings.SOFT, now))
        assertNull(store.pending)

        assertTrue("assouplir demande un effort", engine.asksEffort(Settings.SOFT, now + 2 * dayMs))
        assertFalse("durcir, non", engine.asksEffort(Settings.STRICT.copy(scrollsPerDay = 10), now + 2 * dayMs))
        engine.request(Settings.SOFT, now + 2 * dayMs)
        assertFalse("déjà gagné", engine.asksEffort(Settings.RECOMMENDED, now + 2 * dayMs))
        assertEquals(20, engine.guard.settings.scrollsPerDay)
        assertEquals(Settings.SOFT, engine.wanted)

        engine.refresh(now + 2 * dayMs)
        assertEquals(20, engine.guard.settings.scrollsPerDay)
        engine.refresh(now + 3 * dayMs)
        assertEquals(Settings.SOFT, engine.guard.settings)
        assertNull(store.pending)
    }

    @Test
    fun `reculer l'heure du telephone ne rend pas les scrolls`() {
        val now = System.currentTimeMillis()
        val day = Engine(store) { zone }.day(now)
        store.save(DayStats(day, mapOf(TargetApp.TIKTOK to AppUse(12, 345_000))))
        val engine = Engine(store) { zone }
        assertEquals(0, engine.today(now + dayMs).quotaScrolls)
        assertEquals(12, engine.today(now).quotaScrolls)
    }

    @Test
    fun `changer de fuseau ne rend ni les scrolls ni les reglages`() {
        var phone = zone
        // 15 h à Paris, 23 h à Tokyo : la journée de Tokyo finit bien avant celle de Paris.
        val now = LocalDate.of(2027, 1, 15).atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
        val day = LocalDate.of(2027, 1, 15)
        store.firstDay(day.minusDays(9))
        store.agreedAt = 1
        store.zone = zone
        val engine = Engine(store) { phone }
        engine.refresh(now)
        store.save(DayStats(day, mapOf(TargetApp.TIKTOK to AppUse(12, 345_000))))
        assertEquals(12, engine.today(now).quotaScrolls)
        engine.request(Settings.SOFT, now)

        phone = ZoneId.of("Asia/Tokyo")
        val hour = 3_600_000L
        for (h in 0L..12L) {
            engine.refresh(now + h * hour)
            assertEquals("après $h h", 12, engine.today(now + h * hour).quotaScrolls)
            assertEquals(60, engine.guard.settings.scrollsPerDay)
        }
        engine.refresh(now + 13 * hour)
        assertEquals("4 h à Paris, nouvelle journée", 0, engine.today(now + 13 * hour).quotaScrolls)
        assertEquals(Settings.SOFT, engine.guard.settings)
        assertEquals(phone, store.zone)
    }

    @Test
    fun `les jours de plus de 90 jours sont oublies, meme apres une longue absence`() {
        val today = LocalDate.of(2027, 6, 1)
        listOf(200L, 90L, 89L, 1L).forEach { store.save(DayStats(today.minusDays(it))) }
        store.forgetOld(today)
        assertEquals(listOf(null, null, 89L, 1L), listOf(200L, 90L, 89L, 1L).map { back -> store.day(today.minusDays(back))?.let { back } })
    }

    @Test
    fun `apres une mise a jour, les nouvelles applis attendent un oui`() {
        store.agreedAt = System.currentTimeMillis() - dayMs
        val first = TargetApp.entries.take(TargetApp.FIRST).toSet()
        val engine = Engine(store) { zone }
        assertEquals("jamais réglé, donc tout serait compris", first, engine.guard.settings.apps)
        assertEquals(TargetApp.entries.size - TargetApp.FIRST, engine.newApps().size)

        engine.answerNewApps(yes = false)
        assertEquals(first, Engine(store).guard.settings.apps)
        assertTrue(engine.newApps().isEmpty())
    }

    @Test
    fun `dire oui ajoute tout de suite les nouvelles applis, sans toucher aux anciens choix`() {
        store.agreedAt = System.currentTimeMillis() - dayMs
        store.settings = Settings(apps = setOf(TargetApp.TIKTOK), scrollsPerDay = 10)
        val engine = Engine(store) { zone }
        engine.answerNewApps(yes = true)
        val s = Engine(store).guard.settings
        assertEquals(10, s.scrollsPerDay)
        assertFalse(TargetApp.INSTAGRAM in s.apps)
        assertTrue(TargetApp.SNAPCHAT in s.apps && TargetApp.REDDIT in s.apps)
        assertNull("rien à attendre", store.pending)
    }

    @Test
    fun `avant l'accord, toutes les applis sont comprises dedans`() {
        store.settings = Settings(apps = setOf(TargetApp.TIKTOK))
        val engine = Engine(store)
        assertTrue(TargetApp.X in engine.guard.settings.apps)
        assertFalse(TargetApp.INSTAGRAM in engine.guard.settings.apps)
        assertTrue(engine.newApps().isEmpty())
    }

    @Test
    fun `chaque appli est dans le manifeste et dans la page Confidentialite`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val privacy = File("../docs/legal/confidentialite.md").readText()
        TargetApp.entries.forEach { app ->
            app.packages.forEach { assertTrue(it, "<package android:name=\"$it\" />" in manifest) }
            assertTrue(app.label, app.label in privacy)
        }
    }
}
