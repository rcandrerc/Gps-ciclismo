package br.com.gpsciclismo.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** Medalhas: metas que se ganham uma vez, calculadas a partir dos treinos salvos. */
object Badges {
    data class Ride(
        val date: LocalDate, val elapsedSec: Int, val distanceM: Double, val tss: Int?,
        val adherencePct: Int?, val ftpTest: Boolean, val startHour: Int,
    )

    data class Badge(val id: String, val title: String, val how: String, val emoji: String)

    /** Medalha + se já ganhou + progresso (0..1) para mostrar o quanto falta. */
    data class Status(val badge: Badge, val earned: Boolean, val progress: Float, val detail: String)

    fun all(rides: List<Ride>): List<Status> {
        val ok = rides.filter { it.elapsedSec >= Achievements.MIN_RIDE_SEC }
        val n = ok.size
        val totalKm = ok.sumOf { it.distanceM } / 1000
        val longestMin = (ok.maxOfOrNull { it.elapsedSec } ?: 0) / 60
        val bestTss = ok.maxOfOrNull { it.tss ?: 0 } ?: 0
        val fiveStars = ok.count { (it.adherencePct ?: 0) >= 90 }
        val tests = ok.count { it.ftpTest }
        val bestMonthKm = ok.groupBy { YearMonth.from(it.date) }.values.maxOfOrNull { l -> l.sumOf { it.distanceM } / 1000 } ?: 0.0
        val bestWeekDays = ok.groupBy { it.date.with(DayOfWeek.MONDAY) }.values.maxOfOrNull { l -> l.map { it.date }.toSet().size } ?: 0
        val early = ok.count { it.startHour < 7 }
        val streak = bestWeekStreak(ok.map { it.date })

        fun count(id: String, t: String, how: String, e: String, have: Double, need: Double, unit: String) =
            Status(Badge(id, t, how, e), have >= need, (have / need).toFloat().coerceIn(0f, 1f),
                if (have >= need) "Conquistada" else "${fmt(have)} de ${fmt(need)} $unit")

        return listOf(
            count("first", "Primeira pedalada", "Salve o primeiro treino", "🚲", n.toDouble(), 1.0, "treino"),
            count("ten", "Pegando gosto", "10 treinos salvos", "🔟", n.toDouble(), 10.0, "treinos"),
            count("fifty", "Viciado em pedal", "50 treinos salvos", "🏅", n.toDouble(), 50.0, "treinos"),
            count("hour2", "Fundo", "Um treino de 2 horas", "⏱️", longestMin.toDouble(), 120.0, "min"),
            count("tss150", "Dia de guerra", "Um treino com TSS 150", "🔥", bestTss.toDouble(), 150.0, "TSS"),
            count("km500", "500 km", "Somar 500 km", "🛣️", totalKm, 500.0, "km"),
            count("km1000", "Mil quilômetros", "Somar 1.000 km", "🌎", totalKm, 1000.0, "km"),
            count("month300", "Mês forte", "300 km em um mês", "📅", bestMonthKm, 300.0, "km"),
            count("week5", "Semana cheia", "Pedalar 5 dias na mesma semana", "💪", bestWeekDays.toDouble(), 5.0, "dias"),
            count("streak4", "Constância", "4 semanas seguidas pedalando", "📈", streak.toDouble(), 4.0, "semanas"),
            count("stars5", "Execução perfeita", "5 treinos com 90% de aproveitamento", "⭐", fiveStars.toDouble(), 5.0, "treinos"),
            count("ftp", "Teste de fogo", "Fazer um teste de FTP", "🧪", tests.toDouble(), 1.0, "teste"),
            count("early", "Madrugador", "3 treinos antes das 7h", "🌅", early.toDouble(), 3.0, "treinos"),
        )
    }

    /** Medalhas que [ride] fez ganhar (comparando com os treinos sem ele). */
    fun newlyEarned(rides: List<Ride>, ride: Ride): List<Badge> {
        val before = all(rides - ride).filter { it.earned }.map { it.badge.id }.toSet()
        return all(rides).filter { it.earned && it.badge.id !in before }.map { it.badge }
    }

    /** Maior sequência de semanas seguidas com treino (fica ganha mesmo se a sequência quebrar). */
    fun bestWeekStreak(days: Collection<LocalDate>): Int {
        val weeks = days.map { it.with(DayOfWeek.MONDAY) }.toSortedSet()
        var best = 0; var cur = 0; var prev: LocalDate? = null
        for (w in weeks) {
            cur = if (prev != null && prev.plusWeeks(1) == w) cur + 1 else 1
            best = maxOf(best, cur); prev = w
        }
        return best
    }

    private fun fmt(v: Double): String = if (v >= 100) v.toInt().toString() else if (v % 1.0 == 0.0) v.toInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
}
