package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.AudioTrackItem
import com.example.audio.PlaybackState
import com.example.audio.RepeatMode
import com.example.geiss.engine.GeissTelemetry
import com.example.geiss.engine.MilkPreset
import com.example.ui.theme.AcidLime
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

@Composable
fun StudioHudOverlay(
    visible: Boolean,
    preset: MilkPreset,
    telemetryFlow: StateFlow<GeissTelemetry>,
    playbackFlow: StateFlow<PlaybackState>,
    autoCycleEnabled: Boolean,
    onToggleHud: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenWallpaper: () -> Unit,
    onOpenCredits: () -> Unit,
    onPrevPreset: () -> Unit,
    onNextPreset: () -> Unit,
    onToggleAutoCycle: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isHorizontal = maxWidth > maxHeight
        val isCompactHeight = maxHeight < 520.dp
        val isWide = maxWidth >= 680.dp

        // Top Studio Telemetry & Preset Header (safeDrawing handles landscape cutouts on left/right)
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = if (isCompactHeight) 6.dp else 10.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Row(
                    modifier = Modifier
                        .widthIn(max = if (isHorizontal) 920.dp else 720.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = CarbonSurface.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("preset_header_pill")
                            .clickable(onClick = onOpenPresets)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (isCompactHeight) 6.dp else 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TelemetryBeatDot(telemetryFlow = telemetryFlow)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                TelemetryReadoutRow(telemetryFlow = telemetryFlow)
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_open_presets),
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = CarbonSurface.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, GlassBorder)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onToggleAutoCycle,
                                modifier = Modifier.testTag("auto_cycle_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = stringResource(R.string.cd_auto_cycle),
                                    tint = if (autoCycleEnabled) ElectricCyan else TextMuted
                                )
                            }
                            IconButton(
                                onClick = onOpenEditor,
                                modifier = Modifier.testTag("open_editor_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Code,
                                    contentDescription = stringResource(R.string.cd_open_editor),
                                    tint = TextPrimary
                                )
                            }
                            IconButton(
                                onClick = onOpenWallpaper,
                                modifier = Modifier.testTag("live_wallpaper_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wallpaper,
                                    contentDescription = stringResource(R.string.cd_live_wallpaper),
                                    tint = ElectricCyan
                                )
                            }
                            IconButton(
                                onClick = onOpenCredits,
                                modifier = Modifier.testTag("open_credits_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = stringResource(R.string.cd_credits),
                                    tint = TextSecondary
                                )
                            }
                            IconButton(
                                onClick = onToggleHud,
                                modifier = Modifier.testTag("hide_hud_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = stringResource(R.string.cd_toggle_hud),
                                    tint = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Glass Transport Deck (switches to compact single-row console in Horizontal mode)
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = if (isCompactHeight) 6.dp else 12.dp)
        ) {
            if (isHorizontal && isCompactHeight) {
                HorizontalTransportDeckCard(
                    preset = preset,
                    playbackFlow = playbackFlow,
                    onOpenPresets = onOpenPresets,
                    onOpenLibrary = onOpenLibrary,
                    onPrevPreset = onPrevPreset,
                    onNextPreset = onNextPreset,
                    onTogglePlayPause = onTogglePlayPause,
                    onPrevTrack = onPrevTrack,
                    onNextTrack = onNextTrack,
                    onSeek = onSeek,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat
                )
            } else {
                TransportDeckCard(
                    isWide = isWide,
                    preset = preset,
                    playbackFlow = playbackFlow,
                    onOpenPresets = onOpenPresets,
                    onOpenLibrary = onOpenLibrary,
                    onPrevPreset = onPrevPreset,
                    onNextPreset = onNextPreset,
                    onTogglePlayPause = onTogglePlayPause,
                    onPrevTrack = onPrevTrack,
                    onNextTrack = onNextTrack,
                    onSeek = onSeek,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat
                )
            }
        }
    }
}

