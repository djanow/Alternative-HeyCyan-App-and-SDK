package com.custom.agent.vision

import android.content.Context
import com.custom.agent.AgentCore
import com.custom.agent.core.AgentLogStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Optional bridge from CyanBridge's own glasses photo questions to the agent's OCR auto.
 * It never blocks the question: the image is copied and OCR'd on a background scope.
 */
object AgentPhotoHooks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seen = ConcurrentHashMap.newKeySet<String>()

    fun onPhotoReady(context: Context, imagePath: String) {
        val appContext = context.applicationContext
        val core = AgentCore.get(appContext)
        if (!core.prefs.autoOcrEnabled.value) return
        val file = File(imagePath)
        if (!file.isFile || file.length() == 0L) return
        val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
        if (!seen.add(key)) return
        scope.launch {
            runCatching {
                core.autoOcr.process(file, source = "app", copyToAgentStorage = true, saveNamedNote = true)
            }.onFailure { error ->
                seen.remove(key)
                AgentLogStore.error("OCR auto de la photo lunettes en échec", error)
            }
        }
    }
}
