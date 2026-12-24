package com.custom.agent.storage

import com.custom.agent.backend.EditBackendClient
import com.custom.agent.core.AgentNoteNaming
import kotlinx.coroutines.flow.Flow

/** Room-backed history of named transcripts and OCR results. */
class AgentRepository(
    private val dao: AgentDao,
    private val backend: EditBackendClient? = null,
) {
    val notes: Flow<List<AgentNoteEntity>> = dao.notes()
    val ocr: Flow<List<AgentOcrEntity>> = dao.ocr()
    val chat: Flow<List<AgentChatEntity>> = dao.recentChat(100)

    suspend fun addChat(role: String, text: String) {
        if (text.isBlank()) return
        dao.insertChat(AgentChatEntity(role = role, text = text.trim()))
    }

    suspend fun clearChat() = dao.clearChat()

    suspend fun saveNamedNote(
        title: String?,
        content: String,
        tags: String?,
        source: String,
        type: String? = null,
        imagePath: String? = null,
        durationMs: Long? = null,
    ): Long {
        val named = AgentNoteNaming.forNote(title, content, tags)
        val id = dao.insertNote(
            AgentNoteEntity(
                title = named.title,
                content = content.trim(),
                summary = named.summary,
                type = type ?: named.type,
                tags = tags?.trim().orEmpty().ifBlank { named.tags },
                source = source,
                imagePath = imagePath,
                durationMs = durationMs,
            )
        )
        backend?.enqueueUpsert(
            text = content.trim(),
            kind = (type ?: named.type).lowercase(),
            source = source,
            clientId = "phone-note-$id",
            metadata = mapOf("title" to named.title, "tags" to named.tags, "imagePath" to imagePath),
        )
        return id
    }

    suspend fun saveVoiceTranscript(transcript: String, durationMs: Long?): Long {
        val named = AgentNoteNaming.forVoice(transcript)
        val id = dao.insertNote(
            AgentNoteEntity(
                title = named.title,
                content = transcript.trim(),
                summary = named.summary,
                type = named.type,
                tags = named.tags,
                source = "voix",
                durationMs = durationMs,
            )
        )
        backend?.enqueueUpsert(
            text = transcript.trim(),
            kind = if (named.type == "OCR") "ocr" else "voice",
            source = "voix",
            clientId = "phone-note-$id",
            metadata = mapOf("title" to named.title, "tags" to named.tags, "durationMs" to durationMs),
        )
        return id
    }

    suspend fun saveJournalTranscript(transcript: String, durationMs: Long?): Long {
        val id = dao.insertNote(
            AgentNoteEntity(
                title = "Journal ${AgentNoteNaming.forVoice(transcript).title}",
                content = transcript.trim(),
                summary = AgentNoteNaming.forVoice(transcript).summary,
                type = "JOURNAL",
                tags = "journal,voix,auto",
                source = "journal",
                durationMs = durationMs,
            )
        )
        backend?.enqueueUpsert(
            text = transcript.trim(),
            kind = "journal",
            source = "journal",
            clientId = "phone-journal-$id",
            metadata = mapOf("durationMs" to durationMs),
        )
        return id
    }

    suspend fun saveSceneMemory(description: String, imagePath: String): Long {
        val named = AgentNoteNaming.forNote(null, description, "scene,vision,auto")
        val id = dao.insertNote(
            AgentNoteEntity(
                title = named.title,
                content = description.trim(),
                summary = named.summary,
                type = "SCENE",
                tags = "scene,vision,auto",
                source = "vision",
                imagePath = imagePath,
            )
        )
        backend?.enqueueUpsert(
            text = description.trim(),
            kind = "scene",
            source = "vision",
            clientId = "phone-scene-$id",
            metadata = mapOf("imagePath" to imagePath, "title" to named.title),
        )
        return id
    }

    suspend fun recentNotes(limit: Int = 5): List<AgentNoteEntity> = dao.recentNotes(limit.coerceIn(1, 20))

    suspend fun syncMemoryCache(limit: Int = 500): Int {
        val items = backend?.exportMemories(0.0, limit).orEmpty()
        val entities = items.mapNotNull { item ->
            val id = item.get("id")?.takeIf { it.isJsonPrimitive }?.asString ?: return@mapNotNull null
            val text = item.get("text")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            if (text.isBlank()) return@mapNotNull null
            AgentMemoryEntity(
                id = id,
                text = text,
                kind = item.get("kind")?.takeIf { it.isJsonPrimitive }?.asString,
                source = item.get("source")?.takeIf { it.isJsonPrimitive }?.asString,
                updatedAt = ((item.get("updated_at")?.takeIf { it.isJsonPrimitive }?.asDouble ?: 0.0) * 1000).toLong(),
                createdAt = ((item.get("created_at")?.takeIf { it.isJsonPrimitive }?.asDouble ?: 0.0) * 1000).toLong(),
                metadataJson = item.get("metadata")?.toString(),
            )
        }
        if (entities.isNotEmpty()) dao.insertMemories(entities)
        return entities.size
    }

    suspend fun searchCachedMemories(query: String, limit: Int = 4): List<String> {
        if (query.isBlank()) return emptyList()
        return dao.searchMemories(query.trim().take(200), limit.coerceIn(1, 10)).map { it.text }
    }

    suspend fun memoryCacheCount(): Int = dao.memoryCount()

    suspend fun saveBrief(text: String, date: String): Long {
        val id = dao.insertNote(
            AgentNoteEntity(
                title = "Brief du $date",
                content = text.trim(),
                summary = text.trim().take(180),
                type = "BRIEF",
                tags = "brief,quotidien,auto",
                source = "agent",
            )
        )
        backend?.enqueueUpsert(
            text = text.trim(),
            kind = "brief",
            source = "agent",
            clientId = "phone-brief-$id",
            metadata = mapOf("date" to date),
        )
        return id
    }

    suspend fun journalText(since: Long, until: Long): String =
        dao.journalBetween(since, until).joinToString("\n") { it.content.trim() }.trim()

    suspend fun saveJournalSummary(summary: String, date: String): Long {
        val id = dao.insertNote(
            AgentNoteEntity(
                title = "Résumé du $date",
                content = summary.trim(),
                summary = summary.trim().take(180),
                type = "JOURNAL_SUMMARY",
                tags = "journal,resume,auto",
                source = "pc",
            )
        )
        backend?.enqueueUpsert(
            text = summary.trim(),
            kind = "journal_summary",
            source = "pc",
            clientId = "phone-journal-summary-$id",
            metadata = mapOf("date" to date),
        )
        return id
    }

    suspend fun saveOcr(imagePath: String, text: String, noteId: Long? = null): Long {
        val id = dao.insertOcr(AgentOcrEntity(imagePath = imagePath, text = text, noteId = noteId))
        if (text.isNotBlank()) {
            backend?.enqueueUpsert(
                text = text,
                kind = "ocr",
                source = "OCR",
                clientId = "phone-ocr-$id",
                metadata = mapOf("imagePath" to imagePath, "noteId" to noteId),
            )
        }
        return id
    }

    suspend fun linkOcrToNote(ocrId: Long, noteId: Long) = dao.linkOcrToNote(ocrId, noteId)

    suspend fun clearHistory() {
        dao.clearOcr()
        dao.clearNotes()
    }
}
