package com.custom.agent.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.custom.agent.core.AgentLogStore
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/** Files of the custom agent: imported VLM weights, offline wake-word model and captured photos. */
object AgentModelStore {
    private const val VOSK_DIR = "vosk-model-small-fr-0.22"
    private const val VOSK_ASSET = "custom_agent/vosk-model-small-fr-0.22.zip"
    private const val MODEL_DIR = "agent_models"
    private const val PHOTO_DIR = "agent_photos"

    fun modelDirectory(context: Context): File = File(context.filesDir, MODEL_DIR).apply { mkdirs() }
    fun photoDirectory(context: Context): File = File(context.filesDir, PHOTO_DIR).apply { mkdirs() }
    fun voskDirectory(context: Context): File = File(modelDirectory(context), VOSK_DIR)

    /** Copies a user-picked model into app-private storage. Streams, so multi-GB files are safe. */
    fun importModel(context: Context, uri: Uri): File {
        val resolver = context.contentResolver
        val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
            ?.takeIf { it.isNotBlank() }
            ?: "model.litertlm"
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(96)
        val target = File(modelDirectory(context), safeName)
        val part = File(target.parentFile, "$safeName.part")
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(part).use { output -> input.copyTo(output, 256 * 1024) }
        } ?: error("Impossible d'ouvrir le fichier sélectionné")
        if (!part.renameTo(target)) {
            part.delete()
            error("Impossible de finaliser l'import du modèle")
        }
        AgentLogStore.info("Modèle importé : ${target.absolutePath} (${target.length() / (1024 * 1024)} Mo)")
        return target
    }

    /** Extracts the bundled Vosk model once and returns its directory. */
    fun ensureVoskModel(context: Context): File {
        val target = voskDirectory(context)
        if (File(target, "conf/model.conf").isFile) return target
        val staging = File(modelDirectory(context), "vosk-staging")
        if (staging.exists()) staging.deleteRecursively()
        staging.mkdirs()
        context.assets.open(VOSK_ASSET).use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zip ->
                val root = staging.canonicalFile
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val out = File(staging, entry.name)
                    val canonical = out.canonicalFile
                    if (canonical.path != root.path && !canonical.path.startsWith(root.path + File.separator)) {
                        error("Archive du modèle vocal invalide")
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { zip.copyTo(it, 256 * 1024) }
                    }
                    zip.closeEntry()
                }
            }
        }
        val extracted = File(staging, VOSK_DIR)
        if (!File(extracted, "conf/model.conf").isFile) error("Modèle vocal introuvable dans l'archive")
        if (target.exists()) target.deleteRecursively()
        if (!extracted.renameTo(target)) {
            extracted.copyRecursively(target, overwrite = true)
            extracted.deleteRecursively()
        }
        staging.deleteRecursively()
        AgentLogStore.info("Modèle vocal hors-ligne installé : ${target.absolutePath}")
        return target
    }
}
