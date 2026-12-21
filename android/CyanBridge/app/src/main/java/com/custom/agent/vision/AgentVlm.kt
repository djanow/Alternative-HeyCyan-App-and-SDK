package com.custom.agent.vision

import android.content.Context
import android.util.Base64
import com.custom.agent.core.AgentLogStore
import com.custom.agent.core.AgentPrefs
import com.fersaiyan.cyanbridge.localmodels.engine.EngineLoadConfig
import com.fersaiyan.cyanbridge.localmodels.engine.GenerationConfig
import com.fersaiyan.cyanbridge.localmodels.engine.LiteRtLocalInferenceEngine
import com.fersaiyan.cyanbridge.localmodels.settings.LocalComputeBackend
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

enum class VlmState { UNLOADED, LOADING, READY, ERROR }

data class VlmStatus(
    val state: VlmState = VlmState.UNLOADED,
    val modelName: String? = null,
    val message: String? = null,
)

/** The hybrid contract asked for by the mission: local LiteRT-LM or an OpenAI-compatible endpoint. */
interface VisionLanguageProvider {
    val id: String
    fun isReady(): Boolean
    suspend fun load(modelPath: String)
    suspend fun unload()
    suspend fun generate(prompt: String, imagePath: String?, systemPrompt: String?, maxTokens: Int): String
}

/** Uses CyanBridge's existing, proven LiteRT-LM runtime with a model the user imported. */
class LiteRtVisionLanguageProvider(context: Context) : VisionLanguageProvider {
    override val id: String = "litert-lm"
    private val engine = LiteRtLocalInferenceEngine(context.applicationContext)

    override fun isReady(): Boolean = engine.isModelLoaded()

    override suspend fun load(modelPath: String) {
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        engine.loadModel(
            modelPath,
            EngineLoadConfig(
                contextSize = 4096,
                cpuThreads = threads,
                computeBackend = LocalComputeBackend.CPU,
                gpuLayers = 0,
                speculativeDecoding = false,
                weightCache = false,
                gpuWeightCache = false,
            ),
        )
    }

    override suspend fun unload() {
        engine.unloadModel()
    }

    override suspend fun generate(
        prompt: String,
        imagePath: String?,
        systemPrompt: String?,
        maxTokens: Int,
    ): String = withContext(Dispatchers.IO) {
        val result = engine.generate(
            GenerationConfig(
                prompt = prompt,
                temperature = 0.2,
                topP = 0.9,
                topK = 40,
                maxTokens = maxTokens,
                repetitionPenalty = 1.05,
                seed = 1,
                structuredJson = false,
                imagePaths = listOfNotNull(imagePath),
                systemInstruction = systemPrompt,
            ),
        ) { /* final answer only */ }
        result.text.trim()
    }
}

/** OpenAI-compatible chat completions endpoint (Ollama, llama.cpp server, LM Studio, a relay...). */
class OpenAiVisionLanguageProvider(
    baseUrl: () -> String,
    apiKey: () -> String,
    model: () -> String,
) : VisionLanguageProvider {
    override val id: String = "openai-compatible"
    private val baseUrl = baseUrl
    private val apiKey = apiKey
    private val model = model

    override fun isReady(): Boolean = baseUrl().isNotBlank() && model().isNotBlank()

    override suspend fun load(modelPath: String) = Unit
    override suspend fun unload() = Unit

    override suspend fun generate(
        prompt: String,
        imagePath: String?,
        systemPrompt: String?,
        maxTokens: Int,
    ): String = withContext(Dispatchers.IO) {
        val url = endpointUrl()
        val body = requestBody(prompt, imagePath, systemPrompt, maxTokens)
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 180_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            if (apiKey().isNotBlank()) setRequestProperty("Authorization", "Bearer ${apiKey()}")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("VLM distant HTTP $code : ${response.take(300)}")
            val root = JsonParser.parseString(response).asJsonObject
            val content = root.getAsJsonArray("choices")?.firstOrNull()
                ?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonObject("message")?.get("content")
            when {
                content == null || content.isJsonNull -> error("Réponse du VLM distant sans contenu")
                content.isJsonPrimitive -> content.asString.trim()
                content.isJsonArray -> content.asJsonArray.joinToString("") { part ->
                    part.takeIf { it.isJsonObject }?.asJsonObject?.get("text")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                }.trim()
                else -> content.toString()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun endpointUrl(): String {
        val base = baseUrl().trim().trimEnd('/')
        return when {
            base.endsWith("/chat/completions") -> base
            base.endsWith("/v1") -> "$base/chat/completions"
            else -> "$base/v1/chat/completions"
        }
    }

    private fun requestBody(prompt: String, imagePath: String?, systemPrompt: String?, maxTokens: Int): String {
        val messages = JsonArray()
        if (!systemPrompt.isNullOrBlank()) {
            messages.add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", systemPrompt)
            })
        }
        val user = JsonObject().apply { addProperty("role", "user") }
        if (imagePath != null) {
            val image = File(imagePath)
            if (!image.isFile) error("Image introuvable pour le VLM distant : $imagePath")
            val bytes = image.readBytes()
            val dataUrl = "data:image/jpeg;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}"
            val parts = JsonArray()
            parts.add(JsonObject().apply {
                addProperty("type", "text")
                addProperty("text", prompt)
            })
            parts.add(JsonObject().apply {
                addProperty("type", "image_url")
                add("image_url", JsonObject().apply { addProperty("url", dataUrl) })
            })
            user.add("content", parts)
        } else {
            user.addProperty("content", prompt)
        }
        messages.add(user)
        val root = JsonObject().apply {
            addProperty("model", model())
            add("messages", messages)
            addProperty("temperature", 0.2)
            addProperty("max_tokens", maxTokens)
            addProperty("stream", false)
        }
        return root.toString()
    }
}

