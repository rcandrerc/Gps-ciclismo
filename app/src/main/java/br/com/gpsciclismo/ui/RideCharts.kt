package br.com.gpsciclismo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.gpsciclismo.core.CogganZones
import br.com.gpsciclismo.core.RideAnalysis
import br.com.gpsciclismo.data.RidePointEntity
import kotlin.math.max

private enum class Series(val label: String, val unit: String, val color: Color) {
    POWER("Potência", "W", Color(0xFFFFC266)),
    HR("FC", "bpm", Color(0xFFFF5C5C)),
    CAD("Cadência", "rpm", Color(0xFF6CB8FF)),
    SPEED("Velocidade", "km/h", Color(0xFF3DDC97)),
    ALT("Altimetria", "m", Color(0xFFC9A27A)),
}

/**
 * Gráfico do treino ao longo do tempo (potência, FC, cadência ou velocidade), com as faixas
 * das zonas de potência ao fundo e a linha do FTP. Só mostra as séries que têm dados.
 */
@Composable
fun RideTimelineCard(points: List<RidePointEntity>, ftp: Int, durationSec: Int) {
    if (points.size < 30) return
    val available = remember(points) {
        Series.entries.filter { s ->
            when (s) {
                Series.POWER -> points.any { (it.power ?: 0) > 0 }
                Series.HR -> points.any { (it.heartRate ?: 0) > 0 }
                Series.CAD -> points.any { (it.cadence ?: 0) > 0 }
                Series.SPEED -> points.any { (it.speedKmh ?: 0.0) > 1.0 }
                Series.ALT -> points.count { it.altitude != null } > points.size / 2 && run {
                    val alts = points.mapNotNull { it.altitude }
                    alts.max() - alts.min() >= 10.0
                }
            }
        }
    }
    if (available.isEmpty()) return
    var sel by rememberSaveable { mutableIntStateOf(0) }
    val series = available[sel.coerceIn(0, available.lastIndex)]
    val data = remember(points, series) {
        val raw: List<Int?> = when (series) {
            Series.POWER -> points.map { it.power }
            Series.HR -> points.map { it.heartRate?.takeIf { h -> h > 0 } }
            Series.CAD -> points.map { it.cadence?.takeIf { c -> c > 0 } }
            Series.SPEED -> points.map { it.speedKmh?.toInt() }
            Series.ALT -> points.map { it.altitude?.toInt() }
        }
        RideAnalysis.downsample(raw, 160)
    }
    val measurer = rememberTextMeasurer()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(series) { reveal.snapTo(0f); reveal.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }

    Card(Modifier.fillMaxWidth(), colors = cardColors()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("O TREINO NO TEMPO", style = MaterialTheme.typography.labelMedium, color = muted)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                available.forEachIndexed { i, s ->
                    FilterChip(selected = s == series, onClick = { sel = i }, label = { Text(s.label) })
                }
            }
            Canvas(Modifier.fillMaxWidth().height(190.dp)) {
                val padL = 34.dp.toPx(); val padB = 18.dp.toPx(); val padT = 6.dp.toPx()
                val w = size.width - padL; val h = size.height - padB - padT
                var maxV = 1f
                for (v in data) if (!v.isNaN() && v > maxV) maxV = v
                // Altimetria não começa no zero: o gráfico vai do ponto mais baixo ao mais alto.
                var minV = 0f
                if (series == Series.ALT) {
                    minV = data.filter { !it.isNaN() }.minOrNull() ?: 0f
                    minV -= (maxV - minV) * 0.1f
                }
                if (series == Series.POWER && ftp > 0) maxV = max(maxV, ftp * 1.25f)
                maxV = if (series == Series.ALT) maxV + (maxV - minV) * 0.08f else maxV * 1.08f
                fun py(v: Float) = padT + h * (1 - (v - minV) / (maxV - minV))
                val small = TextStyle(fontSize = 10.sp, color = muted)
                // faixas das zonas ao fundo (só na potência)
                if (series == Series.POWER && ftp > 0) {
                    for (z in 1..7) {
                        val lo = (CogganZones.zone(z).minPct * ftp).toFloat()
                        val hi = minOf((CogganZones.zone(z).maxPct * ftp).toFloat(), maxV)
                        if (lo >= maxV) continue
                        drawRect(zoneColor(z).copy(alpha = 0.10f), Offset(padL, py(hi)), Size(w, py(lo) - py(hi)))
                    }
                    val fy = py(ftp.toFloat())
                    drawLine(Color.White.copy(alpha = 0.35f), Offset(padL, fy), Offset(size.width, fy), 1.dp.toPx())
                    val t = measurer.measure("FTP", small)
                    drawText(t, topLeft = Offset(size.width - t.size.width, fy - t.size.height))
                }
                for (k in 0..2) {
                    val yv = minV + (maxV - minV) * k / 2
                    val t = measurer.measure("${yv.toInt()}", small)
                    drawText(t, topLeft = Offset(0f, py(yv) - t.size.height / 2))
                }
                // linha com área preenchida, aparecendo da esquerda para a direita
                val n = data.size
                val shown = (n * reveal.value).toInt().coerceIn(0, n)
                val line = Path(); val area = Path()
                var started = false; var lastX = padL
                for (i in 0 until shown) {
                    val v = data[i]
                    val x = padL + w * i / (n - 1).coerceAtLeast(1)
                    if (v.isNaN()) {
                        if (started) { area.lineTo(lastX, padT + h); area.close() }
                        started = false; continue
                    }
                    val y = py(v)
                    if (!started) { line.moveTo(x, y); area.moveTo(x, padT + h); area.lineTo(x, y); started = true }
                    else { line.lineTo(x, y); area.lineTo(x, y) }
                    lastX = x
                }
                if (started) { area.lineTo(lastX, padT + h); area.close() }
                drawPath(area, Brush.verticalGradient(listOf(series.color.copy(alpha = 0.35f), series.color.copy(alpha = 0.02f)), startY = padT, endY = padT + h))
                drawPath(line, series.color, style = Stroke(2.dp.toPx()))
                // eixo do tempo
                for (k in 0..4) {
                    val sec = durationSec * k / 4
                    val t = measurer.measure(fmtTime(sec), small)
                    val x = padL + w * k / 4
                    drawText(t, topLeft = Offset((x - t.size.width / 2).coerceIn(padL, size.width - t.size.width), size.height - t.size.height))
                }
            }
            val valid = data.filter { !it.isNaN() }
            if (series == Series.ALT) {
                val gain = remember(points) { RideAnalysis.elevationGain(points.map { it.altitude }) }
                val top = points.mapNotNull { it.altitude }.maxOrNull()?.toInt() ?: 0
                Text("Subida total $gain m · ponto mais alto $top m", style = MaterialTheme.typography.bodySmall, color = muted)
            } else if (valid.isNotEmpty()) Text(
                "Média ${valid.average().toInt()} ${series.unit} · máxima ${valid.max().toInt()} ${series.unit} (média de cada trecho)",
                style = MaterialTheme.typography.bodySmall, color = muted,
            )
        }
    }
}

