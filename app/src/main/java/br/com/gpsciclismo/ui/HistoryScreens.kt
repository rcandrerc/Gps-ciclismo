package br.com.gpsciclismo.ui

import android.graphics.Color as AColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import br.com.gpsciclismo.core.FtpTestTracker
import br.com.gpsciclismo.data.FitFile
import br.com.gpsciclismo.data.RideExport
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.core.WorkoutScore
import br.com.gpsciclismo.core.TrainingLoad
import br.com.gpsciclismo.data.RideEntity
import br.com.gpsciclismo.data.RidePointEntity
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))

@Composable
fun HistoryScreen(app: GpsCiclismoApp, nav: NavController) {
    val flow = remember { app.db.rides().rides() }
    val rides by flow.collectAsStateWithLifecycle(emptyList())
    val cloud by app.cloud.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.cloud.requestSync() } // traz o que foi feito no outro aparelho
    Column(Modifier.fillMaxSize()) {
        BackBar("Histórico", { nav.popBackStack() })
        if (app.cloud.signedIn) Text(
            if (cloud.syncing) "Sincronizando com a nuvem…" else cloud.message ?: "Conta: ${cloud.email}",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (cloud.error) Red else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val weeks = remember(rides) { weekGroups(rides) }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (rides.isEmpty()) item {
                Text("Nenhum treino salvo ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            weeks.forEach { w ->
                item(key = "w${w.monday}") { WeekHeader(w) }
                items(w.rides, key = { it.id }) { r -> RideRow(r) { nav.navigate("ride/${r.id}") } }
            }
        }
    }
}

