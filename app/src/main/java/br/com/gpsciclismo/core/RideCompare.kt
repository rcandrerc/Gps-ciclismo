package br.com.gpsciclismo.core

/** Compara um treino com a última vez que o mesmo treino (mesmo nome) foi feito. */
object RideCompare {
    data class Ride(
        val id: Long, val startedAt: Long, val name: String?, val elapsedSec: Int,
        val avgPower: Int, val np: Int?, val adherencePct: Int?, val avgHr: Int,
    )

    data class Line(val label: String, val now: String, val before: String, val deltaPct: Int?, val higherIsBetter: Boolean)

    /** O treino anterior com o mesmo nome (ignora pedal livre e treinos curtos demais). */
    fun previous(current: Ride, all: List<Ride>): Ride? {
        val name = current.name ?: return null
        return all.filter { it.id != current.id && it.name == name && it.startedAt < current.startedAt && it.elapsedSec >= 300 }
            .maxByOrNull { it.startedAt }
    }

    fun pct(now: Int, before: Int): Int? = if (before <= 0 || now <= 0) null else Math.round((now - before) * 100.0 / before).toInt()

    fun lines(now: Ride, before: Ride): List<Line> = buildList {
        if (now.avgPower > 0 && before.avgPower > 0)
            add(Line("Pot. média", "${now.avgPower} W", "${before.avgPower} W", pct(now.avgPower, before.avgPower), true))
        val n1 = now.np; val n0 = before.np
        if (n1 != null && n0 != null && n1 > 0 && n0 > 0) add(Line("NP", "$n1 W", "$n0 W", pct(n1, n0), true))
        val a1 = now.adherencePct; val a0 = before.adherencePct
        if (a1 != null && a0 != null) add(Line("Aproveitamento", "$a1%", "$a0%", (a1 - a0), true))
        // FC mais baixa com potência igual ou maior = mais condicionamento.
        if (now.avgHr > 0 && before.avgHr > 0)
            add(Line("FC média", "${now.avgHr} bpm", "${before.avgHr} bpm", pct(now.avgHr, before.avgHr), false))
    }

    /** Frase curta de resumo, positiva quando há motivo. */
    fun verdict(now: Ride, before: Ride): String {
        val p = pct(now.np ?: now.avgPower, before.np ?: before.avgPower)
        val hr = pct(now.avgHr, before.avgHr)
        return when {
            p != null && p >= 3 -> "Mais forte que da última vez: +$p% de potência!"
            p != null && p >= -2 && hr != null && hr <= -3 -> "Mesma potência com o coração mais tranquilo. Isso é evolução!"
            p != null && p >= -2 -> "No mesmo nível da última vez. Consistência conta muito."
            p != null -> "Um pouco abaixo da última vez. Dia difícil acontece, o importante é ter feito."
            else -> "Segunda vez neste treino. Agora dá pra acompanhar a evolução."
        }
    }
}
