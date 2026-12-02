package br.com.gpsciclismo.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.gpsciclismo.data.StravaSync
import kotlinx.coroutines.launch

val StravaOrange = Color(0xFFFC4C02)

private fun openUrl(context: Context, url: String) = runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** Perfil > Strava: cadastrar o app do Strava, conectar a conta e ligar o envio automático. */
@Composable
fun StravaCard(strava: StravaSync) {
    val state by strava.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    var editing by remember { mutableStateOf(false) }
    var id by remember(state.hasApp) { mutableStateOf(strava.clientId) }
    var secret by remember(state.hasApp) { mutableStateOf(strava.clientSecret) }

    Card {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Strava", style = MaterialTheme.typography.titleMedium, color = StravaOrange)

            if (!state.hasApp || editing) {
                Text(
                    "Para enviar os treinos ao Strava, crie (uma vez só) o seu app na página de API do Strava e cole aqui o " +
                        "Client ID e o Client Secret. Em \"Authorization Callback Domain\" coloque: rcandrerc.github.io",
                    style = MaterialTheme.typography.bodySmall, color = hint,
                )
                TextButton(onClick = { openUrl(context, StravaSync.API_SETTINGS) }) {
                    Icon(Icons.Filled.OpenInNew, null); Text("  Abrir strava.com/settings/api")
                }
                OutlinedTextField(id, { id = it.filter(Char::isDigit) }, label = { Text("Client ID") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(secret, { secret = it.trim() }, label = { Text("Client Secret") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { strava.saveApp(id, secret); editing = false },
                        enabled = id.isNotBlank() && secret.length >= 20,
                        modifier = Modifier.weight(1f),
                    ) { Text("Salvar") }
                    if (editing) OutlinedButton(onClick = { editing = false }, modifier = Modifier.weight(1f)) { Text("Cancelar") }
                }
                Text(
                    "Fica guardado só neste aparelho e na sua conta da nuvem (o outro aparelho recebe sozinho).",
                    style = MaterialTheme.typography.bodySmall, color = hint,
                )
            } else if (state.athlete == null) {
                Text(
                    "Conecte sua conta: abre o Strava no navegador, você toca em Autorizar e volta para o app.",
                    style = MaterialTheme.typography.bodySmall, color = hint,
                )
                Button(
                    onClick = { openUrl(context, strava.authorizeUrl()) },
                    colors = ButtonDefaults.buttonColors(containerColor = StravaOrange, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Conectar ao Strava") }
                TextButton(onClick = { editing = true }) { Text("Trocar Client ID / Secret") }
            } else {
                Text("Conectado como ${state.athlete}", style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Enviar todo treino automaticamente", style = MaterialTheme.typography.bodyMedium)
                        Text("Ao terminar o treino; sem internet, sobe quando o app abrir de novo.",
                            style = MaterialTheme.typography.bodySmall, color = hint)
                    }
                    Switch(state.autoUpload, { strava.setAutoUpload(it) })
                }
                OutlinedButton(onClick = { strava.disconnect() }, modifier = Modifier.fillMaxWidth()) { Text("Desconectar do Strava") }
            }
            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (state.error) Red else hint)
            }
        }
    }
}

/** No detalhe do treino: enviar ao Strava (ou abrir a atividade, se já foi). */
@Composable
fun StravaRideButton(strava: StravaSync, rideId: Long, rideUuid: String) {
    val state by strava.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sentId = state.sent[rideUuid]
    when {
        sentId != null -> OutlinedButton(
            onClick = { if (sentId.isNotEmpty()) openUrl(context, StravaSync.activityUrl(sentId)) },
            enabled = sentId.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Icon(Icons.Filled.OpenInNew, null); Text(if (sentId.isNotEmpty()) "  Ver no Strava" else "  Já enviado ao Strava") }

        state.athlete != null -> Button(
            onClick = { scope.launch { strava.uploadNow(rideId) } },
            enabled = !state.busy,
            colors = ButtonDefaults.buttonColors(containerColor = StravaOrange, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Icon(Icons.Filled.CloudUpload, null); Text(if (state.busy) "  Enviando…" else "  Enviar ao Strava") }

        else -> return
    }
    state.message?.takeIf { state.error }?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = Red)
    }
}
