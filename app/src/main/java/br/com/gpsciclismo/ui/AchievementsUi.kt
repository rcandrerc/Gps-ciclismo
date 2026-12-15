package br.com.gpsciclismo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.core.Achievements
import br.com.gpsciclismo.data.localDate
import br.com.gpsciclismo.data.toRideXp
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.sin

private val Gold = Color(0xFFFFC94D)
private val Flame = Color(0xFFFF8A3D)

/** Cartão da tela inicial: nível, barra de XP, semanas seguidas e recordes. */
@Composable
fun ProgressCard(app: GpsCiclismoApp, onClick: () -> Unit) {
    val ridesFlow = remember { app.db.rides().rides() }
    val rides by ridesFlow.collectAsStateWithLifecycle(emptyList())
    val records by app.achievements.records.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val info = remember(rides, today) {
        val counted = rides.filter { it.elapsedSec >= Achievements.MIN_RIDE_SEC }
        val days = counted.map { it.localDate() }
        Triple(
            Achievements.levelOf(rides.sumOf { Achievements.xpFor(it.toRideXp()) }),
            Achievements.weekStreak(days, today),
            Achievements.ridesLast7(days, today),
        )
    }
    val (level, streak, week) = info
    val cs = MaterialTheme.colorScheme

    // barra enche ao abrir a tela (pequena recompensa visual, sem custo)
    val bar = remember { Animatable(0f) }
    LaunchedEffect(level.progress) { bar.animateTo(level.progress, tween(900, easing = FastOutSlowInEasing)) }

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFF2A2350), cs.surfaceContainer)))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LevelBadge(level.level, 54)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("NÍVEL ${level.level}", style = MaterialTheme.typography.labelMedium, color = Gold)
                    Text(level.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${level.xpForNext - level.xpInLevel} XP para o nível ${level.level + 1}",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.LocalFireDepartment, null, Modifier.size(26.dp),
                            tint = if (streak > 0) Flame else cs.onSurfaceVariant)
                        Text("$streak", fontSize = 28.sp, fontWeight = FontWeight.Black, style = Tabular,
                            color = if (streak > 0) Flame else cs.onSurfaceVariant)
                    }
                    Text(if (streak == 1) "semana" else "semanas", style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant)
                }
            }
            XpBar(bar.value)
            Text(
                when {
                    week == 0 && streak > 0 -> "Pedale esta semana para manter a sequência de $streak semana${if (streak > 1) "s" else ""}!"
                    week == 0 -> "Nenhum treino nos últimos 7 dias. Bora começar uma sequência?"
                    else -> "$week treino${if (week > 1) "s" else ""} nos últimos 7 dias"
                },
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
            )
            if (records.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (w in Achievements.PEAK_WINDOWS) {
                    val r = records[w] ?: continue
                    RecordChip(Achievements.windowLabel(w), r.watts, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun RecordChip(label: String, watts: Int, modifier: Modifier) {
    Column(
        modifier.background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp)).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$watts W", fontWeight = FontWeight.Bold, style = Tabular, fontSize = 17.sp)
    }
}

@Composable
private fun LevelBadge(level: Int, sizeDp: Int) {
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color(0xFFFFE08A), Gold, Color(0xFFC98A12))))
            .border(2.dp, Color.White.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("$level", color = Color(0xFF3A2500), fontWeight = FontWeight.Black, fontSize = (sizeDp * 0.45f).sp, style = Tabular)
    }
}

@Composable
private fun XpBar(progress: Float) {
    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.10f))) {
        Box(
            Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(12.dp).clip(RoundedCornerShape(6.dp))
                .background(Brush.horizontalGradient(listOf(Accent, Gold)))
        )
    }
}

/**
 * Comemoração ao salvar o treino: confete, XP subindo, barra de nível enchendo,
 * recordes batidos e a sequência de semanas. Toque em qualquer lugar ou no botão para fechar.
 */
