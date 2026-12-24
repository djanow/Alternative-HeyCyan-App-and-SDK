package com.custom.agent.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiAppHandoffTest {
    @Test
    fun generalQuestionsCanGoToGemini() {
        assertTrue(GeminiAppHandoff.isGeneralQuestion("Quelle heure est-il ?"))
        assertTrue(GeminiAppHandoff.isGeneralQuestion("Raconte-moi une blague"))
        assertTrue(GeminiAppHandoff.isGeneralQuestion("Comment vas-tu ?"))
    }

    @Test
    fun localCommandsStayOnTheAgent() {
        assertFalse(GeminiAppHandoff.isGeneralQuestion("Prends une photo"))
        assertFalse(GeminiAppHandoff.isGeneralQuestion("Enregistre une note"))
        assertFalse(GeminiAppHandoff.isGeneralQuestion("Résume ma journée"))
        assertFalse(GeminiAppHandoff.isGeneralQuestion("Quelle est la batterie des lunettes ?"))
    }
}
