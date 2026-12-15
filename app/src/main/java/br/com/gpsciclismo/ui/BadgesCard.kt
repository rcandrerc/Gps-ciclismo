package br.com.gpsciclismo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.core.Badges
import br.com.gpsciclismo.data.localDate
import java.time.Instant
import java.time.ZoneId

private val BadgeGold = Color(0xFFFFC94D)

/** Quadro de medalhas: ganhas em destaque, as outras apagadas com o quanto falta. */
@Composable
fun BadgesCard(app: GpsCiclismoApp) {
    val flow = remember { app.db.rides().rides() }
    val rides by flow.collectAsStateWithLifecycle(emptyList())
    val list = remember(rides) {
        Badges.all(rides.map {
            Badges.Ride(
                it.localDate(), it.elapsedSec, it.distanceM, it.tss, it.adherencePct, it.testAvgPower != null,
                Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).hour,
            )
        }).sortedByDescending { if (it.earned) 2f else it.progress }
    }
    val cs = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), colors = cardColors()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MEDALHAS", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text("${list.count { it.earned }} de ${list.size}", fontWeight = FontWeight.Bold, color = BadgeGold, style = Tabular)
            }
            BoxWithConstraints {
                val cols = when { maxWidth >= 700.dp -> 5; maxWidth >= 480.dp -> 4; else -> 3 }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.chunked(cols).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { BadgeTile(it, Modifier.weight(1f)) }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgeTile(s: Badges.Status, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(if (s.earned) BadgeGold.copy(alpha = 0.14f) else cs.surfaceContainerHighest.copy(alpha = 0.5f))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(s.badge.emoji, fontSize = 30.sp, modifier = Modifier.alpha(if (s.earned) 1f else 0.35f))
        Text(s.badge.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, maxLines = 2, color = if (s.earned) BadgeGold else cs.onSurface)
        Text(s.badge.how, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
            color = cs.onSurfaceVariant, maxLines = 2)
        if (!s.earned) {
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(cs.onSurfaceVariant.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxWidth(s.progress).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Green))
            }
            Text(s.detail, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}