/** Chooses local or remote, loads lazily, and releases local weights after inactivity. */
class AgentVlmManager(context: Context, private val prefs: AgentPrefs) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val local = LiteRtVisionLanguageProvider(context)
    private val remote = OpenAiVisionLanguageProvider(
        baseUrl = { prefs.remoteBaseUrl.value },
        apiKey = { prefs.remoteApiKey.value },
        model = { prefs.remoteModel.value },
    )
    private val loadMutex = Mutex()
    private val generationMutex = Mutex()
    private val _status = MutableStateFlow(VlmStatus())
    val status: StateFlow<VlmStatus> = _status.asStateFlow()

    @Volatile
    private var lastUseAtMs: Long = 0L
    private var unloadJob: Job? = null

    fun available(): Boolean = when {
        prefs.useRemoteVlm.value && remote.isReady() -> true
        prefs.localModelPath.value.isNotBlank() -> true
        local.isReady() -> true
        else -> false
    }

    fun isLocalLoaded(): Boolean = local.isReady()

    suspend fun loadLocal(): Boolean = loadMutex.withLock {
        val loaded = ensureLocalLoaded()
        if (loaded) {
            lastUseAtMs = System.currentTimeMillis()
            scheduleUnload()
        }
        loaded
    }

    private suspend fun ensureLocalLoaded(): Boolean {
        if (local.isReady()) return true
        val path = prefs.localModelPath.value.trim()
        if (path.isBlank()) {
            _status.value = VlmStatus(VlmState.ERROR, message = "Aucun fichier VLM local sélectionné")
            return false
        }
        val file = File(path)
        if (!file.isFile) {
            _status.value = VlmStatus(VlmState.ERROR, message = "Fichier VLM introuvable : $path")
            return false
        }
        _status.value = VlmStatus(VlmState.LOADING, modelName = file.name, message = "Chargement en cours…")
        AgentLogStore.info("Chargement du VLM local ${file.name}")
        return try {
            local.load(file.absolutePath)
            _status.value = VlmStatus(VlmState.READY, modelName = file.name, message = "Modèle local chargé")
            AgentLogStore.info("VLM local prêt : ${file.name}")
            true
        } catch (error: Throwable) {
            _status.value = VlmStatus(VlmState.ERROR, modelName = file.name, message = error.message ?: "Échec du chargement")
            AgentLogStore.error("Échec du chargement du VLM local", error)
            false
        }
    }

    suspend fun unloadLocal() {
        unloadJob?.cancel()
        unloadJob = null
        loadMutex.withLock {
            if (local.isReady()) {
                runCatching { local.unload() }
                AgentLogStore.info("VLM local déchargé")
            }
            _status.value = VlmStatus(VlmState.UNLOADED, message = "Modèle local déchargé")
        }
    }

    suspend fun complete(
        prompt: String,
        imagePath: String? = null,
        systemPrompt: String? = null,
        maxTokens: Int = 512,
    ): String {
        try {
            return generationMutex.withLock {
                lastUseAtMs = System.currentTimeMillis()
                cancelUnload()
                val remoteWanted = prefs.useRemoteVlm.value && remote.isReady()
                var remoteFailure: Throwable? = null
                if (remoteWanted) {
                    try {
                        AgentLogStore.info("VLM distant (${prefs.remoteModel.value})")
                        return@withLock remote.generate(prompt, imagePath, systemPrompt, maxTokens)
                    } catch (error: Throwable) {
                        remoteFailure = error
                        AgentLogStore.warn("VLM distant indisponible, repli local : ${error.message}")
                    }
                }
                if (local.isReady() || prefs.localModelPath.value.isNotBlank()) {
                    val loaded = loadMutex.withLock { ensureLocalLoaded() }
                    if (!loaded) {
                        throw remoteFailure ?: IllegalStateException(_status.value.message ?: "VLM local indisponible")
                    }
                    AgentLogStore.info("VLM local (${_status.value.modelName ?: "modèle"})")
                    return@withLock local.generate(prompt, imagePath, systemPrompt, maxTokens)
                }
                throw remoteFailure ?: IllegalStateException("Aucun VLM configuré (modèle local ou serveur distant)")
            }
        } finally {
            lastUseAtMs = System.currentTimeMillis()
            scheduleUnload()
        }
    }

    private fun cancelUnload() {
        unloadJob?.cancel()
        unloadJob = null
    }

    private fun scheduleUnload() {
        if (!local.isReady()) return
        cancelUnload()
        val seconds = prefs.idleUnloadSeconds.value
        unloadJob = scope.launch {
            delay(seconds * 1000L)
            if (System.currentTimeMillis() - lastUseAtMs < seconds * 1000L) return@launch
            loadMutex.withLock {
                if (System.currentTimeMillis() - lastUseAtMs < seconds * 1000L) return@withLock
                if (local.isReady()) {
                    runCatching { local.unload() }
                    _status.value = VlmStatus(VlmState.UNLOADED, message = "Déchargé après ${seconds / 60} min d'inactivité")
                    AgentLogStore.info("VLM local déchargé après inactivité (${seconds}s)")
                }
            }
        }
    }
}
