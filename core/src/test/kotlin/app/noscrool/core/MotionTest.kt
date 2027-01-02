package app.noscrool.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    private fun edge(vararg samples: Pair<Long, Int>, most: Int = 300) =
        Motion(samples[0].second, samples[0].first, most).apply { samples.drop(1).forEach { seen(it.second, it.first) } }

    @Test
    fun `entre deux mesures, le bord continue d'avancer`() {
        val e = edge(0L to 1000, 10L to 980, 20L to 960)
        assertEquals(960, e.at(20))
        assertEquals(920, e.at(40))
        assertTrue(e.isMoving(30))
    }

    @Test
    fun `des mesures inegales ne le font pas trembler`() {
        // 2 px par milliseconde, lu tantôt juste avant, tantôt juste après l'image de l'appli.
        val e = edge(0L to 2000, 8L to 1984, 16L to 1984, 24L to 1952, 32L to 1936, 40L to 1920, 48L to 1888)
        assertEquals(1856.0, e.at(60).toDouble(), 16.0)
    }

    @Test
    fun `arrete, il revient a la mesure`() {
        val e = edge(0L to 1000, 10L to 980, 20L to 960, 30L to 960)
        assertTrue("la même image revue n'est pas un arrêt", e.isMoving(30))
        e.seen(960, 70)
        assertFalse(e.isMoving(70))
        assertEquals(960, e.at(200))
    }

    @Test
    fun `sans nouvelles, il ne s'envole pas`() {
        val e = edge(0L to 2000, 10L to 1900, 20L to 1800)
        assertEquals(1500, e.at(5000))
        assertFalse(e.isMoving(5000))
    }

    @Test
    fun `un saut n'est pas une vitesse`() {
        val e = edge(0L to 2000, 10L to 1990, 20L to 200)
        assertEquals(200, e.at(40))
    }
}
