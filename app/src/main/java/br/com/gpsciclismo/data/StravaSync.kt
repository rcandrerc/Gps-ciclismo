package br.com.gpsciclismo.data

import android.content.Context
import android.net.Uri
import br.com.gpsciclismo.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/** O que o cartão do Strava mostra. */
data class StravaState(
    val hasApp: Boolean = false,
    val athlete: String? = null,
    val autoUpload: Boolean = true,
    val busy: Boolean = false,
    val message: String? = null,
    val error: Boolean = false,
    /** Treinos enviados: uuid do treino -> id da atividade no Strava ("" = enviado, id ainda não conhecido). */
    val sent: Map<String, String> = emptyMap(),
)

/**
 * Envio dos treinos para o Strava pela API oficial (OAuth + upload de arquivo .FIT).
 *
 * O "app do Strava" (Client ID e Client Secret) é do próprio atleta, criado em
 * strava.com/settings/api, e fica guardado só no aparelho e na conta da nuvem dele
 * (nada vai no código nem no APK público). A conexão com a conta Strava é feita uma vez
 * em cada aparelho. Depois disso, todo treino terminado aqui sobe sozinho; sem internet,
 * fica na fila e sobe na próxima vez que o app abrir.
 */
class StravaSync(context: Context, private val db: AppDatabase) {
    private val sp = context.getSharedPreferences("strava", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<StravaState> = _state.asStateFlow()

    /** Chamado quando o Client ID/Secret muda aqui (a nuvem leva para o outro aparelho). */
    var onAppChanged: (() -> Unit)? = null

    private fun readState(msg: String? = null, error: Boolean = false, busy: Boolean = false) = StravaState(
        hasApp = clientId.isNotBlank() && clientSecret.isNotBlank(),
        athlete = sp.getString("athlete", null).takeIf { sp.getString("refreshToken", null) != null },
        autoUpload = sp.getBoolean("autoUpload", true),
        busy = busy, message = msg, error = error,
        sent = sentMap(),
    )

    private fun refresh(msg: String? = _state.value.message, error: Boolean = _state.value.error, busy: Boolean = false) {
        _state.value = readState(msg, error, busy)
    }

    val clientId: String get() = sp.getString("clientId", "") ?: ""
    val clientSecret: String get() = sp.getString("clientSecret", "") ?: ""
    val appUpdatedAt: Long get() = sp.getLong("appUpdatedAt", 0L)
    val connected: Boolean get() = sp.getString("refreshToken", null) != null

    // ------------------------------------------------------------------ app do Strava

    fun saveApp(id: String, secret: String) {
        val newId = id.trim(); val newSecret = secret.trim()
        if (newId == clientId && newSecret == clientSecret) return
        // Outro app do Strava: a conexão antiga deixa de valer.
        if (newId != clientId) clearTokens()
        sp.edit().putString("clientId", newId).putString("clientSecret", newSecret)
            .putLong("appUpdatedAt", System.currentTimeMillis()).apply()
        refresh(null, false)
        onAppChanged?.invoke()
    }

    /** Client ID/Secret que vieram da nuvem (digitados no outro aparelho). */
    fun applyRemoteApp(id: String, secret: String, updatedAt: Long) {
        if (id != clientId) clearTokens()
        sp.edit().putString("clientId", id).putString("clientSecret", secret).putLong("appUpdatedAt", updatedAt).apply()
        refresh()
    }

    fun setAutoUpload(on: Boolean) {
        sp.edit().putBoolean("autoUpload", on).apply()
        refresh()
    }

    // ------------------------------------------------------------------ conexão

    /** Página de autorização do Strava (abre no navegador). */
    fun authorizeUrl(): String {
        val state = UUID.randomUUID().toString()
        sp.edit().putString("authState", state).apply()
        return Uri.parse(AUTHORIZE).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", BuildConfig.STRAVA_REDIRECT_URL)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("approval_prompt", "auto")
            .appendQueryParameter("scope", "read,activity:write")
            .appendQueryParameter("state", state)
            .build().toString()
    }

    /** Volta do navegador: gpsciclismo://strava?code=...&state=...&scope=... Retorna o erro, ou null. */
    suspend fun completeAuth(uri: Uri): String? = withContext(Dispatchers.IO) {
        val err = runCatching { uri.getQueryParameter("error") }.getOrNull()
        val msg: String? = when {
            err != null -> if (err == "access_denied") "Você não autorizou no Strava." else "O Strava recusou: $err"
            uri.getQueryParameter("state") != sp.getString("authState", null) ->
                "Conexão não reconhecida. Toque em Conectar ao Strava de novo."
            uri.getQueryParameter("scope")?.contains("activity:write") != true ->
                "Faltou marcar a permissão de enviar atividades. Conecte de novo e deixe tudo marcado."
            else -> {
                val code = uri.getQueryParameter("code")
                if (code == null) "O Strava não devolveu a autorização. Tenta de novo." else try {
                    val r = post(TOKEN, form("client_id" to clientId, "client_secret" to clientSecret,
                        "code" to code, "grant_type" to "authorization_code"))
                    if (!r.ok) "O Strava não aceitou (${stravaError(r)}). Confira o Client ID e o Client Secret."
                    else {
                        val o = json.parseToJsonElement(r.body).jsonObject
                        saveTokens(o)
                        val a = o["athlete"] as? JsonObject
                        val name = listOfNotNull(a?.s("firstname"), a?.s("lastname")).joinToString(" ").ifBlank { "conta Strava" }
                        // Daqui para frente: só os treinos novos sobem sozinhos (o histórico antigo não).
                        sp.edit().putString("athlete", name).remove("authState")
                            .putLong("connectedAt", System.currentTimeMillis()).apply()
                        null
                    }
                } catch (e: IOException) {
                    "Sem internet agora. Tenta conectar de novo."
                }
            }
        }
        if (msg == null) refresh("Conectado! Os próximos treinos sobem sozinhos.", false) else refresh(msg, true)
        msg
    }

    fun disconnect() {
        val token = sp.getString("accessToken", null)
        clearTokens()
        sp.edit().remove("queue").apply()
        refresh("Desconectado do Strava.", false)
        if (token != null) scope.launch { runCatching { post(DEAUTHORIZE, form("access_token" to token)) } }
    }

    private fun clearTokens() {
        sp.edit().remove("accessToken").remove("refreshToken").remove("expiresAt").remove("athlete").apply()
    }

    private fun saveTokens(o: JsonObject) {
        sp.edit()
            .putString("accessToken", o.s("access_token"))
            .putString("refreshToken", o.s("refresh_token") ?: sp.getString("refreshToken", null))
            .putLong("expiresAt", o.s("expires_at")?.toLongOrNull() ?: 0L)
            .apply()
    }

    private fun accessToken(): String {
        val tok = sp.getString("accessToken", null)
        val exp = sp.getLong("expiresAt", 0L)
        if (tok != null && exp - 120 > System.currentTimeMillis() / 1000) return tok
        val rt = sp.getString("refreshToken", null) ?: throw StravaError(NOT_CONNECTED)
        val r = post(TOKEN, form("client_id" to clientId, "client_secret" to clientSecret,
            "refresh_token" to rt, "grant_type" to "refresh_token"))
        if (r.code == 400 || r.code == 401) {
            clearTokens()
            throw StravaError("A conexão com o Strava expirou. Conecte de novo.")
        }
        if (!r.ok) throw StravaError("O Strava está com problema agora (${r.code}). Tento de novo depois.")
        saveTokens(json.parseToJsonElement(r.body).jsonObject)
        return sp.getString("accessToken", null)!!
    }

    // ------------------------------------------------------------------ envio

    private fun sentMap(): Map<String, String> =
        sp.getStringSet("sent", emptySet())!!.associate { it.substringBefore('|') to it.substringAfter('|', "") }

    private fun markSent(uuid: String, activityId: String) {
        val set = sp.getStringSet("sent", emptySet())!!.filterNot { it.substringBefore('|') == uuid }.toMutableSet()
        set += "$uuid|$activityId"
        val q = queue() - uuid
        sp.edit().putStringSet("sent", set).putStringSet("queue", q).apply()
    }

    private fun queue(): Set<String> = sp.getStringSet("queue", emptySet())!!.toSet()

    /** Treino terminado aqui: entra na fila do Strava (se o envio automático estiver ligado) e tenta subir. */
    fun onRideFinished(uuid: String) {
        if (!connected || !sp.getBoolean("autoUpload", true)) return
        sp.edit().putStringSet("queue", queue() + uuid).apply()
        processQueue()
    }

    /** Sobe o que ficou na fila (ex.: treino terminado sem internet). */
    fun processQueue() {
        if (!connected || queue().isEmpty()) return
        scope.launch {
            mutex.withLock {
                var ok = 0
                var last: String? = null
                for (uuid in queue()) {
                    val ride = db.rides().byUuid(uuid)
                    if (ride == null || ride.endedAt == null) { sp.edit().putStringSet("queue", queue() - uuid).apply(); continue }
                    last = upload(ride)
                    if (last == null) ok++ else break // sem internet ou erro: o resto espera a próxima vez
                }
                when {
                    last != null -> refresh(last, true)
                    ok > 0 -> refresh(if (ok == 1) "Treino enviado ao Strava." else "$ok treinos enviados ao Strava.", false)
                }
            }
        }
    }

    /** Envio manual (botão no treino). Retorna o erro, ou null se subiu. */
    suspend fun uploadNow(rideId: Long): String? = mutex.withLock {
        val ride = db.rides().ride(rideId) ?: return@withLock "Treino não encontrado."
        refresh(null, false, busy = true)
        val err = upload(ride)
        refresh(err ?: "Treino enviado ao Strava.", err != null)
        err
    }

    /** Sobe um treino. Retorna null se deu certo (ou se o Strava já tinha esse treino). */
    private suspend fun upload(ride: RideEntity): String? = withContext(Dispatchers.IO) {
        try {
            val token = accessToken()
            val points = db.rides().points(ride.id)
            if (points.isEmpty()) return@withContext "Esse treino não tem dados para enviar."
            val fit = FitFile.encode(ride, points)
            val indoor = FitFile.isIndoor(points)
            val name = ride.workoutName ?: if (indoor) "Treino no rolo" else "Pedal"
            val desc = buildList {
                ride.adherencePct?.let { add("Aproveitamento do treino: $it%") }
                add("Gravado com o GPS Ciclismo")
            }.joinToString("\n")
            val fields = buildList {
                add("data_type" to "fit")
                add("name" to name)
                add("description" to desc)
                add("external_id" to "gpsciclismo-${ride.uuid}.fit")
                if (indoor) add("trainer" to "1")
            }
            val r = multipart(UPLOADS, token, fields, FitFile.fileName(ride), fit)
            if (r.code == 401) { clearTokens(); return@withContext "A conexão com o Strava expirou. Conecte de novo." }
            if (r.code == 429) return@withContext "O Strava pediu para esperar um pouco (limite de envios). Tento de novo depois."
            if (!r.ok) return@withContext "O Strava recusou o envio (${stravaError(r)})."
            var o = json.parseToJsonElement(r.body).jsonObject
            // O Strava processa o arquivo em alguns segundos: espera um pouco para pegar o link da atividade.
            val uploadId = o.s("id_str") ?: o.s("id")
            repeat(6) {
                if (o.s("activity_id") != null || o.s("error") != null || uploadId == null) return@repeat
                delay(2_000)
                val g = get("$UPLOADS/$uploadId", token)
                if (g.ok) o = json.parseToJsonElement(g.body).jsonObject
            }
            val error = o.s("error")
            when {
                error == null -> { markSent(ride.uuid, o.s("activity_id") ?: ""); null }
                error.contains("duplicate", ignoreCase = true) -> {
                    // Já estava lá (ex.: enviado pelo outro aparelho): conta como enviado.
                    val id = Regex("activities/(\\d+)").find(error)?.groupValues?.get(1)
                        ?: Regex("activity (\\d+)").find(error)?.groupValues?.get(1) ?: ""
                    markSent(ride.uuid, id); null
                }
                else -> "O Strava não aceitou o arquivo: ${error.take(120)}"
            }
        } catch (e: StravaError) {
            e.message
        } catch (e: IOException) {
            "Sem internet agora. O treino fica na fila e sobe depois."
        }
    }

    // -------------------------------------------------------------------- HTTP

    private class Resp(val code: Int, val body: String) { val ok get() = code in 200..299 }
    private class StravaError(message: String) : Exception(message)

    private fun form(vararg kv: Pair<String, String>) =
        kv.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }

