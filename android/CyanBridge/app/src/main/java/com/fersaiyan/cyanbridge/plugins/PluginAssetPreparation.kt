package com.fersaiyan.cyanbridge.plugins

import android.content.Context
import android.util.Log
import com.fersaiyan.cyanbridge.ai.router.MediaInferenceRoutingPolicy
import com.fersaiyan.cyanbridge.ai.speaker.SpeakerModelDownloads
import com.fersaiyan.cyanbridge.ai.speaker.SpeakerModelStore
import com.fersaiyan.cyanbridge.ai.speaker.SpeakerModels
import com.fersaiyan.cyanbridge.ai.transcription.parakeet.ParakeetModels
import com.fersaiyan.cyanbridge.plugins.walkingaid.WalkingAidDetectorDownload
import com.fersaiyan.cyanbridge.shared.plugins.NativePluginIds
import com.fersaiyan.cyanbridge.shared.prefs.PluginPrefs
import com.fersaiyan.cyanbridge.shared.prefs.get
import com.fersaiyan.cyanbridge.shared.settings.AgentProviderType

/**
 * Prepares the small assets required by the enabled plugins without switching any of them on.
 * Disabled plugins never trigger a download here.
 */
object PluginAssetPreparation {
    private const val TAG = "PluginAssets"

    /** Called at app start: only enabled plugins are prepared. */
    fun ensureForEnabledPlugins(context: Context) {
        val app = context.applicationContext
        if (enabled(app, NativePluginIds.WALKING_AID)) {
            runCatching {
                if (WalkingAidDetectorDownload.startIfMissing(app)) {
                    Log.i(TAG, "Walking Aid detector download started")
                }
            }.onFailure { Log.w(TAG, "Walking Aid preparation failed: ${it.message}") }
        }
        val meeting = enabled(app, NativePluginIds.MEETING_SPARK_NOTES)
        val speech = meeting || enabled(app, NativePluginIds.LIVE_CAPTION_RELAY) ||
            enabled(app, NativePluginIds.HANDS_FREE_TRANSLATOR)
        if (meeting) {
            runCatching {
                if (!SpeakerModelStore.isInstalled(app, SpeakerModels.DEFAULT) &&
                    SpeakerModelDownloads.start(app, SpeakerModels.DEFAULT)
                ) {
                    Log.i(TAG, "Meeting speaker model download started")
                }
            }.onFailure { Log.w(TAG, "Meeting speaker preparation failed: ${it.message}") }
        }
        if (speech && MediaInferenceRoutingPolicy.resolve(app) == AgentProviderType.LOCAL_AGENT) {
            runCatching {
                if (ParakeetModels.ensureDownloadStarted(app)) {
                    Log.i(TAG, "Local speech model download started for enabled plugins")
                }
            }.onFailure { Log.w(TAG, "Local speech preparation failed: ${it.message}") }
        }
    }

    /** Called when the Plugins screen opens: small assets are preloaded even before switching on. */
    fun ensure(context: Context) {
        val app = context.applicationContext
        runCatching {
            if (WalkingAidDetectorDownload.startIfMissing(app)) {
                Log.i(TAG, "Walking Aid detector download started")
            }
        }.onFailure { Log.w(TAG, "Walking Aid preparation failed: ${it.message}") }
        runCatching {
            if (!SpeakerModelStore.isInstalled(app, SpeakerModels.DEFAULT) &&
                SpeakerModelDownloads.start(app, SpeakerModels.DEFAULT)
            ) {
                Log.i(TAG, "Meeting speaker model download started")
            }
        }.onFailure { Log.w(TAG, "Meeting model preparation failed: ${it.message}") }
    }

    private fun enabled(context: Context, pluginId: String): Boolean =
        PluginPrefs.Community.nativePluginEnabled[pluginId][context]
}
