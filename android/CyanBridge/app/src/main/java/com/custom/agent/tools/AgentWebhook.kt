package com.custom.agent.tools

import com.custom.agent.core.AgentLogStore
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** User-configured HTTP endpoint for local automation (Freebox, Home Assistant, n8n...). */
object AgentWebhook {
    suspend fun post(url: String, token: String, action: String, payload: JsonElement?): String =
        withContext(Dispatchers.IO) {
            val uri = runCatching { URL(url) }.getOrElse { error("URL de webhook invalide") }
            require(uri.protocol == "http" || uri.protocol == "https") { "Seuls http et https sont acceptés" }
            val body = JsonObject().apply {
                addProperty("action", action)
                add("payload", payload?.takeUnless { it.isJsonNull } ?: JsonNull.INSTANCE)
            }.toString()
            val connection = (uri.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "CyanBridge-Agent/1.0")
                if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                AgentLogStore.info("Webhook POST action=$action")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty().take(8000)
                if (code !in 200..299) error("Webhook HTTP $code : ${response.take(300)}")
                JsonObject().apply {
                    addProperty("status", code)
                    addProperty("body", response)
                }.toString()
            } finally {
                connection.disconnect()
            }
        }
}
