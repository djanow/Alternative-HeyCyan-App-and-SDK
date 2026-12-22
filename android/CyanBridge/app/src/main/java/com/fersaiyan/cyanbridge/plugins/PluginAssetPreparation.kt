package com.fersaiyan.cyanbridge.plugins

import android.content.Context
import android.util.Log
import com.fersaiyan.cyanbridge.ai.speaker.SpeakerModelDownloads
import com.fersaiyan.cyanbridge.ai.speaker.SpeakerModelStore
import com.fersaiyan.cyanbridge.ai.speaker.SpeakerModels
import com.fersaiyan.cyanbridge.plugins.walkingaid.WalkingAidDetectorDownload

/**
 * Prepares the small assets required by two native plugins without switching them on. The
 * switches are deliberately untouched: the user chooses when a plugin starts. Called when the
 * Plugins screen opens, so no download happens until the user visits that screen.
 */
object PluginAssetPreparation {
    private const val TAG = "PluginAssets"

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
}
