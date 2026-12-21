package com.custom.agent.core

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

sealed interface AgentModelOutput {
    data class Calls(val calls: List<ToolInvocation>) : AgentModelOutput
    data class Answer(val text: String) : AgentModelOutput
    data class Invalid(val raw: String) : AgentModelOutput
}

/**
 * Parses the small model's tool-call replies tolerantly. A 2B model may wrap its JSON in
 * fences, use a string for the arguments, or emit the OpenAI function shape; all are accepted
 * and every call is still validated against [AgentToolSpecs] by the registry.
 */
object ToolCallParser {
    fun parse(raw: String): AgentModelOutput {
        val text = raw.trim()
        if (text.isEmpty()) return AgentModelOutput.Invalid(text)
        val stripped = stripCodeFence(text)
        val json = extractJson(stripped)
            ?: return if (looksLikeJson(stripped)) AgentModelOutput.Invalid(text) else AgentModelOutput.Answer(text)
        val element = runCatching { JsonParser.parseString(json) }.getOrNull()
            ?: return AgentModelOutput.Invalid(text)
        return when (val parsed = parseElement(element)) {
            null -> AgentModelOutput.Invalid(text)
            else -> parsed
        }
    }

    private fun parseElement(element: JsonElement): AgentModelOutput? = when {
        element.isJsonObject -> parseObject(element.asJsonObject)
        element.isJsonArray -> parseArray(element.asJsonArray)
        else -> null
    }

    private fun parseObject(obj: JsonObject): AgentModelOutput? {
        for (key in listOf("tool_calls", "calls")) {
            if (obj.has(key) && obj.get(key).isJsonArray) {
                return parseArray(obj.getAsJsonArray(key))
            }
        }
        for (key in listOf("answer", "response", "text", "final_answer")) {
            if (obj.has(key) && obj.get(key).isJsonPrimitive) {
                return AgentModelOutput.Answer(obj.get(key).asString)
            }
        }
        val toolName = firstString(obj, "tool", "name", "function")
        if (toolName != null) {
            val rawArgs = when {
                obj.has("args") -> obj.get("args")
                obj.has("arguments") -> obj.get("arguments")
                obj.has("parameters") -> obj.get("parameters")
                obj.has("input") -> obj.get("input")
                else -> null
            }
            val args = parseArguments(rawArgs) ?: return AgentModelOutput.Invalid(obj.toString())
            return AgentModelOutput.Calls(listOf(ToolInvocation(toolName, args)))
        }
        return null
    }

    private fun parseArray(array: JsonArray): AgentModelOutput? {
        if (array.size() == 0) return null
        val calls = mutableListOf<ToolInvocation>()
        for (item in array) {
            if (!item.isJsonObject) return null
            val obj = item.asJsonObject
            val function = obj.get("function")?.takeIf { it.isJsonObject }?.asJsonObject
            val toolName = firstString(function ?: obj, "name", "tool") ?: firstString(obj, "tool", "name")
                ?: return null
            val rawArgs = when {
                function?.has("arguments") == true -> function.get("arguments")
                function?.has("args") == true -> function.get("args")
                obj.has("arguments") -> obj.get("arguments")
                obj.has("args") -> obj.get("args")
                obj.has("parameters") -> obj.get("parameters")
                obj.has("input") -> obj.get("input")
                else -> null
            }
            val args = parseArguments(rawArgs) ?: return null
            calls += ToolInvocation(toolName, args)
        }
        return AgentModelOutput.Calls(calls)
    }

    private fun firstString(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            val value = obj.get(key) ?: continue
            if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
                val name = value.asString.trim()
                if (name.isNotEmpty()) return name
            }
        }
        return null
    }

    private fun parseArguments(element: JsonElement?): JsonObject? = when {
        element == null || element.isJsonNull -> JsonObject()
        element.isJsonObject -> element.asJsonObject
        element.isJsonPrimitive && element.asJsonPrimitive.isString -> {
            val text = element.asString.trim()
            if (text.isEmpty()) JsonObject()
            else runCatching { JsonParser.parseString(text) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
        }
        else -> null
    }

    private fun stripCodeFence(text: String): String {
        val start = text.indexOf("```")
        if (start < 0) return text
        val firstLineEnd = text.indexOf('\n', start)
        if (firstLineEnd < 0) return text
        val end = text.lastIndexOf("```")
        return if (end > firstLineEnd) text.substring(firstLineEnd + 1, end).trim() else text.substring(firstLineEnd + 1).trim()
    }

    private fun looksLikeJson(text: String): Boolean =
        text.startsWith("{") || text.startsWith("[") || text.contains("```")

    /** First balanced JSON object/array, also tolerating prose before it. */
    private fun extractJson(text: String): String? {
        for (start in text.indices) {
            val first = text[start]
            if (first != '{' && first != '[') continue
            val close = if (first == '{') '}' else ']'
            var depth = 0
            var inString = false
            var escaped = false
            for (index in start until text.length) {
                val c = text[index]
                if (inString) {
                    when {
                        escaped -> escaped = false
                        c == '\\' -> escaped = true
                        c == '"' -> inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        first -> depth++
                        close -> {
                            depth--
                            if (depth == 0) return text.substring(start, index + 1)
                        }
                    }
                }
            }
        }
        return null
    }
}