/** Tempo em cada zona de potência, em barras coloridas com minutos e %. */
@Composable
fun ZoneTimeCard(points: List<RidePointEntity>, ftp: Int) {
    val zones = remember(points, ftp) { RideAnalysis.timeInZones(points.map { it.power }, ftp) }
    val total = (1..7).sumOf { zones[it] }
    if (total < 60 || ftp <= 0) return
    val grow = remember { Animatable(0f) }
    LaunchedEffect(zones) { grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val top = (1..7).maxByOrNull { zones[it] } ?: 1
    Card(Modifier.fillMaxWidth(), colors = cardColors()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("TEMPO EM CADA ZONA", style = MaterialTheme.typography.labelMedium, color = muted)
            for (z in 1..7) {
                val sec = zones[z]
                val frac = sec.toFloat() / total
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Z$z", Modifier.width(30.dp), fontWeight = FontWeight.Bold, color = zoneColor(z))
                    Text(CogganZones.zone(z).name, Modifier.width(150.dp), style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, color = if (z == top) MaterialTheme.colorScheme.onSurface else muted)
                    Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.06f))) {
                        Box(Modifier.fillMaxWidth(frac * grow.value).height(14.dp).clip(RoundedCornerShape(7.dp)).background(zoneColor(z)))
                    }
                    Text(
                        "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}",
                        Modifier.width(56.dp).padding(start = 8.dp), style = Tabular, fontSize = 13.sp,
                    )
                    Text("${(frac * 100).toInt()}%", Modifier.width(40.dp), style = Tabular, fontSize = 13.sp, color = muted)
                }
            }
            Text("Pelo FTP de $ftp W na época do treino.", style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}
