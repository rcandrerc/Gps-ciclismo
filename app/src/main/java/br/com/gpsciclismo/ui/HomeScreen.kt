package br.com.gpsciclismo.ui

import br.com.gpsciclismo.BuildConfig
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.MonitorWeight
import br.com.gpsciclismo.core.WeightLog
import br.com.gpsciclismo.core.PlanCompliance
import br.com.gpsciclismo.core.FtpCountdown
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.runtime.LaunchedEffect
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.ble.BleSensorManager
import br.com.gpsciclismo.core.WorkoutPlan
import br.com.gpsciclismo.data.RideSetup
import br.com.gpsciclismo.data.SensorKind

/** Todas as permissões que o treino precisa. */
fun ridePermissions(): Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    addAll(BleSensorManager.requiredPermissions())
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}.distinct().toTypedArray()

/**
 * Antes de iniciar pergunta Indoor/Outdoor e ERG, pede as permissões e inicia.
 * Outdoor precisa do GPS; indoor não.
 */
@Composable
fun rememberStartRide(app: GpsCiclismoApp, nav: NavController): (WorkoutPlan?) -> Unit {
    val pending = remember { arrayOfNulls<WorkoutPlan>(1) }
    val chosen = remember { arrayOf(RideSetup()) }
    var asking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val gps = res[Manifest.permission.ACCESS_FINE_LOCATION] == true || res[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (gps || chosen[0].indoor) {
            app.recorder.start(pending[0], chosen[0])
            nav.navigate("live") { popUpTo("home") }
        }
    }
    if (asking) {
        StartRideDialog(
            app = app,
            plan = pending[0],
            onDismiss = { asking = false },
            onStart = { setup ->
                asking = false
                chosen[0] = setup
                app.prefs.saveRideSetup(setup)
                launcher.launch(ridePermissions())
            },
        )
    }
    return { plan ->
        pending[0] = plan
        asking = true
    }
}

