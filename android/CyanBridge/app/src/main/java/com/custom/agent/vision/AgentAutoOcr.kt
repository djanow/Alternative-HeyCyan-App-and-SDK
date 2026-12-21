package com.custom.agent.vision

import android.content.Context
import com.custom.agent.core.AgentLogStore
import com.custom.agent.core.AgentNoteNaming
import com.custom.agent.core.AgentPrefs
import com.custom.agent.storage.AgentModelStore
import com.custom.agent.storage.AgentRepository
import java.io.File

data class AgentOcrOutcome(
    val imagePath: String,
    val text: String,
    val ocrId: Long,
    val noteId: Long?,
)

/** OCR + optional named-note creation for a photo taken by the agent. */
class AgentAutoOcr(
    private val context: Context,
    private val prefs: AgentPrefs,
    private val repository: AgentRepository,
    private val ocr: AgentOcrEngine,
) {
    suspend fun process(
        image: File,
        source: String,
        copyToAgentStorage: Boolean,
        saveNamedNote: Boolean = prefs.autoOcrEnabled.value,
    ): AgentOcrOutcome {
        require(image.isFile) { "Image introuvable : ${image.absolutePath}" }
        val stored = if (copyToAgentStorage) copyToAgentStorage(image) else image
        AgentLogStore.info("OCR sur ${stored.name}")
        val text = ocr.recognizeFile(stored)
        val ocrId = repository.saveOcr(stored.absolutePath, text)
        var noteId: Long? = null
        if (saveNamedNote && text.isNotBlank()) {
            val named = AgentNoteNaming.forOcr(text)
            noteId = repository.saveNamedNote(
                title = named.title,
                content = text,
                tags = named.tags,
                source = source,
                type = "OCR",
                imagePath = stored.absolutePath,
            )
            repository.linkOcrToNote(ocrId, noteId)
        }
        AgentLogStore.info("OCR terminé (${text.length} caractères, note=${noteId ?: "aucune"})")
        return AgentOcrOutcome(stored.absolutePath, text, ocrId, noteId)
    }

    private fun copyToAgentStorage(image: File): File {
        val dir = AgentModelStore.photoDirectory(context).canonicalFile
        if (image.canonicalFile.parentFile?.path == dir.path) return image
        val target = File(dir, "auto_${System.currentTimeMillis()}_${image.name}")
        image.inputStream().use { input -> target.outputStream().use { input.copyTo(it, 256 * 1024) } }
        return target
    }
}
