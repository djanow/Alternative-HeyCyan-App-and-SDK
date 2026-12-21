package com.custom.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentNoteNamingTest {
    @Test
    fun ocrNoteGetsTypeTagsAndTitle() {
        val named = AgentNoteNaming.forOcr("Sortie autorisée\nBâtiment B")
        assertEquals("OCR", named.type)
        assertEquals("ocr,auto", named.tags)
        assertTrue(named.title.startsWith("Sortie autorisée"))
        assertEquals("Sortie autorisée Bâtiment B", named.summary)
    }

    @Test
    fun voiceNoteDetectsTaskAndIdea() {
        assertEquals("TACHE", AgentNoteNaming.forVoice("Rappelle-moi d'acheter du pain").type)
        assertEquals("IDEE", AgentNoteNaming.forVoice("J'ai une idée pour la réunion").type)
        assertEquals("NOTE", AgentNoteNaming.forVoice("Le panneau indique la sortie").type)
    }

    @Test
    fun explicitTitleAndTagsAreKept() {
        val named = AgentNoteNaming.forNote("Mon titre", "Un contenu", "perso,test")
        assertEquals("Mon titre", named.title)
        assertEquals("perso,test", named.tags)
    }
}
