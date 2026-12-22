package com.custom.agent.core

import com.custom.agent.storage.AgentRepository
import com.custom.agent.vision.AgentVlmManager
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** Morning brief built from today's agenda, notifications and recent memories. */
class AgentDailyBrief(
    private val registry: AgentToolRegistry,
    private val vlm: AgentVlmManager,
    private val repository: AgentRepository,
    private val prefs: AgentPrefs,
) {
    private data class BriefData(
        val date: String,
        val events: List<String>,
        val notifications: List<String>,
        val notes: List<String>,
    )

    suspend fun generate(): String {
        val data = collect()
        val prompt = buildPrompt(data)
        val generated = if (vlm.available()) {
            runCatching {
                vlm.complete(
                    prompt = prompt,
                    systemPrompt = "Tu es Édit. Tu prépares le brief du jour de Jean-Marc, en français, en 5 à 8 phrases courtes, chaleureuses, avec au maximum un clin d'œil à Astérix. Tu ne inventes rien. Tu termines par une priorité concrète.",
                    maxTokens = 600,
                )
            }.getOrNull()?.trim()
        } else {
            null
        }
        var text = generated?.takeIf { it.isNotBlank() } ?: fallback(data)
        if (FrenchLanguageGuard.looksEnglish(text)) {
            val translated = if (vlm.available()) {
                runCatching {
                    vlm.complete(
                        prompt = "Réécris ce brief entièrement en français, sans changer les faits :\n\n$text",
                        systemPrompt = "Tu es un traducteur. Tu réponds uniquement en français.",
                        maxTokens = 600,
                    )
                }.getOrNull()?.trim()
            } else {
                null
            }
            if (!translated.isNullOrBlank()) text = translated
        }
        repository.saveBrief(text, data.date)
        return text
    }

    private suspend fun collect(): BriefData {
        val date = LocalDate.now().toString()
        val events = mutableListOf<String>()
        runCatching {
            val result = registry.execute(
                "list_calendar_events",
                JsonObject().apply {
                    addProperty("days", 1)
                    addProperty("limit", 20)
                },
            )
            if (result.ok) {
                val array = JsonParser.parseString(result.payload).asJsonObject.getAsJsonArray("events")
                array.forEach { element ->
                    val obj = element.asJsonObject
                    val title = obj.get("title")?.asString?.takeIf { it.isNotBlank() } ?: "(sans titre)"
                    val allDay = obj.get("all_day")?.asBoolean == true
                    val time = if (allDay) {
                        "toute la journée"
                    } else {
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(obj.get("start_ms")?.asLong ?: 0L))
                    }
                    events += "$time — $title"
                }
            }
        }
        val notifications = mutableListOf<String>()
        runCatching {
            val result = registry.execute(
                "read_notifications",
                JsonObject().apply { addProperty("limit", 8) },
            )
            if (result.ok) {
                val array = JsonParser.parseString(result.payload).asJsonObject.getAsJsonArray("notifications")
                array.forEach { element ->
                    val obj = element.asJsonObject
                    val app = obj.get("app")?.asString.orEmpty()
                    val title = obj.get("title")?.asString.orEmpty()
                    val text = obj.get("text")?.asString.orEmpty()
                    notifications += listOf(app, title, text).filter { it.isNotBlank() }.joinToString(" : ").take(220)
                }
            }
        }
        val notes = repository.recentNotes(5).map { note ->
            "${note.title} (${note.type}) — ${note.content.take(180).replace('\n', ' ')}"
        }
        return BriefData(date, events, notifications, notes)
    }

    private fun buildPrompt(data: BriefData): String = buildString {
        appendLine("Date : ${data.date}")
        appendLine("Agenda du jour :")
        if (data.events.isEmpty()) appendLine("- aucun rendez-vous lisible (ou permission agenda absente)")
        else data.events.take(12).forEach { appendLine("- $it") }
        appendLine("Notifications récentes :")
        if (data.notifications.isEmpty()) appendLine("- aucune notification lisible")
        else data.notifications.take(8).forEach { appendLine("- $it") }
        appendLine("Derniers souvenirs :")
        if (data.notes.isEmpty()) appendLine("- aucun souvenir récent")
        else data.notes.take(5).forEach { appendLine("- $it") }
    }

    private fun fallback(data: BriefData): String = buildString {
        appendLine("Brief du ${data.date}")
        if (data.events.isEmpty()) {
            appendLine("Agenda : rien de lisible aujourd'hui (ou accès au calendrier non autorisé).")
        } else {
            appendLine("Agenda :")
            data.events.take(6).forEach { appendLine("- $it") }
        }
        if (data.notifications.isNotEmpty()) {
            appendLine("Notifications à retenir :")
            data.notifications.take(3).forEach { appendLine("- $it") }
        }
        if (data.notes.isNotEmpty()) {
            appendLine("Souvenirs récents :")
            data.notes.take(3).forEach { appendLine("- $it") }
        }
        appendLine("Priorité du jour : choisis la première chose utile et un petit coup de potion magique pour le reste.")
    }
}
