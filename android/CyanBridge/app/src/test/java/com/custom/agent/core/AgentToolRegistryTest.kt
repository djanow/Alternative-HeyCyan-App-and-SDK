package com.custom.agent.core

import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolRegistryTest {
    private val registry = AgentToolRegistry { name, _ -> ToolResult(true, name) }

    @Test
    fun validatesNameRequiredArgumentsAndTypes() = runBlocking {
        assertTrue(registry.execute("get_glasses_status", JsonObject()).ok)
        assertTrue(registry.execute("run_ocr", JsonObject().apply { addProperty("image_path", "/tmp/a.jpg") }).ok)

        assertFalse(registry.execute("inconnu", JsonObject()).ok)
        assertFalse(registry.execute("run_ocr", JsonObject()).ok)
        assertFalse(registry.execute("speak_to_user", JsonObject().apply { addProperty("text", 42) }).ok)
    }
}
