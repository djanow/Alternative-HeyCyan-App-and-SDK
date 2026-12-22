package com.custom.agent.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentToolSpecsTest {
    @Test
    fun exposesExactlyTheSixRequiredTools() {
        assertEquals(
            listOf(
                "capture_photo",
                "run_ocr",
                "save_named_note",
                "get_glasses_status",
                "speak_to_user",
                "list_calendar_events",
                "create_calendar_event",
                "read_notifications",
                "list_people",
                "name_person",
                "trigger_webhook",
            ),
            AgentToolSpecs.all.map { it.name },
        )
    }

    @Test
    fun requiredParametersAreDeclared() {
        val byName = AgentToolSpecs.all.associateBy { it.name }
        assertEquals(listOf("image_path"), byName.getValue("run_ocr").parameters.filterValues { it.required }.keys.toList())
        assertEquals(listOf("title", "content"), byName.getValue("save_named_note").parameters.filterValues { it.required }.keys.toList())
        assertEquals(listOf("text"), byName.getValue("speak_to_user").parameters.filterValues { it.required }.keys.toList())
        assertEquals(listOf("action"), byName.getValue("trigger_webhook").parameters.filterValues { it.required }.keys.toList())
        assertEquals(listOf("title", "start"), byName.getValue("create_calendar_event").parameters.filterValues { it.required }.keys.toList())
    }
}
