package br.com.gpsciclismo.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import br.com.gpsciclismo.core.Fitness
import br.com.gpsciclismo.core.QuickWorkouts
import br.com.gpsciclismo.core.WorkoutPlan
import java.time.LocalDate

/**
 * Dia sem treino no plano: 3 treinos prontos, escolhidos pela forma do dia, para começar com um toque.
 * Só lê o calendário para saber se há treino hoje.
 */
@Composable
fun QuickStartCard(app: GpsCiclismoApp, onStart: (WorkoutPlan) -> Unit) {
    val calendar by app.calendar.calendar.collectAsStateWithLifecycle()
    if (calendar?.day(LocalDate.now())?.workout != null) return
    val days = rememberFitness(app)
    val state = days.lastOrNull()?.let { Fitness.state(it.tsb) }
    val plans = remember(state) { QuickWorkouts.suggest(state) }
    val ftp = app.prefs.profile.value.ftp
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "SEM TREINO NO PLANO HOJE? " + (state?.let { "VOCÊ ESTÁ ${it.label.uppercase()}" } ?: "QUE TAL"),
            style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            plans.forEachIndexed { i, p ->
                Card(
                    onClick = { onStart(p) },
                    colors = if (i == 0) CardDefaults.cardColors(containerColor = cs.primaryContainer) else cardColors(),
                    modifier = Modifier.width(210.dp),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (i == 0) "INDICADO" else " ", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                        Text(p.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        WorkoutShape(p, ftp, Modifier.fillMaxWidth().height(36.dp))
                        Text("${fmtTime(p.totalSec)} · toque para começar", style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
