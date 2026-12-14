package br.com.gpsciclismo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.core.WeeklyGoal
import br.com.gpsciclismo.data.localDate
import java.time.LocalDate

private val GoalGold = Color(0xFFFFC94D)

/** Anel da meta de pedal da semana. Toque para mudar a meta. */
@Composable
fun WeeklyGoalCard(app: GpsCiclismoApp) {
    val ridesFlow = remember { app.db.rides().rides() }
    val rides by ridesFlow.collectAsStateWithLifecycle(emptyList())
    var goal by remember { mutableIntStateOf(app.prefs.weeklyGoalMin) }
    var editing by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val p = remember(rides, goal, today) {
        WeeklyGoal.progress(rides.map { it.localDate() to maxOf(it.movingSec, it.elapsedSec) }, goal, today)
    }
    val ring = remember { Animatable(0f) }
    LaunchedEffect(p.fraction) { ring.animateTo(p.fraction.coerceIn(0f, 1f), tween(1000, easing = FastOutSlowInEasing)) }
    val cs = MaterialTheme.colorScheme
    val color = if (p.reached) GoalGold else Green

    Card(onClick = { editing = true }, colors = cardColors(), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(78.dp)) {
                    val sw = 9.dp.toPx()
                    val inset = sw / 2
                    val arcSize = Size(size.width - sw, size.height - sw)
                    drawArc(cs.onSurfaceVariant.copy(alpha = 0.18f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw))
                    drawArc(color, -90f, 360f * ring.value, false, Offset(inset, inset), arcSize,
                        style = Stroke(sw, cap = StrokeCap.Round))
                }
                Text("${(p.fraction * 100).toInt().coerceAtMost(999)}%", fontWeight = FontWeight.Black, fontSize = 18.sp,
                    style = Tabular, color = color)
            }
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("META DA SEMANA", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Text("${WeeklyGoal.fmt(p.doneMin)} de ${WeeklyGoal.fmt(goal)}",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        p.reached -> "Meta batida! Tudo que vier agora é bônus."
                        p.doneMin == 0 -> "Bora abrir a semana: ${WeeklyGoal.fmt(p.perDayMin)} por dia já resolve."
                        else -> "Faltam ${WeeklyGoal.fmt(p.leftMin)} · ${WeeklyGoal.fmt(p.perDayMin)} por dia até domingo"
                    },
                    style = MaterialTheme.typography.bodySmall, color = if (p.reached) GoalGold else cs.onSurfaceVariant,
                )
            }
        }
    }

    if (editing) {
        var draft by remember { mutableIntStateOf(goal) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Meta de pedal na semana") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()) {
                    FilledTonalIconButton(onClick = { draft = WeeklyGoal.clamp(draft - WeeklyGoal.STEP_MIN) }) {
                        Icon(Icons.Filled.Remove, "Menos")
                    }
                    Text(WeeklyGoal.fmt(draft), fontSize = 34.sp, fontWeight = FontWeight.Bold, style = Tabular,
                        modifier = Modifier.padding(horizontal = 20.dp))
                    FilledTonalIconButton(onClick = { draft = WeeklyGoal.clamp(draft + WeeklyGoal.STEP_MIN) }) {
                        Icon(Icons.Filled.Add, "Mais")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { goal = draft; app.prefs.weeklyGoalMin = draft; editing = false }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancelar") } },
        )
    }
}
