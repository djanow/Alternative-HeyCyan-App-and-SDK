package com.custom.agent.voice

import kotlin.math.sqrt

/** Tiny energy VAD: enough to skip silence and end a spoken command promptly on cheap phones. */
class VoiceActivityDetector {
    private var noiseFloor = 280.0

    fun isSpeech(frame: ShortArray, length: Int = frame.size): Boolean {
        if (length <= 0) return false
        var sum = 0.0
        for (index in 0 until length) {
            val value = frame[index].toDouble()
            sum += value * value
        }
        val rms = sqrt(sum / length)
        if (rms < noiseFloor * 2.5 && rms < 1200.0) {
            noiseFloor = noiseFloor * 0.96 + rms * 0.04
        }
        return rms > maxOf(450.0, noiseFloor * 2.8)
    }

    fun reset() {
        noiseFloor = 280.0
    }
}
