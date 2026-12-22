package com.custom.agent.voice

import android.content.Context
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import com.custom.agent.core.AgentLogStore
import com.fersaiyan.cyanbridge.ai.questions.AssistantSpeaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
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
        withContext(Dispatchers.Main) {
            runCatching { speaker.preferAgentVoice(effectiveLanguage) }
            // Same route as CyanBridge's spoken questions: voice-call stream + playback
            // session, so the glasses' HFP/A2DP path actually plays the agent's answer.
            runCatching { speaker.configureForVoiceCommunication("agent") }
            runCatching { speaker.answerPlayback(true) }
        }
        val spoken = withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine { continuation ->
                val finished = AtomicBoolean(false)
                fun finish(ok: Boolean) {
                    if (!finished.compareAndSet(false, true)) return
                    runCatching { speaker.answerPlayback(false) }
                    if (continuation.isActive) continuation.resume(ok)
                }
                val accepted = runCatching {
                    speaker.speak(
                        text = text.take(700),
                        languageTag = effectiveLanguage,
                        utteranceId = "custom_agent_${System.currentTimeMillis()}",
                        streamType = AudioManager.STREAM_VOICE_CALL,
                        onDone = { finish(true) },
                        queueMode = TextToSpeech.QUEUE_FLUSH,
                    )
                }.isSuccess
                if (!accepted) finish(false)
            }
        } ?: false
        if (!spoken) AgentLogStore.warn("Lecture TTS non confirmée")
        return spoken
    }

    fun shutdown() {
        runCatching { speaker.shutdown() }
    }
}
