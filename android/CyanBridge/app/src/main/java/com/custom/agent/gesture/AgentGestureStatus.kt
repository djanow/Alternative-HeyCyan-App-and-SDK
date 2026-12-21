package com.custom.agent.gesture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AgentGestureStatus {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()
    private val _message = MutableStateFlow("Arrêté")
    val message: StateFlow<String> = _message.asStateFlow()

    fun update(running: Boolean, message: String) {
        _running.value = running
        _message.value = message
    }
}
