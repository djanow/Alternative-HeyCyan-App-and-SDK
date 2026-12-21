package com.custom.agent.core

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive

/** Executes one validated tool call. Implementations live in the tools package. */
fun interface AgentToolExecutor {
    suspend fun execute(name: String, args: JsonObject): ToolResult
}

/** JSON-schema validation and dispatch for the six agent tools. */
class AgentToolRegistry(private val executor: AgentToolExecutor) {
    private val specs = AgentToolSpecs.all

    fun describeForPrompt(): String = Gson().toJson(
        specs.map { spec ->
            mapOf(
                "name" to spec.name,
                "description" to spec.description,
                "parameters" to spec.parameters.mapValues { (name, parameter) ->
                    mapOf(
                        "type" to parameter.type,
                        "description" to parameter.description,
                        "required" to parameter.required,
                        "key" to name,
                    )
                },
            )
        }
    )

    suspend fun execute(name: String, args: JsonObject): ToolResult {
        val spec = specs.firstOrNull { it.name == name }
            ?: return ToolResult(false, "Outil inconnu : $name")
        validate(spec, args)?.let { return ToolResult(false, it) }
        return runCatching { executor.execute(name, args) }
            .getOrElse { error ->
                AgentLogStore.error("Échec de l'outil $name", error)
                ToolResult(false, error.message ?: "Échec de l'outil $name")
            }
    }

    private fun validate(spec: ToolSpec, args: JsonObject): String? {
        for ((name, parameter) in spec.parameters) {
            val value = args.get(name)
            if (value == null || value.isJsonNull) {
                if (parameter.required) return "Paramètre manquant pour ${spec.name} : $name"
                continue
            }
            if (!matches(value, parameter.type)) {
                return "Type invalide pour ${spec.name}.$name (attendu : ${parameter.type})"
            }
        }
        return null
    }

    private fun matches(value: JsonElement, type: String): Boolean = when (type) {
        "string" -> value.isJsonPrimitive && value.asJsonPrimitive.isString
        "boolean" -> value.isJsonPrimitive && value.asJsonPrimitive.isBoolean
        "integer" -> value.isJsonPrimitive && value.asJsonPrimitive.isNumber && runCatching {
            value.asJsonPrimitive.asBigDecimal.stripTrailingZeros().scale() <= 0
        }.getOrDefault(false)
        "number" -> value.isJsonPrimitive && value.asJsonPrimitive.isNumber
        "object" -> value.isJsonObject
        "array" -> value.isJsonArray
        else -> true
    }

    fun argumentString(args: JsonObject, name: String): String? =
        args.get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
}
