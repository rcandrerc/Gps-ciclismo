package br.com.gpsciclismo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.core.CogganZones
import br.com.gpsciclismo.core.PlanCompliance
import br.com.gpsciclismo.core.PowerTarget
import br.com.gpsciclismo.core.WorkoutPlan
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Destaque da tela inicial: o treino do plano para hoje, com o desenho dos blocos e o botão de começar.
 * Só LÊ o calendário (quem mexe no calendário é outra parte do projeto). Feito hoje, vira um "concluído".
 */
@Composable
fun TodayWorkoutCard(app: GpsCiclismoApp, onStart: (WorkoutPlan) -> Unit, onOpenCalendar: () -> Unit) {
    val calendar by app.calendar.calendar.collectAsStateWithLifecycle()
    val ridesFlow = remember { app.db.rides().rides() }
    val rides by ridesFlow.collectAsStateWithLifecycle(emptyList())
    val today = LocalDate.now()
    val plan = calendar?.day(today)?.workout ?: return
    val doneToday = remember(calendar, rides, today) {
        PlanCompliance.assign(
            calendar,
            rides.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() },
            { it.workoutName }, { it.planLocalDate() },
        )[today].orEmpty().isNotEmpty()
    }
    val ftp = app.prefs.profile.value.ftp
    val cs = MaterialTheme.colorScheme
    val accent = if (doneToday) Green else cs.primary

    Card(
        onClick = onOpenCalendar,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), cs.surfaceContainer)))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (doneToday) "TREINO DE HOJE · FEITO" else "TREINO DE HOJE",
                    style = MaterialTheme.typography.labelMedium, color = accent, modifier = Modifier.weight(1f),
                )
                Text(fmtTime(plan.totalSec), style = Tabular, color = cs.onSurfaceVariant)
            }
            Text(plan.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            WorkoutShape(plan, ftp, Modifier.fillMaxWidth().height(54.dp))
            val main = plan.blocks.filter { it.target !is PowerTarget.Free }.maxByOrNull { it.durationSec }
            main?.let { b ->
                val z = when (val t = b.target) {
                    is PowerTarget.Zone -> t.zone
                    is PowerTarget.Watts -> CogganZones.zoneFor(t.watts, ftp)
                    else -> 0
                }
                if (z > 0) Text(
                    "Foco: Z$z ${CogganZones.zone(z).name} · ${plan.blocks.size} blocos",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
            if (doneToday) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = Green, modifier = Modifier.size(20.dp))
                    Text("  Missão cumprida! Descanse e volte amanhã.", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Button(
                    onClick = { onStart(plan) },
                    modifier = Modifier.fillMaxWidth().height(60.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Text("  Começar agora", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/**
 * Perfil do treino: um retângulo por bloco, largura = duração, altura e cor = intensidade.
 * Com [progressSec], os blocos já feitos ficam apagados e uma linha branca marca onde você está.
 */
@Composable
fun WorkoutShape(plan: WorkoutPlan, ftp: Int, modifier: Modifier, progressSec: Int? = null) {
    val total = plan.totalSec.coerceAtLeast(1)
    Canvas(modifier) {
        var x = 0f
        val gap = 1.5.dp.toPx()
        for (b in plan.blocks) {
            val w = size.width * b.durationSec / total
            val (pct, zone) = when (val t = b.target) {
                is PowerTarget.Zone -> {
                    val zz = CogganZones.zone(t.zone)
                    ((zz.minPct + minOf(zz.maxPct, 1.7)) / 2) to t.zone
                }
                is PowerTarget.Watts -> (if (ftp > 0) t.watts.toDouble() / ftp else 0.6) to CogganZones.zoneFor(t.watts, ftp)
                PowerTarget.Free -> 0.4 to 0
            }
            val h = size.height * (pct / 1.6).toFloat().coerceIn(0.12f, 1f)
            val doneX = progressSec?.let { size.width * it.coerceIn(0, total) / total }
            val faded = doneX != null && x + w <= doneX
            drawRoundRect(
                zoneColor(zone).copy(alpha = if (faded) 0.35f else 1f), Offset(x, size.height - h),
                Size((w - gap).coerceAtLeast(1f), h), cornerRadius = CornerRadius(3.dp.toPx()),
            )
            x += w
        }
        progressSec?.let {
            val px = size.width * it.coerceIn(0, total) / total
            drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), 2.5.dp.toPx())
            drawCircle(Color.White, 4.dp.toPx(), Offset(px, 4.dp.toPx()))
        }
    }
}
