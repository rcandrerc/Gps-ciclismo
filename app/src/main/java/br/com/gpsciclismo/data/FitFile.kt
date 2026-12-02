package br.com.gpsciclismo.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Gera o arquivo .FIT de um treino (o formato do Garmin, que Strava, TrainingPeaks,
 * Intervals.icu e companhia aceitam). Leva potência, FC, cadência, velocidade,
 * distância e o percurso do GPS; no treino estruturado, cada bloco vira uma volta (lap).
 *
 * Treino sem GPS é tratado como indoor (sub_sport = indoor_cycling).
 */
object FitFile {

    /** Segundos entre 01/01/1970 e 31/12/1989, o "zero" do relógio FIT. */
    private const val FIT_EPOCH_S = 631_065_600L
    private const val PROFILE_VERSION = 2132

    // Tipos base do FIT.
    private const val ENUM = 0x00
    private const val UINT8 = 0x02
    private const val UINT16 = 0x84
    private const val SINT32 = 0x85
    private const val UINT32 = 0x86
    private const val UINT32Z = 0x8C

    // Mensagens globais.
    private const val MSG_FILE_ID = 0
    private const val MSG_SESSION = 18
    private const val MSG_LAP = 19
    private const val MSG_RECORD = 20
    private const val MSG_EVENT = 21
    private const val MSG_ACTIVITY = 34

    private const val SPORT_CYCLING = 2
    private const val SUB_SPORT_ROAD = 7
    private const val SUB_SPORT_INDOOR = 6

    /** True quando o treino não tem nenhum ponto de GPS (rolo). */
    fun isIndoor(points: List<RidePointEntity>) = points.none { it.lat != null && it.lon != null }

