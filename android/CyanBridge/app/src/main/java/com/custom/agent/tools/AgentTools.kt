package com.custom.agent.tools

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.net.wifi.WifiManager
import com.custom.agent.core.AgentLogStore
import com.custom.agent.core.AgentNoteNaming
import com.custom.agent.core.AgentPrefs
import com.custom.agent.core.AgentToolExecutor
import com.custom.agent.core.ToolResult
import com.custom.agent.storage.AgentModelStore
import com.custom.agent.storage.AgentRepository
import com.custom.agent.vision.AgentAutoOcr
import com.custom.agent.voice.AgentSpeaker
import com.fersaiyan.cyanbridge.devices.DeviceProfileStore
import com.fersaiyan.cyanbridge.glasses.GlassesAiPhotoCapture
import com.fersaiyan.cyanbridge.glasses.GlassesLinkState
import com.fersaiyan.cyanbridge.shared.glasses.GlassesConditionState
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.oudmon.ble.base.bluetooth.BleOperateManager
import java.io.File

/** The six glasses tools. All work is local except the explicitly configured webhook. */
class AgentTools(
    private val context: Context,
    private val prefs: AgentPrefs,
    private val repository: AgentRepository,
    private val autoOcr: AgentAutoOcr,
    private val speaker: AgentSpeaker,
) : AgentToolExecutor {
    override suspend fun execute(name: String, args: JsonObject): ToolResult = when (name) {
        "capture_photo" -> capturePhoto()
        "run_ocr" -> runOcr(args)
        "save_named_note" -> saveNote(args)
        "get_glasses_status" -> ToolResult(true, glassesStatus().toString())
        "speak_to_user" -> speakToUser(args)
        "trigger_webhook" -> triggerWebhook(args)
        else -> ToolResult(false, "Outil inconnu : $name")
    }

    private suspend fun capturePhoto(): ToolResult {
        AgentLogStore.info("capture_photo")
        val jpeg = GlassesAiPhotoCapture(context).capture(quality = 3).jpeg
        val dir = AgentModelStore.photoDirectory(context)
        val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        file.writeBytes(jpeg)
        val result = JsonObject().apply {
            addProperty("image_path", file.absolutePath)
            addProperty("bytes", jpeg.size)
        }
        if (prefs.autoOcrEnabled.value) {
            runCatching {
                autoOcr.process(file, source = "agent", copyToAgentStorage = false, saveNamedNote = true)
            }.onSuccess { outcome ->
                result.addProperty("ocr_text", outcome.text.take(6000))
                outcome.noteId?.let { result.addProperty("note_id", it) }
            }.onFailure { error ->
                AgentLogStore.error("OCR auto en échec", error)
                result.addProperty("ocr_error", error.message ?: "OCR impossible")
            }
        }
        return ToolResult(true, result.toString())
    }

    private suspend fun runOcr(args: JsonObject): ToolResult {
        val path = args.get("image_path")?.takeIf { it.isJsonPrimitive }?.asString
            ?: return ToolResult(false, "Paramètre image_path manquant")
        val file = File(path)
        if (!isAgentOwnedImage(file)) return ToolResult(false, "Image refusée : seules les images de l'agent peuvent être lues")
        val outcome = autoOcr.process(
            image = file,
            source = "ocr",
            copyToAgentStorage = false,
            saveNamedNote = prefs.autoOcrEnabled.value,
        )
        return ToolResult(
            true,
            JsonObject().apply {
                addProperty("image_path", outcome.imagePath)
                addProperty("text", outcome.text)
                outcome.noteId?.let { addProperty("note_id", it) }
            }.toString(),
        )
    }

    private suspend fun saveNote(args: JsonObject): ToolResult {
        val content = args.get("content")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        if (content.isBlank()) return ToolResult(false, "Le contenu de la note est vide")
        val title = args.get("title")?.takeIf { it.isJsonPrimitive }?.asString
        val tags = args.get("tags")?.takeIf { it.isJsonPrimitive }?.asString
        val named = AgentNoteNaming.forNote(title, content, tags)
        val id = repository.saveNamedNote(
            title = named.title,
            content = content,
            tags = tags?.takeIf { it.isNotBlank() } ?: named.tags,
            source = "agent",
            type = named.type,
        )
        AgentLogStore.info("save_named_note id=$id type=${named.type} titre=${named.title}")
        return ToolResult(
            true,
            JsonObject().apply {
                addProperty("id", id)
                addProperty("title", named.title)
                addProperty("type", named.type)
            }.toString(),
        )
    }

    private suspend fun speakToUser(args: JsonObject): ToolResult {
        val text = args.get("text")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        if (text.isBlank()) return ToolResult(false, "Texte à lire manquant")
        val spoken = speaker.speak(text, prefs.ttsLanguage.value)
        return ToolResult(spoken, if (spoken) "Réponse lue" else "TTS indisponible")
    }

    private suspend fun triggerWebhook(args: JsonObject): ToolResult {
        val action = args.get("action")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        if (action.isBlank()) return ToolResult(false, "Action webhook manquante")
        val url = prefs.webhookUrl.value.trim()
        if (url.isBlank()) return ToolResult(false, "Aucune URL de webhook configurée")
        val payload = args.get("payload")
        val response = AgentWebhook.post(url, prefs.webhookToken.value, action, payload)
        AgentLogStore.info("Webhook '$action' -> $response")
        return ToolResult(true, response)
    }

    fun glassesStatus(): JsonObject {
        val condition = GlassesConditionState.snapshot()
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val phoneBattery = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memory = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memory)
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val bleDirect = runCatching { BleOperateManager.getInstance().isConnected }.getOrDefault(false)
        return JsonObject().apply {
            addProperty("selected_glasses", DeviceProfileStore.selectedClass(context).name)
            addProperty("ble_connected", GlassesLinkState.connected.value || bleDirect)
            addProperty("glasses_battery_percent", condition.batteryPercent)
            addProperty("glasses_charging", condition.charging)
            addProperty("glasses_temperature_c", condition.temperatureCelsius)
            addProperty("wifi_enabled", wifi?.isWifiEnabled)
            addProperty("glasses_wifi_direct_preferred", DeviceProfileStore.isHotspotPreferredSelected(context))
            addProperty("phone_battery_percent", phoneBattery)
            addProperty("free_ram_mb", (memory.availMem / (1024 * 1024)).toInt())
            addProperty("total_ram_mb", (memory.totalMem / (1024 * 1024)).toInt())
        }
    }

    private fun isAgentOwnedImage(file: File): Boolean {
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return false
        val allowed = listOf(AgentModelStore.photoDirectory(context), context.cacheDir)
            .map { runCatching { it.canonicalFile }.getOrNull() }
            .filterNotNull()
        return allowed.any { root -> canonical.path == root.path || canonical.path.startsWith(root.path + File.separator) }
    }

    companion object {
        fun nullPayload(): JsonElement = JsonNull.INSTANCE
    }
}
