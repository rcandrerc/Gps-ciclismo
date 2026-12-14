package br.com.gpsciclismo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.gpsciclismo.core.PowerCoach
import br.com.gpsciclismo.core.RideMoments
import br.com.gpsciclismo.core.WorkoutScore
import br.com.gpsciclismo.recording.LiveRide
import br.com.gpsciclismo.recording.RecStatus
import kotlinx.coroutines.delay

private val Gold = Color(0xFFFFC94D)
private val Flame = Color(0xFFFF8A3D)

private data class Banner(val id: Int, val title: String, val sub: String?, val color: Color, val big: String? = null)

/**
 * Por cima da tela do treino: faixa que aparece por ~3 s nos momentos bons
 * (marcos de tempo seguido na zona, fim de bloco com estrelas, metade, último bloco, cada 5 km)
 * e um selo com a sequência atual na zona. Não toca no treino, só mostra.
 */
@Composable
fun RideMomentsOverlay(live: LiveRide) {
    val tracker = remember(live.rideId) { RideMoments() }
    var banner by remember { mutableStateOf<Banner?>(null) }
    var visible by remember { mutableStateOf(false) }
    var seq by remember { mutableIntStateOf(0) }
    var lastKm by remember(live.rideId) { mutableIntStateOf(0) }
    var streak by remember(live.rideId) { mutableIntStateOf(0) }

    LaunchedEffect(live.elapsedSec, live.status) {
        if (live.status != RecStatus.RECORDING) return@LaunchedEffect
        val plan = live.workout
        val coach = live.coach
        var b: Banner? = null
        if (plan != null && coach != null) {
            val finished = coach.status == PowerCoach.Status.FINISHED
            var st = if (finished) PowerCoach.Status.NO_TARGET else PowerCoach.compare(live.powerAvg, coach.range)
            if (coach.ftpTest && st == PowerCoach.Status.ABOVE) st = PowerCoach.Status.IN_ZONE
            val m = tracker.tick(
                live.elapsedSec, if (finished) plan.blocks.size else coach.blockIndex,
                plan.blocks.size, plan.totalSec, st,
            )
            streak = tracker.streakSec
            b = when (m) {
                is RideMoments.Moment.Streak -> Banner(++seq, "${RideMoments.clock(m.sec)} seguidos na zona!", streakCheer(m.sec), Green)
                is RideMoments.Moment.BlockDone -> {
                    val last = m.number >= plan.blocks.size
                    val title = if (last) "Treino concluído!" else "Bloco ${m.number} concluído!"
                    if (m.pct == null) Banner(++seq, title, null, Accent)
                    else Banner(++seq, title, "${m.pct}% na zona", if (m.pct >= 80) Gold else Accent, WorkoutScore.starsText(m.pct))
                }
                RideMoments.Moment.Halfway -> Banner(++seq, "Metade do treino!", "Agora é ladeira abaixo", Accent)
                RideMoments.Moment.LastBlock -> Banner(++seq, "Último bloco!", "Esvazia o tanque", Flame)
                null -> null
            }
        }
        val km = (live.distanceM / 5000).toInt() * 5
        if (b == null && km > lastKm && km > 0) b = Banner(++seq, "$km km!", "Continua girando", Accent)
        if (km > lastKm) lastKm = km
        if (b != null) { banner = b; visible = true }
    }
    LaunchedEffect(banner?.id) {
        if (banner == null) return@LaunchedEffect
        delay(3000)
        visible = false
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = maxHeight * 0.30f
        Column(
            Modifier.fillMaxSize().padding(top = top, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = visible && banner != null,
                enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow), initialScale = 0.5f) + fadeIn(),
                exit = scaleOut(targetScale = 0.8f) + fadeOut(),
            ) {
                banner?.let { BannerView(it) }
            }
            if (!(visible && banner != null) && streak >= 10) StreakChip(streak)
        }
    }
}

private fun streakCheer(sec: Int) = when {
    sec <= 30 -> "Segura assim!"
    sec <= 60 -> "Ritmo perfeito"
    sec <= 120 -> "Máquina!"
    sec <= 300 -> "Implacável!"
    else -> "Lendário!"
}

@Composable
private fun BannerView(b: Banner) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.background(Color(0xE60A0E18), shape).border(2.dp, b.color.copy(alpha = 0.8f), shape)
            .padding(horizontal = 28.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        b.big?.let { Text(it, color = Gold, fontSize = 34.sp) }
        Text(b.title, color = b.color, fontSize = 34.sp, fontWeight = FontWeight.Black, fontFamily = Condensed,
            textAlign = TextAlign.Center)
        b.sub?.let { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun StreakChip(sec: Int) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.background(Color(0xCC0A0E18), shape).border(1.dp, Green.copy(alpha = 0.6f), shape)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.LocalFireDepartment, null, tint = if (sec >= 60) Flame else Green, modifier = Modifier.size(20.dp))
        Text(" ${RideMoments.clock(sec)} na zona", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            style = Tabular)
    }
}
