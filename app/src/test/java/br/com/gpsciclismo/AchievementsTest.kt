package br.com.gpsciclismo

import br.com.gpsciclismo.core.Achievements
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AchievementsTest {
    @Test fun peaksUseBestRollingAverage() {
        val p = List(100) { 100 } + List(5) { 500 } + List(100) { 100 }
        val peaks = Achievements.peaks(p)
        assertEquals(500, peaks[5])
        assertEquals((5 * 500 + 55 * 100) / 60, peaks[60])
        assertNull(peaks[300]) // treino menor que a janela
    }

    @Test fun peaksTreatMissingAsZero() {
        val peaks = Achievements.peaks(listOf(300, null, 300, null, 300))
        assertEquals(180, peaks[5])
    }

    @Test fun mergeReportsOnlyImprovements() {
        val (r1, h1) = Achievements.merge(emptyMap(), mapOf(5 to 600, 60 to 350), "a", 1L)
        assertEquals(2, h1.size)
        assertTrue(h1.all { it.previous == null })
        val (r2, h2) = Achievements.merge(r1, mapOf(5 to 590, 60 to 360), "b", 2L)
        assertEquals(1, h2.size)
        assertEquals(60, h2[0].windowSec)
        assertEquals(350, h2[0].previous)
        assertEquals("a", r2[5]!!.rideUuid)
        assertEquals("b", r2[60]!!.rideUuid)
        assertEquals(r2, Achievements.decodeRecords(Achievements.encodeRecords(r2)))
    }

    @Test fun levelsAccumulate() {
        assertEquals(1, Achievements.levelOf(0).level)
        assertEquals(1, Achievements.levelOf(299).level)
        val l = Achievements.levelOf(300 + 360 + 10)
        assertEquals(3, l.level)
        assertEquals(10, l.xpInLevel)
        assertEquals(420, l.xpForNext)
        assertEquals("Pedal de domingo", Achievements.levelTitle(3))
        assertEquals("Girando", Achievements.levelTitle(4))
    }

    @Test fun xpRewardsEffortAndIgnoresTinyRides() {
        assertEquals(0, Achievements.xpFor(Achievements.RideXp(120, 5, null, 500.0, false)))
        val z2 = Achievements.xpFor(Achievements.RideXp(3600, 55, null, 30_000.0, false))
        assertEquals(60 + 55 + 30, z2)
        val test = Achievements.xpFor(Achievements.RideXp(3600, 80, 95, 0.0, true))
        assertEquals(60 + 80 + 5 * 8 + 50, test)
    }

    @Test fun weekStreakKeepsAliveUntilWeekEnds() {
        val today = LocalDate.of(2026, 12, 14) // segunda
        val days = listOf(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 3), LocalDate.of(2026, 11, 24))
        assertEquals(3, Achievements.weekStreak(days, today))
        assertEquals(4, Achievements.weekStreak(days + today, today))
        assertEquals(0, Achievements.weekStreak(listOf(LocalDate.of(2026, 11, 24)), today))
        assertEquals(1, Achievements.ridesLast7(days, today))
    }
}
