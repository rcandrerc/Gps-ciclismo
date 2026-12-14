package br.com.gpsciclismo

import br.com.gpsciclismo.core.Reports
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReportsTest {
    private fun row(d: LocalDate, min: Int, tss: Int? = null, pw: Int = 0, ftp: Int? = null, test: Int? = null, id: Long = d.toEpochDay()) =
        Reports.RideRow(id, d, d.toEpochDay() * 86_400_000, null, min * 60, min * 500.0, tss, 0, pw, null, ftp, test, min)

    private val mon = LocalDate.of(2026, 12, 14)

    @Test fun periods() {
        val w = Reports.period(Reports.Kind.WEEK, LocalDate.of(2026, 12, 17))
        assertEquals(mon, w.start); assertEquals(LocalDate.of(2026, 12, 20), w.endInclusive)
        val pm = Reports.period(Reports.Kind.MONTH, mon, -1)
        assertEquals(LocalDate.of(2026, 11, 1), pm.start); assertEquals(30, pm.days)
        assertEquals(mon.minusDays(2), Reports.period(Reports.Kind.DAY, mon, -2).start)
    }

    @Test fun totalsWeightPowerByTime() {
        val t = Reports.totals(listOf(row(mon, 60, 50, 200), row(mon, 30, 30, 260), row(mon, 30)))
        assertEquals(3, t.rides)
        assertEquals(120 * 60, t.sec)
        assertEquals(80, t.tss)
        assertEquals(220, t.avgPower)
        assertNull(Reports.totals(listOf(row(mon, 10))).avgPower)
    }

    @Test fun deltas() {
        assertEquals(50, Reports.deltaPct(3, 2))
        assertEquals(-50, Reports.deltaPct(1, 2))
        assertNull(Reports.deltaPct(4, 0))
    }

    @Test fun bars() {
        val rows = listOf(row(mon, 60, 40), row(mon.plusDays(2), 30, 20), row(mon.minusWeeks(1), 45, 30))
        val week = Reports.dailyBars(rows, Reports.period(Reports.Kind.WEEK, mon))
        assertEquals(7, week.size)
        assertEquals("seg", week[0].label); assertEquals(60, week[0].minutes); assertEquals(20, week[2].tss)
        val weeks = Reports.weeklyBars(rows, mon, 4)
        assertEquals(listOf(0, 0, 45, 90), weeks.map { it.minutes })
        val months = Reports.monthlyBars(rows, mon, 2)
        assertEquals("nov/26", months[0].label); assertEquals(135, months[1].minutes)
    }

    @Test fun ftpHistoryUsesTestsAndProfileChanges() {
        val rows = listOf(
            row(mon.minusDays(30), 60, ftp = 200),
            row(mon.minusDays(20), 60, ftp = 200),
            row(mon.minusDays(10), 60, ftp = 200, test = 220),
            row(mon, 60, ftp = 209),
        )
        val h = Reports.ftpHistory(rows)
        // repetido seguido sai: o perfil atualizado para 209 depois do teste não vira ponto novo
        assertEquals(listOf(200, 209), h.map { it.ftp })
        assertEquals(listOf(false, true), h.map { it.fromTest })
    }

    @Test fun mergeCurvesKeepsMax() {
        val m = Reports.mergeCurves(listOf(mapOf(5 to 500, 60 to 300), mapOf(5 to 450, 60 to 320, 300 to 250)))
        assertEquals(mapOf(5 to 500, 60 to 320, 300 to 250), m)
    }
}
