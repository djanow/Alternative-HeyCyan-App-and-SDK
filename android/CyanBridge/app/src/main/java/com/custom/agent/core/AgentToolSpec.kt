package com.custom.agent.core

import com.google.gson.Gson
import com.google.gson.JsonObject

data class ToolParameterSpec(
    val type: String,
    val description: String,
    val required: Boolean = false,
)

data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: Map<String, ToolParameterSpec> = emptyMap(),
)

data class ToolResult(
    val ok: Boolean,
    /** JSON text (or a short plain message for an error); the model receives it as the tool reply. */
    val payload: String,
) {
    fun asModelJson(): String = Gson().toJson(mapOf("ok" to ok, "result" to payload))
    fun describe(): String = if (ok) payload else "Erreur : $payload"
}

object AgentToolSpecs {
    val all: List<ToolSpec> = listOf(
        ToolSpec(
            name = "capture_photo",
            description = "Prend une photo avec les lunettes connectées et l'enregistre sur le téléphone. Retourne image_path et, si l'OCR auto est activé, ocr_text.",
        ),
        ToolSpec(
            name = "run_ocr",
            description = "Extrait le texte d'une image déjà prise par l'agent.",
            parameters = mapOf("image_path" to ToolParameterSpec("string", "Chemin de l'image retourné par capture_photo.", true)),
        ),
        ToolSpec(
            name = "save_named_note",
            description = "Enregistre une note ou transcription nommée dans la base locale.",
            parameters = mapOf(
                "title" to ToolParameterSpec("string", "Titre court et pertinent.", true),
                "content" to ToolParameterSpec("string", "Texte complet de la note.", true),
                "tags" to ToolParameterSpec("string", "Étiquettes séparées par des virgules (note, idee, tache, ocr).", false),
            ),
        ),
        ToolSpec(
            name = "get_glasses_status",
            description = "Retourne l'état des lunettes : batterie, connexion BLE, Wi-Fi, modèle sélectionné et mémoire libre du téléphone.",
        ),
        ToolSpec(
            name = "speak_to_user",
            description = "Lit une réponse courte à voix haute dans les lunettes ou le haut-parleur du téléphone.",
            parameters = mapOf("text" to ToolParameterSpec("string", "Phrase à lire, courte de préférence.", true)),
        ),
        ToolSpec(
            name = "list_calendar_events",
            description = "Liste les rendez-vous du calendrier Android dans les prochains jours.",
            parameters = mapOf(
                "days" to ToolParameterSpec("integer", "Nombre de jours à venir (défaut 7).", false),
                "limit" to ToolParameterSpec("integer", "Nombre maximum d'événements (défaut 20).", false),
            ),
        ),
        ToolSpec(
            name = "create_calendar_event",
            description = "Crée un rendez-vous dans le calendrier Android, avec rappel optionnel.",
            parameters = mapOf(
                "title" to ToolParameterSpec("string", "Titre du rendez-vous.", true),
                "start" to ToolParameterSpec("string", "Début au format ISO-8601, ex. 2026-12-22T14:00:00+01:00.", true),
                "duration_minutes" to ToolParameterSpec("integer", "Durée en minutes (défaut 60).", false),
                "location" to ToolParameterSpec("string", "Lieu (optionnel).", false),
                "description" to ToolParameterSpec("string", "Description (optionnelle).", false),
                "reminder_minutes" to ToolParameterSpec("integer", "Rappel en minutes avant (défaut 15, 0 pour aucun).", false),
            ),
        ),
        ToolSpec(
            name = "read_notifications",
            description = "Lit les dernières notifications du téléphone (titre, application, texte) si l'accès notifications est autorisé.",
            parameters = mapOf(
                "limit" to ToolParameterSpec("integer", "Nombre de notifications à lire (défaut 10, max 20).", false),
            ),
        ),
        ToolSpec(
            name = "list_people",
            description = "Liste les personnes enrôlées localement par la mémoire des visages, avec leur identifiant, nom éventuel et résumé.",
            parameters = mapOf(
                "limit" to ToolParameterSpec("integer", "Nombre maximum de personnes (défaut 10).", false),
            ),
        ),
        ToolSpec(
            name = "name_person",
            description = "Donne un prénom à une personne enrôlée (ou efface son nom avec une chaîne vide).",
            parameters = mapOf(
                "face_id" to ToolParameterSpec("string", "Identifiant de la personne retourné par list_people.", true),
                "name" to ToolParameterSpec("string", "Prénom ou nom à retenir (vide pour oublier le nom).", true),
            ),
        ),
        ToolSpec(
            name = "trigger_webhook",
            description = "Appelle l'URL de webhook configurée par l'utilisateur avec une action et un payload.",
            parameters = mapOf(
                "action" to ToolParameterSpec("string", "Nom de l'action distante.", true),
                "payload" to ToolParameterSpec("object", "Données JSON à envoyer (objet ou chaîne).", false),
            ),
        ),
    )
}

data class ToolInvocation(val name: String, val arguments: JsonObject)
