package br.com.gpsciclismo

import br.com.gpsciclismo.core.FtpCountdown
import br.com.gpsciclismo.core.TrainingCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.time.LocalDate

class FtpCountdownTest {
    private val cal = TrainingCalendar.parse("""
        {"days":[
          {"date":"2026-12-02","workout":{"name":"Tempo","blocks":[{"durationSec":600,"target":{"type":"watts","watts":180}}]}},
          {"date":"2026-12-23","workout":{"name":"Teste","blocks":[
            {"durationSec":600,"target":{"type":"zone","zone":2}},
            {"durationSec":1200,"target":{"type":"watts","watts":200},"ftpTest":true}]}}
        ]}
    """.trimIndent())

    @Test fun countsDaysToNextTest() {
        val c = FtpCountdown.of(cal, LocalDate.of(2026, 12, 2))!!
        assertEquals(LocalDate.of(2026, 12, 23), c.date)
        assertEquals(21, c.daysLeft)
        assertEquals("Faltam 21 dias para o teste de FTP", c.headline)
        assertEquals(0, c.urgency)
        assert(c.detail.startsWith("qua 23/12"))
    }

    @Test fun tomorrowTodayAndAfter() {
        assertEquals("Teste de FTP é amanhã", FtpCountdown.of(cal, LocalDate.of(2026, 12, 22))!!.headline)
        val today = FtpCountdown.of(cal, LocalDate.of(2026, 12, 23))!!
        assertEquals("HOJE", today.big)
        assertEquals(2, today.urgency)
        assertNull(FtpCountdown.of(cal, LocalDate.of(2026, 12, 24)))
        assertNull(FtpCountdown.of(null, LocalDate.of(2026, 12, 2)))
    }

    @Test fun publishedPlanHasTheTest() {
        val f = listOf(File("../plano/calendario.json"), File("plano/calendario.json")).first { it.exists() }
        val plan = TrainingCalendar.parse(f.readText())
        assertNotNull(plan.nextFtpTest(LocalDate.of(2026, 12, 2)))
    }
}
