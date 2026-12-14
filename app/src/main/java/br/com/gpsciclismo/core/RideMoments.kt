package br.com.gpsciclismo.core

/**
 * Pequenas recompensas durante o treino: sequência de tempo seguido na zona (com marcos),
 * fim de cada bloco com a nota do bloco, metade do treino e último bloco.
 * Recebe um "tique" por segundo de treino; não depende de Android, para dar para testar.
 */
class RideMoments {

    sealed class Moment {
        /** [sec] seguidos dentro da zona. */
        data class Streak(val sec: Int) : Moment()
        /** Bloco [number] (1 = primeiro) terminou; [pct] = % do tempo na zona (null = bloco sem alvo). */
        data class BlockDone(val number: Int, val pct: Int?) : Moment()
        object Halfway : Moment()
        object LastBlock : Moment()
    }

    /** Segundos seguidos dentro da zona agora (0 fora da zona ou sem alvo). */
    var streakSec = 0; private set
    /** Maior sequência do treino. */
    var bestStreakSec = 0; private set

    private var lastElapsed = -1
    private var block = -1
    private var blockTarget = 0
    private var blockIn = 0
    private var saidHalf = false
    private var saidLast = false

    private val queue = ArrayDeque<Moment>()
    private var lastShown = -SPACING_SEC

    /**
     * Um segundo de treino. [status] = potência em relação ao alvo (NO_TARGET em bloco livre).
     * Devolve um momento para mostrar, ou null. Momentos que chegam juntos entram na fila e saem
     * com pelo menos [SPACING_SEC] segundos entre um e outro (cada faixa fica uns 3 s na tela).
     */
    fun tick(elapsedSec: Int, blockIndex: Int, blockCount: Int, totalSec: Int?, status: PowerCoach.Status): Moment? {
        if (elapsedSec == lastElapsed) return null
        lastElapsed = elapsedSec

        if (blockIndex != block) {
            if (block >= 0) {
                val pct = if (blockTarget >= MIN_BLOCK_SEC) blockIn * 100 / blockTarget else null
                queue.addLast(Moment.BlockDone(block + 1, pct))
            }
            block = blockIndex; blockTarget = 0; blockIn = 0
            streakSec = 0
            if (blockCount > 1 && blockIndex == blockCount - 1 && !saidLast) { saidLast = true; queue.addLast(Moment.LastBlock) }
        }

        when (status) {
            PowerCoach.Status.IN_ZONE -> { streakSec++; blockTarget++; blockIn++ }
            PowerCoach.Status.BELOW, PowerCoach.Status.ABOVE -> { streakSec = 0; blockTarget++ }
            else -> streakSec = 0
        }
        if (streakSec > bestStreakSec) bestStreakSec = streakSec
        if (streakSec in MILESTONES) queue.addLast(Moment.Streak(streakSec))

        if (!saidHalf && totalSec != null && totalSec >= 600 && elapsedSec >= totalSec / 2) {
            saidHalf = true; queue.addLast(Moment.Halfway)
        }
        if (queue.isEmpty() || elapsedSec - lastShown < SPACING_SEC) return null
        lastShown = elapsedSec
        return queue.removeFirst()
    }

    companion object {
        val MILESTONES = intArrayOf(30, 60, 120, 300, 600, 1200)
        /** Bloco com menos tempo com alvo que isso não ganha nota. */
        const val MIN_BLOCK_SEC = 20
        /** Segundos mínimos entre duas faixas. */
        const val SPACING_SEC = 4

        fun clock(sec: Int): String = if (sec < 60) "$sec s" else if (sec % 60 == 0) "${sec / 60} min" else "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
    }
}
