package br.com.gpsciclismo.core

/** Treinos prontos para começar com um toque, escolhidos pela forma do dia. */
object QuickWorkouts {
    private fun z(min: Int, zone: Int, cad: Int? = null, note: String? = null) =
        WorkoutBlock(min * 60, PowerTarget.Zone(zone), cadence = cad, note = note)

    private fun repeat(n: Int, vararg blocks: WorkoutBlock): List<WorkoutBlock> = (1..n).flatMap { blocks.toList() }

    val recovery = WorkoutPlan("Recuperação 30 min", listOf(
        z(5, 1, note = "Bem leve, só soltando as pernas."), z(20, 1, 95), z(5, 1),
    ))

    val endurance = WorkoutPlan("Endurance 60 min", listOf(
        z(10, 1, note = "Aquecimento tranquilo."), z(45, 2, 90, "Ritmo de conversa, constante."), z(5, 1),
    ))

    val tempo = WorkoutPlan("Tempo 3x8 min", listOf(z(10, 2, note = "Aquecendo.")) +
        repeat(3, z(8, 3, 90, "Tempo: firme, mas sustentável."), z(4, 1)) + listOf(z(6, 1)))

    val sweetSpot = WorkoutPlan("Limiar 3x10 min", listOf(z(10, 2, note = "Aquecendo.")) +
        repeat(3, z(10, 4, 90, "Limiar: forte e controlado."), z(5, 1)) + listOf(z(5, 1)))

    val vo2 = WorkoutPlan("VO2 5x3 min", listOf(z(12, 2, note = "Aquecendo bem.")) +
        repeat(5, z(3, 5, 100, "Tiro! Cadência alta."), z(3, 1)) + listOf(z(8, 1)))

    /** 3 sugestões, a primeira é a mais indicada para a forma do dia. Sem forma (sem TSS), começa leve. */
    fun suggest(state: Fitness.State?): List<WorkoutPlan> = when (state) {
        Fitness.State.TIRED -> listOf(recovery, endurance, tempo)
        Fitness.State.BUILDING -> listOf(endurance, recovery, tempo)
        Fitness.State.BALANCED -> listOf(sweetSpot, endurance, tempo)
        Fitness.State.READY, Fitness.State.FRESH -> listOf(vo2, sweetSpot, endurance)
        null -> listOf(endurance, recovery, sweetSpot)
    }
}
