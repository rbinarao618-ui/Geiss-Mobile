package com.example.geiss.engine

import com.example.audio.AudioAnalyzer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared engine bus linking the GeissDrop audio player and the Android Live Wallpaper Service.
 * Allows the Live Wallpaper to react to live music FFT frames and mirror the selected MilkDrop preset.
 */
object GeissEngineBus {
    val analyzer = AudioAnalyzer()

    @Volatile
    var isAudioPlaying: Boolean = false

    private val _activePreset = MutableStateFlow(MilkPresets.builtInPresets.first())
    val activePreset: StateFlow<MilkPreset> = _activePreset.asStateFlow()

    fun publishPreset(preset: MilkPreset) {
        _activePreset.value = preset
    }
}
