package br.com.gpsciclismo.core

import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Condicionamento (CTL, média de 42 dias do TSS), fadiga (ATL, média de 7 dias) e forma (TSB = CTL − ATL),
 * o modelo clássico de carga de treino. Sem Android, para testar.
 */
object Fitness {
    const val CTL_DAYS = 42.0
    const val ATL_DAYS = 7.0

    data class Day(val date: LocalDate, val ctl: Double, val atl: Double) {
        val tsb: Double get() = ctl - atl
    }

    /** Um ponto por dia, do primeiro treino até [today]. Treinos sem TSS não somam. */
    fun series(rides: List<Pair<LocalDate, Int?>>, today: LocalDate): List<Day> {
        val byDay = rides.filter { (d, t) -> t != null && !d.isAfter(today) }
            .groupBy({ it.first }, { it.second!! }).mapValues { it.value.sum() }
        val start = byDay.keys.minOrNull() ?: return emptyList()
        var ctl = 0.0; var atl = 0.0
        val out = ArrayList<Day>()
        var d = start
        while (!d.isAfter(today)) {
            val tss = byDay[d] ?: 0
            ctl += (tss - ctl) / CTL_DAYS
            atl += (tss - atl) / ATL_DAYS
            out += Day(d, ctl, atl)
            d = d.plusDays(1)
        }
        return out
    }

    enum class State(val label: String, val tip: String) {
        FRESH("Muito descansado", "Bom pra um teste ou prova. Fique muitos dias assim e perde ritmo."),
        READY("Descansado", "Pernas boas: ótimo dia pra um treino forte."),
        BALANCED("Equilibrado", "Carga e descanso em dia. Siga o plano."),
        BUILDING("Construindo", "Treinando forte: é aqui que o condicionamento cresce."),
        TIRED("Cansado", "Muita carga acumulada. Um dia leve ou de folga vai render mais."),
    }

    fun state(tsb: Double): State = when {
        tsb > 15 -> State.FRESH
        tsb > 5 -> State.READY
        tsb > -10 -> State.BALANCED
        tsb > -30 -> State.BUILDING
        else -> State.TIRED
    }

    fun round(v: Double): Int = v.roundToInt()
}
