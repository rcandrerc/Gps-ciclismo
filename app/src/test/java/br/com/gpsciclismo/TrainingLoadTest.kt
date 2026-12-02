package br.com.gpsciclismo

import br.com.gpsciclismo.core.TrainingLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingLoadTest {
    @Test fun steadyHourAtFtpIs100() {
        val r = TrainingLoad.from(List(3600) { 200 }, 3600, 200)!!
        assertEquals(200, r.np)
        assertEquals(1.0, r.intensityFactor!!, 0.001)
        assertEquals(100, r.tss)
    }

    @Test fun variableEffortHasNpAboveAverage() {
        // 30/30: 30 s a 300 W, 30 s a 100 W (média 200 W) por 20 min
        val powers = List(1200) { if ((it / 30) % 2 == 0) 300 else 100 }
        val r = TrainingLoad.from(powers, 1200, 200)!!
        assertTrue("NP ${r.np}", r.np in 215..245)
    }

    @Test fun halfHourAtSweetSpot() {
        val r = TrainingLoad.from(List(1800) { 180 }, 1800, 200)!!
        assertEquals(0.9, r.intensityFactor!!, 0.001)
        assertEquals(41, r.tss) // 0,5 h × 0,81 × 100 = 40,5
    }

    @Test fun missingReadingsAreSkipped() {
        val powers = List(600) { if (it % 10 == 0) null else 200 }
        assertEquals(200, TrainingLoad.from(powers, 600, 200)!!.np)
    }

    @Test fun tooShortOrNoPowerGivesNull() {
        assertNull(TrainingLoad.from(List(20) { 200 }, 20, 200))
        assertNull(TrainingLoad.from(List(600) { null }, 600, 200))
    }

    @Test fun noFtpStillGivesNp() {
        val r = TrainingLoad.from(List(600) { 150 }, 600, null)!!
        assertEquals(150, r.np)
        assertNull(r.intensityFactor)
        assertNull(r.tss)
    }
}
