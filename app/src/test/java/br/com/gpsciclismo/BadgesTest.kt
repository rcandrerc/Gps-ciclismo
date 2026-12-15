package br.com.gpsciclismo

import br.com.gpsciclismo.core.Badges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BadgesTest {
    private fun r(d: LocalDate, min: Int, km: Double, hour: Int = 9) =
        Badges.Ride(d, min * 60, km * 1000, null, null, false, hour)

    @Test fun firstAndLongRide() {
        val s = Badges.all(listOf(r(LocalDate.of(2026, 12, 1), 130, 60.0, hour = 6))).associateBy { it.badge.id }
        assertTrue(s.getValue("first").earned)
        assertTrue(s.getValue("hour2").earned)
        assertFalse(s.getValue("ten").earned)
        assertEquals(0.1f, s.getValue("ten").progress, 1e-6f)
        assertEquals("1 de 3 treinos", s.getValue("early").detail)
    }

    @Test fun shortRidesDoNotCount() {
        val s = Badges.all(listOf(r(LocalDate.of(2026, 12, 1), 2, 1.0))).associateBy { it.badge.id }
        assertFalse(s.getValue("first").earned)
    }

    @Test fun weekOfFiveDays() {
        val mon = LocalDate.of(2026, 12, 14)
        val s = Badges.all((0..4).map { r(mon.plusDays(it.toLong()), 30, 10.0) }).associateBy { it.badge.id }
        assertTrue(s.getValue("week5").earned)
    }

    @Test fun bestStreak() {
        val m = LocalDate.of(2026, 11, 2)
        val days = listOf(m, m.plusWeeks(1), m.plusWeeks(2), m.plusWeeks(5), m.plusWeeks(6))
        assertEquals(3, Badges.bestWeekStreak(days))
    }

    @Test fun newlyEarnedOnlyNew() {
        val a = r(LocalDate.of(2026, 12, 1), 30, 10.0)
        val b = r(LocalDate.of(2026, 12, 2), 130, 10.0)
        val ids = Badges.newlyEarned(listOf(a, b), b).map { it.id }
        assertEquals(listOf("hour2"), ids) // "first" já tinha sido ganha com o treino a
    }
}
