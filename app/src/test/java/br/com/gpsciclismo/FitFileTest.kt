package br.com.gpsciclismo

import br.com.gpsciclismo.data.FitFile
import br.com.gpsciclismo.data.RideEntity
import br.com.gpsciclismo.data.RidePointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitFileTest {

    private val t0 = 1_764_000_000_000L

    private fun ride(points: List<RidePointEntity>) = RideEntity(
        id = 1, uuid = "abc", startedAt = t0, endedAt = t0 + points.size * 1000L, workoutName = "Sweet spot",
        distanceM = 1000.0, elapsedSec = points.size, movingSec = points.size, avgSpeedKmh = 30.0, maxSpeedKmh = 35.0,
        avgPower = 200, maxPower = 300, avgHr = 140, maxHr = 160, avgCadence = 90, kcal = 100,
    )

    private fun pts(n: Int, gps: Boolean) = List(n) { i ->
        RidePointEntity(
            rideId = 1, time = t0 + i * 1000L,
            lat = if (gps) -22.9 + i * 1e-5 else null, lon = if (gps) -43.2 else null, altitude = if (gps) 10.0 else null,
            speedKmh = 30.0, power = 200 + i % 10, heartRate = 140, cadence = 90, block = if (i < n / 2) 0 else 1,
        )
    }

    /** Lê o arquivo e conta as mensagens por número global (confere tamanhos e CRC). */
    private fun parse(b: ByteArray): Map<Int, Int> {
        assertEquals(14, b[0].toInt())
        assertEquals(".FIT", String(b, 8, 4))
        val size = (b[4].toInt() and 0xFF) or ((b[5].toInt() and 0xFF) shl 8) or
            ((b[6].toInt() and 0xFF) shl 16) or ((b[7].toInt() and 0xFF) shl 24)
        assertEquals(b.size - 16, size)
        assertEquals(0, FitFile.crc(b, 0, 14)) // CRC do cabeçalho
        assertEquals(0, FitFile.crc(b, 0, b.size)) // CRC do arquivo inteiro
        val defs = HashMap<Int, Pair<Int, Int>>() // local -> (global, tamanho)
        val count = HashMap<Int, Int>()
        var i = 14
        val end = 14 + size
        while (i < end) {
            val h = b[i].toInt() and 0xFF
            i++
            val local = h and 0x0F
            if (h and 0x40 != 0) {
                val global = (b[i + 2].toInt() and 0xFF) or ((b[i + 3].toInt() and 0xFF) shl 8)
                val n = b[i + 4].toInt() and 0xFF
                var len = 0
                for (f in 0 until n) len += b[i + 5 + f * 3 + 1].toInt() and 0xFF
                defs[local] = global to len
                i += 5 + n * 3
            } else {
                val (global, len) = defs[local]!!
                count[global] = (count[global] ?: 0) + 1
                i += len
            }
        }
        assertEquals(end, i)
        return count
    }

    @Test fun indoorWithBlocks() {
        val p = pts(120, gps = false)
        val c = parse(FitFile.encode(ride(p), p))
        assertEquals(1, c[0]) // file_id
        assertEquals(120, c[20]) // records
        assertEquals(2, c[19]) // uma volta por bloco
        assertEquals(1, c[18]) // session
        assertEquals(1, c[34]) // activity
        assertTrue(FitFile.isIndoor(p))
    }

    @Test fun outdoorFreeRide() {
        val p = pts(60, gps = true).map { it.copy(block = null) }
        val c = parse(FitFile.encode(ride(p), p))
        assertEquals(60, c[20])
        assertEquals(1, c[19])
        assertTrue(!FitFile.isIndoor(p))
    }
}
