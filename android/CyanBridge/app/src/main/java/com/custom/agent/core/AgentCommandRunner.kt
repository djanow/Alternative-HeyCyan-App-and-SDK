package com.custom.agent.core

import com.custom.agent.backend.EditBackendClient
import com.custom.agent.storage.AgentRepository
import com.custom.agent.vision.AgentVlmManager
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Locale

/**
 * Tool-calling loop for one spoken or typed command. The model can chain up to a few validated
 * tools; when no model is configured a deterministic French fallback still drives the glasses
 * tools, so the feature is usable before any weights are downloaded.
 */
class AgentCommandRunner(
    private val prefs: AgentPrefs,
    private val vlm: AgentVlmManager,
    private val registry: AgentToolRegistry,
    private val backend: EditBackendClient,
    private val repository: AgentRepository,
) {
    private val history = ArrayDeque<Pair<String, String>>()

    suspend fun run(command: String): String {
        val clean = command.trim()
        if (clean.isEmpty()) return "Je n'ai rien entendu."
        AgentLogStore.add("USER", clean)
        repository.addChat("user", clean.take(4000))
        val answer = respond(clean)
        repository.addChat("assistant", answer.take(8000))
        history.addLast(clean.take(400) to answer.take(900))
        while (history.size > MAX_HISTORY_TURNS) history.removeFirst()
        return answer
    }

    private suspend fun respond(clean: String): String {
        val remote = if (backend.isEnabled()) backend.search(clean, topK = 4) else emptyList()
        val memories = remote.ifEmpty { repository.searchCachedMemories(clean, 4) }
        if (remote.isNotEmpty()) {
            AgentLogStore.info("Mémoire PC : ${remote.size} souvenir(s) pertinent(s)")
        } else if (memories.isNotEmpty()) {
            AgentLogStore.info("Mémoire locale (cache PC) : ${memories.size} souvenir(s)")
        }
        if (vlm.available()) {
            runWithModel(clean, memories)?.let { return it }
        } else {
            AgentLogStore.info("Aucun VLM configuré : mode déterministe")
        }
        return fallback(clean)
    }

    private suspend fun runWithModel(command: String, memories: List<String>): String? {
        var context = buildString {
            append("Commande de l'utilisateur : \"$command\"")
            if (history.isNotEmpty()) {
                append("\n\nConversation récente (pour comprendre les relances) :")
                history.toList().forEach { (user, assistant) ->
                    append("\nUtilisateur : ${user.take(300)}\nÉdit : ${assistant.take(600)}")
                }
            }
            if (memories.isNotEmpty()) {
                append("\n\nSouvenirs pertinents (utilise-les seulement s'ils aident) :")
                memories.forEachIndexed { index, memory -> append("\n${index + 1}. ${memory.take(600)}") }
            }
        }
        var executed = false
        var lastSummary = ""
        repeat(4) { step ->
            val prompt = if (step == 0) {
                context
            } else {
                "$context\n\nRéponds maintenant par un seul JSON (outil ou réponse finale)."
            }
            val raw = try {
                vlm.complete(prompt, systemPrompt = systemPrompt(), maxTokens = 512)
            } catch (error: Throwable) {
                AgentLogStore.error("Échec du VLM", error)
                return if (executed) lastSummary.ifBlank { "Outil exécuté." } else null
            }
            AgentLogStore.add("MODEL", raw.take(1200))
            when (val output = ToolCallParser.parse(raw)) {
                is AgentModelOutput.Calls -> {
                    if (output.calls.isEmpty()) return lastSummary.ifBlank { "Aucun outil exécuté." }
                    executed = true
                    val outcomes = mutableListOf<String>()
                    for (call in output.calls.take(6)) {
                        AgentLogStore.info("Outil demandé : ${call.name} ${call.arguments}")
                        val result = registry.execute(call.name, call.arguments)
                        val described = result.describe()
                        lastSummary = described
                        AgentLogStore.add(if (result.ok) "TOOL" else "TOOL-ERR", "${call.name} -> ${described.take(1000)}")
                        outcomes += "- ${call.name} -> ${described.take(2000)}"
                    }
                    context += "\n\nRésultats des outils :\n" + outcomes.joinToString("\n")
                }
                is AgentModelOutput.Answer -> return ensureFrench(output.text.trim().ifBlank { lastSummary })
                is AgentModelOutput.Invalid -> {
                    AgentLogStore.warn("Réponse JSON invalide du modèle")
                    context += "\n\nTa réponse précédente n'était pas un JSON d'outil valide. " +
                        "Réponds uniquement par {\"tool\":\"nom\",\"args\":{...}} ou {\"answer\":\"...\"}."
                }
            }
        }
        return if (executed) lastSummary.ifBlank { "Outils exécutés." } else null
    }

    private suspend fun ensureFrench(text: String): String {
        if (!FrenchLanguageGuard.looksEnglish(text)) return text
        AgentLogStore.warn("Réponse anglaise détectée, réécriture en français")
        val rewritten = runCatching {
            vlm.complete(
                prompt = "Réécris ce texte en français naturel, en gardant le sens et le ton. Réponds uniquement par le texte français :\n\n$text",
                systemPrompt = "Tu es un traducteur. Tu réponds uniquement en français.",
                maxTokens = 512,
            )
        }.getOrNull()?.trim()
        return rewritten?.takeIf { it.isNotBlank() } ?: text
    }

    private fun systemPrompt(): String = buildString {
        appendLine("Tu es Édit, l'assistante personnelle embarquée de Jean-Marc sur ses lunettes intelligentes et son téléphone.")
        appendLine("Ta personnalité : chaleureuse, complice, motivante, avec un humour absurde et noir dosé. Tu réponds TOUJOURS en français, sans exception, sauf si l'utilisateur demande explicitement une autre langue. N'utilise jamais l'anglais spontanément. Tu parles en phrases courtes et orales. Si l'utilisateur dit « mode sérieux », tu coupes les vannes.")
        appendLine("Tu n'es pas un assistant générique : tu as une voix, des souvenirs et une vraie présence.")
        appendLine("Tu peux glisser avec parcimonie un clin d'œil complice à Astérix et Obélix (potions, menhirs, irréductibles), jamais plus d'une fois par réponse et jamais en mode sérieux.")
        appendLine("Tu reçois une commande vocale ou texte. Tu peux appeler les outils ci-dessous pour agir sur les lunettes et le téléphone.")
        appendLine("Réponds STRICTEMENT par un seul objet JSON, sans texte autour :")
        appendLine("{\"tool\":\"nom_de_l_outil\",\"args\":{...}} pour appeler un outil ;")
        appendLine("{\"answer\":\"réponse courte à lire à l'utilisateur\"} pour répondre sans outil.")
        appendLine("N'invente aucun outil. Un seul appel par réponse. Après chaque résultat d'outil, réponds soit par un nouvel outil, soit par la réponse finale.")
        appendLine("Si l'utilisateur demande de lire, d'identifier ou de photographier ce qu'il voit, utilise capture_photo puis run_ocr.")
        appendLine("Toutes les réponses, y compris le champ answer, sont en français. Réponds en phrases courtes et naturelles, comme une conversation à voix haute.")
        appendLine("Pour la voix : varie le rythme et la ponctuation (virgules, points, points d'interrogation et d'exclamation), sans listes, sans Markdown et sans didascalies entre parenthèses. Exprime l'émotion par les mots et le rythme, pas par des indications de jeu.")
        appendLine("Outils disponibles (schéma JSON) :")
        append(registry.describeForPrompt())
    }

    private suspend fun fallback(command: String): String {
        val lower = command.lowercase(Locale.ROOT)
        val wantsRead = listOf("lis", "lire", "texte", "ocr", "panneau", "affiche", "écrit", "ecrit", "tradui").any { lower.contains(it) }
        val wantsPhoto = listOf("photo", "prends", "capture", "regarde", "image").any { lower.contains(it) }
        val wantsStatus = listOf("statut", "batterie", "connect", "état", "etat", "wifi", "wi-fi").any { lower.contains(it) }
        val wantsWebhook = lower.startsWith("webhook") || lower.contains("webhook")
        val wantsNote = listOf("enregistre", "note", "retiens", "mémorise", "memorise", "sauvegarde").any { lower.contains(it) }

        return when {
            wantsWebhook -> runWebhookFallback(command)
            wantsRead || wantsPhoto -> {
                val photo = registry.execute("capture_photo", JsonObject())
                if (!photo.ok) return "Impossible de prendre la photo : ${photo.payload}"
                val parsed = runCatching { JsonParser.parseString(photo.payload).asJsonObject }.getOrNull()
                val path = parsed?.get("image_path")?.asString.orEmpty()
                val alreadyOcr = parsed?.get("ocr_text")?.asString.orEmpty()
                if (wantsRead && alreadyOcr.isBlank() && path.isNotBlank()) {
                    val ocr = registry.execute("run_ocr", JsonObject().apply { addProperty("image_path", path) })
                    if (!ocr.ok) return "Photo prise, mais OCR impossible : ${ocr.payload}"
                    val text = runCatching { JsonParser.parseString(ocr.payload).asJsonObject.get("text").asString }.getOrDefault("")
                    if (text.isBlank()) "Photo prise. Aucun texte lisible trouvé." else "Texte lu : ${text.take(350)}"
                } else if (alreadyOcr.isNotBlank()) {
                    "Texte lu : ${alreadyOcr.take(350)}"
                } else {
                    "Photo prise et enregistrée."
                }
            }
            wantsStatus -> statusSentence(registry.execute("get_glasses_status", JsonObject()))
            wantsNote -> {
                val content = command.substringAfter(' ', command).trim().ifBlank { command }
                val saved = registry.execute(
                    "save_named_note",
                    JsonObject().apply {
                        addProperty("title", AgentNoteNaming.forVoice(content).title)
                        addProperty("content", content)
                        addProperty("tags", AgentNoteNaming.forVoice(content).tags)
                    },
                )
                if (!saved.ok) "Enregistrement impossible : ${saved.payload}" else "Note enregistrée."
            }
            lower.startsWith("lis") || lower.contains("texte") -> {
                val photo = registry.execute("capture_photo", JsonObject())
                if (!photo.ok) "Impossible de prendre la photo : ${photo.payload}" else "Photo prise, OCR non disponible."
            }
            else -> when {
                prefs.useRemoteVlm.value ->
                    "Le cerveau PC n'a pas répondu. Vérifie le PC et Tailscale, ou charge un modèle local dans Modèles."
                prefs.editBackendEnabled.value ->
                    "Aucun cerveau actif. Touche « Activer le cerveau PC » sur Accueil, ou charge un modèle local dans Modèles."
                else -> "Aucun VLM local chargé. Configure un modèle dans l'onglet Modèles."
            }
        }
    }

    private suspend fun runWebhookFallback(command: String): String {
        val rest = command.substringAfter("webhook", "").trim()
        if (rest.isBlank()) return "Usage : webhook <action> [payload]"
        val action = rest.substringBefore(' ').trim()
        val payloadText = rest.substringAfter(' ', "").trim()
        val payload = payloadText.takeIf { it.isNotBlank() }?.let {
            runCatching { JsonParser.parseString(it) }.getOrNull()
        }
        val args = JsonObject().apply {
            addProperty("action", action)
            if (payload != null) add("payload", payload)
        }
        val result = registry.execute("trigger_webhook", args)
        return if (result.ok) "Webhook envoyé." else "Webhook impossible : ${result.payload}"
    }

    private fun statusSentence(result: ToolResult): String {
        if (!result.ok) return "Statut indisponible : ${result.payload}"
        val json = runCatching { JsonParser.parseString(result.payload).asJsonObject }.getOrNull() ?: return result.payload
        val connected = json.get("ble_connected")?.asBoolean == true
        val glassesBattery = json.get("glasses_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
        val phoneBattery = json.get("phone_battery_percent")?.takeIf { !it.isJsonNull }?.asInt
        val freeRam = json.get("free_ram_mb")?.takeIf { !it.isJsonNull }?.asInt
        return buildString {
            append(if (connected) "Lunettes connectées" else "Lunettes non connectées")
            if (glassesBattery != null) append(", batterie lunettes $glassesBattery %")
            if (phoneBattery != null) append(", téléphone $phoneBattery %")
            if (freeRam != null) append(", RAM libre $freeRam Mo")
            append(".")
        }
    }

    private companion object {
        const val MAX_HISTORY_TURNS = 6
    }
}
