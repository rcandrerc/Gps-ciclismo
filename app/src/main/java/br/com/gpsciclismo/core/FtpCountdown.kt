package br.com.gpsciclismo.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Contagem regressiva para o próximo teste de FTP do calendário (tela inicial). */
data class FtpCountdown(val date: LocalDate, val daysLeft: Int) {
    /** Número grande do cartão. */
    val big: String get() = if (daysLeft == 0) "HOJE" else "$daysLeft"

    val headline: String get() = when (daysLeft) {
        0 -> "Hoje é dia de teste de FTP!"
        1 -> "Teste de FTP é amanhã"
        else -> "Faltam $daysLeft dias para o teste de FTP"
    }

    /** Linha de apoio: data e um lembrete do que fazer nessa fase. */
    val detail: String get() {
        val dia = "${WEEKDAYS[date.dayOfWeek.value - 1]} ${"%02d/%02d".format(date.dayOfMonth, date.monthValue)}"
        val tip = when {
            daysLeft == 0 -> "Aquece bem e vai com tudo nos 5 finais"
            daysLeft == 1 -> "Dorme bem, come direito e pedal leve"
            daysLeft <= 5 -> "Semana de descarga: segura a onda"
            else -> "Cada treino até lá conta"
        }
        return "$dia · $tip"
    }

    /** 0 = longe, 1 = semana do teste, 2 = amanhã/hoje (cor do cartão). */
    val urgency: Int get() = when {
        daysLeft <= 1 -> 2
        daysLeft <= 7 -> 1
        else -> 0
    }

    companion object {
        private val WEEKDAYS = listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")

        fun of(calendar: TrainingCalendar?, today: LocalDate): FtpCountdown? {
            val day = calendar?.nextFtpTest(today) ?: return null
            val date = day.localDate() ?: return null
            return FtpCountdown(date, ChronoUnit.DAYS.between(today, date).toInt())
        }
    }
}
