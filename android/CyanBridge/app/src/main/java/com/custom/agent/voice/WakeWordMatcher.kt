package com.custom.agent.voice

import java.util.Locale

/**
 * Wake-phrase matching. The phrase must be heard as a whole: matching the distinctive word alone
 * made ordinary French speech ("et dit", "édit") start commands without the wake word.
 */
object WakeWordMatcher {
    private val PREFIXES = listOf("hey", "et", "he", "ok")

    fun normalize(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace('à', 'a').replace('â', 'a').replace('ä', 'a')
        .replace('é', 'e').replace('è', 'e').replace('ê', 'e').replace('ë', 'e')
        .replace('î', 'i').replace('ï', 'i')
        .replace('ô', 'o').replace('ö', 'o')
        .replace('ù', 'u').replace('û', 'u').replace('ü', 'u')
        .replace('ç', 'c')
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun variants(wakePhrase: String): List<String> {
        val phrase = normalize(wakePhrase)
        if (phrase.isBlank()) return emptyList()
        val words = phrase.split(' ')
        val variants = linkedSetOf(phrase)
        if (words.size >= 2 && words.first() in PREFIXES) {
            val tail = words.drop(1).joinToString(" ")
            PREFIXES.forEach { prefix -> variants += "$prefix $tail" }
        }
        return variants.toList()
    }

    fun matches(heard: String, wakePhrase: String): Boolean {
        val text = normalize(heard)
        if (text.isBlank()) return false
        return variants(wakePhrase).any { candidate -> candidate.isNotBlank() && text.contains(candidate) }
    }
}
