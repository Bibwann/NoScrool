package app.noscrool.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    @Test
    fun `entre deux mesures, le bord continue d'avancer`() {
        val edge = Motion(1000, 0, 300)
        edge.seen(960, 20)
        assertEquals(960, edge.at(20))
        assertEquals(940, edge.at(30))
        assertEquals(920, edge.at(40))
        assertTrue(edge.isMoving(40))
    }

    @Test
    fun `arrete, il revient a la mesure`() {
        val edge = Motion(1000, 0, 300)
        edge.seen(960, 20)
        edge.seen(960, 40)
        assertTrue("la même image revue n'est pas un arrêt", edge.isMoving(40))
        edge.seen(960, 90)
        assertFalse(edge.isMoving(90))
        assertEquals(960, edge.at(200))
    }

    @Test
    fun `sans nouvelles, il ne s'envole pas`() {
        val edge = Motion(2000, 0, 300)
        edge.seen(1800, 20)
        assertEquals(1500, edge.at(5000))
        assertFalse(edge.isMoving(5000))
    }

    @Test
    fun `un saut n'est pas une vitesse`() {
        val edge = Motion(2000, 0, 300)
        edge.seen(200, 20)
        assertEquals(200, edge.at(60))
    }

    @Test
    fun `apres un long arret, le depart n'est pas pris pour lent`() {
        val edge = Motion(1000, 0, 300)
        edge.seen(1000, 5000)
        edge.seen(980, 5020)
        assertEquals(960, edge.at(5040))
    }
}
