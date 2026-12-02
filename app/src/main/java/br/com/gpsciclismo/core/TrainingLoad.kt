package br.com.gpsciclismo.core

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Carga do treino calculada só pela potência (sem cinta de FC):
 *  - NP (potência normalizada): média móvel de 30 s, elevada à 4ª, média, raiz 4ª.
 *    Num treino com variação (30/30, escada) mostra o esforço "real" melhor que a média simples.
 *  - IF (fator de intensidade): NP / FTP. ~0,75 leve, 0,85-0,90 limiar, > 0,95 muito pesado.
 *  - TSS: intensidade × duração. 1 hora exatamente no FTP = 100.
 */
object TrainingLoad {
    const val WINDOW_SEC = 30

    data class Result(val np: Int, val intensityFactor: Double?, val tss: Int?)

    /** IF com duas casas (0,87), ou null sem FTP. */
    fun intensityFactor(np: Int, ftp: Int?): Double? =
        if (ftp == null || ftp <= 0 || np <= 0) null else (np.toDouble() / ftp * 100).roundToInt() / 100.0

    /** Palavra para o IF, na tela. */
    fun intensityLabel(f: Double): String = when {
        f < 0.75 -> "leve"
        f < 0.85 -> "moderado"
        f < 0.95 -> "limiar"
        f < 1.05 -> "muito pesado"
        else -> "acima do FTP"
    }

    /** TSS = segundos × NP × IF / (FTP × 3600) × 100. */
    fun tss(durationSec: Int, np: Int, ftp: Int?): Int? {
        if (ftp == null || ftp <= 0 || np <= 0 || durationSec <= 0) return null
        val f = np.toDouble() / ftp
        return (durationSec * f * f / 3600.0 * 100).roundToInt()
    }

    /** NP, IF e TSS de uma lista de potências segundo a segundo (null = sem leitura, fica de fora). */
    fun from(powers: List<Int?>, durationSec: Int, ftp: Int?): Result? {
        val np = Accumulator().apply { powers.forEach { add(it) } }.np ?: return null
        return Result(np, intensityFactor(np, ftp), tss(durationSec, np, ftp))
    }

    /** Vai somando durante o treino (um valor por segundo), sem guardar a lista inteira. */
    class Accumulator {
        private val window = IntArray(WINDOW_SEC)
        private var filled = 0
        private var pos = 0
        private var windowSum = 0L
        private var sum4 = 0.0
        private var n4 = 0

        fun add(power: Int?) {
            if (power == null) return // sensor sem sinal: não conta como zero
            val p = power.coerceAtLeast(0)
            if (filled == WINDOW_SEC) windowSum -= window[pos] else filled++
            window[pos] = p
            windowSum += p
            pos = (pos + 1) % WINDOW_SEC
            if (filled == WINDOW_SEC) {
                sum4 += (windowSum.toDouble() / WINDOW_SEC).pow(4)
                n4++
            }
        }

        /** Null até ter pelo menos 30 s de potência. */
        val np: Int? get() = if (n4 == 0) null else (sum4 / n4).pow(0.25).roundToInt()
    }
}
