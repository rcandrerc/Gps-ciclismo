package br.com.gpsciclismo

import br.com.gpsciclismo.core.Fitness
import br.com.gpsciclismo.core.QuickWorkouts
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickWorkoutsTest {
    @Test fun durations() {
        assertEquals(30 * 60, QuickWorkouts.recovery.totalSec)
        assertEquals(60 * 60, QuickWorkouts.endurance.totalSec)
        assertEquals((10 + 3 * 15 + 5) * 60, QuickWorkouts.sweetSpot.totalSec)
        assertEquals((12 + 5 * 6 + 8) * 60, QuickWorkouts.vo2.totalSec)
    }

    @Test fun tiredGetsRecoveryFirst() {
        assertEquals(QuickWorkouts.recovery, QuickWorkouts.suggest(Fitness.State.TIRED).first())
        assertEquals(QuickWorkouts.vo2, QuickWorkouts.suggest(Fitness.State.READY).first())
        assertEquals(3, QuickWorkouts.suggest(null).size)
    }
}
