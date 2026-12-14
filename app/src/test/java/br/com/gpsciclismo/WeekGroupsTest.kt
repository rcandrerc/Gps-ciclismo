package br.com.gpsciclismo

import br.com.gpsciclismo.data.RideEntity
import br.com.gpsciclismo.ui.weekGroups
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WeekGroupsTest {
    private fun ride(day: LocalDate, sec: Int, tss: Int?) = RideEntity(
        uuid = "$day-$sec",
        startedAt = day.atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        elapsedSec = sec, distanceM = 10_000.0, tss = tss,
    )

    @Test
    fun groupsByMondayNewestFirst() {
        // 14/12/2026 é segunda-feira.
        val mon = LocalDate.of(2026, 12, 14)
        val weeks = weekGroups(listOf(
            ride(mon.minusDays(1), 1800, 30), // domingo da semana anterior
            ride(mon, 3600, 50),
            ride(mon.plusDays(6), 1200, null), // domingo da mesma semana
        ))
        assertEquals(2, weeks.size)
        assertEquals(mon, weeks[0].monday)
        assertEquals(2, weeks[0].rides.size)
        assertEquals(4800, weeks[0].sec)
        assertEquals(50, weeks[0].tss)
        assertEquals(20.0, weeks[0].km, 0.001)
        assertEquals(mon.minusWeeks(1), weeks[1].monday)
        assertEquals(2, weeks[0].days.size)
    }
}
