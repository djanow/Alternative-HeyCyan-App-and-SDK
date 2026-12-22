package com.custom.agent.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrenchLanguageGuardTest {
    @Test
    fun detectsEnglishAnswers() {
        assertTrue(FrenchLanguageGuard.looksEnglish("I have checked your calendar and you have a meeting with the team"))
        assertTrue(FrenchLanguageGuard.looksEnglish("Sorry, I can will help you with this task"))
    }

    @Test
    fun acceptsFrenchAnswersWithEnglishNames() {
        assertFalse(FrenchLanguageGuard.looksEnglish("J'ai ajouté votre rendez-vous avec Claire dans le calendrier."))
        assertFalse(FrenchLanguageGuard.looksEnglish("WhatsApp et Slack sont ouverts, mais je n'ai pas envoyé de message."))
        assertFalse(FrenchLanguageGuard.looksEnglish("Oui."))
    }
}
