package br.com.gpsciclismo.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Conquistas: XP e nível, semanas seguidas treinando e recordes de potência (melhor média
 * de 5 s, 1 min, 5 min e 20 min). Tudo calculado a partir dos treinos salvos, sem tabela nova.
 * Não depende de Android, para dar para testar.
 */
object Achievements {

    /** Janelas dos recordes de potência, em segundos. */
    val PEAK_WINDOWS = intArrayOf(5, 60, 300, 1200)

    fun windowLabel(sec: Int): String = when {
        sec < 60 -> "$sec s"
        else -> "${sec / 60} min"
    }

    /** Treino mínimo para contar XP e sequência (evita "treino" de 20 segundos). */
    const val MIN_RIDE_SEC = 300

    /** Dados de um treino que importam para o XP (independe do Room). */
    data class RideXp(
        val elapsedSec: Int,
        val tss: Int?,
        val adherencePct: Int?,
        val distanceM: Double,
        val ftpTest: Boolean,
    )

    /**
     * XP de um treino: 1 por minuto, + TSS (esforço), + bônus de estrelas no treino por blocos,
     * + 1 por km, + 50 por teste de FTP. Um treino de 1 h no Z2 dá ~150 XP; um de limiar, ~200.
     */
    fun xpFor(r: RideXp): Int {
        if (r.elapsedSec < MIN_RIDE_SEC) return 0
        var xp = r.elapsedSec / 60
        xp += (r.tss ?: 0).coerceIn(0, 400)
        r.adherencePct?.let { xp += WorkoutScore.stars(it) * 8 }
        xp += (r.distanceM / 1000).toInt().coerceIn(0, 300)
        if (r.ftpTest) xp += 50
        return xp
    }

    /** XP para passar do nível [level] para o seguinte. Cresce devagar: 300, 360, 420... */
    fun xpToNext(level: Int): Int = 300 + 60 * (level - 1)

    data class Level(val level: Int, val xpInLevel: Int, val xpForNext: Int, val totalXp: Int) {
        val progress: Float get() = if (xpForNext <= 0) 0f else xpInLevel.toFloat() / xpForNext
        val title: String get() = levelTitle(level)
    }

    fun levelOf(totalXp: Int): Level {
        var lvl = 1
        var rest = totalXp.coerceAtLeast(0)
        while (rest >= xpToNext(lvl)) { rest -= xpToNext(lvl); lvl++ }
        return Level(lvl, rest, xpToNext(lvl), totalXp)
    }

    private val TITLES = listOf(
        "Pedal de domingo", "Girando", "Rodador", "Escalador", "Fura-vento",
        "Contrarrelogista", "Puxador de pelotão", "Sprinter", "Rei da montanha", "Camisa amarela",
    )

    /** Título do nível: troca a cada 3 níveis (1–3 Pedal de domingo, 4–6 Girando...). */
    fun levelTitle(level: Int): String = TITLES[((level - 1) / 3).coerceIn(0, TITLES.size - 1)]

    /**
     * Semanas seguidas (segunda a domingo) com pelo menos um treino, contando até esta semana.
     * Se esta semana ainda não teve treino, a sequência continua viva a partir da semana passada.
     */
    fun weekStreak(rideDays: Collection<LocalDate>, today: LocalDate): Int {
        if (rideDays.isEmpty()) return 0
        val weeks = rideDays.map { it.with(DayOfWeek.MONDAY) }.toHashSet()
        var w = today.with(DayOfWeek.MONDAY)
        if (w !in weeks) w = w.minusWeeks(1)
        var n = 0
        while (w in weeks) { n++; w = w.minusWeeks(1) }
        return n
    }

    /** Treinos (que contam) nos últimos 7 dias, incluindo hoje. */
    fun ridesLast7(rideDays: Collection<LocalDate>, today: LocalDate): Int =
        rideDays.count { val d = ChronoUnit.DAYS.between(it, today); d in 0..6 }

    /**
     * Melhor média de potência para cada janela, de uma lista segundo a segundo.
     * Sem leitura (null) conta como 0 (não inventa potência). Janela maior que o treino fica de fora.
     */
    fun peaks(powers: List<Int?>, windows: IntArray = PEAK_WINDOWS): Map<Int, Int> {
        val n = powers.size
        if (n == 0) return emptyMap()
        val prefix = LongArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + (powers[i] ?: 0).coerceIn(0, 2500)
        val out = LinkedHashMap<Int, Int>()
        for (w in windows) {
            if (w > n) continue
            var best = 0L
            for (i in w..n) { val s = prefix[i] - prefix[i - w]; if (s > best) best = s }
            val avg = (best / w).toInt()
            if (avg > 0) out[w] = avg
        }
        return out
    }

    /** Um recorde: watts, de qual treino e quando. */
    data class Record(val watts: Int, val rideUuid: String, val at: Long)

    /** Recorde batido neste treino ([previous] = null se é o primeiro). */
    data class RecordHit(val windowSec: Int, val watts: Int, val previous: Int?)

    /** Junta os picos de um treino aos recordes; devolve os recordes novos e o que foi batido. */
    fun merge(
        records: Map<Int, Record>,
        peaks: Map<Int, Int>,
        rideUuid: String,
        at: Long,
    ): Pair<Map<Int, Record>, List<RecordHit>> {
        val out = records.toMutableMap()
        val hits = ArrayList<RecordHit>()
        for ((w, watts) in peaks) {
            val old = records[w]
            if (old == null || watts > old.watts) {
                out[w] = Record(watts, rideUuid, at)
                hits += RecordHit(w, watts, old?.watts)
            }
        }
        return out to hits
    }

    fun encodeRecords(r: Map<Int, Record>): String =
        r.entries.sortedBy { it.key }.joinToString(";") { (w, v) -> "$w:${v.watts}:${v.rideUuid}:${v.at}" }

    fun decodeRecords(s: String?): Map<Int, Record> {
        if (s.isNullOrBlank()) return emptyMap()
        return s.split(';').mapNotNull { part ->
            val f = part.split(':')
            if (f.size != 4) return@mapNotNull null
            val w = f[0].toIntOrNull() ?: return@mapNotNull null
            val watts = f[1].toIntOrNull() ?: return@mapNotNull null
            val at = f[3].toLongOrNull() ?: return@mapNotNull null
            w to Record(watts, f[2], at)
        }.toMap()
    }

    /** O que aparece na comemoração ao fim de um treino. */
    data class Celebration(
        val rideId: Long,
        val xpGained: Int,
        val before: Level,
        val after: Level,
        val records: List<RecordHit>,
        val weekStreak: Int,
        val stars: Int?,
        /** Medalhas ganhas com este treino. */
        val newBadges: List<Badges.Badge> = emptyList(),
    ) {
        val leveledUp: Boolean get() = after.level > before.level
    }
}