@Composable
fun CelebrationOverlay(cel: Achievements.Celebration, onDismiss: () -> Unit) {
    val xp = remember { Animatable(0f) }
    val bar = remember { Animatable(cel.before.progress) }
    var shownLevel by remember { mutableIntStateOf(cel.before.level) }
    val pop = remember { Animatable(0.6f) }

    LaunchedEffect(cel) {
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(cel) {
        xp.animateTo(cel.xpGained.toFloat(), tween(1400, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(cel) {
        kotlinx.coroutines.delay(300)
        var lvl = cel.before.level
        while (lvl < cel.after.level) {
            bar.animateTo(1f, tween(700, easing = LinearEasing))
            lvl++
            shownLevel = lvl
            bar.snapTo(0f)
        }
        bar.animateTo(cel.after.progress, tween(900, easing = FastOutSlowInEasing))
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xE6070A12))
            .clickable(remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Confetti(Modifier.fillMaxSize())
        Column(
            Modifier.widthIn(max = 520.dp).padding(24.dp).scale(pop.value),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (cel.records.isNotEmpty()) "NOVO RECORDE!" else if (cel.leveledUp) "SUBIU DE NÍVEL!" else if (cel.newBadges.isNotEmpty()) "MEDALHA NOVA!" else "TREINO CONCLUÍDO!",
                color = Gold, fontSize = 34.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
                fontFamily = Condensed,
            )
            cel.stars?.let { Text("★".repeat(it) + "☆".repeat(5 - it), color = Gold, fontSize = 34.sp) }
            Text("+${xp.value.toInt()} XP", color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Black,
                style = Tabular, fontFamily = Condensed)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                LevelBadge(shownLevel, 46)
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Nível $shownLevel · ${Achievements.levelTitle(shownLevel)}", color = Color.White,
                        style = MaterialTheme.typography.titleMedium)
                    XpBar(bar.value)
                }
            }
            for (h in cel.records) {
                Row(
                    Modifier.fillMaxWidth().background(Gold.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.EmojiEvents, null, tint = Gold, modifier = Modifier.size(30.dp))
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("Melhor ${Achievements.windowLabel(h.windowSec)}", color = Color.White,
                            style = MaterialTheme.typography.titleSmall)
                        Text(h.previous?.let { "antes: $it W (+${h.watts - it} W)" } ?: "primeiro registro",
                            color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                    }
                    Text("${h.watts} W", color = Gold, fontSize = 26.sp, fontWeight = FontWeight.Black, style = Tabular)
                }
            }
            for (b in cel.newBadges) {
                Row(
                    Modifier.fillMaxWidth().background(Gold.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .border(1.dp, Gold.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(b.emoji, fontSize = 30.sp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("Medalha nova: ${b.title}", color = Gold, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold)
                        Text(b.how, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (cel.weekStreak > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocalFireDepartment, null, tint = Flame, modifier = Modifier.size(28.dp))
                Text(
                    " ${cel.weekStreak} semana${if (cel.weekStreak > 1) "s" else ""} seguida${if (cel.weekStreak > 1) "s" else ""} treinando",
                    color = Color.White, style = MaterialTheme.typography.titleMedium,
                )
            }
            Spacer(Modifier.height(4.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("Bora!", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Confete leve: 70 papeizinhos por ~4 s, depois para de desenhar. */
@Composable
private fun Confetti(modifier: Modifier) {
    val n = 70
    val parts = remember {
        val r = java.util.Random(7)
        Array(n) { floatArrayOf(r.nextFloat(), -r.nextFloat() * 0.6f, 0.25f + r.nextFloat() * 0.35f, r.nextFloat() * 6.28f, r.nextInt(5).toFloat()) }
    }
    val colors = remember { listOf(Gold, Accent, Flame, Color(0xFFB77CFF), Color(0xFF4AA3FF)) }
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            t = now - start
            if (t > 4_500_000_000L) break
        }
    }
    Canvas(modifier) {
        val sec = t / 1e9f
        if (sec > 4.5f) return@Canvas
        val fade = if (sec > 3.5f) (4.5f - sec) else 1f
        for (p in parts) {
            val y = (p[1] + p[2] * sec) * size.height
            if (y < -20f || y > size.height + 20f) continue
            val x = (p[0] + 0.03f * sin(sec * 3f + p[3])) * size.width
            val w = 14f; val h = 7f
            rotate(degrees = (p[3] + sec * 4f) * 180f / PI.toFloat(), pivot = Offset(x, y)) {
                drawRect(colors[p[4].toInt()].copy(alpha = fade), Offset(x - w / 2, y - h / 2), Size(w, h))
            }
        }
    }
}

/** Melhores esforços deste treino, com troféu onde ele é o recorde atual. */
@Composable
fun BestEffortsCard(app: GpsCiclismoApp, powers: List<Int?>, rideUuid: String) {
    val peaks = remember(powers) { Achievements.peaks(powers) }
    if (peaks.isEmpty()) return
    val records by app.achievements.records.collectAsStateWithLifecycle()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("MELHORES ESFORÇOS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((w, watts) in peaks) {
                    val isRecord = records[w]?.let { it.rideUuid == rideUuid && it.watts == watts } == true
                    Column(
                        Modifier.weight(1f)
                            .background(if (isRecord) Gold.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isRecord) Icon(Icons.Filled.EmojiEvents, null, tint = Gold, modifier = Modifier.size(14.dp))
                            Text(" ${Achievements.windowLabel(w).uppercase()}", style = MaterialTheme.typography.labelSmall,
                                color = if (isRecord) Gold else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("$watts", fontSize = 24.sp, fontWeight = FontWeight.Bold, style = Tabular)
                        Text("W", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (peaks.keys.any { w -> records[w]?.let { it.rideUuid == rideUuid && it.watts == peaks[w] } == true })
                Text("Troféu = seu recorde atual.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
