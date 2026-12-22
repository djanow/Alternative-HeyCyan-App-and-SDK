package com.custom.agent.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import com.custom.agent.core.AgentLogStore
import com.fersaiyan.cyanbridge.ai.questions.AssistantSpeaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Thin facade over CyanBridge's existing TTS stack, which already owns the glasses' audio
 * session and Bluetooth routing. The agent does not open a second audio route.
 */
class AgentSpeaker(context: Context) {
    private val speaker = AssistantSpeaker(context.applicationContext)

    suspend fun speak(text: String, languageTag: String = "fr"): Boolean {
        if (text.isBlank()) return true
        val effectiveLanguage = languageTag.trim().takeIf { it.startsWith("fr", ignoreCase = true) } ?: "fr"
        val started = withContext(Dispatchers.Main) { runCatching { speaker.awaitStarted(4_000) }.getOrDefault(false) }
        if (!started) {
            AgentLogStore.warn("TTS indisponible")
            return false
        }
        withContext(Dispatchers.Main) { runCatching { speaker.preferAgentVoice(effectiveLanguage) } }
        val spoken = withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine { continuation ->
                val accepted = runCatching {
                    speaker.speak(
                        text = text.take(700),
                        languageTag = effectiveLanguage,
                        utteranceId = "custom_agent_${System.currentTimeMillis()}",
                        streamType = null,
                        onDone = { if (continuation.isActive) continuation.resume(true) },
                        queueMode = TextToSpeech.QUEUE_FLUSH,
                    )
                }.isSuccess
                if (!accepted && continuation.isActive) continuation.resume(false)
            }
        } ?: false
        if (!spoken) AgentLogStore.warn("Lecture TTS non confirmée")
        return spoken
    }

    fun shutdown() {
        runCatching { speaker.shutdown() }
    }
}
