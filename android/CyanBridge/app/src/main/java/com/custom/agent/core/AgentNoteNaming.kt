package com.custom.agent.core

import java.util.Locale

data class NamedNote(
    val title: String,
    val type: String,
    val tags: String,
    val summary: String,
)

/**
 * Local, deterministic naming for transcripts and OCR results. The small model must not be
 * required for a note to be readable later, so this runs in a few microseconds.
 */
object AgentNoteNaming {
    private val taskWords = listOf("tache", "tâche", "todo", "rappel", "n'oublie", "dois ")
    private val ideaWords = listOf("idee", "idée", "imagine", "et si", "concept")
    private val stopWords = setOf("le", "la", "les", "un", "une", "des", "de", "du", "et", "à", "a", "the", "and")

    fun forOcr(text: String): NamedNote {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        val title = titleFrom(clean, fallback = "OCR")
        return NamedNote(
            title = title,
            type = "OCR",
            tags = "ocr,auto",
            summary = summaryFrom(clean),
        )
    }

    fun forVoice(content: String): NamedNote {
        val clean = content.replace(Regex("\\s+"), " ").trim()
        return NamedNote(
            title = titleFrom(clean, fallback = "Note vocale"),
            type = detectType(clean, ""),
            tags = tagsFor(detectType(clean, ""), "voix,auto"),
            summary = summaryFrom(clean),
        )
    }

    fun forNote(title: String?, content: String, tags: String?): NamedNote {
        val clean = content.replace(Regex("\\s+"), " ").trim()
        val resolvedTitle = title?.trim().orEmpty().ifBlank { titleFrom(clean, fallback = "Note") }
        val resolvedTags = tags?.trim().orEmpty().ifBlank { tagsFor(detectType(clean, resolvedTitle), "manuel") }
        return NamedNote(
            title = resolvedTitle.take(64),
            type = detectType(clean, resolvedTitle),
            tags = resolvedTags,
            summary = summaryFrom(clean),
        )
    }

    fun detectType(content: String, title: String): String {
        val haystack = "${title.lowercase(Locale.ROOT)} ${content.lowercase(Locale.ROOT)}"
        return when {
            haystack.contains("ocr") -> "OCR"
            taskWords.any { haystack.contains(it) } -> "TACHE"
            ideaWords.any { haystack.contains(it) } -> "IDEE"
            else -> "NOTE"
        }
    }

    private fun tagsFor(type: String, fallback: String): String = when (type) {
        "OCR" -> "ocr,auto"
        "TACHE" -> "tache,auto"
        "IDEE" -> "idee,auto"
        else -> fallback
    }

    private fun titleFrom(content: String, fallback: String): String {
        if (content.isBlank()) return fallback
        val words = content.split(Regex("\\s+")).filter { it.isNotBlank() }
        val picked = mutableListOf<String>()
        for (word in words) {
            if (picked.size >= 7) break
            picked += word.trim('"', '\'', ',', '.', ';', ':', '!', '?', '(', ')')
        }
        val joined = picked.filter { it.isNotBlank() }.joinToString(" ").ifBlank { fallback }
        return if (joined.length <= 52) joined else joined.take(49).trimEnd() + "…"
    }

    private fun summaryFrom(content: String): String {
        val clean = content.replace(Regex("\\s+"), " ").trim()
        if (clean.length <= 180) return clean
        return clean.take(177).trimEnd() + "…"
    }
}
