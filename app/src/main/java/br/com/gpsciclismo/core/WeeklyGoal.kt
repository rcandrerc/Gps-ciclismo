package br.com.gpsciclismo.core

import java.time.DayOfWeek
import java.time.LocalDate

/** Meta de tempo de pedal na semana (segunda a domingo). */
object WeeklyGoal {
    const val DEFAULT_MIN = 240
    const val STEP_MIN = 30
    const val MIN_GOAL = 30
    const val MAX_GOAL = 20 * 60

    data class Progress(val doneMin: Int, val goalMin: Int, val daysLeft: Int) {
        val fraction: Float get() = if (goalMin <= 0) 0f else doneMin.toFloat() / goalMin
        val reached: Boolean get() = doneMin >= goalMin
        val leftMin: Int get() = (goalMin - doneMin).coerceAtLeast(0)
        /** Quanto pedalar por dia (contando hoje) para bater a meta. */
        val perDayMin: Int get() = if (reached || daysLeft <= 0) 0 else (leftMin + daysLeft - 1) / daysLeft
    }

    /** [rides]: (dia do treino, segundos). Conta só a semana de [today]. */
    fun progress(rides: List<Pair<LocalDate, Int>>, goalMin: Int, today: LocalDate): Progress {
        val monday = today.with(DayOfWeek.MONDAY)
        val sec = rides.filter { (d, _) -> !d.isBefore(monday) && !d.isAfter(today) }.sumOf { it.second }
        val daysLeft = 7 - (today.dayOfWeek.value - 1)
        return Progress(sec / 60, goalMin, daysLeft)
    }

    fun clamp(min: Int) = min.coerceIn(MIN_GOAL, MAX_GOAL)

    /** "2h10", "45 min", "4h". */
    fun fmt(min: Int): String = when {
        min < 60 -> "$min min"
        min % 60 == 0 -> "${min / 60}h"
        else -> "${min / 60}h${(min % 60).toString().padStart(2, '0')}"
    }
}
