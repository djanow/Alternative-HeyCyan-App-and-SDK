package com.custom.agent.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import com.custom.agent.core.AgentLogStore
import com.custom.agent.storage.AgentModelStore
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.util.Locale

/**
 * Continuous offline wake-word detector (Vosk, grammar-restricted) followed by a full-vocabulary
 * command recognizer. The audio thread owns every native Vosk object; callbacks are invoked from
 * that thread and must not block.
 */
class AgentVoiceEngine(
    private val context: Context,
    private val wakePhrase: () -> String,
    private val skipMediaPlayback: () -> Boolean = { false },
    private val listener: Listener,
) {
    interface Listener {
        fun onWake()
        fun onCommand(text: String, durationMs: Long)
        /** A wake-word command heard while the day journal is running. */
        fun onWakeCommand(text: String, durationMs: Long) = onCommand(text, durationMs)
        /** Full command audio for PC Whisper; default keeps the offline Vosk text. */
        fun onCommandAudio(text: String, pcm: ShortArray, durationMs: Long, wakeCommand: Boolean) {
            if (wakeCommand) onWakeCommand(text, durationMs) else onCommand(text, durationMs)
        }
        fun onError(error: Throwable)
    }

    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var dictateRequested = false
    @Volatile private var journaling = false
    @Volatile private var record: AudioRecord? = null
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "custom-agent-voice").also { it.start() }
    }

    /** True while the detector thread is alive. */
    fun isRunning(): Boolean = running

    /** Pauses recognition while the answer is read aloud, so TTS never re-triggers the wake word. */
    fun setPaused(value: Boolean) {
        paused = value
    }

    /** Captures the next phrase as a note, without waiting for the wake word. */
    fun dictateNext() {
        dictateRequested = true
        paused = false
    }

    /** Continuous day journal: every detected phrase becomes a transcript chunk. */
    fun startJournaling() {
        journaling = true
        paused = false
    }

    fun stopJournaling() {
        journaling = false
    }

    fun stop() {
        running = false
        paused = false
        dictateRequested = false
        journaling = false
        runCatching { record?.stop() }
        runCatching { thread?.join(3_000) }
        thread = null
    }

    private fun loop() {
        var model: Model? = null
        var wake: Recognizer? = null
        var command: Recognizer? = null
        var route: AutoCloseable? = null
        var audioRecord: AudioRecord? = null
        var state = State.WAKE
        var commandStartedAt = 0L
        var lastSpeechAt = 0L
        var commandSpeechFrames = 0
        var journalUtterance = false
        var wakeInCommand = false
        val preRoll = ArrayDeque<ShortArray>()
        val commandPcm = ArrayDeque<ShortArray>()
        try {
            val modelDir = AgentModelStore.ensureVoskModel(context)
            model = Model(modelDir.absolutePath)
            wake = Recognizer(model, SAMPLE_RATE.toFloat(), wakeGrammar())
            val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                CHANNEL,
                ENCODING,
                maxOf(minBuffer, FRAME_SAMPLES * 2 * 4),
            )
            check(audioRecord.state == AudioRecord.STATE_INITIALIZED) { "Microphone indisponible" }
            record = audioRecord
            route = AgentAudioRoute.prepareCapture(context)
            audioRecord.startRecording()
            AgentLogStore.info("Écoute hors-ligne démarrée (mot-clé : ${wakePhrase()})")
            val vad = VoiceActivityDetector()
            val buffer = ShortArray(FRAME_SAMPLES)
            while (running) {
                val read = audioRecord.read(buffer, 0, FRAME_SAMPLES)
                if (read <= 0) continue
                if (paused) {
                    preRoll.clear()
                    wake?.reset()
                    continue
                }
                val now = SystemClock.elapsedRealtime()
                val speech = vad.isSpeech(buffer, read)
                when (state) {
                    State.WAKE -> {
                        if (speech && (dictateRequested || journaling)) {
                            val isJournal = journaling && !dictateRequested
                            if (isJournal && skipMediaPlayback()) {
                                preRoll.clear()
                            } else {
                            dictateRequested = false
                            AgentLogStore.info(if (isJournal) "Journal : phrase en cours" else "Dictée de note démarrée")
                            listener.onWake()
                            command?.close()
                            val frames = preRoll.toList() + buffer.copyOf(read)
                            preRoll.clear()
                            journalUtterance = isJournal
                            wakeInCommand = false
                            if (isJournal) {
                                // En mode journal, le reconnaisseur de mot-clé écoute aussi la phrase
                                // pour détecter un ordre adressé à l'assistant au milieu du journal.
                                val currentWake = wake
                                frames.forEach { frame -> currentWake?.acceptWaveForm(frame, frame.size) }
                                val heard = "${textOf(currentWake?.partialResult)} ${textOf(currentWake?.result)}"
                                if (isWakeWord(heard)) wakeInCommand = true
                            }
                            val dictation = Recognizer(model, SAMPLE_RATE.toFloat())
                            command = dictation
                            commandPcm.clear()
                            frames.forEach { frame ->
                                dictation.acceptWaveForm(frame, frame.size)
                                if (commandPcm.size < MAX_COMMAND_PCM_FRAMES) commandPcm.addLast(frame.copyOf())
                            }
                            state = State.COMMAND
                            commandStartedAt = now
                            lastSpeechAt = now
                            commandSpeechFrames = 1
                            }
                        } else if (speech) {
                            val currentWake = wake ?: break
                            while (preRoll.isNotEmpty()) {
                                val frame = preRoll.removeFirst()
                                currentWake.acceptWaveForm(frame, frame.size)
                            }
                            currentWake.acceptWaveForm(buffer, read)
                            val heard = "${textOf(currentWake.partialResult)} ${textOf(currentWake.result)}"
                            if (isWakeWord(heard)) {
                                AgentLogStore.info("Mot-clé détecté : $heard")
                                listener.onWake()
                                currentWake.reset()
                                command?.close()
                                command = Recognizer(model, SAMPLE_RATE.toFloat())
                                commandPcm.clear()
                                journalUtterance = false
                                wakeInCommand = false
                                state = State.COMMAND
                                commandStartedAt = now
                                lastSpeechAt = now
                                commandSpeechFrames = 1
                            }
                        } else {
                            if (preRoll.size >= PRE_ROLL_FRAMES) preRoll.removeFirst()
                            preRoll.addLast(buffer.copyOf(read))
                        }
                    }
                    State.COMMAND -> {
                        val activeCommand = command ?: continue
                        activeCommand.acceptWaveForm(buffer, read)
                        if (commandPcm.size < MAX_COMMAND_PCM_FRAMES) commandPcm.addLast(buffer.copyOf(read))
                        if (journalUtterance) {
                            wake?.acceptWaveForm(buffer, read)
                            val heard = "${textOf(wake?.partialResult)} ${textOf(wake?.result)}"
                            if (isWakeWord(heard)) wakeInCommand = true
                        }
                        if (speech) {
                            lastSpeechAt = now
                            commandSpeechFrames++
                        }
                        val silence = now - lastSpeechAt
                        val tooLong = now - commandStartedAt > MAX_COMMAND_MS
                        val finished = (silence > END_SILENCE_MS && commandSpeechFrames > 4) || tooLong
                        if (finished) {
                            val finalText = textOf(activeCommand.finalResult)
                            command?.close()
                            command = null
                            state = State.WAKE
                            preRoll.clear()
                            val cleaned = cleanCommand(finalText)
                            val pcmFrames = commandPcm.toList()
                            commandPcm.clear()
                            val audio = if (pcmFrames.isEmpty()) {
                                null
                            } else {
                                ShortArray(pcmFrames.sumOf { it.size }).also { output ->
                                    var offset = 0
                                    pcmFrames.forEach { frame ->
                                        frame.copyInto(output, offset)
                                        offset += frame.size
                                    }
                                }
                            }
                            if (audio != null) {
                                listener.onCommandAudio(
                                    cleaned,
                                    audio,
                                    now - commandStartedAt,
                                    journalUtterance && wakeInCommand,
                                )
                            } else if (cleaned.isNotBlank()) {
                                if (journalUtterance && wakeInCommand) {
                                    listener.onWakeCommand(cleaned, now - commandStartedAt)
                                } else {
                                    listener.onCommand(cleaned, now - commandStartedAt)
                                }
                            }
                            journalUtterance = false
                            wakeInCommand = false
                            wake?.reset()
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            // Normal shutdown.
        } catch (error: Throwable) {
            if (running) {
                AgentLogStore.error("Moteur vocal en échec", error)
                listener.onError(error)
            }
        } finally {
            runCatching { command?.close() }
            runCatching { wake?.close() }
            runCatching { audioRecord?.stop() }
            runCatching { audioRecord?.release() }
            record = null
            runCatching { route?.close() }
            runCatching { model?.close() }
            running = false
        }
    }

    private fun wakeGrammar(): String {
        val variants = WakeWordMatcher.variants(wakePhrase())
            .map { WakeWordMatcher.normalize(it) }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf("ok edit", "hey edit") }
        return JSONArray().apply {
            variants.forEach { put(it) }
            put("[unk]")
        }.toString()
    }

    private fun isWakeWord(text: String): Boolean = WakeWordMatcher.matches(text, wakePhrase())

    private fun cleanCommand(text: String): String {
        var cleaned = text.trim()
        val phrase = wakePhrase().trim()
        if (phrase.isNotBlank()) {
            val regex = Regex("^" + Regex.escape(phrase).replace("\\ ", "\\s+") + "[\\s,.;:!?]*", RegexOption.IGNORE_CASE)
            cleaned = regex.replace(cleaned, "")
        }
        val normalized = cleaned.lowercase(Locale.ROOT)
        val leading = listOf(
            "et cyan", "hey cyan", "ok cyan", "cyan bridge", "cyan", "bridge", "assistant",
            "hey édit", "hey edit", "et dit", "hé dit", "édit", "edit",
        )
        for (prefix in leading) {
            if (normalized.startsWith(prefix)) {
                cleaned = cleaned.substring(prefix.length).trimStart(' ', ',', '.', ';', ':', '!', '?')
                break
            }
        }
        return cleaned.trim()
    }

    private fun textOf(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return runCatching {
            val obj = JSONObject(json)
            obj.optString("partial").ifBlank { obj.optString("text") }
        }.getOrDefault("")
    }

    private enum class State { WAKE, COMMAND }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        const val FRAME_SAMPLES = 640
        const val PRE_ROLL_FRAMES = 8
        const val END_SILENCE_MS = 1_200L
        const val MAX_COMMAND_MS = 15_000L
        const val MAX_COMMAND_PCM_FRAMES = 400
        val STOP_WORDS = setOf("hey", "ok", "okay", "the", "and", "les", "des", "une", "pour")
    }
}
