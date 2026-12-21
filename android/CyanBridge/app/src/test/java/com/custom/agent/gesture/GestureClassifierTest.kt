package com.custom.agent.gesture

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureClassifierTest {
    private fun hand(
        indexX: Float = 0.5f,
        fingersUp: Boolean = true,
        pinch: Boolean = false,
    ): List<HandLandmark> {
        val points = MutableList(21) { HandLandmark(0.5f, 0.5f) }
        points[0] = HandLandmark(0.5f, 0.85f)
        points[9] = HandLandmark(0.5f, 0.6f)
        val pips = listOf(6, 10, 14, 18)
        val tips = listOf(8, 12, 16, 20)
        pips.forEach { points[it] = HandLandmark(0.5f, 0.5f) }
        tips.forEachIndexed { index, tip ->
            points[tip] = HandLandmark(if (index == 0) indexX else 0.5f, if (fingersUp) 0.2f else 0.75f)
        }
        points[4] = if (pinch) {
            HandLandmark(0.51f, if (fingersUp) 0.2f else 0.75f)
        } else {
            HandLandmark(0.25f, 0.35f)
        }
        return points
    }

    @Test
    fun recognizesOpenPalmAndFist() {
        assertEquals(HandGesture.OPEN_PALM, GestureClassifier().classify(hand(fingersUp = true), 1_000))
        assertEquals(HandGesture.FIST, GestureClassifier().classify(hand(fingersUp = false), 1_000))
    }

    @Test
    fun recognizesPinch() {
        assertEquals(HandGesture.PINCH, GestureClassifier().classify(hand(fingersUp = false, pinch = true), 1_000))
    }

    @Test
    fun recognizesIndexSwipe() {
        val classifier = GestureClassifier()
        classifier.classify(hand(indexX = 0.2f), 1_000)
        assertEquals(HandGesture.SWIPE_RIGHT, classifier.classify(hand(indexX = 0.55f), 1_150))
    }
}