    fun encode(ride: RideEntity, points: List<RidePointEntity>): ByteArray {
        val indoor = isIndoor(points)
        val pts = points.sortedBy { it.time }
        val start = pts.firstOrNull()?.time ?: ride.startedAt
        val end = maxOf(ride.endedAt ?: start, pts.lastOrNull()?.time ?: start)

        // Distância acumulada: integra a velocidade e acerta a escala pelo total salvo no treino.
        val rawDist = DoubleArray(pts.size)
        for (i in 1 until pts.size) {
            val dt = ((pts[i].time - pts[i - 1].time) / 1000.0).coerceIn(0.0, 5.0)
            rawDist[i] = rawDist[i - 1] + (pts[i].speedKmh ?: 0.0) / 3.6 * dt
        }
        val totalRaw = rawDist.lastOrNull() ?: 0.0
        val scale = if (totalRaw > 0 && ride.distanceM > 0) ride.distanceM / totalRaw else 1.0
        val dist = DoubleArray(pts.size) { rawDist[it] * scale }

        val w = Writer()

        // file_id
        w.define(0, MSG_FILE_ID, listOf(0 to ENUM, 1 to UINT16, 2 to UINT16, 3 to UINT32Z, 4 to UINT32))
        w.data(0) { enum(4); u16(255); u16(1); u32((ride.startedAt / 1000) and 0xFFFFFFFFL or 1L); time(start) }

        // event: timer start
        w.define(1, MSG_EVENT, listOf(253 to UINT32, 0 to ENUM, 1 to ENUM))
        w.data(1) { time(start); enum(0); enum(0) }

        // records
        w.define(2, MSG_RECORD, listOf(
            253 to UINT32, 0 to SINT32, 1 to SINT32, 2 to UINT16, 3 to UINT8, 4 to UINT8,
            5 to UINT32, 6 to UINT16, 7 to UINT16,
        ))
        pts.forEachIndexed { i, p ->
            w.data(2) {
                time(p.time)
                s32(p.lat?.let { semicircles(it) }); s32(p.lon?.let { semicircles(it) })
                u16(p.altitude?.let { ((it + 500) * 5).roundToInt().coerceIn(0, 0xFFFE) })
                u8(p.heartRate?.takeIf { it in 1..254 })
                u8(p.cadence?.takeIf { it in 0..254 })
                u32((dist[i] * 100).roundToLong())
                u16(p.speedKmh?.let { (it / 3.6 * 1000).roundToInt().coerceIn(0, 0xFFFE) })
                u16(p.power?.takeIf { it in 0..0xFFFE })
            }
        }

        // event: timer stop
        w.data(1) { time(end); enum(0); enum(4) }

        // laps: um por bloco do treino (ou um só no pedal livre)
        val laps = splitLaps(pts)
        w.define(3, MSG_LAP, listOf(
            253 to UINT32, 0 to ENUM, 1 to ENUM, 2 to UINT32, 7 to UINT32, 8 to UINT32, 9 to UINT32,
            13 to UINT16, 14 to UINT16, 15 to UINT8, 16 to UINT8, 17 to UINT8, 19 to UINT16, 20 to UINT16, 25 to ENUM,
        ))
        if (laps.isEmpty()) {
            w.data(3) {
                time(end); enum(9); enum(1); time(start)
                u32(((end - start)).toLong()); u32(ride.elapsedSec * 1000L); u32((ride.distanceM * 100).roundToLong())
                u16(null); u16(null); u8(null); u8(null); u8(null); u16(null); u16(null); enum(SPORT_CYCLING)
            }
        }
        laps.forEach { r ->
            val lp = pts.subList(r.first, r.last + 1)
            val lStart = lp.first().time
            val lEnd = if (r.last + 1 < pts.size) pts[r.last + 1].time else lp.last().time + 1000
            val secs = lp.size // um ponto por segundo de treino
            val lDist = (if (r.last + 1 < pts.size) dist[r.last + 1] else dist[r.last]) - dist[r.first]
            w.data(3) {
                time(lEnd); enum(9); enum(1); time(lStart)
                u32(lEnd - lStart); u32(secs * 1000L); u32((lDist * 100).roundToLong())
                u16(avg(lp.mapNotNull { it.speedKmh })?.let { (it / 3.6 * 1000).roundToInt() })
                u16(lp.mapNotNull { it.speedKmh }.maxOrNull()?.let { (it / 3.6 * 1000).roundToInt() })
                u8(avgInt(lp.mapNotNull { it.heartRate?.takeIf { h -> h > 0 } }))
                u8(lp.mapNotNull { it.heartRate }.maxOrNull()?.takeIf { it > 0 })
                u8(avgInt(lp.mapNotNull { it.cadence?.takeIf { c -> c > 0 } }))
                u16(avgInt(lp.map { it.power ?: 0 }).takeIf { lp.any { it.power != null } })
                u16(lp.mapNotNull { it.power }.maxOrNull())
                enum(SPORT_CYCLING)
            }
        }

        // session
        w.define(4, MSG_SESSION, listOf(
            253 to UINT32, 0 to ENUM, 1 to ENUM, 2 to UINT32, 5 to ENUM, 6 to ENUM, 7 to UINT32, 8 to UINT32,
            9 to UINT32, 11 to UINT16, 14 to UINT16, 15 to UINT16, 16 to UINT8, 17 to UINT8, 18 to UINT8,
            20 to UINT16, 21 to UINT16, 25 to UINT16, 26 to UINT16, 34 to UINT16, 35 to UINT16, 36 to UINT16,
        ))
        w.data(4) {
            time(end); enum(8); enum(1); time(start)
            enum(SPORT_CYCLING); enum(if (indoor) SUB_SPORT_INDOOR else SUB_SPORT_ROAD)
            u32(end - start); u32(ride.elapsedSec * 1000L); u32((ride.distanceM * 100).roundToLong())
            u16(ride.kcal.takeIf { it > 0 })
            u16((ride.avgSpeedKmh / 3.6 * 1000).roundToInt().takeIf { it > 0 })
            u16((ride.maxSpeedKmh / 3.6 * 1000).roundToInt().takeIf { it > 0 })
            u8(ride.avgHr.takeIf { it > 0 }); u8(ride.maxHr.takeIf { it > 0 }); u8(ride.avgCadence.takeIf { it > 0 })
            u16(ride.avgPower.takeIf { it > 0 }); u16(ride.maxPower.takeIf { it > 0 })
            u16(0); u16(maxOf(1, laps.size))
            u16(ride.np?.takeIf { it > 0 }) // NP
            u16(ride.tss?.let { it * 10 }?.coerceAtMost(0xFFFE)) // TSS (escala 10)
            u16(ride.intensityFactor?.let { (it * 1000).roundToInt().coerceIn(0, 0xFFFE) }) // IF (escala 1000)
        }

        // activity
        w.define(5, MSG_ACTIVITY, listOf(253 to UINT32, 0 to UINT32, 1 to UINT16, 2 to ENUM, 3 to ENUM, 4 to ENUM))
        w.data(5) { time(end); u32(ride.elapsedSec * 1000L); u16(1); enum(0); enum(26); enum(1) }

        return w.finish()
    }

    /** Faixas de pontos de cada bloco do treino (vazio quando não é treino estruturado). */
    internal fun splitLaps(pts: List<RidePointEntity>): List<IntRange> {
        if (pts.isEmpty() || pts.none { it.block != null }) return emptyList()
        val out = ArrayList<IntRange>()
        var from = 0
        for (i in 1 until pts.size) {
            if (pts[i].block != pts[i - 1].block) { out += from until i; from = i }
        }
        out += from until pts.size
        return out
    }