@Composable
private fun TelemetryBeatDot(telemetryFlow: StateFlow<GeissTelemetry>) {
    val telemetry by telemetryFlow.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(if (telemetry.isBeat) PlasmaMagenta else ElectricCyan)
    )
}

@Composable
private fun TelemetryReadoutRow(telemetryFlow: StateFlow<GeissTelemetry>) {
    val telemetry by telemetryFlow.collectAsStateWithLifecycle()
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${telemetry.fps} FPS",
            style = MaterialTheme.typography.labelSmall,
            color = AcidLime
        )
        BandBar("B", telemetry.bass, PlasmaMagenta)
        BandBar("M", telemetry.mid, ElectricCyan)
        BandBar("T", telemetry.treb, AcidLime)
    }
}

@Composable
private fun HorizontalTransportDeckCard(
    preset: MilkPreset,
    playbackFlow: StateFlow<PlaybackState>,
    onOpenPresets: () -> Unit,
    onOpenLibrary: () -> Unit,
    onPrevPreset: () -> Unit,
    onNextPreset: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val playback by playbackFlow.collectAsStateWithLifecycle()
    val dur = playback.durationMs.coerceAtLeast(1L)
    val progress = (playback.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = CarbonSurface.copy(alpha = 0.86f),
            border = BorderStroke(
                1.dp,
                Brush.horizontalGradient(
                    listOf(ElectricCyan.copy(alpha = 0.45f), PlasmaMagenta.copy(alpha = 0.45f))
                )
            ),
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 920.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Left: Track Info + Art
                Row(
                    modifier = Modifier
                        .weight(0.24f)
                        .clickable(onClick = onOpenLibrary),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArtworkThumbnail(
                        track = playback.currentTrack,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, GlassBorder, RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playback.currentTrack?.title ?: "Select Track",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = playback.currentTrack?.artist ?: "GeissDrop",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Center: Seekbar + Transport
                Column(modifier = Modifier.weight(0.44f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = formatDuration(playback.positionMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Slider(
                            value = progress,
                            onValueChange = { frac -> onSeek((frac * dur).toLong()) },
                            colors = SliderDefaults.colors(
                                thumbColor = ElectricCyan,
                                activeTrackColor = ElectricCyan,
                                inactiveTrackColor = CarbonElevated
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(26.dp)
                                .testTag("track_seekbar")
                        )
                        Text(
                            text = formatDuration(playback.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onToggleShuffle, modifier = Modifier.testTag("shuffle_button")) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = stringResource(R.string.cd_shuffle),
                                tint = if (playback.isShuffle) ElectricCyan else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onPrevTrack, modifier = Modifier.testTag("prev_track_button")) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_previous_track),
                                tint = TextPrimary
                            )
                        }
                        FilledIconButton(
                            onClick = onTogglePlayPause,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (playback.isPlaying) PlasmaMagenta else ElectricCyan,
                                contentColor = ObsidianVoid
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause)
                            )
                        }
                        IconButton(onClick = onNextTrack, modifier = Modifier.testTag("next_track_button")) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.cd_next_track),
                                tint = TextPrimary
                            )
                        }
                        IconButton(onClick = onCycleRepeat, modifier = Modifier.testTag("repeat_button")) {
                            val icon = if (playback.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                            Icon(
                                imageVector = icon,
                                contentDescription = stringResource(R.string.cd_repeat),
                                tint = if (playback.repeatMode != RepeatMode.OFF) ElectricCyan else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Right: Compact Preset Switcher + Queue
                Row(
                    modifier = Modifier.weight(0.32f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(onClick = onPrevPreset, modifier = Modifier.testTag("prev_preset_button")) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = stringResource(R.string.cd_previous_preset),
                            tint = ElectricCyan
                        )
                    }
                    Text(
                        text = preset.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable(onClick = onOpenPresets)
                    )
                    IconButton(onClick = onNextPreset, modifier = Modifier.testTag("next_preset_button")) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.cd_next_preset),
                            tint = ElectricCyan
                        )
                    }
                    IconButton(onClick = onOpenLibrary, modifier = Modifier.testTag("open_library_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = stringResource(R.string.cd_open_library),
                            tint = TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransportDeckCard(
    isWide: Boolean,
    preset: MilkPreset,
    playbackFlow: StateFlow<PlaybackState>,
    onOpenPresets: () -> Unit,
    onOpenLibrary: () -> Unit,
    onPrevPreset: () -> Unit,
    onNextPreset: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val playback by playbackFlow.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = CarbonSurface.copy(alpha = 0.84f),
            border = BorderStroke(
                1.dp,
                Brush.horizontalGradient(
                    listOf(ElectricCyan.copy(alpha = 0.45f), PlasmaMagenta.copy(alpha = 0.45f))
                )
            ),
            tonalElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = if (isWide) 680.dp else 560.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CarbonElevated.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onPrevPreset,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("prev_preset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = stringResource(R.string.cd_previous_preset),
                            tint = ElectricCyan
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenPresets)
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PRESET • ${preset.category.uppercase(Locale.US)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onNextPreset,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("next_preset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.cd_next_preset),
                            tint = ElectricCyan
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArtworkThumbnail(
                        track = playback.currentTrack,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, GlassBorder, RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenLibrary)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenLibrary)
                    ) {
                        Text(
                            text = playback.currentTrack?.title ?: "Select Track",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = playback.currentTrack?.artist ?: "GeissDrop Audio Engine",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onOpenLibrary,
                        modifier = Modifier.testTag("open_library_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = stringResource(R.string.cd_open_library),
                            tint = TextPrimary
                        )
                    }
                }

                val dur = playback.durationMs.coerceAtLeast(1L)
                val progress = (playback.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                Slider(
                    value = progress,
                    onValueChange = { frac -> onSeek((frac * dur).toLong()) },
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricCyan,
                        activeTrackColor = ElectricCyan,
                        inactiveTrackColor = CarbonElevated
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("track_seekbar")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatDuration(playback.positionMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Text(
                        text = formatDuration(playback.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier.testTag("shuffle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = stringResource(R.string.cd_shuffle),
                            tint = if (playback.isShuffle) ElectricCyan else TextMuted
                        )
                    }
                    IconButton(
                        onClick = onPrevTrack,
                        modifier = Modifier.testTag("prev_track_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.cd_previous_track),
                            tint = TextPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (playback.isPlaying) PlasmaMagenta else ElectricCyan,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    IconButton(
                        onClick = onNextTrack,
                        modifier = Modifier.testTag("next_track_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.cd_next_track),
                            tint = TextPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier.testTag("repeat_button")
                    ) {
                        val icon = if (playback.repeatMode == RepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(R.string.cd_repeat),
                            tint = if (playback.repeatMode != RepeatMode.OFF) ElectricCyan else TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BandBar(label: String, value: Float, color: Color) {
    val fill = (value / 2.2f).coerceIn(0.15f, 1f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Box(
            modifier = Modifier
                .width(18.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(CarbonElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fill)
                    .height(5.dp)
                    .background(color)
            )
        }
    }
}

@Composable
fun TrackArtworkThumbnail(
    track: AudioTrackItem?,
    modifier: Modifier = Modifier
) {
    val embeddedBitmap = remember(track?.id) {
        track?.embeddedArtBytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        }
    }

    when {
        embeddedBitmap != null -> {
            Image(
                bitmap = embeddedBitmap,
                contentDescription = stringResource(R.string.cd_album_art),
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        }
        track?.coverResId != null -> {
            Image(
                painter = painterResource(id = track.coverResId),
                contentDescription = stringResource(R.string.cd_album_art),
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        }
        else -> {
            Box(
                modifier = modifier.background(
                    Brush.linearGradient(listOf(CarbonElevated, PlasmaMagenta.copy(alpha = 0.45f)))
                ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = stringResource(R.string.cd_album_art),
                    tint = ElectricCyan
                )
            }
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
