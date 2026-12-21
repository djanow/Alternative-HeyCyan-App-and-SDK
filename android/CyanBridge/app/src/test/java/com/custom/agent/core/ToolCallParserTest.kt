package com.custom.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallParserTest {
    @Test
    fun parsesDirectToolCall() {
        val output = ToolCallParser.parse("""{"tool":"capture_photo","args":{}}""")
        assertTrue(output is AgentModelOutput.Calls)
        val call = (output as AgentModelOutput.Calls).calls.single()
        assertEquals("capture_photo", call.name)
    }

    @Test
    fun parsesFencedOpenAiShapeWithStringArguments() {
        val raw = """
            Voici l'appel :
            ```json
            {"tool_calls":[{"type":"function","function":{"name":"run_ocr","arguments":"{\"image_path\":\"/tmp/a.jpg\"}"}}]}
            ```
        """.trimIndent()
        val output = ToolCallParser.parse(raw)
        assertTrue(output is AgentModelOutput.Calls)
        val call = (output as AgentModelOutput.Calls).calls.single()
        assertEquals("run_ocr", call.name)
        assertEquals("/tmp/a.jpg", call.arguments.get("image_path").asString)
    }

    @Test
    fun parsesAnswerAndInvalidJson() {
        val answer = ToolCallParser.parse("""{"answer":"Photo enregistrée."}""")
        assertTrue(answer is AgentModelOutput.Answer)
        assertEquals("Photo enregistrée.", (answer as AgentModelOutput.Answer).text)

        val invalid = ToolCallParser.parse("""{"tool":"capture_photo","args":""")
        assertTrue(invalid is AgentModelOutput.Invalid)
    }

    @Test
    fun plainTextIsAnAnswer() {
        val output = ToolCallParser.parse("Je ne peux pas faire cela.")
        assertTrue(output is AgentModelOutput.Answer)
    }
}
