package com.example.audio

import androidx.annotation.DrawableRes

enum class SynthProgram(
    val displayTitle: String,
    val artist: String,
    val bpm: Int,
    val durationMs: Long,
    val keyNoteMidi: Int
) {
    CYBERPUNK_DRIVE("Neon Telemetry", "Geiss Synth Lab", 124, 195_000L, 45),
    ACID_REACTOR("303 Acid Reactor", "Geiss Synth Lab", 136, 180_000L, 41),
    ORBITAL_DRIFT("Orbital Resonance", "Geiss Synth Lab", 96, 210_000L, 48),
    LIQUID_DNB("Liquid Subspace", "Geiss Synth Lab", 170, 185_000L, 43),
    CHIPTUNE_SPIRO("8-Bit Lissajous", "Geiss Synth Lab", 140, 165_000L, 52),
    MIDNIGHT_TECHNO("Obsidian Pulse", "Geiss Synth Lab", 128, 200_000L, 38)
}

data class AudioTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "GeissDrop Studio",
    val durationMs: Long,
    val uriString: String? = null,
    val synthProgram: SynthProgram? = null,
    @DrawableRes val coverResId: Int? = null,
    val embeddedArtBytes: ByteArray? = null
) {
    val isBuiltInSynth: Boolean get() = synthProgram != null
}

enum class RepeatMode {
    OFF, ALL, ONE
}

data class PlaybackState(
    val currentTrack: AudioTrackItem? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isShuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.ALL,
    val errorMessage: String? = null
)

class AudioFrameSnapshot {
    val waveLeft = FloatArray(512)
    val waveRight = FloatArray(512)
    val spectrum = FloatArray(256)
    @Volatile var bass: Float = 0.0f
    @Volatile var mid: Float = 0.0f
    @Volatile var treb: Float = 0.0f
    @Volatile var bassAtt: Float = 1.0f
    @Volatile var midAtt: Float = 1.0f
    @Volatile var trebAtt: Float = 1.0f
    @Volatile var isBeat: Boolean = false
    @Volatile var hasLiveAudio: Boolean = false
}
