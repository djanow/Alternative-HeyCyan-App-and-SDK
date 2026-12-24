package com.custom.agent.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordMatcherTest {
    @Test
    fun acceptsFullEditWakePhraseAndPhoneticPrefixes() {
        assertTrue(WakeWordMatcher.matches("hey édit", "hey édit"))
        assertTrue(WakeWordMatcher.matches("et edit", "hey édit"))
        assertTrue(WakeWordMatcher.matches("hé édit", "hey édit"))
        assertTrue(WakeWordMatcher.matches("ok edit", "hey édit"))
    }

    @Test
    fun rejectsTheDistinctiveWordAlone() {
        assertFalse(WakeWordMatcher.matches("édit", "hey édit"))
        assertFalse(WakeWordMatcher.matches("et dit", "hey édit"))
        assertFalse(WakeWordMatcher.matches("dit", "hey édit"))
        assertFalse(WakeWordMatcher.matches("mais bon ça va", "hey édit"))
    }

    @Test
    fun keepsCyanAndAssistantPhrasesWorkingWithoutMatchingCyanAlone() {
        assertTrue(WakeWordMatcher.matches("hey cyan", "hey cyan"))
        assertFalse(WakeWordMatcher.matches("cyan", "hey cyan"))
        assertTrue(WakeWordMatcher.matches("assistant", "assistant"))
        assertFalse(WakeWordMatcher.matches("édit", "assistant"))
    }
}
