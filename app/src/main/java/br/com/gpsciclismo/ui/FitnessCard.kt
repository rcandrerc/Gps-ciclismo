package br.com.gpsciclismo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.core.Fitness
import br.com.gpsciclismo.data.localDate
import java.time.LocalDate

private val CtlColor = Color(0xFF6CB8FF)
private val AtlColor = Color(0xFFFF7AA8)

private fun stateColor(s: Fitness.State): Color = when (s) {
    Fitness.State.FRESH -> Color(0xFFFFC94D)
    Fitness.State.READY -> Green
    Fitness.State.BALANCED -> CtlColor
    Fitness.State.BUILDING -> Color(0xFFFF8A3D)
    Fitness.State.TIRED -> Red
}

@Composable
internal fun rememberFitness(app: GpsCiclismoApp): List<Fitness.Day> {
    val flow = remember { app.db.rides().rides() }
    val rides by flow.collectAsStateWithLifecycle(emptyList())
    val today = LocalDate.now()
    return remember(rides, today) { Fitness.series(rides.map { it.localDate() to it.tss }, today) }
}

/** Forma de hoje, compacta (tela inicial). Some se ainda não há treino com TSS. */
@Composable
fun FitnessMiniCard(app: GpsCiclismoApp, onClick: () -> Unit) {
    val days = rememberFitness(app)
    val d = days.lastOrNull() ?: return
    val st = Fitness.state(d.tsb)
    val c = stateColor(st)
    val cs = MaterialTheme.colorScheme
    Card(onClick = onClick, colors = cardColors(), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(c))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("FORMA DE HOJE", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Text(st.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c)
                Text(st.tip, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Text((if (d.tsb > 0) "+" else "") + Fitness.round(d.tsb), fontSize = 26.sp, fontWeight = FontWeight.Black,
                style = Tabular, color = c)
        }
    }
}

/** Relatórios: condicionamento, fadiga e forma nos últimos 90 dias. */
@Composable
fun FitnessChartCard(app: GpsCiclismoApp) {
    val all = rememberFitness(app)
    if (all.size < 2) return
    val days = all.takeLast(90)
    val d = days.last()
    val st = Fitness.state(d.tsb)
    val cs = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), colors = cardColors()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("FORMA FÍSICA", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FitStat("Condicionamento", Fitness.round(d.ctl).toString(), CtlColor, Modifier.weight(1f))
                FitStat("Fadiga", Fitness.round(d.atl).toString(), AtlColor, Modifier.weight(1f))
                FitStat("Forma", (if (d.tsb > 0) "+" else "") + Fitness.round(d.tsb), stateColor(st), Modifier.weight(1f))
            }
            val grid = cs.onSurfaceVariant.copy(alpha = 0.2f)
            Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                val maxV = days.maxOf { maxOf(it.ctl, it.atl) }.coerceAtLeast(10.0).toFloat() * 1.1f
                val minTsb = days.minOf { it.tsb }.coerceAtMost(0.0).toFloat()
                val maxTsb = days.maxOf { it.tsb }.coerceAtLeast(0.0).toFloat()
                val h = size.height; val w = size.width
                fun x(i: Int) = w * i / (days.size - 1)
                // Forma em barras finas em volta da linha do zero (parte de baixo do gráfico).
                val band = h * 0.32f
                val range = (maxTsb - minTsb).coerceAtLeast(1f)
                fun ty(v: Float) = (h - band) + band * (maxTsb - v) / range
                val zeroY = ty(0f)
                drawLine(grid, Offset(0f, zeroY), Offset(w, zeroY), 1.dp.toPx())
                val bw = (w / days.size).coerceAtLeast(1f)
                days.forEachIndexed { i, day ->
                    drawLine(stateColor(Fitness.state(day.tsb)).copy(alpha = 0.55f), Offset(x(i), zeroY),
                        Offset(x(i), ty(day.tsb.toFloat())), bw * 0.7f)
                }
                fun line(sel: (Fitness.Day) -> Double, c: Color) {
                    val p = Path()
                    days.forEachIndexed { i, day ->
                        val y = (h - band - 6.dp.toPx()) * (1 - sel(day).toFloat() / maxV)
                        if (i == 0) p.moveTo(x(i), y) else p.lineTo(x(i), y)
                    }
                    drawPath(p, c, style = Stroke(2.5.dp.toPx()))
                }
                line({ it.ctl }, CtlColor)
                line({ it.atl }, AtlColor)
            }
            Text("${st.label}: ${st.tip}", style = MaterialTheme.typography.bodyMedium)
            Text(
                "Condicionamento = média do TSS de 6 semanas. Fadiga = média de 1 semana. Forma = condicionamento − fadiga " +
                    "(negativa treinando forte, positiva descansado). Barras embaixo: forma de cada dia.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FitStat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.Black, style = Tabular, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
