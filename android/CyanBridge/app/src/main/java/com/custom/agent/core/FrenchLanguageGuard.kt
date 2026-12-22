package com.custom.agent.core

/** Cheap language check used before speaking: the assistant must never drift to English. */
object FrenchLanguageGuard {
    private val english = setOf(
        "the", "and", "you", "your", "is", "are", "this", "that", "with", "for", "have", "has",
        "can", "will", "would", "should", "not", "but", "from", "what", "how", "when", "where",
        "who", "please", "sorry", "it's", "i'm", "let's", "there", "here", "about",
    )
    private val french = setOf(
        "le", "la", "les", "un", "une", "des", "de", "du", "et", "est", "sont", "ce", "cette",
        "pour", "avec", "dans", "pas", "que", "qui", "quoi", "comment", "pourquoi", "je", "tu",
        "il", "elle", "nous", "vous", "ils", "elles", "bonjour", "merci", "voici", "voilà",
        "peux", "veux", "fais", "suis", "c'est", "j'ai", "à", "au", "aux",
    )

    fun looksEnglish(text: String): Boolean {
        val words = Regex("[A-Za-zÀ-ÿ']+").findAll(text.lowercase()).map { it.value }.toList()
        if (words.size < 4) return false
        val englishCount = words.count { it in english }
        val frenchCount = words.count { it in french }
        return englishCount >= 2 && englishCount > frenchCount
    }
}
