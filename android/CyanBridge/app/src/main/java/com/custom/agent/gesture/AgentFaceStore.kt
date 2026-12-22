package com.custom.agent.gesture

import android.content.Context
import android.graphics.Bitmap
import com.custom.agent.core.AgentLogStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

data class AgentFaceRecord(
    val id: String,
    val embedding: FloatArray,
    val label: String? = null,
    val summary: String = "",
    val thumbnailPath: String = "",
    val createdAt: Long = 0L,
    val lastSeenAt: Long = 0L,
    val expiresAt: Long? = null,
    val encounters: Int = 1,
)

/**
 * Local face memory: MobileNetV3 embeddings in a JSON file, thumbnails in app storage.
 * Unknown people are enrolled automatically and forgotten after 30 days unless named.
 */
class AgentFaceStore(private val context: Context) {
    private val gson = Gson()
    private val dir = File(context.filesDir, "agent_faces").apply { mkdirs() }
    private val file = File(dir, "faces.json")
    private val records: MutableList<AgentFaceRecord> by lazy { load() }

    @Synchronized
    fun matchOrEnroll(embedding: FloatArray, thumbnail: Bitmap, now: Long = System.currentTimeMillis()): AgentFaceRecord {
        purgeExpired(now)
        var bestIndex = -1
        var bestScore = -1.0
        records.forEachIndexed { index, record ->
            val score = cosine(embedding, record.embedding)
            if (score > bestScore) {
                bestScore = score
                bestIndex = index
            }
        }
        if (bestIndex >= 0 && bestScore >= MATCH_THRESHOLD) {
            val current = records[bestIndex]
            val updated = current.copy(
                label = current.label,
                summary = summaryFor(current.encounters + 1, current.label, now),
                lastSeenAt = now,
                expiresAt = if (current.label == null) now + TTL_MS else null,
                encounters = current.encounters + 1,
            )
            records[bestIndex] = updated
            persist()
            AgentLogStore.info("Personne #${updated.id.take(8)} revue (similarité ${"%.2f".format(bestScore)})")
            return updated
        }
        val id = UUID.randomUUID().toString()
        val thumb = File(dir, "face_$id.jpg")
        runCatching {
            FileOutputStream(thumb).use { thumbnail.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
        val record = AgentFaceRecord(
            id = id,
            embedding = embedding,
            label = null,
            summary = summaryFor(1, null, now),
            thumbnailPath = thumb.absolutePath,
            createdAt = now,
            lastSeenAt = now,
            expiresAt = now + TTL_MS,
            encounters = 1,
        )
        records.add(record)
        persist()
        AgentLogStore.info("Nouvelle personne enrôlée localement #${id.take(8)}")
        return record
    }

    @Synchronized
    fun list(): List<AgentFaceRecord> {
        purgeExpired(System.currentTimeMillis())
        return records.toList()
    }

    /** Names a person (or clears the name when [label] is blank) and updates their summary. */
    @Synchronized
    fun name(id: String, label: String): AgentFaceRecord? {
        val index = records.indexOfFirst { it.id == id || it.id.startsWith(id) }
        if (index < 0) return null
        val current = records[index]
        val now = System.currentTimeMillis()
        val cleaned = label.trim().ifBlank { null }
        val updated = if (cleaned == null) {
            current.copy(
                label = null,
                expiresAt = now + TTL_MS,
                summary = summaryFor(current.encounters, null, now),
            )
        } else {
            current.copy(
                label = cleaned.take(80),
                expiresAt = null,
                summary = summaryFor(current.encounters, cleaned.take(80), now),
            )
        }
        records[index] = updated
        persist()
        AgentLogStore.info("Personne #${updated.id.take(8)} nommée : ${updated.label ?: "(inconnue)"}")
        return updated
    }

    @Synchronized
    fun forget(id: String) {
        val record = records.firstOrNull { it.id == id } ?: return
        records.remove(record)
        if (record.thumbnailPath.isNotBlank()) runCatching { File(record.thumbnailPath).delete() }
        persist()
    }

    private fun purgeExpired(now: Long) {
        val expired = records.filter { it.label == null && it.expiresAt != null && it.expiresAt <= now }
        if (expired.isEmpty()) return
        expired.forEach { record ->
            if (record.thumbnailPath.isNotBlank()) runCatching { File(record.thumbnailPath).delete() }
        }
        records.removeAll(expired.toSet())
        persist()
        AgentLogStore.info("${expired.size} personne(s) non nommée(s) oubliée(s) après 30 jours")
    }

    private fun load(): MutableList<AgentFaceRecord> {
        if (!file.isFile) return mutableListOf()
        return runCatching {
            val type = object : TypeToken<List<AgentFaceRecord>>() {}.type
            gson.fromJson<List<AgentFaceRecord>>(file.readText(), type).toMutableList()
        }.getOrElse {
            AgentLogStore.warn("Mémoire des visages illisible : ${it.message}")
            mutableListOf()
        }
    }

    private fun persist() {
        runCatching { file.writeText(gson.toJson(records)) }
            .onFailure { AgentLogStore.warn("Mémoire des visages non sauvegardée : ${it.message}") }
    }

    private fun summaryFor(encounters: Int, label: String?, now: Long): String {
        val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(now))
        return if (label == null) {
            "Personne non nommée, vue $encounters fois. Dernière apparition le $date."
        } else {
            "$label, vu $encounters fois. Dernière apparition le $date."
        }
    }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (index in a.indices) {
            dot += a[index] * b[index]
            na += a[index] * a[index]
            nb += b[index] * b[index]
        }
        val denominator = sqrt(na) * sqrt(nb)
        return if (denominator == 0.0) 0.0 else dot / denominator
    }

    private companion object {
        const val MATCH_THRESHOLD = 0.82
        const val TTL_MS = 30L * 24L * 60L * 60L * 1000L
    }
}