@Composable
private fun StartRideDialog(app: GpsCiclismoApp, plan: WorkoutPlan?, onDismiss: () -> Unit, onStart: (RideSetup) -> Unit) {
    val saved by app.prefs.rideSetup.collectAsStateWithLifecycle()
    val sensors by app.prefs.sensors.collectAsStateWithLifecycle()
    var indoor by remember { mutableStateOf(saved.indoor) }
    var erg by remember { mutableStateOf(saved.erg) }
    var weighing by remember { mutableStateOf(false) }
    // Pesagem: só lembra (no tablet sem câmera a foto vem do celular pela nuvem). Nunca impede de iniciar.
    if (weighing) {
        WeighInDialog(app) { weighing = false }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(plan?.name ?: "Pedal livre") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TodayWeightNote(app) { weighing = true }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !indoor, onClick = { indoor = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                        Text("Outdoor")
                    }
                    SegmentedButton(selected = indoor, onClick = { indoor = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                        Text("Indoor")
                    }
                }
                if (indoor) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("ERG", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "O app controla a carga do rolo pelos watts de cada bloco",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = erg, onCheckedChange = { erg = it })
                    }
                    val note = when {
                        erg && sensors[SensorKind.TRAINER] == null -> "Escolha o rolo em Sensores (\"Usar p/ Rolo smart\") para o ERG funcionar."
                        erg && plan == null -> "No pedal livre o ERG não muda a carga. Use um treino por zonas."
                        else -> "Sem GPS: velocidade e distância calculadas pela potência (estrada plana)."
                    }
                    Text(note, style = MaterialTheme.typography.bodySmall,
                        color = if (note.startsWith("Sem GPS")) MaterialTheme.colorScheme.onSurfaceVariant else Amber)
                } else {
                    Text("GPS ligado, percurso salvo no mapa.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { Button(onClick = { onStart(RideSetup(indoor = indoor, erg = erg)) }) { Text("Iniciar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun HomeScreen(app: GpsCiclismoApp, nav: NavController) {
    val profile by app.prefs.profile.collectAsStateWithLifecycle()
    val sensors by app.prefs.sensors.collectAsStateWithLifecycle()
    val start = rememberStartRide(app, nav)
    val lastFlow = remember { app.db.weights().latestFlow() }
    val lastWeight by lastFlow.collectAsStateWithLifecycle(null)
    val cs = MaterialTheme.colorScheme

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Text("GPS CICLISMO", style = MaterialTheme.typography.labelMedium, color = cs.primary)
        Text(
            if (profile.name.isNotBlank()) "Bora pedalar, ${profile.name.trim().substringBefore(' ')}" else "Bora pedalar",
            style = MaterialTheme.typography.headlineMedium,
        )

        // Cartão do atleta: um degradê leve (desenhado uma vez, não pesa).
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(cs.primaryContainer, cs.surfaceContainer)))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StatBlock("FTP", "${profile.ftp}", "W")
                StatBlock("W/kg", if (profile.weightKg > 0) fmt1(profile.ftp / profile.weightKg) else "--", "")
                StatBlock("Peso", if (profile.weightKg > 0) fmt1(profile.weightKg) else "--", "kg")
                StatBlock("Sensores", "${sensors.size}", "")
            }
        }

        // Treino do plano para hoje, com botão de começar (só lê o calendário).
        TodayWorkoutCard(app, onStart = { start(it) }, onOpenCalendar = { nav.navigate("calendar") })

        // Nível, XP, semanas seguidas e recordes (toque abre os relatórios).
        ProgressCard(app) { nav.navigate("reports") }

        // Lembrete do hábito de se pesar no dia do treino (registro com foto fica na tela Peso).
        val weighedToday = WeightLog.sameDay(lastWeight?.measuredAt, System.currentTimeMillis())
        Card(onClick = { nav.navigate("weights") }, colors = cardColors(), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.MonitorWeight, null, tint = if (weighedToday) Green else Amber)
                Text(
                    if (weighedToday) "  Peso de hoje registrado: ${fmt1(lastWeight!!.weightKg)} kg"
                    else "  Ainda não se pesou hoje. Toque para registrar",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        FtpCountdownCard(app) { nav.navigate("calendar") }
        ComplianceCard(app) { nav.navigate("calendar") }
        Button(
            onClick = { start(null) },
            modifier = Modifier.fillMaxWidth().height(68.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Icon(Icons.Filled.PedalBike, null)
            Text("  Pedal livre", style = MaterialTheme.typography.titleMedium)
        }
        FilledTonalButton(
            onClick = { nav.navigate("workouts") },
            modifier = Modifier.fillMaxWidth().height(68.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Icon(Icons.Filled.FitnessCenter, null)
            Text("  Treino por zonas", style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton(
            onClick = { nav.navigate("calendar") },
            modifier = Modifier.fillMaxWidth().height(68.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Icon(Icons.Filled.CalendarMonth, null)
            Text("  Calendário de treinos", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HomeTile("Sensores", Icons.Filled.Bluetooth, Modifier.weight(1f)) { nav.navigate("sensors") }
            HomeTile("Histórico", Icons.Filled.History, Modifier.weight(1f)) { nav.navigate("history") }
            HomeTile("Relatórios", Icons.Filled.Insights, Modifier.weight(1f)) { nav.navigate("reports") }
            HomeTile("Peso", Icons.Filled.MonitorWeight, Modifier.weight(1f)) { nav.navigate("weights") }
            HomeTile("Perfil", Icons.Filled.Person, Modifier.weight(1f)) { nav.navigate("profile") }
        }
        // Conta na nuvem: atalho bem à vista enquanto não entrou.
        val cloud by app.cloud.state.collectAsStateWithLifecycle()
        if (app.cloud.configured) {
            if (cloud.email == null) {
                OutlinedButton(
                    onClick = { nav.navigate("profile") },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = MaterialTheme.shapes.large,
                ) { Text("Entrar com Google (salvar treinos na nuvem)") }
            } else {
                Text("Nuvem: ${cloud.email}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
        Text("Versão ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun StatBlock(label: String, value: String, unit: String) {
    Column {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 30.sp, fontWeight = FontWeight.Bold, style = Tabular)
            if (unit.isNotEmpty()) Text(" $unit", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp))
        }
    }
}

@Composable
private fun HomeTile(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier, colors = cardColors()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Taxa de conclusão do plano nos últimos 30 dias: feito conta inteiro, em parte conta metade. */
@Composable
private fun ComplianceCard(app: GpsCiclismoApp, onClick: () -> Unit) {
    val calendar by app.calendar.calendar.collectAsStateWithLifecycle()
    val ridesFlow = remember { app.db.rides().rides() }
    val rides by ridesFlow.collectAsStateWithLifecycle(emptyList())
    LaunchedEffect(Unit) { app.calendar.refresh() }
    val summary = remember(calendar, rides) {
        val byDay = rides.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
            .mapValues { (_, l) -> l.map { it.toDoneRide() } }
        PlanCompliance.summary(calendar, byDay, LocalDate.now())
    }
    val rate = summary.ratePct ?: return
    val color = when {
        rate >= 85 -> Green
        rate >= 65 -> MaterialTheme.colorScheme.primary
        rate >= 40 -> Amber
        else -> Red
    }
    Card(onClick = onClick, colors = cardColors(), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.EventAvailable, null, tint = color)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Treinos concluídos (30 dias)", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(summary.verdict(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(
                    buildString {
                        append("${summary.done} feito" + if (summary.done == 1) "" else "s")
                        if (summary.partial > 0) append(" · ${summary.partial} em parte")
                        append(" · ${summary.missed} furo" + if (summary.missed == 1) "" else "s")
                        append(" de ${summary.planned}")
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("$rate%", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = color, style = Tabular)
        }
    }
}

/** Contagem regressiva para o próximo teste de FTP marcado no calendário. Some quando não há teste à frente. */
@Composable
private fun FtpCountdownCard(app: GpsCiclismoApp, onClick: () -> Unit) {
    val calendar by app.calendar.calendar.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val c = remember(calendar, today) { FtpCountdown.of(calendar, today) } ?: return
    val cs = MaterialTheme.colorScheme
    val accent = when (c.urgency) {
        2 -> Red
        1 -> Amber
        else -> cs.primary
    }
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.28f), cs.surfaceContainer)))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = 14.dp)) {
                Text(c.big, fontSize = if (c.daysLeft == 0) 30.sp else 44.sp, fontWeight = FontWeight.Black,
                    color = accent, style = Tabular)
                if (c.daysLeft > 0) Text(if (c.daysLeft == 1) "DIA" else "DIAS",
                    style = MaterialTheme.typography.labelSmall, color = accent)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Timer, null, Modifier.size(16.dp), tint = accent)
                    Text("  TESTE DE FTP", style = MaterialTheme.typography.labelMedium, color = accent)
                }
                Text(c.headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(c.detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}
