package com.example.ui

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.ZipImportProgress
import com.example.geiss.engine.GeissEngineBus
import com.example.geiss.engine.GeissGLSurfaceView
import com.example.geiss.wallpaper.GeissLiveWallpaperService
import com.example.ui.components.CreditsSheet
import com.example.ui.components.MilkStudioEditorSheet
import com.example.ui.components.MusicLibrarySheet
import com.example.ui.components.PresetBrowserSheet
import com.example.ui.components.StudioHudOverlay
import com.example.ui.theme.CarbonContainer
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Composable
fun GeissDropApp(
    viewModel: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.importLocalAudioUris(uris)
            }
        }
    )

    val milkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let { viewModel.importMilkPresetUri(it) }
        }
    )

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let { viewModel.importZipArchiveUri(it) }
        }
    )

    val launchLiveWallpaper = {
        val component = ComponentName(context, GeissLiveWallpaperService::class.java)
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            }
        }
        Unit
    }

    BackHandler(enabled = uiState.activeSheet != StudioSheet.NONE || !uiState.isHudVisible) {
        if (uiState.activeSheet != StudioSheet.NONE) {
            viewModel.dismissSheet()
        } else if (!uiState.isHudVisible) {
            viewModel.toggleHud()
        }
    }

    LaunchedEffect(uiState.statusBanner) {
        if (uiState.statusBanner != null) {
            delay(3200)
            viewModel.clearStatusBanner()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        GeissGLSurfaceView(
            presetFlow = GeissEngineBus.activePreset,
            audioAnalyzer = viewModel.analyzer,
            onTelemetry = viewModel::onTelemetry,
            onTapCanvas = viewModel::toggleHud,
            modifier = Modifier
                .fillMaxSize()
                .testTag("geiss_gl_canvas")
        )

        StudioHudOverlay(
            visible = uiState.isHudVisible,
            preset = uiState.activePreset,
            telemetryFlow = viewModel.telemetry,
            playbackFlow = viewModel.playbackState,
            autoCycleEnabled = uiState.autoCyclePresets,
            onToggleHud = viewModel::toggleHud,
            onOpenPresets = { viewModel.openSheet(StudioSheet.PRESETS) },
            onOpenLibrary = { viewModel.openSheet(StudioSheet.LIBRARY) },
            onOpenEditor = { viewModel.openSheet(StudioSheet.EDITOR) },
            onOpenWallpaper = launchLiveWallpaper,
            onOpenCredits = { viewModel.openSheet(StudioSheet.CREDITS) },
            onPrevPreset = viewModel::previousPreset,
            onNextPreset = viewModel::nextPreset,
            onToggleAutoCycle = { viewModel.setAutoCyclePresets(!uiState.autoCyclePresets) },
            onTogglePlayPause = viewModel::togglePlayPause,
            onPrevTrack = viewModel::previousTrack,
            onNextTrack = viewModel::nextTrack,
            onSeek = viewModel::seekTo,
            onToggleShuffle = viewModel::toggleShuffle,
            onCycleRepeat = viewModel::cycleRepeatMode
        )

        AnimatedVisibility(
            visible = !uiState.isHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp)
        ) {
            SmallFloatingActionButton(
                onClick = viewModel::toggleHud,
                containerColor = CarbonSurface.copy(alpha = 0.65f),
                contentColor = ElectricCyan,
                modifier = Modifier.testTag("show_hud_fab")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = stringResource(R.string.cd_toggle_hud)
                )
            }
        }

        ZipProgressFloatingPill(
            zipProgressFlow = viewModel.zipProgress,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 68.dp, start = 20.dp, end = 20.dp)
        )

        StatusBannerPill(
            playbackFlow = viewModel.playbackState,
            statusBanner = uiState.statusBanner,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 68.dp, start = 20.dp, end = 20.dp)
        )

        when (uiState.activeSheet) {
            StudioSheet.PRESETS -> {
                val zipSnap by viewModel.zipProgress.collectAsStateWithLifecycle()
                val aiGenState by viewModel.aiGenState.collectAsStateWithLifecycle()
                PresetBrowserSheet(
                    presets = uiState.presets,
                    activePreset = uiState.activePreset,
                    favoriteIds = uiState.favoritePresetIds,
                    autoCycleEnabled = uiState.autoCyclePresets,
                    cycleIntervalSeconds = uiState.cycleIntervalSeconds,
                    zipProgress = zipSnap,
                    aiGenState = aiGenState,
                    onSelectPreset = {
                        viewModel.selectPreset(it)
                        viewModel.dismissSheet()
                    },
                    onRandomPreset = viewModel::randomPreset,
                    onToggleFavorite = viewModel::toggleFavoritePreset,
                    onDeleteCustomPreset = viewModel::deleteCustomPreset,
                    onToggleAutoCycle = viewModel::setAutoCyclePresets,
                    onChangeCycleInterval = viewModel::setCycleIntervalSeconds,
                    onImportMilkFile = {
                        milkPickerLauncher.launch(arrayOf("*/*"))
                    },
                    onImportZipFile = {
                        zipPickerLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                    },
                    onLaunchLiveWallpaper = launchLiveWallpaper,
                    onGenerateAiPreset = viewModel::generateAiPreset,
                    onClearAiError = viewModel::clearAiGenError,
                    onDismiss = viewModel::dismissSheet
                )
            }
            StudioSheet.LIBRARY -> {
                val pb by viewModel.playbackState.collectAsStateWithLifecycle()
                val zipSnap by viewModel.zipProgress.collectAsStateWithLifecycle()
                MusicLibrarySheet(
                    tracks = uiState.tracks,
                    currentTrack = pb.currentTrack,
                    isPlaying = pb.isPlaying,
                    zipProgress = zipSnap,
                    onSelectTrack = viewModel::playTrack,
                    onImportLocalAudio = {
                        audioPickerLauncher.launch(arrayOf("audio/*"))
                    },
                    onImportZipFile = {
                        zipPickerLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
                    },
                    onDismiss = viewModel::dismissSheet
                )
            }
            StudioSheet.EDITOR -> {
                MilkStudioEditorSheet(
                    preset = uiState.activePreset,
                    syntaxError = uiState.editorError,
                    onApply = { name, decay, zoom, warp, gamma, waveMode, add, inv, sol, pf, pp, save ->
                        viewModel.applyEditedPreset(
                            base = uiState.activePreset,
                            name = name,
                            decay = decay,
                            zoom = zoom,
                            warp = warp,
                            gamma = gamma,
                            waveMode = waveMode,
                            additiveWaves = add,
                            invert = inv,
                            solarize = sol,
                            perFrameCode = pf,
                            perPixelCode = pp,
                            saveAsCustom = save
                        )
                    },
                    onDismiss = viewModel::dismissSheet
                )
            }
            StudioSheet.CREDITS -> {
                CreditsSheet(onDismiss = viewModel::dismissSheet)
            }
            StudioSheet.NONE -> Unit
        }
    }
}

@Composable
private fun ZipProgressFloatingPill(
    zipProgressFlow: StateFlow<ZipImportProgress?>,
    modifier: Modifier = Modifier
) {
    val progress by zipProgressFlow.collectAsStateWithLifecycle()
    AnimatedVisibility(
        visible = progress != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        progress?.let { p ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CarbonContainer.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, ElectricCyan)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = if (p.isFinished) {
                            "Unpacked ${p.presetsFound} presets & ${p.tracksFound} tracks"
                        } else {
                            "Unpacking (${p.processedCount}): ${p.currentEntryName}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!p.isFinished) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            color = ElectricCyan,
                            trackColor = CarbonElevated,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBannerPill(
    playbackFlow: StateFlow<com.example.audio.PlaybackState>,
    statusBanner: String?,
    modifier: Modifier = Modifier
) {
    val pb by playbackFlow.collectAsStateWithLifecycle()
    val bannerText = pb.errorMessage ?: statusBanner
    AnimatedVisibility(
        visible = bannerText != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (bannerText != null) {
            val isError = pb.errorMessage != null
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CarbonSurface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, if (isError) ErrorCoral else GlassBorder)
            ) {
                Text(
                    text = bannerText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isError) ErrorCoral else TextPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}
