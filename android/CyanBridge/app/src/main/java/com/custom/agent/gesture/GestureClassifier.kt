package com.custom.agent.gesture

import kotlin.math.abs
import kotlin.math.sqrt

data class HandLandmark(val x: Float, val y: Float, val z: Float = 0f)

enum class HandGesture { OPEN_PALM, FIST, PINCH, SWIPE_LEFT, SWIPE_RIGHT }

/**
 * Geometry on MediaPipe's 21 hand landmarks. Static poses are recognized on one frame;
 * swipes need a short x-displacement of the index fingertip across consecutive frames.
 */
class GestureClassifier {
    private var swipeStartX: Float? = null
    private var swipeStartAt: Long = 0L
    private var swipeCooldownUntil: Long = 0L

    fun classify(landmarks: List<HandLandmark>, nowMs: Long): HandGesture? {
        if (landmarks.size < 21) return null
        val palm = landmarks[9]
        val wrist = landmarks[0]
        val handSize = distance(wrist, palm).coerceAtLeast(0.05f)
        val pinchDistance = distance(landmarks[4], landmarks[8])
        if (pinchDistance < handSize * 0.38f) {
            resetSwipe()
            return HandGesture.PINCH
        }
        swipeGesture(landmarks[8].x, nowMs)?.let { return it }

        val extended = listOf(6 to 8, 10 to 12, 14 to 16, 18 to 20).count { (pip, tip) ->
            landmarks[tip].y < landmarks[pip].y - 0.025f
        }
        return when {
            extended >= 3 -> HandGesture.OPEN_PALM
            extended == 0 -> HandGesture.FIST
            else -> null
        }
    }

    fun reset() {
        resetSwipe()
    }

    private fun swipeGesture(indexX: Float, nowMs: Long): HandGesture? {
        if (nowMs < swipeCooldownUntil) return null
        val start = swipeStartX
        if (start == null) {
            swipeStartX = indexX
            swipeStartAt = nowMs
            return null
        }
        if (nowMs - swipeStartAt > 700L) {
            swipeStartX = indexX
            swipeStartAt = nowMs
            return null
        }
        val delta = indexX - start
        if (abs(delta) >= 0.24f) {
            swipeCooldownUntil = nowMs + 900L
            resetSwipe()
            return if (delta > 0) HandGesture.SWIPE_RIGHT else HandGesture.SWIPE_LEFT
        }
        return null
    }

    private fun resetSwipe() {
        swipeStartX = null
        swipeStartAt = 0L
    }

    private fun distance(a: HandLandmark, b: HandLandmark): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }
}
