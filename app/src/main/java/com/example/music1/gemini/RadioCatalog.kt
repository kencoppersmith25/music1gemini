package com.example.music1.gemini

import kotlinx.coroutines.flow.MutableStateFlow

object RadioCatalog {
    val modesFlow = MutableStateFlow<List<Mode>>(emptyList())
    var modes: List<Mode>
        get() = modesFlow.value
        set(value) {
            modesFlow.value = value
        }
}
