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

    @Test fun elevationGainIgnoresNoise() {
        // sobe 100→110 (10), ruído de 1-2 m não conta, desce a 105 e sobe a 120 (15) = 25
        val alts = listOf(100.0, 101.0, 100.0, 105.0, 110.0, 109.0, 111.0, 105.0, null, 112.0, 120.0)
        assertEquals(25, RideAnalysis.elevationGain(alts))
    }
}
