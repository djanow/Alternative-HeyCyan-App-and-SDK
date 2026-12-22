package com.custom.agent.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.custom.agent.core.AgentLogStore
import com.custom.agent.storage.AgentModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/** Records a short spoken phrase and transcribes it with the bundled Vosk model. */
object AgentWakeWordEnroller {
    private const val SAMPLE_RATE = 16_000

    suspend fun recordAndTranscribe(context: Context, durationMs: Long = 2_500L): String = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            error("Permission microphone requise")
        }
        val modelDir = AgentModelStore.ensureVoskModel(context)
        var model: Model? = null
        var recognizer: Recognizer? = null
        var record: AudioRecord? = null
        try {
            AgentLogStore.info("Enregistrement du wake word (${durationMs} ms)…")
            model = Model(modelDir.absolutePath)
            recognizer = Recognizer(model, SAMPLE_RATE.toFloat())
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, 640 * 2 * 4),
            )
            check(record.state == AudioRecord.STATE_INITIALIZED) { "Microphone indisponible" }
            record.startRecording()
            val frame = ShortArray(640)
            val endAt = System.currentTimeMillis() + durationMs
            while (System.currentTimeMillis() < endAt) {
                val read = record.read(frame, 0, frame.size)
                if (read > 0) recognizer.acceptWaveForm(frame, read)
            }
            val json = recognizer.finalResult
            val text = runCatching {
                JSONObject(json).optString("text").trim()
            }.getOrDefault("")
            AgentLogStore.info("Wake word transcrit : « $text »")
            text
        } finally {
            runCatching { record?.stop() }
            runCatching { record?.release() }
            runCatching { recognizer?.close() }
            runCatching { model?.close() }
        }
    }
}
