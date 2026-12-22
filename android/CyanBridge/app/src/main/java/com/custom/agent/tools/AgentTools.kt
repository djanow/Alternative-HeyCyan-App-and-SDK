package com.custom.agent.tools

import android.app.ActivityManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.provider.CalendarContract
import com.custom.agent.core.AgentLogStore
import com.custom.agent.core.AgentNoteNaming
import com.custom.agent.core.AgentPrefs
import com.custom.agent.core.AgentToolExecutor
import com.custom.agent.core.ToolResult
import com.custom.agent.gesture.AgentFaceStore
import com.custom.agent.notifications.AgentNotificationCache
import com.custom.agent.storage.AgentModelStore
import com.custom.agent.storage.AgentRepository
import com.custom.agent.vision.AgentAutoOcr
import com.custom.agent.voice.AgentSpeaker
import com.fersaiyan.cyanbridge.devices.DeviceProfileStore
import com.fersaiyan.cyanbridge.glasses.GlassesAiPhotoCapture
import com.fersaiyan.cyanbridge.glasses.GlassesLinkState
import com.fersaiyan.cyanbridge.shared.glasses.GlassesConditionState
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.oudmon.ble.base.bluetooth.BleOperateManager
import java.io.File
import java.time.Instant
import java.util.TimeZone

