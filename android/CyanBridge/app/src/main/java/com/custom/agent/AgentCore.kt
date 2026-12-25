package com.custom.agent

import android.content.Context
import com.custom.agent.backend.EditBackendClient
import com.custom.agent.core.AgentCommandRunner
import com.custom.agent.core.AgentDailyBrief
import com.custom.agent.core.AgentPrefs
import com.custom.agent.core.AgentToolRegistry
import com.custom.agent.storage.AgentDatabase
import com.custom.agent.storage.AgentRepository
import com.custom.agent.tools.AgentTools
import com.custom.agent.vision.AgentAutoOcr
import com.custom.agent.vision.AgentOcrEngine
import com.custom.agent.vision.AgentVlmManager
import com.custom.agent.voice.AgentSpeaker

/**
 * Single process-wide wiring of the isolated agent layer. Nothing here changes CyanBridge's
 * existing device managers; the agent calls their public entry points.
 */
class AgentCore private constructor(context: Context) {
    val appContext: Context = context.applicationContext

    val prefs = AgentPrefs(appContext)
    val editBackend = EditBackendClient(appContext, prefs)
    private val database = AgentDatabase.get(appContext)
    val repository = AgentRepository(database.agentDao(), editBackend)
    val ocrEngine = AgentOcrEngine(appContext)
    val speaker = AgentSpeaker(appContext, editBackend, prefs)
    val vlm = AgentVlmManager(appContext, prefs)
    val autoOcr = AgentAutoOcr(appContext, prefs, repository, ocrEngine)
    val tools = AgentTools(appContext, prefs, repository, autoOcr, speaker)
    val registry = AgentToolRegistry(tools)
    val runner = AgentCommandRunner(prefs, vlm, registry, editBackend, repository)
    val dailyBrief = AgentDailyBrief(registry, vlm, repository, prefs)

    companion object {
        @Volatile
        private var instance: AgentCore? = null

        fun get(context: Context): AgentCore =
            instance ?: synchronized(this) {
                instance ?: AgentCore(context).also { instance = it }
            }
    }
}
