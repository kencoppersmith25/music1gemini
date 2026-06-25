package com.example.music1.gemini

import android.content.Context
import android.media.AudioManager

class BluetoothManager(private val context: Context) {
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    fun isBluetoothAudioOn(): Boolean {
        return audioManager.isBluetoothA2dpOn
    }
}
