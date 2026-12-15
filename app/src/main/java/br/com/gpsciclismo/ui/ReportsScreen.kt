package br.com.gpsciclismo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.core.Achievements
import br.com.gpsciclismo.core.Reports
import br.com.gpsciclismo.data.RideEntity
import br.com.gpsciclismo.data.localDate
import br.com.gpsciclismo.data.toRideXp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ln
import kotlin.math.max

private fun RideEntity.toRow() = Reports.RideRow(
    id = id, date = localDate(), startedAt = startedAt, name = workoutName, elapsedSec = elapsedSec,
    distanceM = distanceM, tss = tss, kcal = kcal, avgPower = avgPower, np = np, ftpUsed = ftpUsed,
    testAvgPower = testAvgPower, xp = Achievements.xpFor(toRideXp()),
)

private enum class BarMetric(val label: String) { MIN("Tempo"), TSS("TSS"), KM("Km") }

private fun Reports.Bar.value(m: BarMetric): Float = when (m) {
    BarMetric.MIN -> minutes.toFloat()
    BarMetric.TSS -> tss.toFloat()
    BarMetric.KM -> km.toFloat()
}

private fun fmtValue(v: Float, m: BarMetric): String = when (m) {
    BarMetric.MIN -> if (v >= 60) "${(v / 60).toInt()}h${(v % 60).toInt().toString().padStart(2, '0')}" else "${v.toInt()}m"
    BarMetric.TSS -> v.toInt().toString()
    BarMetric.KM -> if (v >= 100) v.toInt().toString() else fmt1(v.toDouble())
}

