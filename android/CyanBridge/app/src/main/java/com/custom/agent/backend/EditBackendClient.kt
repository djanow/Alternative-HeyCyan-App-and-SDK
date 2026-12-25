package com.custom.agent.backend

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.custom.agent.core.AgentLogStore
import com.custom.agent.core.AgentPrefs
import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Client HTTP du cerveau PC Édit : mémoire vectorielle et santé du backend. */
class EditBackendClient(context: Context, private val prefs: AgentPrefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val appContext = context.applicationContext

    @Volatile
    private var lastFailureLogAt = 0L

    fun isEnabled(): Boolean = prefs.editBackendEnabled.value && rootUrl().isNotBlank()

    fun rootUrl(): String = prefs.editBackendUrl.value.trim().trimEnd('/').removeSuffix("/v1")

    suspend fun health(): String {
        if (!isEnabled()) return "Backend PC désactivé"
        return withContext(Dispatchers.IO) {
            runCatching {
                val connection = open("GET", "/health")
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (code in 200..299) body.take(2000) else "HTTP $code : ${body.take(300)}"
            }.getOrElse { error ->
                "Backend PC injoignable : ${error.message}"
            }
        }
    }

    suspend fun summarizeJournal(text: String, dateLabel: String): String? {
        if (!isEnabled() || text.isBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = JsonObject().apply {
                    addProperty("text", text.take(80000))
                    addProperty("date", dateLabel)
                }
                val connection = open("POST", "/journal/summarize", timeoutMs = 120_000)
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (code !in 200..299) error("HTTP $code : ${response.take(200)}")
                JsonParser.parseString(response).asJsonObject.get("summary")?.asString?.trim()
            }.getOrElse { error ->
                logFailure("Résumé de journal PC impossible", error)
                null
            }
        }
    }

    suspend fun search(query: String, topK: Int = 4, kind: String? = null): List<String> {
        if (!isEnabled() || query.isBlank()) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = JsonObject().apply {
                    addProperty("query", query.take(4000))
                    addProperty("top_k", topK)
                    if (kind != null) addProperty("kind", kind)
                }
                val connection = open("POST", "/memory/search")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                connection.disconnect()
                if (code !in 200..299) error("HTTP $code")
                val results = JsonParser.parseString(response).asJsonObject.getAsJsonArray("results") ?: JsonArray()
                results.mapNotNull { element ->
                    element.takeIf { it.isJsonObject }?.asJsonObject?.get("text")
                        ?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
                }
            }.getOrElse { error ->
                logFailure("Recherche mémoire PC impossible", error)
                emptyList()
            }
        }
    }

    suspend fun exportMemories(sinceSeconds: Double = 0.0, limit: Int = 500): List<JsonObject> {
        if (!isEnabled()) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                val since = String.format(java.util.Locale.US, "%.3f", sinceSeconds)
                val connection = open("GET", "/memory/export?since=$since&limit=$limit", timeoutMs = 10_000)
                val code = connection.responseCode
                val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (code !in 200..299) error("HTTP $code : ${response.take(200)}")
                val items = JsonParser.parseString(response).asJsonObject.getAsJsonArray("items") ?: JsonArray()
                items.mapNotNull { it.takeIf { element -> element.isJsonObject }?.asJsonObject }
            }.getOrElse { error ->
                logFailure("Export mémoire PC impossible", error)
                emptyList()
            }
        }
    }

    fun ttsUrl(text: String, voice: String = "estelle"): String? {
        if (!isEnabled() || text.isBlank()) return null
        return runCatching {
            Uri.parse(rootUrl().trimEnd('/') + "/tts").buildUpon()
                .appendQueryParameter("text", text.take(700))
                .appendQueryParameter("voice", voice)
                .build()
                .toString()
        }.getOrNull()
    }

    fun ttsHeaders(): Map<String, String> {
        val token = prefs.editBackendToken.value.trim()
        return if (token.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $token")
    }

    suspend fun transcribe(pcm: ShortArray, language: String = "fr"): String? {
        if (!isEnabled() || pcm.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val wav = encodeWav(pcm)
                val body = JsonObject().apply {
                    addProperty("audio_base64", Base64.encodeToString(wav, Base64.NO_WRAP))
                    addProperty("language", language)
                }
                val connection = open("POST", "/stt", timeoutMs = 120_000)
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (code !in 200..299) error("HTTP $code : ${response.take(200)}")
                JsonParser.parseString(response).asJsonObject.get("text")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
            }.getOrElse { error ->
                logFailure("STT PC impossible", error)
                null
            }
        }
    }

    private fun encodeWav(pcm: ShortArray): ByteArray {
        val dataSize = pcm.size * 2
        val out = ByteArray(44 + dataSize)
        fun putInt(offset: Int, value: Int) {
            out[offset] = (value and 0xff).toByte()
            out[offset + 1] = ((value shr 8) and 0xff).toByte()
            out[offset + 2] = ((value shr 16) and 0xff).toByte()
            out[offset + 3] = ((value shr 24) and 0xff).toByte()
        }
        fun putShort(offset: Int, value: Int) {
            out[offset] = (value and 0xff).toByte()
            out[offset + 1] = ((value shr 8) and 0xff).toByte()
        }
        "RIFF".toByteArray().copyInto(out, 0)
        putInt(4, 36 + dataSize)
        "WAVE".toByteArray().copyInto(out, 8)
        "fmt ".toByteArray().copyInto(out, 12)
        putInt(16, 16)
        putShort(20, 1)
        putShort(22, 1)
        putInt(24, 16_000)
        putInt(28, 32_000)
        putShort(32, 2)
        putShort(34, 16)
        "data".toByteArray().copyInto(out, 36)
        putInt(40, dataSize)
        var offset = 44
        for (sample in pcm) {
            out[offset++] = (sample.toInt() and 0xff).toByte()
            out[offset++] = ((sample.toInt() shr 8) and 0xff).toByte()
        }
        return out
    }

    fun enqueueUpsert(
        text: String,
        kind: String,
        source: String,
        clientId: String,
        metadata: Map<String, Any?> = emptyMap(),
    ) {
        if (!isEnabled() || text.isBlank()) return
        scope.launch {
            runCatching {
                val now = System.currentTimeMillis() / 1000.0
                val body = JsonObject().apply {
                    addProperty("text", text.take(20000))
                    addProperty("kind", kind)
                    addProperty("source", source)
                    addProperty("client_id", clientId)
                    addProperty("created_at", now)
                    addProperty("updated_at", now)
                    add("metadata", JsonObject().apply {
                        metadata.forEach { (key, value) ->
                            when (value) {
                                null -> add(key, JsonNull.INSTANCE)
                                is Number -> addProperty(key, value)
                                is Boolean -> addProperty(key, value)
                                else -> addProperty(key, value.toString())
                            }
                        }
                    })
                }
                val connection = open("POST", "/memory/upsert", timeoutMs = 4_000)
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                if (code in 200..299) connection.inputStream?.close() else connection.errorStream?.close()
                connection.disconnect()
                if (code !in 200..299) error("HTTP $code")
            }.onFailure { error ->
                logFailure("Synchronisation mémoire PC impossible", error)
            }
        }
    }

    private fun open(method: String, path: String, timeoutMs: Int = 2_500): HttpURLConnection =
        (URL(rootUrl() + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Accept", "application/json")
            if (method == "POST") {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            val token = prefs.editBackendToken.value.trim()
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
        }

    private fun logFailure(message: String, error: Throwable) {
        val now = System.currentTimeMillis()
        if (now - lastFailureLogAt > 60_000) {
            lastFailureLogAt = now
            AgentLogStore.warn("$message : ${error.message}")
        }
    }
}
