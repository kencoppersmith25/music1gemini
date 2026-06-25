package com.example.music1.gemini

class ModeFactory {
    fun buildModeFromTag(name: String, stations: List<Station>): Mode {
        return Mode(name = name, stations = stations)
    }
}
