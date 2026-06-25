package com.example.music1.gemini.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import com.example.music1.gemini.BluetoothManager

@Composable
fun BluetoothScreen() {
    val context = LocalContext.current
    val bluetoothManager = remember { BluetoothManager(context) }
}
