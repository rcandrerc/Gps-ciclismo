package br.com.gpsciclismo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.gpsciclismo.GpsCiclismoApp
import br.com.gpsciclismo.core.RideCompare
import br.com.gpsciclismo.data.RideEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun RideEntity.toCompare() = RideCompare.Ride(id, startedAt, workoutName, elapsedSec, avgPower, np, adherencePct, avgHr)
private val shortDate = SimpleDateFormat("dd/MM", Locale("pt", "BR"))

/** "Comparado com a última vez" que fez o mesmo treino. Some no pedal livre ou na primeira vez. */
@Composable
fun CompareCard(app: GpsCiclismoApp, ride: RideEntity, onOpen: (Long) -> Unit) {
    val flow = remember { app.db.rides().rides() }
    val rides by flow.collectAsStateWithLifecycle(emptyList())
    val cur = ride.toCompare()
    val prev = remember(rides, ride.id) { RideCompare.previous(cur, rides.map { it.toCompare() }) } ?: return
    val lines = remember(prev, ride.id) { RideCompare.lines(cur, prev) }
    val cs = MaterialTheme.colorScheme
    Card(onClick = { onOpen(prev.id) }, colors = cardColors(), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("COMPARADO COM A ÚLTIMA VEZ (${shortDate.format(Date(prev.startedAt))})",
                style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Text(RideCompare.verdict(cur, prev), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            lines.forEach { l ->
                Row(Modifier.fillMaxWidth()) {
                    Text(l.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Text(l.before, Modifier.width(80.dp), style = Tabular, color = cs.onSurfaceVariant)
                    Text(l.now, Modifier.width(80.dp), style = Tabular, fontWeight = FontWeight.Bold)
                    val d = l.deltaPct
                    val good = d != null && (if (l.higherIsBetter) d > 0 else d < 0)
                    val bad = d != null && (if (l.higherIsBetter) d < 0 else d > 0)
                    Text(
                        when {
                            d == null -> ""
                            l.label == "Aproveitamento" -> (if (d > 0) "+" else "") + "$d pts"
                            else -> (if (d > 0) "+" else "") + "$d%"
                        },
                        Modifier.width(64.dp), style = Tabular, fontWeight = FontWeight.Bold,
                        color = when { good -> Green; bad -> Amber; else -> cs.onSurfaceVariant },
                    )
                }
            }
            Text("Toque para abrir o treino anterior.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}
