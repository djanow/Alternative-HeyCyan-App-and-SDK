package com.custom.agent.core

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AgentLogEntry(
    val timestamp: Long,
    val level: String,
    val message: String,
) {
    fun formattedTime(): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
}

/** Process-wide debug log shown by the agent's tool-calling screen. */
object AgentLogStore {
    private const val MAX_ENTRIES = 300
    private val _entries = MutableStateFlow<List<AgentLogEntry>>(emptyList())
    val entries: StateFlow<List<AgentLogEntry>> = _entries.asStateFlow()

    fun info(message: String) = add("INFO", message)
    fun warn(message: String) = add("WARN", message)
    fun error(message: String, throwable: Throwable? = null) {
        add("ERROR", if (throwable == null) message else "$message: ${throwable.message}")
        if (throwable != null) Log.w(TAG, message, throwable)
    }

    fun add(level: String, message: String) {
        Log.i(TAG, "[$level] $message")
        _entries.update { current ->
            (listOf(AgentLogEntry(System.currentTimeMillis(), level, message)) + current).take(MAX_ENTRIES)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }

    private const val TAG = "CustomAgent"
}
