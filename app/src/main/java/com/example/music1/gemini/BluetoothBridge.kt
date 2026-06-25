package com.example.music1.gemini

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object BluetoothBridge {
    private val _commands = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val commands = _commands.asSharedFlow()

    fun sendCommand(cmd: String) {
        _commands.tryEmit(cmd)
    }
}
