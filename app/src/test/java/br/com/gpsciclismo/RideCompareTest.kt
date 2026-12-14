package br.com.gpsciclismo

import br.com.gpsciclismo.core.RideCompare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideCompareTest {
    private fun r(id: Long, t: Long, name: String?, p: Int, hr: Int = 140, sec: Int = 3600) =
        RideCompare.Ride(id, t, name, sec, p, null, null, hr)

    @Test fun findsLatestPreviousSameName() {
        val cur = r(5, 500, "Sweet spot", 200)
        val all = listOf(r(1, 100, "Sweet spot", 180), r(2, 200, "Sweet spot", 190), r(3, 300, "Outro", 250),
            r(4, 400, "Sweet spot", 150, sec = 60), r(6, 600, "Sweet spot", 220), cur)
        assertEquals(2L, RideCompare.previous(cur, all)?.id)
        assertNull(RideCompare.previous(r(7, 700, null, 200), all))
    }

    @Test fun verdictAndLines() {
        val now = r(2, 200, "A", 210, hr = 140); val before = r(1, 100, "A", 200, hr = 145)
        assertTrue(RideCompare.verdict(now, before).contains("+5%"))
        val l = RideCompare.lines(now, before)
        assertEquals(5, l.first { it.label == "Pot. média" }.deltaPct)
        assertEquals(-3, l.first { it.label == "FC média" }.deltaPct)
        assertTrue(RideCompare.verdict(r(2, 200, "A", 200, hr = 135), before).contains("coração"))
    }
}
