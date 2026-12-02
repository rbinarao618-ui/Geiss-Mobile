package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.audio.AudioAnalyzer
import com.example.audio.AudioTrackItem
import com.example.audio.GeissAudioPlayer
import com.example.audio.PlaybackState
import com.example.audio.RepeatMode
import com.example.audio.SynthProgram
import com.example.data.PresetPreferencesRepository
import com.example.data.ZipImportManager
import com.example.data.ZipImportProgress
import com.example.geiss.engine.AiPresetGenState
import com.example.geiss.engine.AiPresetGenerator
import com.example.geiss.engine.GeissEngineBus
import com.example.geiss.engine.GeissTelemetry
import com.example.geiss.engine.MilkExpressionCompiler
import com.example.geiss.engine.MilkPreset
import com.example.geiss.engine.MilkPresetParser
import com.example.geiss.engine.MilkPresets
import com.example.geiss.engine.MilkVariableContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class StudioSheet {
    NONE, PRESETS, LIBRARY, EDITOR, CREDITS
}

data class GeissUiState(
    val tracks: List<AudioTrackItem> = emptyList(),
    val presets: List<MilkPreset> = MilkPresets.builtInPresets,
    val activePreset: MilkPreset = MilkPresets.builtInPresets.first(),
    val favoritePresetIds: Set<String> = emptySet(),
    val autoCyclePresets: Boolean = true,
    val cycleIntervalSeconds: Int = 18,
    val isHudVisible: Boolean = true,
    val activeSheet: StudioSheet = StudioSheet.NONE,
    val editorError: String? = null,
    val statusBanner: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    // Shared analyzer & bus so Live Wallpaper also receives real-time music reactivity
    val analyzer: AudioAnalyzer = GeissEngineBus.analyzer
    private val player = GeissAudioPlayer(application, analyzer)
    private val prefsRepo = PresetPreferencesRepository(application)

    val playbackState: StateFlow<PlaybackState> = player.playbackState

    // Isolated telemetry, zip-progress, and AI generation flows so they NEVER trigger full-screen recompositions
    private val _telemetry = MutableStateFlow(GeissTelemetry())
    val telemetry: StateFlow<GeissTelemetry> = _telemetry.asStateFlow()

    private val _zipProgress = MutableStateFlow<ZipImportProgress?>(null)
    val zipProgress: StateFlow<ZipImportProgress?> = _zipProgress.asStateFlow()

    private val _aiGenState = MutableStateFlow<AiPresetGenState>(AiPresetGenState.Idle)
    val aiGenState: StateFlow<AiPresetGenState> = _aiGenState.asStateFlow()

    private val _uiState = MutableStateFlow(GeissUiState(tracks = buildBuiltInTracks()))
    val uiState: StateFlow<GeissUiState> = _uiState.asStateFlow()

    private var autoCycleJob: Job? = null
    private var zipImportJob: Job? = null

    init {
        player.onTrackCompleted = {
            viewModelScope.launch(Dispatchers.Main) {
                handleTrackFinished()
            }
        }

        // Sync playback state to GeissEngineBus for Live Wallpaper
        viewModelScope.launch {
            playbackState.collect { pb ->
                GeissEngineBus.isAudioPlaying = pb.isPlaying
            }
        }

        val initialTrack = _uiState.value.tracks.first()
        player.loadAndPlay(initialTrack, autoPlay = false)
        GeissEngineBus.publishPreset(_uiState.value.activePreset)

        viewModelScope.launch {
            prefsRepo.preferences.collect { snap ->
                val mergedPresets = MilkPresets.builtInPresets + snap.customPresets
                _uiState.update { state ->
                    val updatedActive = mergedPresets.find { it.id == state.activePreset.id } ?: state.activePreset
                    GeissEngineBus.publishPreset(updatedActive)
                    state.copy(
                        presets = mergedPresets,
                        activePreset = updatedActive,
                        favoritePresetIds = snap.favoritePresetIds,
                        autoCyclePresets = snap.autoCyclePresets,
                        cycleIntervalSeconds = snap.cycleIntervalSeconds
                    )
                }
                restartAutoCycleLoop()
            }
        }
    }

    private fun buildBuiltInTracks(): List<AudioTrackItem> {
        val covers = listOf(R.drawable.img_deck_nebula, R.drawable.img_deck_aurora)
        return SynthProgram.entries.mapIndexed { idx, prog ->
            AudioTrackItem(
                id = "synth_${prog.name}",
                title = prog.displayTitle,
                artist = "${prog.artist} • ${prog.bpm} BPM",
                album = "Built-in DSP Synthesizer",
                durationMs = prog.durationMs,
                synthProgram = prog,
                coverResId = covers[idx % covers.size]
            )
        }
    }

    private fun restartAutoCycleLoop() {
        autoCycleJob?.cancel()
        if (!_uiState.value.autoCyclePresets) return
        autoCycleJob = viewModelScope.launch {
            while (isActive) {
                val intervalMs = _uiState.value.cycleIntervalSeconds * 1000L
                delay(intervalMs)
                if (_uiState.value.autoCyclePresets && _uiState.value.activeSheet != StudioSheet.EDITOR) {
                    nextPreset()
                }
            }
        }
    }

    fun onTelemetry(t: GeissTelemetry) {
        _telemetry.value = t
    }

    fun toggleHud() {
        _uiState.update { it.copy(isHudVisible = !it.isHudVisible) }
    }

    fun openSheet(sheet: StudioSheet) {
        _uiState.update { it.copy(activeSheet = sheet, editorError = null) }
    }

    fun dismissSheet() {
        _uiState.update { it.copy(activeSheet = StudioSheet.NONE, editorError = null) }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    // === Audio Controls ===
    fun togglePlayPause() = player.togglePlayPause()

    fun seekTo(ms: Long) = player.seekTo(ms)

    fun playTrack(track: AudioTrackItem) {
        player.loadAndPlay(track, autoPlay = true)
    }

    fun nextTrack() {
        val list = _uiState.value.tracks
        if (list.isEmpty()) return
        val current = playbackState.value.currentTrack
        val idx = list.indexOfFirst { it.id == current?.id }
        val next = if (playbackState.value.isShuffle && list.size > 1) {
            list.filter { it.id != current?.id }.random()
        } else {
            list[(idx + 1).mod(list.size)]
        }
        player.loadAndPlay(next, autoPlay = true)
    }

    fun previousTrack() {
        val pb = playbackState.value
        if (pb.positionMs > 4000L) {
            player.seekTo(0L)
            return
        }
        val list = _uiState.value.tracks
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == pb.currentTrack?.id }
        val prev = list[(idx - 1).mod(list.size)]
        player.loadAndPlay(prev, autoPlay = true)
    }

    fun toggleShuffle() {
        player.setShuffle(!playbackState.value.isShuffle)
    }

    fun cycleRepeatMode() {
        player.cycleRepeatMode()
    }

    private fun handleTrackFinished() {
        val pb = playbackState.value
        val current = pb.currentTrack ?: return
        when (pb.repeatMode) {
            RepeatMode.ONE -> player.loadAndPlay(current, autoPlay = true)
            RepeatMode.ALL -> nextTrack()
            RepeatMode.OFF -> {
                val list = _uiState.value.tracks
                val idx = list.indexOfFirst { it.id == current.id }
                if (idx in 0 until list.lastIndex) {
                    player.loadAndPlay(list[idx + 1], autoPlay = true)
                } else {
                    player.pause()
                }
            }
        }
    }

    fun importLocalAudioUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val imported = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    runCatching {
                        ctx.contentResolver.takePersistableUriPermission(
                            uri,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    val name = queryDisplayName(uri) ?: "Imported Track"
                    GeissAudioPlayer.extractMetadata(ctx, uri, name)
                }
            }
            if (imported.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        tracks = imported + state.tracks,
                        statusBanner = "Added ${imported.size} audio track(s) to queue"
                    )
                }
                player.loadAndPlay(imported.first(), autoPlay = true)
            }
        }
    }

    /**
     * Unpacks a `.zip` archive in the background on Dispatchers.IO, extracting entries 1 by 1
     * and adding each `.milk` preset or audio file immediately as it is unpacked.
     */
    fun importZipArchiveUri(uri: Uri) {
        zipImportJob?.cancel()
        val ctx = getApplication<Application>()
        val archiveName = queryDisplayName(uri) ?: "archive.zip"

        zipImportJob = viewModelScope.launch {
            _zipProgress.value = ZipImportProgress(
                archiveName = archiveName,
                currentEntryName = "Opening archive...",
                processedCount = 0,
                presetsFound = 0,
                tracksFound = 0
            )
            var firstImportedPreset: MilkPreset? = null
            var firstImportedTrack: AudioTrackItem? = null

            val result = runCatching {
                ZipImportManager.unpackZipOneByOne(
                    context = ctx,
                    zipUri = uri,
                    archiveName = archiveName,
                    onProgress = { prog ->
                        _zipProgress.value = prog
                    },
                    onPresetUnpacked = { preset ->
                        prefsRepo.saveCustomPreset(preset)
                        if (firstImportedPreset == null) {
                            firstImportedPreset = preset
                            withContext(Dispatchers.Main) {
                                selectPreset(preset)
                            }
                        }
                    },
                    onTrackUnpacked = { track ->
                        withContext(Dispatchers.Main) {
                            _uiState.update { state ->
                                state.copy(tracks = listOf(track) + state.tracks)
                            }
                            if (firstImportedTrack == null) {
                                firstImportedTrack = track
                                player.loadAndPlay(track, autoPlay = true)
                            }
                        }
                    }
                )
            }

            result.onSuccess {
                val snap = _zipProgress.value
                _uiState.update {
                    it.copy(
                        statusBanner = "ZIP unpacked: ${snap?.presetsFound ?: 0} preset(s), ${snap?.tracksFound ?: 0} track(s)"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusBanner = "ZIP import failed: ${err.localizedMessage}")
                }
            }

            delay(1800)
            _zipProgress.value = null
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        val cr = getApplication<Application>().contentResolver
        return runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.substringBeforeLast('.') else null
                } else null
            }
        }.getOrNull()
    }

    // === Preset Controls ===
    fun selectPreset(preset: MilkPreset) {
        GeissEngineBus.publishPreset(preset)
        _uiState.update { it.copy(activePreset = preset) }
    }

    fun nextPreset() {
        val list = _uiState.value.presets
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == _uiState.value.activePreset.id }
        val next = list[(idx + 1).mod(list.size)]
        selectPreset(next)
    }

    fun previousPreset() {
        val list = _uiState.value.presets
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == _uiState.value.activePreset.id }
        val prev = list[(idx - 1).mod(list.size)]
        selectPreset(prev)
    }

    fun randomPreset() {
        val list = _uiState.value.presets
        if (list.size <= 1) return
        val currentId = _uiState.value.activePreset.id
        selectPreset(list.filter { it.id != currentId }.random())
    }

    fun toggleFavoritePreset(presetId: String) {
        viewModelScope.launch {
            prefsRepo.toggleFavorite(presetId)
        }
    }

    fun setAutoCyclePresets(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoCycle(enabled)
        }
    }

    fun setCycleIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            prefsRepo.setCycleInterval(seconds)
        }
    }

    fun importMilkPresetUri(uri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Unable to read preset file")
                    val filename = queryDisplayName(uri) ?: "Imported MilkDrop"
                    MilkPresetParser.parse(
                        rawText = raw,
                        id = "user_${UUID.randomUUID()}",
                        name = filename,
                        author = "Imported .milk",
                        category = "Imported",
                        isUserImported = true
                    )
                }
            }
            result.onSuccess { preset ->
                prefsRepo.saveCustomPreset(preset)
                selectPreset(preset)
                _uiState.update {
                    it.copy(statusBanner = "Loaded preset: ${preset.name}")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusBanner = "Import failed: ${err.localizedMessage}")
                }
            }
        }
    }

    fun applyEditedPreset(
        base: MilkPreset,
        name: String,
        decay: Float,
        zoom: Float,
        warp: Float,
        gamma: Float,
        waveMode: Int,
        additiveWaves: Boolean,
        invert: Boolean,
        solarize: Boolean,
        perFrameCode: String,
        perPixelCode: String,
        saveAsCustom: Boolean
    ) {
        val validationCtx = MilkVariableContext()
        try {
            MilkExpressionCompiler.compile(perFrameCode, validationCtx)
            MilkExpressionCompiler.compile(perPixelCode, validationCtx)
        } catch (e: Exception) {
            _uiState.update { it.copy(editorError = e.message ?: "Syntax error") }
            return
        }

        val updated = base.copy(
            id = if (saveAsCustom && !base.isUserImported) "user_${UUID.randomUUID()}" else base.id,
            name = name.ifBlank { base.name },
            category = if (saveAsCustom && !base.isUserImported) "Studio Custom" else base.category,
            fDecay = decay.coerceIn(0.6f, 0.998f),
            zoom = zoom.coerceIn(0.8f, 1.25f),
            warp = warp.coerceIn(0f, 1.5f),
            fGammaAdj = gamma.coerceIn(0.6f, 3.0f),
            nWaveMode = waveMode.coerceIn(0, 7),
            bAdditiveWaves = additiveWaves,
            bInvert = invert,
            bSolarize = solarize,
            perFrameCode = perFrameCode,
            perPixelCode = perPixelCode,
            isUserImported = saveAsCustom || base.isUserImported
        )

        GeissEngineBus.publishPreset(updated)
        _uiState.update { state ->
            val updatedList = if (updated.isUserImported) {
                val withoutDup = state.presets.filterNot { it.id == updated.id }
                withoutDup + updated
            } else {
                state.presets.map { if (it.id == updated.id) updated else it }
            }
            state.copy(
                presets = updatedList,
                activePreset = updated,
                editorError = null,
                statusBanner = if (saveAsCustom) "Saved custom preset '${updated.name}'" else "Hot-reloaded '${updated.name}'"
            )
        }

        if (saveAsCustom) {
            viewModelScope.launch {
                prefsRepo.saveCustomPreset(updated)
            }
        }
    }

    fun deleteCustomPreset(preset: MilkPreset) {
        if (!preset.isUserImported) return
        viewModelScope.launch {
            prefsRepo.deleteCustomPreset(preset.id)
            if (_uiState.value.activePreset.id == preset.id) {
                selectPreset(MilkPresets.builtInPresets.first())
            }
        }
    }

    fun generateAiPreset(prompt: String) {
        if (_aiGenState.value is AiPresetGenState.Loading) return
        viewModelScope.launch {
            _aiGenState.value = AiPresetGenState.Loading
            val result = AiPresetGenerator.generatePreset(prompt)
            result.onSuccess { preset ->
                prefsRepo.saveCustomPreset(preset)
                selectPreset(preset)
                _aiGenState.value = AiPresetGenState.Idle
                _uiState.update {
                    it.copy(
                        activeSheet = StudioSheet.NONE,
                        statusBanner = "Generated AI preset '${preset.name}'"
                    )
                }
            }.onFailure { err ->
                _aiGenState.value = AiPresetGenState.Error(
                    err.localizedMessage ?: "Failed to generate preset."
                )
            }
        }
    }

    fun clearAiGenError() {
        if (_aiGenState.value is AiPresetGenState.Error) {
            _aiGenState.value = AiPresetGenState.Idle
        }
    }

    override fun onCleared() {
        super.onCleared()
        player.release()
    }
}
