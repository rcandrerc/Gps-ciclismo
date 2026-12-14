package br.com.gpsciclismo.data

import android.content.Context
import br.com.gpsciclismo.core.DashboardLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Profile(
    val name: String = "",
    val weightKg: Double = 0.0,
    val heightCm: Int = 0,
    val ftp: Int = 200,
)

data class CoachSettings(
    val tolerancePct: Int = 5,
    val alertDelaySec: Int = 5,
    val repeatEverySec: Int = 15,
    /** Resumo falado a cada N minutos (0 = desligado). */
    val summaryEveryMin: Int = 5,
    val voiceEnabled: Boolean = true,
    /** Nome da voz do Android escolhida (null = padrão). */
    val voiceName: String? = null,
    val speechRate: Float = 1.05f,
    /** Segundos da média de potência mostrada na tela (padrão Garmin/Wahoo: 3 s). */
    val powerDisplaySec: Int = 3,
    /** Segundos da média usada para decidir os avisos de zona (mais longa = menos aviso falso). */
    val powerAlertSec: Int = 5,
    /** Usar os Serviços de fala do Google em vez da voz padrão do aparelho. */
    val googleVoice: Boolean = false,
)

enum class SensorKind(val label: String) {
    HEART_RATE("Frequência cardíaca"), CADENCE("Cadência"), POWER("Potência"),
    /** Rolo smart (FTMS): velocidade no indoor e controle da carga no ERG. */
    TRAINER("Rolo smart"),
}

/** Escolha feita antes de iniciar: onde vai pedalar e se o app controla o rolo. */
data class RideSetup(val indoor: Boolean = false, val erg: Boolean = false) {
    /** ERG só vale no indoor. */
    val ergActive: Boolean get() = indoor && erg
}

data class SavedSensor(val kind: SensorKind, val address: String, val name: String)

