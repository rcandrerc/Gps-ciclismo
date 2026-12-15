package br.com.gpsciclismo.core

/**
 * Análise de um treino salvo (segundo a segundo): tempo em cada zona de potência
 * e séries reduzidas para os gráficos. Não depende de Android, para dar para testar.
 */
object RideAnalysis {

    /** Segundos em cada zona do Coggan: índice 1..7; índice 0 = sem leitura de potência. */
    fun timeInZones(powers: List<Int?>, ftp: Int): IntArray {
        val out = IntArray(8)
        for (p in powers) {
            if (p == null || ftp <= 0) { out[0]++; continue }
            out[CogganZones.zoneFor(p, ftp).coerceIn(1, 7)]++
        }
        return out
    }

    /**
     * Reduz uma série para [buckets] pontos (média de cada pedaço). Pedaço sem nenhuma leitura
     * vira NaN (o gráfico interrompe a linha ali).
     */
    fun downsample(values: List<Int?>, buckets: Int): FloatArray {
        val n = values.size
        if (n == 0 || buckets <= 0) return FloatArray(0)
        val b = minOf(buckets, n)
        val out = FloatArray(b)
        for (i in 0 until b) {
            val from = (i.toLong() * n / b).toInt()
            val to = ((i + 1).toLong() * n / b).toInt().coerceAtLeast(from + 1)
            var sum = 0.0; var cnt = 0
            for (j in from until to) { val v = values[j]; if (v != null) { sum += v; cnt++ } }
            out[i] = if (cnt == 0) Float.NaN else (sum / cnt).toFloat()
        }
        return out
    }

    /**
     * Subida acumulada em metros. Ignora oscilações menores que [threshold] (ruído do GPS/barômetro):
     * só conta quando sobe [threshold] acima do último ponto baixo.
     */
    fun elevationGain(alts: List<Double?>, threshold: Double = 3.0): Int {
        var gain = 0.0
        var base: Double? = null
        for (a in alts) {
            if (a == null) continue
            val b = base
            if (b == null || a < b) base = a
            else if (a - b >= threshold) { gain += a - b; base = a }
        }
        return gain.toInt()
    }
}
