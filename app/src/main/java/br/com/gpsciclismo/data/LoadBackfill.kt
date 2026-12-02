package br.com.gpsciclismo.data

import br.com.gpsciclismo.core.TrainingLoad

/**
 * Calcula NP, IF e TSS dos treinos que ainda não têm (gravados antes desta versão
 * ou baixados da nuvem de um aparelho com versão antiga), a partir dos pontos salvos.
 * Usa o FTP da época do treino; sem ele, o FTP atual do perfil.
 */
suspend fun AppDatabase.fillTrainingLoad(currentFtp: Int) {
    for (r in rides().withoutLoad()) {
        val res = TrainingLoad.from(rides().powers(r.id), r.elapsedSec, r.ftpUsed ?: currentFtp) ?: continue
        rides().setLoad(r.id, res.np, res.intensityFactor, res.tss)
    }
}
