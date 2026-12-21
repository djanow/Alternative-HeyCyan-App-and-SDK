package com.custom.agent.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Fast on-device OCR for the agent. ML Kit's bundled Latin model needs no download. */
class AgentOcrEngine(context: Context) : AutoCloseable {
    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognize(bitmap: Bitmap): String = suspendCancellableCoroutine { continuation ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                if (continuation.isActive) continuation.resume(result.text.trim())
            }
            .addOnFailureListener { error ->
                if (continuation.isActive) continuation.resumeWithException(error)
            }
    }

    suspend fun recognizeFile(file: File): String {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            ?: error("Image illisible : ${file.name}")
        return try {
            recognize(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    override fun close() {
        runCatching { recognizer.close() }
    }
}
