package com.custom.agent.voice

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.custom.agent.core.AgentLogStore

/**
 * Experimental hand-off of general questions to the installed Gemini/Google app.
 *
 * Android exposes no supported "send text to Gemini" API. These intents are accepted by some
 * Gemini app versions; when none resolves, the caller must fall back to the PC backend.
 */
object GeminiAppHandoff {
    private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
    private const val GEMINI_APP = "com.google.android.apps.bard"

    private val LOCAL_COMMAND_HINTS = listOf(
        "photo", "capture", "ocr", "lis ", "lire", "texte", "note", "enregistre", "sauvegarde",
        "journal", "dicte", "lunettes", "batterie", "statut", "webhook", "agenda", "rendez-vous",
        "rappel", "mémoire", "souvenir", "scene", "scène", "geste", "visage", "brief", "résume",
        "résumé", "arrête", "coupe", "active", "désactive", "ouvre", "lance", "alarme", "minuteur",
    )

    /** Commands that need a local tool stay on the agent; the rest are general questions. */
    fun isGeneralQuestion(text: String): Boolean {
        val clean = text.trim().lowercase()
        if (clean.isBlank()) return false
        return LOCAL_COMMAND_HINTS.none { clean.contains(it) }
    }

    fun open(context: Context, query: String): Boolean {
        if (query.isBlank()) return false
        val encoded = Uri.encode(query)
        val attempts = listOf(
            Intent("com.google.android.googlequicksearchbox.TEXT_ASSIST").apply {
                setPackage(GOOGLE_APP)
                putExtra(Intent.EXTRA_TEXT, query)
            },
            Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/app?q=$encoded")).apply {
                setPackage(GOOGLE_APP)
            },
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, query)
                setPackage(GEMINI_APP)
            },
            Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/app?q=$encoded")).apply {
                setPackage(GEMINI_APP)
            },
        )
        for (attempt in attempts) {
            attempt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (attempt.resolveActivity(context.packageManager) == null) continue
            try {
                context.startActivity(attempt)
                AgentLogStore.info("Question envoyée à l'app Gemini")
                return true
            } catch (error: Throwable) {
                AgentLogStore.warn("Ouverture de Gemini impossible : ${error.message}")
            }
        }
        return false
    }
}
