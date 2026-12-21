package com.custom.agent.voice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.custom.agent.core.AgentLogStore

/**
 * Routes microphone capture to the glasses' Bluetooth SCO/HFP link when one exists. TTS output
 * follows the glasses' A2DP/SCO route through CyanBridge's existing speaker stack.
 */
object AgentAudioRoute {
    fun prepareCapture(context: Context): AutoCloseable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val manager = context.getSystemService(AudioManager::class.java) ?: return null
        val device = manager.availableCommunicationDevices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        } ?: return null
        val selected = runCatching { manager.setCommunicationDevice(device) }.getOrDefault(false)
        if (!selected) return null
        AgentLogStore.info("Micro routé vers le Bluetooth SCO des lunettes")
        return AutoCloseable {
            runCatching { manager.clearCommunicationDevice() }
        }
    }
}
