package br.com.gpsciclismo

import br.com.gpsciclismo.core.WeeklyGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WeeklyGoalTest {
    private val wed = LocalDate.of(2026, 12, 16) // quarta

    @Test fun countsOnlyThisWeek() {
        val p = WeeklyGoal.progress(
            listOf(wed.minusDays(3) to 3600, wed.minusDays(2) to 3600, wed to 1800), 240, wed,
        )
        assertEquals(90, p.doneMin) // domingo anterior não conta
        assertEquals(5, p.daysLeft) // qua, qui, sex, sáb, dom
        assertEquals(150, p.leftMin)
        assertEquals(30, p.perDayMin)
        assertFalse(p.reached)
    }

    @Test fun reached() {
        val p = WeeklyGoal.progress(listOf(wed to 4 * 3600), 240, wed)
        assertTrue(p.reached)
        assertEquals(0, p.perDayMin)
    }

    @Test fun format() {
        assertEquals("45 min", WeeklyGoal.fmt(45))
        assertEquals("4h", WeeklyGoal.fmt(240))
        assertEquals("2h05", WeeklyGoal.fmt(125))
    }
}
