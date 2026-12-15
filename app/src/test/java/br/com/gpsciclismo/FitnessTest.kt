package br.com.gpsciclismo

import br.com.gpsciclismo.core.Fitness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FitnessTest {
    private val d0 = LocalDate.of(2026, 12, 1)

    @Test fun empty() = assertTrue(Fitness.series(emptyList(), d0).isEmpty())

    @Test fun oneRideThenRest() {
        val s = Fitness.series(listOf(d0 to 70, d0 to null), d0.plusDays(6))
        assertEquals(7, s.size)
        assertEquals(10.0, s[0].atl, 1e-9)        // 70/7
        assertEquals(70 / 42.0, s[0].ctl, 1e-9)
        assertTrue(s.last().atl < s[0].atl)        // fadiga cai com o descanso
        assertTrue(s.last().tsb > s[0].tsb)        // forma melhora
    }

    @Test fun hardBlockMakesTired() {
        val rides = (0 until 10).map { d0.plusDays(it.toLong()) to 150 }
        val last = Fitness.series(rides, d0.plusDays(9)).last()
        assertEquals(Fitness.State.TIRED, Fitness.state(last.tsb))
    }

    @Test fun states() {
        assertEquals(Fitness.State.FRESH, Fitness.state(20.0))
        assertEquals(Fitness.State.READY, Fitness.state(10.0))
        assertEquals(Fitness.State.BALANCED, Fitness.state(0.0))
        assertEquals(Fitness.State.BUILDING, Fitness.state(-20.0))
    }
}