@Composable
fun RideDetailScreen(app: GpsCiclismoApp, id: Long, onOpenRide: (Long) -> Unit = {}, onBack: () -> Unit) {
    var ride by remember { mutableStateOf<RideEntity?>(null) }
    var points by remember { mutableStateOf<List<RidePointEntity>>(emptyList()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val weight = app.prefs.profile.value.weightKg
    val context = LocalContext.current

    LaunchedEffect(id) {
        ride = app.db.rides().ride(id)
        points = app.db.rides().points(id)
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(ride?.let { dateFmt.format(Date(it.startedAt)) } ?: "Treino", onBack) {
            IconButton(onClick = {
                ride?.let { r -> runCatching { RideExport.share(context, r, points) } }
            }) { Icon(Icons.Filled.Share, "Exportar dados") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Excluir") }
        }
        val r = ride ?: return@Column
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val geo = points.mapNotNull { p -> if (p.lat != null && p.lon != null) GeoPoint(p.lat, p.lon) else null }
            if (geo.size >= 2) RouteMap(geo, Modifier.fillMaxWidth().height(320.dp))
            else Text("Sem percurso de GPS neste treino.", color = MaterialTheme.colorScheme.onSurfaceVariant)

            r.workoutName?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            r.testAvgPower?.let { avg -> FtpTestCard(app, avg, r.testSec ?: 0, r.planJson) }
            r.adherencePct?.let { pct -> ScoreCard(pct) }
            val powers = remember(points) { points.map { it.power } }
            BestEffortsCard(app, powers, r.uuid)
            val ftpUsed = r.ftpUsed ?: app.prefs.profile.value.ftp
            RideTimelineCard(points, ftpUsed, r.elapsedSec)
            ZoneTimeCard(points, ftpUsed)
            CompareCard(app, r, onOpenRide)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("Distância", fmtKm(r.distanceM), "km", Modifier.weight(1f))
                Metric("Tempo", fmtTime(r.elapsedSec), "em movimento ${fmtTime(r.movingSec)}", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("Vel. média", fmt1(r.avgSpeedKmh), "km/h", Modifier.weight(1f))
                Metric("Vel. máxima", fmt1(r.maxSpeedKmh), "km/h", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("Pot. média", r.avgPower.toString(),
                    if (weight > 0 && r.avgPower > 0) "W · ${fmt1(r.avgPower / weight)} W/kg" else "W", Modifier.weight(1f))
                Metric("Pot. máxima", r.maxPower.toString(), "W", Modifier.weight(1f))
            }
            r.np?.let { np ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Metric("NP", np.toString(), "W normalizada", Modifier.weight(1f))
                    Metric("IF", r.intensityFactor?.let { fmt2(it) } ?: "--",
                        r.intensityFactor?.let { TrainingLoad.intensityLabel(it) } ?: "sem FTP", Modifier.weight(1f))
                    Metric("TSS", r.tss?.toString() ?: "--", "carga", Modifier.weight(1f))
                }
                Text(
                    "NP: a média \"real\" de um treino com variação. IF: NP dividida pelo FTP de ${r.ftpUsed ?: app.prefs.profile.value.ftp} W " +
                        "(0,75 leve, 0,85–0,95 limiar). TSS: intensidade × tempo; 1 hora no FTP = 100.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("FC média", r.avgHr.toString(), "máx ${r.maxHr} bpm", Modifier.weight(1f))
                Metric("Cadência", r.avgCadence.toString(), "rpm", Modifier.weight(1f))
            }
            Metric("Calorias", r.kcal.toString(), "kcal (aprox.)", Modifier.fillMaxWidth())
            if (points.isNotEmpty()) StravaRideButton(app.strava, r.id, r.uuid)
            OutlinedButton(
                onClick = { runCatching { FitFile.share(context, r, points) } },
                enabled = points.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Icon(Icons.Filled.Share, null); Text("  Arquivo FIT (Strava, Garmin, amigos)") }
            Text(
                "O arquivo .FIT abre no Strava (strava.com/upload), Garmin Connect, TrainingPeaks e Intervals.icu. Serve para enviar à mão ou mandar para um amigo.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { runCatching { RideExport.share(context, r, points) } },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Icon(Icons.Filled.Share, null); Text("  Exportar dados (CSV)") }
            Text(
                "Manda a planilha segundo a segundo (potência, FC, cadência, blocos) por WhatsApp, Drive ou e-mail, ou anexa na conversa com o Claude para analisar.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // Comemoração logo depois de finalizar o treino (XP, nível, recordes, sequência).
    val celebration by app.achievements.celebration.collectAsStateWithLifecycle()
    celebration?.takeIf { it.rideId == id }?.let { cel ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { app.achievements.dismissCelebration() },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) { CelebrationOverlay(cel) { app.achievements.dismissCelebration() } }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Excluir este treino?") },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                scope.launch {
                    ride?.uuid?.let { app.cloud.forgetRide(it) }
                    app.db.rides().delete(id)
                    onBack()
                }
            }) { Text("Excluir") }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
}

@Composable
fun RouteMap(points: List<GeoPoint>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val map = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        }
    }
    DisposableEffect(Unit) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    AndroidView(factory = { map }, modifier = modifier, update = { m ->
        m.overlays.clear()
        m.overlays += Polyline(m).apply {
            setPoints(points)
            outlinePaint.color = AColor.rgb(231, 76, 60)
            outlinePaint.strokeWidth = 10f
        }
        val box = BoundingBox.fromGeoPoints(points)
        m.post { m.zoomToBoundingBox(box.increaseByScale(1.2f), false) }
        m.invalidate()
    })
}

/** Nota do treino por blocos: estrelas e % do tempo na zona. */
@Composable
fun ScoreCard(pct: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("AVALIAÇÃO DO TREINO", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(WorkoutScore.starsText(pct), fontSize = 36.sp, color = Amber)
            Text("$pct% de aproveitamento", style = MaterialTheme.typography.titleMedium)
            Text(
                "Tempo dentro da zona/alvo de cada bloco (sem contar pausas, blocos livres e os primeiros segundos de cada bloco).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Resultado do teste de FTP: média do esforço, FTP estimado e botão para atualizar o perfil. */
@Composable
fun FtpTestCard(app: GpsCiclismoApp, avg: Int, sec: Int, planJson: String?) {
    val profile by app.prefs.profile.collectAsStateWithLifecycle()
    val ftp = FtpTestTracker.ftpFrom(avg)
    val planned = planJson?.let { runCatching { workoutJson.decodeFromString(br.com.gpsciclismo.core.WorkoutPlan.serializer(), it) }.getOrNull() }
        ?.ftpTestSec ?: 1200
    val complete = FtpTestTracker.complete(sec, planned)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("TESTE DE FTP", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$ftp W", fontSize = 44.sp, color = Green)
            Text("FTP estimado (95% da média de $avg W em ${fmtTime(sec)})", style = MaterialTheme.typography.bodyMedium)
            if (!complete) Text(
                "Esforço mais curto que o planejado (${fmtTime(planned)}): o número pode estar fora.",
                style = MaterialTheme.typography.bodySmall, color = Amber,
            )
            Text("FTP no perfil hoje: ${profile.ftp} W", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (profile.ftp != ftp) Button(
                onClick = { app.prefs.saveProfile(profile.copy(ftp = ftp)) },
                modifier = Modifier.padding(top = 8.dp).height(52.dp),
            ) { Text("Usar $ftp W como meu FTP") }
            else Text("Perfil já está com este FTP. ✓", color = Green, modifier = Modifier.padding(top = 8.dp))
        }
    }
}


/** Uma semana do histórico (segunda a domingo) com os totais. */
data class WeekGroup(val monday: LocalDate, val rides: List<RideEntity>) {
    val sec get() = rides.sumOf { it.elapsedSec }
    val km get() = rides.sumOf { it.distanceM } / 1000.0
    val tss get() = rides.sumOf { it.tss ?: 0 }
    val days get() = rides.map { it.startDay() }.toSet()
}

private fun RideEntity.startDay(): LocalDate =
    Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).toLocalDate()

fun weekGroups(rides: List<RideEntity>): List<WeekGroup> =
    rides.sortedByDescending { it.startedAt }
        .groupBy { it.startDay().with(DayOfWeek.MONDAY) }
        .map { (m, l) -> WeekGroup(m, l) }

private val dayFmt = DateTimeFormatter.ofPattern("dd/MM")

@Composable
private fun WeekHeader(w: WeekGroup) {
    val cs = MaterialTheme.colorScheme
    val thisWeek = LocalDate.now().with(DayOfWeek.MONDAY)
    val title = when (w.monday) {
        thisWeek -> "Esta semana"
        thisWeek.minusWeeks(1) -> "Semana passada"
        else -> "Semana de ${w.monday.format(dayFmt)} a ${w.monday.plusDays(6).format(dayFmt)}"
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = cs.primary, modifier = Modifier.weight(1f))
            // Os 7 dias da semana: bolinha cheia = pedalou.
            for (d in 0..6) {
                val on = w.monday.plusDays(d.toLong()) in w.days
                Box(
                    Modifier.padding(start = 4.dp).size(9.dp).clip(CircleShape)
                        .background(if (on) Green else cs.onSurfaceVariant.copy(alpha = 0.25f)),
                )
            }
        }
        Text(
            "${w.rides.size} treino" + (if (w.rides.size == 1) "" else "s") +
                " · ${fmtTime(w.sec)} · ${fmt1(w.km)} km" + (if (w.tss > 0) " · TSS ${w.tss}" else ""),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun RideRow(r: RideEntity, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    // Faixa colorida pela intensidade do treino (IF), do leve (verde) ao forte (vermelho).
    val bar = r.intensityFactor?.let { f ->
        when {
            f < 0.65 -> zoneColor(1)
            f < 0.75 -> zoneColor(2)
            f < 0.85 -> zoneColor(3)
            f < 0.95 -> zoneColor(4)
            else -> zoneColor(5)
        }
    } ?: cs.primary
    Card(onClick = onClick, colors = cardColors()) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(bar))
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text(dateFmt.format(Date(r.startedAt)) + (r.workoutName?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.titleSmall)
                r.adherencePct?.let { pct ->
                    Text("${WorkoutScore.starsText(pct)}  $pct% de aproveitamento", color = Amber,
                        style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    "${fmtKm(r.distanceM)} km · ${fmtTime(r.elapsedSec)} · ${fmt1(r.avgSpeedKmh)} km/h" +
                        (if (r.avgPower > 0) " · ${r.avgPower} W" else "") +
                        (r.tss?.let { " · TSS $it" } ?: "") +
                        (if (r.avgHr > 0) " · ${r.avgHr} bpm" else ""),
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}
