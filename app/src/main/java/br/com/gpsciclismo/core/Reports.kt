package br.com.gpsciclismo.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/**
 * Relatórios: somas por dia, semana e mês, comparação com o período anterior,
 * progressão mês a mês e evolução do FTP. Não depende de Android, para dar para testar.
 */
object Reports {

    enum class Kind(val label: String) { DAY("Dia"), WEEK("Semana"), MONTH("Mês") }

    /** O que um treino soma no relatório. */
    data class RideRow(
        val id: Long,
        val date: LocalDate,
        val startedAt: Long,
        val name: String?,
        val elapsedSec: Int,
        val distanceM: Double,
        val tss: Int?,
        val kcal: Int,
        val avgPower: Int,
        val np: Int?,
        val ftpUsed: Int?,
        val testAvgPower: Int?,
        val xp: Int,
    )

    data class Totals(
        val rides: Int = 0,
        val sec: Int = 0,
        val distanceM: Double = 0.0,
        val tss: Int = 0,
        val kcal: Int = 0,
        val xp: Int = 0,
        /** Média de potência ponderada pelo tempo (só treinos com potência). */
        val avgPower: Int? = null,
    )

    data class Period(val kind: Kind, val start: LocalDate, val endInclusive: LocalDate) {
        fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(endInclusive)
        val days: Int get() = (endInclusive.toEpochDay() - start.toEpochDay() + 1).toInt()
    }

    /** Período que contém [anchor]; [shift] anda períodos para trás (−) ou para frente (+). */
    fun period(kind: Kind, anchor: LocalDate, shift: Int = 0): Period = when (kind) {
        Kind.DAY -> anchor.plusDays(shift.toLong()).let { Period(kind, it, it) }
        Kind.WEEK -> anchor.with(DayOfWeek.MONDAY).plusWeeks(shift.toLong()).let { Period(kind, it, it.plusDays(6)) }
        Kind.MONTH -> YearMonth.from(anchor).plusMonths(shift.toLong()).let { Period(kind, it.atDay(1), it.atEndOfMonth()) }
    }

    fun totals(rows: List<RideRow>): Totals {
        if (rows.isEmpty()) return Totals()
        val withPower = rows.filter { it.avgPower > 0 && it.elapsedSec > 0 }
        val pSec = withPower.sumOf { it.elapsedSec.toLong() }
        return Totals(
            rides = rows.size,
            sec = rows.sumOf { it.elapsedSec },
            distanceM = rows.sumOf { it.distanceM },
            tss = rows.sumOf { it.tss ?: 0 },
            kcal = rows.sumOf { it.kcal },
            xp = rows.sumOf { it.xp },
            avgPower = if (pSec == 0L) null else (withPower.sumOf { it.avgPower.toLong() * it.elapsedSec } / pSec).toInt(),
        )
    }

    fun inPeriod(rows: List<RideRow>, p: Period) = rows.filter { p.contains(it.date) }

    /** Variação em % (arredondada) de [prev] para [cur]; null se não dá para comparar. */
    fun deltaPct(cur: Number, prev: Number): Int? {
        val p = prev.toDouble(); val c = cur.toDouble()
        if (p <= 0.0) return null
        return ((c - p) / p * 100).roundToInt()
    }

    /** Uma barra do gráfico: rótulo curto, minutos e TSS. */
    data class Bar(val label: String, val date: LocalDate, val minutes: Int, val tss: Int, val km: Double)

    private val DOW = arrayOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")
    private val MONTHS = arrayOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

    fun monthLabel(m: YearMonth): String = "${MONTHS[m.monthValue - 1]}/${m.year % 100}"
    fun monthName(m: YearMonth): String = when (m.monthValue) {
        1 -> "janeiro"; 2 -> "fevereiro"; 3 -> "março"; 4 -> "abril"; 5 -> "maio"; 6 -> "junho"
        7 -> "julho"; 8 -> "agosto"; 9 -> "setembro"; 10 -> "outubro"; 11 -> "novembro"; else -> "dezembro"
    } + " de ${m.year}"

    /** Uma barra por dia do período (semana: seg..dom; mês: 1..31). */
    fun dailyBars(rows: List<RideRow>, p: Period): List<Bar> {
        val byDay = rows.groupBy { it.date }
        return (0 until p.days).map { i ->
            val d = p.start.plusDays(i.toLong())
            val l = byDay[d].orEmpty()
            Bar(
                if (p.kind == Kind.WEEK) DOW[d.dayOfWeek.value - 1] else d.dayOfMonth.toString(),
                d, l.sumOf { it.elapsedSec } / 60, l.sumOf { it.tss ?: 0 }, l.sumOf { it.distanceM } / 1000,
            )
        }
    }

    /** Últimos [months] meses até o de [today], uma barra por mês. */
    fun monthlyBars(rows: List<RideRow>, today: LocalDate, months: Int = 12): List<Bar> {
        val last = YearMonth.from(today)
        val byMonth = rows.groupBy { YearMonth.from(it.date) }
        return (months - 1 downTo 0).map { k ->
            val m = last.minusMonths(k.toLong())
            val l = byMonth[m].orEmpty()
            Bar(monthLabel(m), m.atDay(1), l.sumOf { it.elapsedSec } / 60, l.sumOf { it.tss ?: 0 }, l.sumOf { it.distanceM } / 1000)
        }
    }

    /** Últimas [weeks] semanas (seg..dom) até a de [today]. */
    fun weeklyBars(rows: List<RideRow>, today: LocalDate, weeks: Int = 12): List<Bar> {
        val cur = today.with(DayOfWeek.MONDAY)
        val byWeek = rows.groupBy { it.date.with(DayOfWeek.MONDAY) }
        return (weeks - 1 downTo 0).map { k ->
            val w = cur.minusWeeks(k.toLong())
            val l = byWeek[w].orEmpty()
            Bar("${w.dayOfMonth}/${w.monthValue}", w, l.sumOf { it.elapsedSec } / 60, l.sumOf { it.tss ?: 0 }, l.sumOf { it.distanceM } / 1000)
        }
    }

    /** Ponto da evolução do FTP. [fromTest] = medido num teste; senão é o FTP do perfil usado no treino. */
    data class FtpPoint(val date: LocalDate, val ftp: Int, val fromTest: Boolean)

    /**
     * Evolução do FTP: cada teste vira um ponto (95% da média dos 20 min);
     * entre testes, mudanças do FTP do perfil também entram. Pontos repetidos seguidos saem.
     */
    fun ftpHistory(rows: List<RideRow>): List<FtpPoint> {
        val out = ArrayList<FtpPoint>()
        for (r in rows.sortedBy { it.startedAt }) {
            val p = r.testAvgPower?.let { FtpPoint(r.date, FtpTestTracker.ftpFrom(it), true) }
                ?: r.ftpUsed?.takeIf { it > 0 }?.let { FtpPoint(r.date, it, false) }
                ?: continue
            if (!p.fromTest && out.lastOrNull()?.ftp == p.ftp) continue
            out += p
        }
        return out
    }

    /** Janelas da curva de potência, em segundos. */
    val CURVE_WINDOWS = intArrayOf(5, 15, 30, 60, 120, 300, 600, 1200, 1800, 3600)

    /** Junta curvas de vários treinos ficando com o máximo de cada janela. */
    fun mergeCurves(curves: List<Map<Int, Int>>): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        for (c in curves) for ((w, v) in c) if (v > (out[w] ?: 0)) out[w] = v
        return out.toSortedMap()
    }
}
