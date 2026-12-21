package com.custom.agent.storage

import com.custom.agent.core.AgentNoteNaming
import kotlinx.coroutines.flow.Flow

/** Room-backed history of named transcripts and OCR results. */
class AgentRepository(private val dao: AgentDao) {
    val notes: Flow<List<AgentNoteEntity>> = dao.notes()
    val ocr: Flow<List<AgentOcrEntity>> = dao.ocr()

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
        return dao.insertNote(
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
    }

    suspend fun saveVoiceTranscript(transcript: String, durationMs: Long?): Long {
        val named = AgentNoteNaming.forVoice(transcript)
        return dao.insertNote(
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
    }

    suspend fun saveOcr(imagePath: String, text: String, noteId: Long? = null): Long =
        dao.insertOcr(AgentOcrEntity(imagePath = imagePath, text = text, noteId = noteId))

    suspend fun linkOcrToNote(ocrId: Long, noteId: Long) = dao.linkOcrToNote(ocrId, noteId)

    suspend fun clearHistory() {
        dao.clearOcr()
        dao.clearNotes()
    }
}