    private fun avg(v: List<Double>) = if (v.isEmpty()) null else v.average()
    private fun avgInt(v: List<Int>) = if (v.isEmpty()) null else v.average().roundToInt()
    private fun semicircles(deg: Double) = (deg * (2147483648.0 / 180.0)).roundToLong().toInt()

    // ----------------------------------------------------------------- escrita binária

    private class Writer {
        val body = ByteArrayOutputStream()
        val sizes = HashMap<Int, List<Int>>() // tipo local -> tamanhos dos campos

        fun define(local: Int, global: Int, fields: List<Pair<Int, Int>>) {
            body.write(0x40 or local)
            body.write(0); body.write(0) // reservado, little-endian
            body.write(global and 0xFF); body.write(global shr 8)
            body.write(fields.size)
            fields.forEach { (num, type) -> body.write(num); body.write(sizeOf(type)); body.write(type) }
            sizes[local] = fields.map { sizeOf(it.second) }
        }

        fun data(local: Int, fill: Row.() -> Unit) {
            val row = Row().apply(fill)
            val expected = sizes[local]!!.sum()
            check(row.out.size() == expected) { "FIT: mensagem $local com ${row.out.size()} bytes, esperado $expected" }
            body.write(local)
            row.out.writeTo(body)
        }

        fun finish(): ByteArray {
            val data = body.toByteArray()
            val header = ByteArray(14)
            header[0] = 14; header[1] = 0x20
            header[2] = (PROFILE_VERSION and 0xFF).toByte(); header[3] = (PROFILE_VERSION shr 8).toByte()
            for (i in 0..3) header[4 + i] = (data.size shr (8 * i)).toByte()
            ".FIT".forEachIndexed { i, c -> header[8 + i] = c.code.toByte() }
            val hc = crc(header, 0, 12)
            header[12] = (hc and 0xFF).toByte(); header[13] = (hc shr 8).toByte()
            val all = header + data
            val c = crc(all, 0, all.size)
            return all + byteArrayOf((c and 0xFF).toByte(), (c shr 8).toByte())
        }

        private fun sizeOf(type: Int) = when (type) {
            ENUM, UINT8 -> 1
            UINT16 -> 2
            else -> 4
        }
    }

    private class Row {
        val out = ByteArrayOutputStream()
        fun enum(v: Int?) = out.write(v ?: 0xFF)
        fun u8(v: Int?) = out.write(v ?: 0xFF)
        fun u16(v: Int?) { val x = v ?: 0xFFFF; out.write(x and 0xFF); out.write((x shr 8) and 0xFF) }
        fun u32(v: Long?) { val x = v ?: 0xFFFFFFFFL; for (i in 0..3) out.write(((x shr (8 * i)) and 0xFF).toInt()) }
        fun s32(v: Int?) { val x = v ?: 0x7FFFFFFF; for (i in 0..3) out.write((x shr (8 * i)) and 0xFF) }
        fun time(ms: Long) = u32(ms / 1000 - FIT_EPOCH_S)
    }

    private val CRC_TABLE = intArrayOf(
        0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
        0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400,
    )

    /** CRC-16 do FIT. */
    internal fun crc(bytes: ByteArray, from: Int, to: Int): Int {
        var crc = 0
        for (i in from until to) {
            val b = bytes[i].toInt() and 0xFF
            var tmp = CRC_TABLE[crc and 0xF]
            crc = (crc shr 4) and 0x0FFF
            crc = crc xor tmp xor CRC_TABLE[b and 0xF]
            tmp = CRC_TABLE[crc and 0xF]
            crc = (crc shr 4) and 0x0FFF
            crc = crc xor tmp xor CRC_TABLE[(b shr 4) and 0xF]
        }
        return crc
    }

    // ----------------------------------------------------------------- compartilhar

    private val fileFmt = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US)

    fun fileName(ride: RideEntity): String {
        val name = (ride.workoutName ?: "pedal").lowercase(Locale("pt", "BR"))
            .replace(Regex("[^a-z0-9áàâãéêíóôõúç]+"), "-").trim('-').take(40)
        return "treino_${fileFmt.format(Date(ride.startedAt))}_$name.fit"
    }

    /** Grava o .FIT no cache e abre o "Compartilhar" do Android (WhatsApp, Drive, e-mail...). */
    fun share(context: Context, ride: RideEntity, points: List<RidePointEntity>) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // só o último fica guardado
        val file = File(dir, fileName(ride))
        file.writeBytes(encode(ride, points))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Arquivo FIT do treino").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
