package br.com.gpsciclismo.data

import android.content.Context
import br.com.gpsciclismo.core.Achievements
import br.com.gpsciclismo.core.Badges
import br.com.gpsciclismo.core.WorkoutScore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun RideEntity.toRideXp() = Achievements.RideXp(
    elapsedSec = elapsedSec, tss = tss, adherencePct = adherencePct, distanceM = distanceM,
    ftpTest = testAvgPower != null,
)

fun RideEntity.toBadgeRide() = Badges.Ride(
    localDate(), elapsedSec, distanceM, tss, adherencePct, testAvgPower != null,
    Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).hour,
)

fun RideEntity.localDate(): LocalDate = Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).toLocalDate()

/**
 * Recordes de potência (guardados nas preferências, recalculados a cada abertura do app
 * a partir dos pontos dos treinos, então valem também para treinos baixados da nuvem)
 * e a comemoração do fim do treino.
 */
class AchievementsRepo(context: Context, private val db: AppDatabase) {
    private val sp = context.getSharedPreferences("conquistas", Context.MODE_PRIVATE)

    private val _records = MutableStateFlow(Achievements.decodeRecords(sp.getString("records", null)))
    val records: StateFlow<Map<Int, Achievements.Record>> = _records.asStateFlow()

    private val _celebration = MutableStateFlow<Achievements.Celebration?>(null)
    /** Comemoração pendente do último treino (a tela do treino mostra e depois some). */
    val celebration: StateFlow<Achievements.Celebration?> = _celebration.asStateFlow()

    private fun save(r: Map<Int, Achievements.Record>) {
        _records.value = r
        sp.edit().putString("records", Achievements.encodeRecords(r)).apply()
    }

    /** Refaz os recordes com todos os treinos (rápido: só lê a coluna de potência). */
    suspend fun recomputeRecords() = withContext(Dispatchers.IO) {
        var rec: Map<Int, Achievements.Record> = emptyMap()
        for (r in db.rides().finished().sortedBy { it.startedAt }) {
            if (r.maxPower <= 0) continue
            val peaks = Achievements.peaks(db.rides().powers(r.id))
            rec = Achievements.merge(rec, peaks, r.uuid, r.startedAt).first
        }
        save(rec)
    }

    /** Chamar logo depois de salvar o treino: atualiza recordes e prepara a comemoração. */
    suspend fun onRideFinished(rideId: Long): Achievements.Celebration? = withContext(Dispatchers.IO) {
        val ride = db.rides().ride(rideId) ?: return@withContext null
        if (ride.elapsedSec < 60) return@withContext null
        val hits = if (ride.maxPower > 0) {
            val (rec, hits) = Achievements.merge(_records.value, Achievements.peaks(db.rides().powers(rideId)), ride.uuid, ride.startedAt)
            save(rec)
            hits
        } else emptyList()
        val all = db.rides().finished()
        val total = all.sumOf { Achievements.xpFor(it.toRideXp()) }
        val gained = Achievements.xpFor(ride.toRideXp())
        val days = all.filter { it.elapsedSec >= Achievements.MIN_RIDE_SEC }.map { it.localDate() }
        Achievements.Celebration(
            rideId = rideId,
            xpGained = gained,
            before = Achievements.levelOf(total - gained),
            after = Achievements.levelOf(total),
            records = hits,
            weekStreak = Achievements.weekStreak(days, LocalDate.now()),
            stars = ride.adherencePct?.let { WorkoutScore.stars(it) },
            newBadges = runCatching {
                val mine = ride.toBadgeRide()
                Badges.newlyEarned(all.filter { it.id != ride.id }.map { it.toBadgeRide() } + mine, mine)
            }.getOrDefault(emptyList()),
        ).also { _celebration.value = it }
    }

    fun dismissCelebration() { _celebration.value = null }
}