/** Relatórios: dia, semana e mês; progressão; evolução do FTP; curva de potência. */
@Composable
fun ReportsScreen(app: GpsCiclismoApp, nav: NavController) {
    val ridesFlow = remember { app.db.rides().rides() }
    val rides by ridesFlow.collectAsStateWithLifecycle(emptyList())
    val rows = remember(rides) { rides.map { it.toRow() } }
    val today = LocalDate.now()
    var kindIdx by rememberSaveable { mutableIntStateOf(1) }
    var shift by rememberSaveable { mutableIntStateOf(0) }
    val kind = Reports.Kind.entries[kindIdx]
    val period = remember(kind, shift, today) { Reports.period(kind, today, shift) }
    val prev = remember(kind, shift, today) { Reports.period(kind, today, shift - 1) }
    val cur = remember(rows, period) { Reports.inPeriod(rows, period) }
    val totals = remember(cur) { Reports.totals(cur) }
    val prevTotals = remember(rows, prev) { Reports.totals(Reports.inPeriod(rows, prev)) }
    val cs = MaterialTheme.colorScheme

    // Curva de potência por treino (calculada uma vez, em segundo plano).
    var curves by remember { mutableStateOf<Map<Long, Map<Int, Int>>>(emptyMap()) }
    LaunchedEffect(rides) {
        curves = withContext(Dispatchers.IO) {
            rides.filter { it.maxPower > 0 }.associate { r ->
                r.id to (curves[r.id] ?: Achievements.peaks(app.db.rides().powers(r.id), Reports.CURVE_WINDOWS))
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Relatórios", { nav.popBackStack() })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Reports.Kind.entries.forEachIndexed { i, k ->
                    SegmentedButton(
                        selected = i == kindIdx, onClick = { kindIdx = i; shift = 0 },
                        shape = SegmentedButtonDefaults.itemShape(i, Reports.Kind.entries.size),
                    ) { Text(k.label) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { shift-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Anterior") }
                Text(periodTitle(period, today), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton(onClick = { shift++ }, enabled = shift < 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Próximo")
                }
            }

            // Totais com comparação ao período anterior
            val vs = when (kind) { Reports.Kind.DAY -> "ontem"; Reports.Kind.WEEK -> "semana passada"; Reports.Kind.MONTH -> "mês passado" }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeltaTile("Treinos", totals.rides.toString(), Reports.deltaPct(totals.rides, prevTotals.rides), Modifier.weight(1f))
                DeltaTile("Tempo", fmtHours(totals.sec), Reports.deltaPct(totals.sec, prevTotals.sec), Modifier.weight(1f))
                DeltaTile("Distância", "${fmt1(totals.distanceM / 1000)} km", Reports.deltaPct(totals.distanceM, prevTotals.distanceM), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeltaTile("TSS", totals.tss.toString(), Reports.deltaPct(totals.tss, prevTotals.tss), Modifier.weight(1f))
                DeltaTile("Pot. média", totals.avgPower?.let { "$it W" } ?: "--",
                    totals.avgPower?.let { a -> prevTotals.avgPower?.let { Reports.deltaPct(a, it) } }, Modifier.weight(1f))
                DeltaTile("XP", "+${totals.xp}", Reports.deltaPct(totals.xp, prevTotals.xp), Modifier.weight(1f))
            }
            Text("Setas: comparação com $vs. Calorias no período: ${totals.kcal} kcal.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)

            if (kind != Reports.Kind.DAY) {
                var metric by rememberSaveable { mutableIntStateOf(0) }
                val m = BarMetric.entries[metric]
                val bars = remember(rows, period) { Reports.dailyBars(rows, period) }
                ChartCard(if (kind == Reports.Kind.WEEK) "Dia a dia" else "Dia a dia no mês") {
                    MetricChips(metric) { metric = it }
                    BarChart(bars.map { it.value(m) }, bars.map { it.label }, m,
                        highlight = bars.indexOfFirst { it.date == today }, labelEvery = if (kind == Reports.Kind.MONTH) 5 else 1)
                }
            }

            // Treinos do período
            if (cur.isNotEmpty()) Card(Modifier.fillMaxWidth(), colors = cardColors()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("TREINOS", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    for (r in cur) Row(
                        Modifier.fillMaxWidth().clickable { nav.navigate("ride/${r.id}") },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name ?: "Pedal livre", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${r.date.dayOfMonth}/${r.date.monthValue} · ${fmtTime(r.elapsedSec)} · ${fmt1(r.distanceM / 1000)} km" +
                                    (r.tss?.let { " · TSS $it" } ?: "") + (if (r.avgPower > 0) " · ${r.avgPower} W" else ""),
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                            )
                        }
                        Text("+${r.xp} XP", color = Amber, fontWeight = FontWeight.Bold, style = Tabular)
                    }
                }
            } else Text("Nenhum treino neste período.", color = cs.onSurfaceVariant)

            // Progressão
            var pMetric by rememberSaveable { mutableIntStateOf(1) }
            var monthly by rememberSaveable { mutableStateOf(false) }
            val pm = BarMetric.entries[pMetric]
            val pBars = remember(rows, monthly, today) {
                if (monthly) Reports.monthlyBars(rows, today) else Reports.weeklyBars(rows, today)
            }
            ChartCard("Progressão") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !monthly, onClick = { monthly = false }, label = { Text("12 semanas") })
                    FilterChip(selected = monthly, onClick = { monthly = true }, label = { Text("12 meses") })
                }
                MetricChips(pMetric) { pMetric = it }
                BarChart(pBars.map { it.value(pm) }, pBars.map { it.label }, pm, highlight = pBars.lastIndex,
                    labelEvery = if (monthly) 2 else 3)
            }

            FitnessChartCard(app)
            BadgesCard(app)

            // FTP
            val ftp = remember(rows) { Reports.ftpHistory(rows) }
            if (ftp.size >= 2) ChartCard("Evolução do FTP") {
                LineChart(
                    xs = ftp.map { it.date.toEpochDay().toFloat() }, ys = ftp.map { it.ftp.toFloat() },
                    marks = ftp.map { it.fromTest }, color = Accent,
                    xLabels = listOf(shortDate(ftp.first().date), shortDate(ftp.last().date)), unit = "W",
                )
                val first = ftp.first().ftp; val last = ftp.last().ftp
                Text(
                    "De $first W para $last W" + (Reports.deltaPct(last, first)?.let { " (${if (it >= 0) "+" else ""}$it%)" } ?: "") +
                        ". Pontos maiores = teste de FTP.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }

            // Curva de potência: período × melhor de sempre
            val allCurve = remember(curves) { Reports.mergeCurves(curves.values.toList()) }
            val periodCurve = remember(curves, cur) { Reports.mergeCurves(cur.mapNotNull { curves[it.id] }) }
            if (allCurve.size >= 2) ChartCard("Curva de potência") {
                PowerCurve(allCurve, periodCurve)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(Color.White.copy(alpha = 0.5f), "Melhor de sempre")
                    LegendDot(Amber, "Neste período")
                }
                Text("Melhor média de potência para cada duração (5 s a 1 h).",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun fmtHours(sec: Int): String {
    val h = sec / 3600; val m = (sec % 3600) / 60
    return if (h > 0) "${h}h${m.toString().padStart(2, '0')}" else "${m} min"
}

private fun shortDate(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year % 100}"

private fun periodTitle(p: Reports.Period, today: LocalDate): String = when (p.kind) {
    Reports.Kind.DAY -> when (p.start) {
        today -> "Hoje"
        today.minusDays(1) -> "Ontem"
        else -> "${p.start.dayOfMonth}/${p.start.monthValue}/${p.start.year}"
    }
    Reports.Kind.WEEK -> if (p.contains(today)) "Esta semana"
        else "${p.start.dayOfMonth}/${p.start.monthValue} a ${p.endInclusive.dayOfMonth}/${p.endInclusive.monthValue}"
    Reports.Kind.MONTH -> Reports.monthName(YearMonth.from(p.start)).replaceFirstChar { it.uppercase() }
}

@Composable
private fun DeltaTile(label: String, value: String, delta: Int?, modifier: Modifier) {
    Card(modifier, colors = cardColors()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 10.dp)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, style = Tabular, maxLines = 1)
            if (delta != null) Text(
                (if (delta > 0) "▲ " else if (delta < 0) "▼ " else "= ") + "${kotlin.math.abs(delta)}%",
                color = if (delta > 0) Green else if (delta < 0) Red else Gray,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = cardColors()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
private fun MetricChips(selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BarMetric.entries.forEachIndexed { i, m ->
            FilterChip(selected = i == selected, onClick = { onSelect(i) }, label = { Text(m.label) })
        }
    }
}

@Composable
private fun LegendDot(c: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(10.dp).background(c, CircleShape))
        Text("  $label", style = MaterialTheme.typography.bodySmall)
    }
}

/** Barras que crescem ao aparecer; a barra destacada (hoje / período atual) em dourado. */
@Composable
private fun BarChart(values: List<Float>, labels: List<String>, metric: BarMetric, highlight: Int, labelEvery: Int) {
    val measurer = rememberTextMeasurer()
    val grow = remember { Animatable(0f) }
    LaunchedEffect(values) { grow.snapTo(0f); grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val maxV = max(values.maxOrNull() ?: 0f, 1f)
    val best = values.indices.maxByOrNull { values[it] } ?: -1
    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val n = values.size
        if (n == 0) return@Canvas
        val labelH = 18.dp.toPx(); val topPad = 18.dp.toPx()
        val chartH = size.height - labelH - topPad
        val slot = size.width / n
        val bw = slot * 0.66f
        val small = TextStyle(fontSize = 10.sp, color = muted)
        for (i in 0 until n) {
            val v = values[i]
            val h = chartH * (v / maxV) * grow.value
            val x = i * slot + (slot - bw) / 2
            val c = when {
                i == highlight -> Amber
                v > 0 -> Accent
                else -> Color.White.copy(alpha = 0.08f)
            }
            drawRoundRect(c, Offset(x, topPad + chartH - max(h, 2f)), Size(bw, max(h, 2f)), CornerRadius(4.dp.toPx()))
            if (i % labelEvery == 0 || i == highlight) {
                val t = measurer.measure(labels[i], small)
                drawText(t, topLeft = Offset(i * slot + slot / 2 - t.size.width / 2, size.height - labelH + 3.dp.toPx()))
            }
            if ((i == best || i == highlight) && v > 0) {
                val t = measurer.measure(fmtValue(v, metric), TextStyle(fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold))
                drawText(t, topLeft = Offset(i * slot + slot / 2 - t.size.width / 2, topPad + chartH - h - t.size.height))
            }
        }
    }
}

@Composable
private fun LineChart(xs: List<Float>, ys: List<Float>, marks: List<Boolean>, color: Color, xLabels: List<String>, unit: String) {
    val measurer = rememberTextMeasurer()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val pad = 34.dp.toPx(); val bottom = 18.dp.toPx(); val top = 12.dp.toPx()
        val x0 = xs.min(); val x1 = max(xs.max(), x0 + 1)
        val yMin = ys.min() * 0.95f; val yMax = max(ys.max() * 1.03f, yMin + 1)
        fun px(x: Float) = pad + (x - x0) / (x1 - x0) * (size.width - pad - 8.dp.toPx())
        fun py(y: Float) = top + (1 - (y - yMin) / (yMax - yMin)) * (size.height - top - bottom)
        val small = TextStyle(fontSize = 10.sp, color = muted)
        for (k in 0..2) {
            val yv = yMin + (yMax - yMin) * k / 2
            drawLine(Color.White.copy(alpha = 0.07f), Offset(pad, py(yv)), Offset(size.width, py(yv)))
            val t = measurer.measure("${yv.toInt()}", small)
            drawText(t, topLeft = Offset(0f, py(yv) - t.size.height / 2))
        }
        val path = Path()
        xs.indices.forEach { i -> if (i == 0) path.moveTo(px(xs[i]), py(ys[i])) else path.lineTo(px(xs[i]), py(ys[i])) }
        drawPath(path, color, style = Stroke(3.dp.toPx()))
        xs.indices.forEach { i ->
            drawCircle(if (marks[i]) Amber else color, if (marks[i]) 6.dp.toPx() else 3.dp.toPx(), Offset(px(xs[i]), py(ys[i])))
        }
        val l = measurer.measure(xLabels.first(), small)
        drawText(l, topLeft = Offset(pad, size.height - l.size.height))
        val r = measurer.measure(xLabels.last(), small)
        drawText(r, topLeft = Offset(size.width - r.size.width, size.height - r.size.height))
        val u = measurer.measure(unit, small)
        drawText(u, topLeft = Offset(0f, 0f))
    }
}

/** Curva de potência com eixo de tempo em escala log (5 s ... 1 h). */
@Composable
private fun PowerCurve(all: Map<Int, Int>, period: Map<Int, Int>) {
    val measurer = rememberTextMeasurer()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        val pad = 34.dp.toPx(); val bottom = 18.dp.toPx(); val top = 12.dp.toPx()
        val lx0 = ln(5f); val lx1 = ln(3600f)
        val yMax = (all.values.max() * 1.08f)
        fun px(sec: Int) = pad + (ln(sec.toFloat()) - lx0) / (lx1 - lx0) * (size.width - pad - 8.dp.toPx())
        fun py(w: Float) = top + (1 - w / yMax) * (size.height - top - bottom)
        val small = TextStyle(fontSize = 10.sp, color = muted)
        for (k in 1..3) {
            val yv = yMax * k / 4
            drawLine(Color.White.copy(alpha = 0.07f), Offset(pad, py(yv)), Offset(size.width, py(yv)))
            val t = measurer.measure("${yv.toInt()}", small)
            drawText(t, topLeft = Offset(0f, py(yv) - t.size.height / 2))
        }
        for ((sec, lbl) in listOf(5 to "5s", 60 to "1m", 300 to "5m", 1200 to "20m", 3600 to "1h")) {
            val t = measurer.measure(lbl, small)
            drawText(t, topLeft = Offset(px(sec) - t.size.width / 2, size.height - t.size.height))
        }
        fun curve(m: Map<Int, Int>, c: Color, w: Float, dashed: Boolean) {
            if (m.size < 2) return
            val p = Path()
            m.entries.sortedBy { it.key }.forEachIndexed { i, (s, v) ->
                if (i == 0) p.moveTo(px(s), py(v.toFloat())) else p.lineTo(px(s), py(v.toFloat()))
            }
            drawPath(p, c, style = Stroke(w, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
        }
        curve(all, Color.White.copy(alpha = 0.5f), 2.dp.toPx(), true)
        curve(period, Amber, 3.dp.toPx(), false)
        period.forEach { (s, v) -> drawCircle(Amber, 3.dp.toPx(), Offset(px(s), py(v.toFloat()))) }
    }
}