/** The glasses tools. All work is local except the explicitly configured webhook and calendar. */
class AgentTools(
    private val context: Context,
    private val prefs: AgentPrefs,
    private val repository: AgentRepository,
    private val autoOcr: AgentAutoOcr,
    private val speaker: AgentSpeaker,
) : AgentToolExecutor {
    private val faceStore by lazy { AgentFaceStore(context) }
    override suspend fun execute(name: String, args: JsonObject): ToolResult = when (name) {
        "capture_photo" -> capturePhoto()
        "run_ocr" -> runOcr(args)
        "save_named_note" -> saveNote(args)
        "get_glasses_status" -> ToolResult(true, glassesStatus().toString())
        "speak_to_user" -> speakToUser(args)
        "list_calendar_events" -> listCalendarEvents(args)
        "create_calendar_event" -> createCalendarEvent(args)
        "read_notifications" -> readNotifications(args)
        "list_people" -> listPeople(args)
        "name_person" -> namePerson(args)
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




    private fun listPeople(args: JsonObject): ToolResult {
        val limit = argInt(args, "limit", 10).coerceIn(1, 50)
        val people = faceStore.list().sortedByDescending { it.lastSeenAt }.take(limit)
        return ToolResult(
            true,
            JsonObject().apply {
                addProperty("count", people.size)
                add("people", JsonArray().apply {
                    people.forEach { person ->
                        add(JsonObject().apply {
                            addProperty("face_id", person.id)
                            addProperty("name", person.label)
                            addProperty("summary", person.summary)
                            addProperty("encounters", person.encounters)
                            addProperty("last_seen_at", person.lastSeenAt)
                            addProperty("thumbnail", person.thumbnailPath)
                        })
                    }
                })
            }.toString(),
        )
    }

    private fun namePerson(args: JsonObject): ToolResult {
        val id = args.get("face_id")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val name = args.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        if (id.isBlank()) return ToolResult(false, "Paramètre face_id manquant")
        val updated = faceStore.name(id, name)
            ?: return ToolResult(false, "Personne introuvable : $id")
        return ToolResult(
            true,
            JsonObject().apply {
                addProperty("face_id", updated.id)
                addProperty("name", updated.label)
                addProperty("summary", updated.summary)
            }.toString(),
        )
    }

    private fun readNotifications(args: JsonObject): ToolResult {
        val limit = argInt(args, "limit", 10).coerceIn(1, 20)
        val entries = AgentNotificationCache.recent(limit)
        return ToolResult(
            true,
            JsonObject().apply {
                addProperty("count", entries.size)
                add("notifications", JsonArray().apply {
                    entries.forEach { entry ->
                        add(JsonObject().apply {
                            addProperty("app", entry.appName)
                            addProperty("package", entry.packageName)
                            addProperty("title", entry.title)
                            addProperty("text", entry.text)
                            addProperty("posted_at", entry.postedAt)
                        })
                    }
                })
            }.toString(),
        )
    }

    private fun listCalendarEvents(args: JsonObject): ToolResult {
        val days = argInt(args, "days", 7).coerceIn(1, 365)
        val limit = argInt(args, "limit", 20).coerceIn(1, 100)
        val now = System.currentTimeMillis()
        val end = now + days * 24L * 60L * 60L * 1000L
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DESCRIPTION,
        )
        val selection = "${CalendarContract.Events.DELETED}=0 AND ${CalendarContract.Events.DTSTART}>=? AND ${CalendarContract.Events.DTSTART}<=?"
        return runCatching {
            val events = JsonArray()
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                arrayOf(now.toString(), end.toString()),
                "${CalendarContract.Events.DTSTART} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext() && events.size() < limit) {
                    events.add(JsonObject().apply {
                        addProperty("id", cursor.getLong(0))
                        addProperty("title", cursor.getString(1).orEmpty())
                        addProperty("start_ms", cursor.getLong(2))
                        addProperty("end_ms", cursor.getLong(3))
                        addProperty("all_day", cursor.getInt(4) == 1)
                        addProperty("location", cursor.getString(5))
                        addProperty("description", cursor.getString(6)?.take(500))
                    })
                }
            }
            val result = JsonObject().apply {
                addProperty("now_ms", now)
                addProperty("days", days)
                add("events", events)
            }
            ToolResult(true, result.toString())
        }.getOrElse { error ->
            ToolResult(false, "Agenda inaccessible (permission calendrier ?) : ${error.message}")
        }
    }

    private fun createCalendarEvent(args: JsonObject): ToolResult {
        val title = args.get("title")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val startText = args.get("start")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        if (title.isBlank() || startText.isBlank()) return ToolResult(false, "Titre et date de début requis")
        val startMs = runCatching { Instant.parse(startText).toEpochMilli() }
            .getOrElse { return ToolResult(false, "Début ISO-8601 invalide : $startText") }
        val durationMinutes = argInt(args, "duration_minutes", 60).coerceIn(5, 24 * 60)
        val reminderMinutes = argInt(args, "reminder_minutes", 15).coerceIn(0, 7 * 24 * 60)
        val location = args.get("location")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
        val description = args.get("description")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
        return runCatching {
            val calendarId = writableCalendarId()
                ?: return ToolResult(false, "Aucun calendrier inscriptible n'est configuré sur le téléphone")
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, title.take(200))
                put(CalendarContract.Events.DTSTART, startMs)
                put(CalendarContract.Events.DTEND, startMs + durationMinutes * 60_000L)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(CalendarContract.Events.HAS_ALARM, if (reminderMinutes > 0) 1 else 0)
                if (!location.isNullOrBlank()) put(CalendarContract.Events.EVENT_LOCATION, location.take(300))
                if (!description.isNullOrBlank()) put(CalendarContract.Events.DESCRIPTION, description.take(2000))
            }
            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?: return ToolResult(false, "Création de l'événement refusée par le calendrier")
            val eventId = ContentUris.parseId(uri)
            if (reminderMinutes > 0) {
                context.contentResolver.insert(
                    CalendarContract.Reminders.CONTENT_URI,
                    ContentValues().apply {
                        put(CalendarContract.Reminders.EVENT_ID, eventId)
                        put(CalendarContract.Reminders.MINUTES, reminderMinutes)
                        put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                    },
                )
            }
            AgentLogStore.info("Agenda : événement '$title' créé id=$eventId")
            ToolResult(
                true,
                JsonObject().apply {
                    addProperty("event_id", eventId)
                    addProperty("title", title)
                    addProperty("start_ms", startMs)
                    addProperty("duration_minutes", durationMinutes)
                    addProperty("reminder_minutes", reminderMinutes)
                }.toString(),
            )
        }.getOrElse { error ->
            ToolResult(false, "Création de l'événement impossible (permission calendrier ?) : ${error.message}")
        }
    }

    private fun writableCalendarId(): Long? {
        val projection = arrayOf(CalendarContract.Calendars._ID)
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=? AND ${CalendarContract.Calendars.VISIBLE}=1"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        return context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            selection,
            args,
            "${CalendarContract.Calendars.IS_PRIMARY} DESC",
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
    }

    private fun argInt(args: JsonObject, name: String, default: Int): Int =
        args.get(name)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() } ?: default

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

}
