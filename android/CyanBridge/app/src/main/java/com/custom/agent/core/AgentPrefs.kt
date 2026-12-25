package com.custom.agent.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Settings of the custom agent layer. Kept in its own preferences file so the original
 * CyanBridge settings and migrators never see or rewrite them.
 */
class AgentPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    init {
        configureForkDefaults()
    }

    val wakeWordEnabled = MutableStateFlow(prefs.getBoolean(KEY_WAKE_WORD, true))
    val autoOcrEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_OCR, true))
    val transcriptionEnabled = MutableStateFlow(prefs.getBoolean(KEY_TRANSCRIPTION, true))
    val journalEnabled = MutableStateFlow(prefs.getBoolean(KEY_JOURNAL, false))
    val gestureEnabled = MutableStateFlow(prefs.getBoolean(KEY_GESTURE, false))
    val faceMemoryEnabled = MutableStateFlow(prefs.getBoolean(KEY_FACE_MEMORY, false))
    val sceneMemoryEnabled = MutableStateFlow(prefs.getBoolean(KEY_SCENE_MEMORY, false))
    val autoSpeakEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_SPEAK, true))
    val geminiAppEnabled = MutableStateFlow(prefs.getBoolean(KEY_GEMINI_APP, true))
    val skipMediaTranscription = MutableStateFlow(prefs.getBoolean(KEY_SKIP_MEDIA, true))
    val usePcTts = MutableStateFlow(prefs.getBoolean(KEY_USE_PC_TTS, true))

    val wakePhrase = MutableStateFlow(prefs.getString(KEY_WAKE_PHRASE, "ok édit") ?: "ok édit")
    val ttsLanguage = MutableStateFlow(prefs.getString(KEY_TTS_LANGUAGE, "fr") ?: "fr")

    val useRemoteVlm = MutableStateFlow(prefs.getBoolean(KEY_USE_REMOTE_VLM, true))
    val localModelPath = MutableStateFlow(prefs.getString(KEY_LOCAL_MODEL_PATH, "") ?: "")
    val remoteBaseUrl = MutableStateFlow(prefs.getString(KEY_REMOTE_BASE_URL, "$DEFAULT_BACKEND_URL/v1") ?: "$DEFAULT_BACKEND_URL/v1")
    val remoteApiKey = MutableStateFlow(prefs.getString(KEY_REMOTE_API_KEY, "") ?: "")
    val remoteModel = MutableStateFlow(prefs.getString(KEY_REMOTE_MODEL, "edit") ?: "edit")

    val editBackendEnabled = MutableStateFlow(prefs.getBoolean(KEY_EDIT_BACKEND_ENABLED, true))
    val editBackendUrl = MutableStateFlow(
        prefs.getString(KEY_EDIT_BACKEND_URL, "http://100.111.33.89:8787") ?: "http://100.111.33.89:8787"
    )
    val editBackendToken = MutableStateFlow(prefs.getString(KEY_EDIT_BACKEND_TOKEN, "") ?: "")

    val webhookUrl = MutableStateFlow(prefs.getString(KEY_WEBHOOK_URL, "") ?: "")
    val webhookToken = MutableStateFlow(prefs.getString(KEY_WEBHOOK_TOKEN, "") ?: "")
    val idleUnloadSeconds = MutableStateFlow(prefs.getInt(KEY_IDLE_UNLOAD_SECONDS, 180))

    fun setWakeWordEnabled(value: Boolean) = putBoolean(KEY_WAKE_WORD, value, wakeWordEnabled)
    fun setAutoOcrEnabled(value: Boolean) = putBoolean(KEY_AUTO_OCR, value, autoOcrEnabled)
    fun setTranscriptionEnabled(value: Boolean) = putBoolean(KEY_TRANSCRIPTION, value, transcriptionEnabled)
    fun setJournalEnabled(value: Boolean) = putBoolean(KEY_JOURNAL, value, journalEnabled)
    fun setGestureEnabled(value: Boolean) = putBoolean(KEY_GESTURE, value, gestureEnabled)
    fun setFaceMemoryEnabled(value: Boolean) = putBoolean(KEY_FACE_MEMORY, value, faceMemoryEnabled)
    fun setSceneMemoryEnabled(value: Boolean) = putBoolean(KEY_SCENE_MEMORY, value, sceneMemoryEnabled)
    fun setAutoSpeakEnabled(value: Boolean) = putBoolean(KEY_AUTO_SPEAK, value, autoSpeakEnabled)
    fun setGeminiAppEnabled(value: Boolean) = putBoolean(KEY_GEMINI_APP, value, geminiAppEnabled)
    fun setSkipMediaTranscription(value: Boolean) = putBoolean(KEY_SKIP_MEDIA, value, skipMediaTranscription)
    fun setUsePcTts(value: Boolean) = putBoolean(KEY_USE_PC_TTS, value, usePcTts)
    fun setUseRemoteVlm(value: Boolean) = putBoolean(KEY_USE_REMOTE_VLM, value, useRemoteVlm)
    fun setLocalModelPath(value: String) = putString(KEY_LOCAL_MODEL_PATH, value, localModelPath)
    fun setRemoteBaseUrl(value: String) = putString(KEY_REMOTE_BASE_URL, value.trim(), remoteBaseUrl)
    fun setRemoteApiKey(value: String) = putString(KEY_REMOTE_API_KEY, value.trim(), remoteApiKey)
    fun setRemoteModel(value: String) = putString(KEY_REMOTE_MODEL, value.trim(), remoteModel)
    fun setWakePhrase(value: String) = putString(KEY_WAKE_PHRASE, value.trim().ifBlank { "ok édit" }, wakePhrase)
    fun setTtsLanguage(value: String) = putString(KEY_TTS_LANGUAGE, value.trim().ifBlank { "fr" }, ttsLanguage)
    fun setEditBackendEnabled(value: Boolean) = putBoolean(KEY_EDIT_BACKEND_ENABLED, value, editBackendEnabled)
    fun setEditBackendUrl(value: String) = putString(KEY_EDIT_BACKEND_URL, value.trim(), editBackendUrl)
    fun setEditBackendToken(value: String) = putString(KEY_EDIT_BACKEND_TOKEN, value.trim(), editBackendToken)
    fun setWebhookUrl(value: String) = putString(KEY_WEBHOOK_URL, value.trim(), webhookUrl)
    fun setWebhookToken(value: String) = putString(KEY_WEBHOOK_TOKEN, value.trim(), webhookToken)
    fun setIdleUnloadSeconds(value: Int) {
        val seconds = value.coerceIn(30, 3600)
        prefs.edit().putInt(KEY_IDLE_UNLOAD_SECONDS, seconds).apply()
        idleUnloadSeconds.value = seconds
    }

    /** One-time configuration for this personal fork: use the PC backend out of the box. */
    private fun configureForkDefaults() {
        val version = prefs.getInt(KEY_CONFIG_VERSION, 0)
        if (version >= 4) return
        val editor = prefs.edit()
        if (version < 1) {
            editor.putBoolean(KEY_USE_REMOTE_VLM, true)
            val currentBase = prefs.getString(KEY_REMOTE_BASE_URL, null)
            if (currentBase.isNullOrBlank() || currentBase == "http://10.0.2.2:11434/v1") {
                editor.putString(KEY_REMOTE_BASE_URL, "$DEFAULT_BACKEND_URL/v1")
            }
            val currentModel = prefs.getString(KEY_REMOTE_MODEL, null)
            if (currentModel.isNullOrBlank() || currentModel == "qwen2.5-vl") {
                editor.putString(KEY_REMOTE_MODEL, "edit")
            }
            if (!prefs.contains(KEY_EDIT_BACKEND_URL)) {
                editor.putString(KEY_EDIT_BACKEND_URL, DEFAULT_BACKEND_URL)
            }
        }
        if (version < 2) {
            val currentPhrase = prefs.getString(KEY_WAKE_PHRASE, null)
            if (currentPhrase.isNullOrBlank() || currentPhrase in setOf("hey édit", "hey edit", "hey cyan", "ok édit", "ok edit")) {
                editor.putString(KEY_WAKE_PHRASE, "ok édit")
            }
        }
        if (version < 3) {
            // The wake word must be on by default for an assistant that listens for "ok édit".
            editor.putBoolean(KEY_GEMINI_APP, false)
            editor.putBoolean(KEY_WAKE_WORD, true)
        }
        if (version < 4) {
            // The hand-off now targets Gemini app/web, never the Google Search entry point.
            editor.putBoolean(KEY_GEMINI_APP, true)
        }
        editor.putInt(KEY_CONFIG_VERSION, 4)
        editor.apply()
    }

    private fun putBoolean(key: String, value: Boolean, flow: MutableStateFlow<Boolean>) {
        prefs.edit().putBoolean(key, value).apply()
        flow.value = value
    }

    private fun putString(key: String, value: String, flow: MutableStateFlow<String>) {
        prefs.edit().putString(key, value).apply()
        flow.value = value
    }

    private companion object {
        const val FILE_NAME = "custom_agent_prefs"
        const val KEY_WAKE_WORD = "wake_word_enabled"
        const val KEY_AUTO_OCR = "auto_ocr_enabled"
        const val KEY_TRANSCRIPTION = "transcription_enabled"
        const val KEY_JOURNAL = "journal_enabled"
        const val KEY_GESTURE = "gesture_enabled"
        const val KEY_FACE_MEMORY = "face_memory_enabled"
        const val KEY_SCENE_MEMORY = "scene_memory_enabled"
        const val KEY_AUTO_SPEAK = "auto_speak_enabled"
        const val KEY_GEMINI_APP = "gemini_app_enabled"
        const val KEY_SKIP_MEDIA = "skip_media_transcription"
        const val KEY_USE_PC_TTS = "use_pc_tts"
        const val KEY_WAKE_PHRASE = "wake_phrase"
        const val KEY_TTS_LANGUAGE = "tts_language"
        const val KEY_USE_REMOTE_VLM = "use_remote_vlm"
        const val KEY_LOCAL_MODEL_PATH = "local_model_path"
        const val KEY_REMOTE_BASE_URL = "remote_base_url"
        const val KEY_REMOTE_API_KEY = "remote_api_key"
        const val KEY_REMOTE_MODEL = "remote_model"
        const val KEY_EDIT_BACKEND_ENABLED = "edit_backend_enabled"
        const val KEY_EDIT_BACKEND_URL = "edit_backend_url"
        const val KEY_EDIT_BACKEND_TOKEN = "edit_backend_token"
        const val KEY_WEBHOOK_URL = "webhook_url"
        const val KEY_WEBHOOK_TOKEN = "webhook_token"
        const val KEY_IDLE_UNLOAD_SECONDS = "idle_unload_seconds"
        const val KEY_CONFIG_VERSION = "fork_config_version"
        const val DEFAULT_BACKEND_URL = "http://100.111.33.89:8787"
    }
}
