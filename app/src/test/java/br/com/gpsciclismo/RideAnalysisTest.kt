package br.com.gpsciclismo

import br.com.gpsciclismo.core.RideAnalysis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideAnalysisTest {
    @Test fun zones() {
        // FTP 200: 100 W = Z1 (50%), 150 W = Z2 (75%), 200 W = Z4 (100%), null = sem leitura
        val z = RideAnalysis.timeInZones(listOf(100, 150, 150, 200, null), 200)
        assertEquals(1, z[0]); assertEquals(1, z[1]); assertEquals(2, z[2]); assertEquals(1, z[4])
    }

    @Test fun downsampleAverages() {
        val d = RideAnalysis.downsample(listOf(100, 200, null, null, 300, 300), 3)
        assertEquals(3, d.size)
        assertEquals(150f, d[0])
        assertTrue(d[1].isNaN())
        assertEquals(300f, d[2])
        assertEquals(2, RideAnalysis.downsample(listOf(1, 2), 10).size)
    }
}
