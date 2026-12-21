package com.custom.agent.notifications

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentNotificationCacheTest {
    @After
    fun cleanup() = AgentNotificationCache.clear()

    @Test
    fun keepsNewestFirstAndDeduplicates() {
        AgentNotificationCache.record("com.app", "App", "Titre", "Texte", 1_000)
        AgentNotificationCache.record("com.app", "App", "Titre", "Texte", 2_000)
        AgentNotificationCache.record("com.other", "Autre", "Hello", "World", 3_000)
        val recent = AgentNotificationCache.recent(10)
        assertEquals(2, recent.size)
        assertEquals("Autre", recent[0].appName)
        assertEquals("App", recent[1].appName)
    }

    @Test
    fun limitIsApplied() {
        repeat(5) { AgentNotificationCache.record("com.app", "App", "T$it", "X", it.toLong()) }
        assertEquals(listOf("T4", "T3"), AgentNotificationCache.recent(2).map { it.title })
    }
}