    private fun stravaError(r: Resp): String = runCatching {
        val o = json.parseToJsonElement(r.body).jsonObject
        o.s("message") ?: o.s("error")
    }.getOrNull() ?: "erro ${r.code}"

    private fun open(url: String, method: String, token: String?): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("Accept", "application/json")
            token?.let { setRequestProperty("Authorization", "Bearer $it") }
        }

    private fun read(conn: HttpURLConnection): Resp = try {
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        Resp(code, text)
    } finally {
        conn.disconnect()
    }

    private fun post(url: String, body: String): Resp {
        val c = open(url, "POST", null).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        c.outputStream.use { it.write(body.toByteArray()) }
        return read(c)
    }

    private fun get(url: String, token: String): Resp = read(open(url, "GET", token))

    private fun multipart(url: String, token: String, fields: List<Pair<String, String>>, fileName: String, file: ByteArray): Resp {
        val boundary = "----gpsciclismo" + UUID.randomUUID().toString().replace("-", "")
        val out = ByteArrayOutputStream()
        fun line(s: String) = out.write((s + "\r\n").toByteArray())
        fields.forEach { (k, v) ->
            line("--$boundary"); line("Content-Disposition: form-data; name=\"$k\""); line(""); line(v)
        }
        line("--$boundary")
        line("Content-Disposition: form-data; name=\"file\"; filename=\"$fileName\"")
        line("Content-Type: application/octet-stream")
        line("")
        out.write(file)
        line("")
        line("--$boundary--")
        val c = open(url, "POST", token).apply {
            doOutput = true
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setFixedLengthStreamingMode(out.size())
        }
        c.outputStream.use { out.writeTo(it) }
        return read(c)
    }

    private fun JsonObject.s(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    companion object {
        private const val AUTHORIZE = "https://www.strava.com/oauth/authorize"
        private const val TOKEN = "https://www.strava.com/oauth/token"
        private const val DEAUTHORIZE = "https://www.strava.com/oauth/deauthorize"
        private const val UPLOADS = "https://www.strava.com/api/v3/uploads"
        const val NOT_CONNECTED = "Conecte sua conta Strava primeiro."
        const val API_SETTINGS = "https://www.strava.com/settings/api"
        fun activityUrl(id: String) = "https://www.strava.com/activities/$id"
    }
}