/** Perfil, configurações e sensores pareados, guardados no aparelho (o perfil também vai para a nuvem). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("gps_ciclismo", Context.MODE_PRIVATE)

    private val _profile = MutableStateFlow(readProfile())
    val profile: StateFlow<Profile> = _profile.asStateFlow()

    private val _coach = MutableStateFlow(readCoach())
    val coach: StateFlow<CoachSettings> = _coach.asStateFlow()

    private val _sensors = MutableStateFlow(readSensors())
    val sensors: StateFlow<Map<SensorKind, SavedSensor>> = _sensors.asStateFlow()

    private fun readProfile() = Profile(
        name = sp.getString("name", "") ?: "",
        weightKg = sp.getFloat("weightKg", 0f).toDouble(),
        heightCm = sp.getInt("heightCm", 0),
        ftp = sp.getInt("ftp", 200),
    )

    /** Quando o perfil foi alterado pela última vez (0 = nunca), para saber qual lado vale na nuvem. */
    val profileUpdatedAt: Long get() = sp.getLong("profileUpdatedAt", 0L)

    /** No treino indoor: mostrar a cena 2D (ciclista na estrada) em vez do painel de números. */
    var sceneView: Boolean
        get() = sp.getBoolean("sceneView", true)
        set(v) { sp.edit().putBoolean("sceneView", v).apply() }

    /** Cena do treino em 3D (estrada em perspectiva) em vez da cena 2D de perfil. */
    var scene3d: Boolean
        get() = sp.getBoolean("scene3d", false)
        set(v) { sp.edit().putBoolean("scene3d", v).apply() }

    /** Meta de pedal na semana, em minutos. */
    var weeklyGoalMin: Int
        get() = sp.getInt("weeklyGoalMin", br.com.gpsciclismo.core.WeeklyGoal.DEFAULT_MIN)
        set(v) { sp.edit().putInt("weeklyGoalMin", v).apply() }

    /** Chamado depois de cada alteração feita aqui no aparelho (a nuvem usa para subir o perfil). */
    var onProfileChanged: (() -> Unit)? = null

    fun saveProfile(p: Profile) {
        writeProfile(p, System.currentTimeMillis())
        onProfileChanged?.invoke()
    }

    /** Perfil que veio da nuvem: grava com a data de lá, sem disparar novo envio. */
    fun applyRemoteProfile(p: Profile, updatedAt: Long) = writeProfile(p, updatedAt)

    private fun writeProfile(p: Profile, updatedAt: Long) {
        sp.edit().putString("name", p.name).putFloat("weightKg", p.weightKg.toFloat())
            .putInt("heightCm", p.heightCm).putInt("ftp", p.ftp)
            .putLong("profileUpdatedAt", updatedAt).apply()
        _profile.value = p
    }

    private fun readCoach() = CoachSettings(
        tolerancePct = sp.getInt("tolerancePct", 5),
        alertDelaySec = sp.getInt("alertDelaySec", 5),
        repeatEverySec = sp.getInt("repeatEverySec", 15),
        summaryEveryMin = sp.getInt("summaryEveryMin", 5),
        voiceEnabled = sp.getBoolean("voiceEnabled", true),
        voiceName = sp.getString("voiceName", null),
        speechRate = sp.getFloat("speechRate", 1.05f),
        powerDisplaySec = sp.getInt("powerDisplaySec", 3),
        powerAlertSec = sp.getInt("powerAlertSec", 5),
        googleVoice = sp.getBoolean("googleVoice", false),
    )

    fun saveCoach(c: CoachSettings) {
        sp.edit().putInt("tolerancePct", c.tolerancePct).putInt("alertDelaySec", c.alertDelaySec)
            .putInt("repeatEverySec", c.repeatEverySec).putInt("summaryEveryMin", c.summaryEveryMin)
            .putBoolean("voiceEnabled", c.voiceEnabled)
            .putString("voiceName", c.voiceName).putFloat("speechRate", c.speechRate)
            .putInt("powerDisplaySec", c.powerDisplaySec).putInt("powerAlertSec", c.powerAlertSec)
            .putBoolean("googleVoice", c.googleVoice).apply()
        _coach.value = c
    }

    private fun readSensors(): Map<SensorKind, SavedSensor> = SensorKind.entries.mapNotNull { k ->
        val addr = sp.getString("sensor_${k.name}_addr", null) ?: return@mapNotNull null
        k to SavedSensor(k, addr, sp.getString("sensor_${k.name}_name", "") ?: "")
    }.toMap()

    fun saveSensor(s: SavedSensor) {
        sp.edit().putString("sensor_${s.kind.name}_addr", s.address)
            .putString("sensor_${s.kind.name}_name", s.name).apply()
        _sensors.value = readSensors()
    }

    fun removeSensor(kind: SensorKind) {
        sp.edit().remove("sensor_${kind.name}_addr").remove("sensor_${kind.name}_name").apply()
        _sensors.value = readSensors()
    }

    private val _rideSetup = MutableStateFlow(
        RideSetup(indoor = sp.getBoolean("rideIndoor", false), erg = sp.getBoolean("rideErg", false))
    )
    /** Última escolha Indoor/Outdoor e ERG (fica marcada para o próximo treino). */
    val rideSetup: StateFlow<RideSetup> = _rideSetup.asStateFlow()

    fun saveRideSetup(s: RideSetup) {
        sp.edit().putBoolean("rideIndoor", s.indoor).putBoolean("rideErg", s.erg).apply()
        _rideSetup.value = s
    }

    private val _dashboard = MutableStateFlow(DashboardLayout.decode(sp.getString("dashboard", null)))
    /** Campos da tela de treino ao vivo (personalizável). */
    val dashboard: StateFlow<DashboardLayout> = _dashboard.asStateFlow()

    fun saveDashboard(layout: DashboardLayout) {
        sp.edit().putString("dashboard", layout.encode()).apply()
        _dashboard.value = layout
    }
}
