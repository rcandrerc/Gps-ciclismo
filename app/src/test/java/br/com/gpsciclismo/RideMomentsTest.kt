package br.com.gpsciclismo

import br.com.gpsciclismo.core.PowerCoach.Status
import br.com.gpsciclismo.core.RideMoments
import br.com.gpsciclismo.core.RideMoments.Moment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RideMomentsTest {
    @Test fun streakMilestonesAndReset() {
        val m = RideMoments()
        val got = ArrayList<Moment>()
        var t = 0
        repeat(65) { m.tick(t++, 0, 3, 3600, Status.IN_ZONE)?.let(got::add) }
        assertEquals(listOf(Moment.Streak(30), Moment.Streak(60)), got)
        assertNull(m.tick(t++, 0, 3, 3600, Status.BELOW))
        assertEquals(0, m.streakSec)
        assertEquals(65, m.bestStreakSec)
    }

    @Test fun blockDoneWithScoreThenLastBlock() {
        val m = RideMoments()
        var t = 0
        repeat(30) { m.tick(t++, 0, 2, 3600, if (it < 24) Status.IN_ZONE else Status.BELOW) }
        assertEquals(Moment.BlockDone(1, 80), m.tick(t++, 1, 2, 3600, Status.IN_ZONE))
        // o aviso de último bloco espera na fila e sai 4 s depois
        repeat(3) { assertNull(m.tick(t++, 1, 2, 3600, Status.IN_ZONE)) }
        assertEquals(Moment.LastBlock, m.tick(t++, 1, 2, 3600, Status.IN_ZONE))
    }

    @Test fun freeBlockHasNoScore() {
        val m = RideMoments()
        var t = 0
        repeat(30) { m.tick(t++, 0, 3, null, Status.NO_TARGET) }
        assertEquals(Moment.BlockDone(1, null), m.tick(t++, 1, 3, null, Status.NO_TARGET))
    }

    @Test fun halfwayOnce() {
        val m = RideMoments()
        assertNull(m.tick(0, 0, 1, 1200, Status.NO_TARGET))
        assertEquals(Moment.Halfway, m.tick(600, 0, 1, 1200, Status.NO_TARGET))
        assertNull(m.tick(601, 0, 1, 1200, Status.NO_TARGET))
    }

    @Test fun sameSecondIgnored() {
        val m = RideMoments()
        m.tick(5, 0, 1, null, Status.IN_ZONE)
        m.tick(5, 0, 1, null, Status.IN_ZONE)
        assertEquals(1, m.streakSec)
    }
}
