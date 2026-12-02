package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.geiss.engine.MilkPreset
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MilkStudioEditorSheet(
    preset: MilkPreset,
    syntaxError: String?,
    onApply: (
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
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(preset.id) { mutableStateOf(preset.name) }
    var decay by remember(preset.id) { mutableFloatStateOf(preset.fDecay) }
    var zoom by remember(preset.id) { mutableFloatStateOf(preset.zoom) }
    var warp by remember(preset.id) { mutableFloatStateOf(preset.warp) }
    var gamma by remember(preset.id) { mutableFloatStateOf(preset.fGammaAdj) }
    var waveMode by remember(preset.id) { mutableIntStateOf(preset.nWaveMode) }
    var additiveWaves by remember(preset.id) { mutableStateOf(preset.bAdditiveWaves) }
    var invert by remember(preset.id) { mutableStateOf(preset.bInvert) }
    var solarize by remember(preset.id) { mutableStateOf(preset.bSolarize) }
    var perFrameCode by remember(preset.id) { mutableStateOf(preset.perFrameCode) }
    var perPixelCode by remember(preset.id) { mutableStateOf(preset.perPixelCode) }

    val waveModeNames = remember {
        listOf("0: Circle", "1: XY", "2: Spiro", "3: Horiz", "4: Vert", "5: Dual", "6: FFT", "7: Ribbon")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarbonSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = ".milk Studio Equation Editor",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                text = "Live MilkDrop per_frame & per_pixel AST hot-reload",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Preset Title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_preset_name")
            )

            Spacer(Modifier.height(12.dp))

            Text("Waveform Mode", style = MaterialTheme.typography.titleSmall, color = ElectricCyan)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                waveModeNames.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = waveMode == idx,
                        onClick = { waveMode = idx },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                            selectedLabelColor = ElectricCyan
                        )
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            ParameterSlider("Feedback Decay", decay, 0.80f..0.996f) { decay = it }
            ParameterSlider("Base Zoom", zoom, 0.90f..1.12f) { zoom = it }
            ParameterSlider("Warp Distortion", warp, 0.0f..0.8f) { warp = it }
            ParameterSlider("Gamma Boost", gamma, 0.8f..2.6f) { gamma = it }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ToggleBadge("Additive", additiveWaves) { additiveWaves = it }
                ToggleBadge("Solarize", solarize) { solarize = it }
                ToggleBadge("Invert", invert) { invert = it }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "per_frame Equations (runs 1x/frame)",
                style = MaterialTheme.typography.titleSmall,
                color = ElectricCyan
            )
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = perFrameCode,
                onValueChange = { perFrameCode = it },
                textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = TextPrimary),
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_per_frame_code")
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = "per_pixel Equations (runs per vertex on 32x24 mesh)",
                style = MaterialTheme.typography.titleSmall,
                color = PlasmaMagenta
            )
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = perPixelCode,
                onValueChange = { perPixelCode = it },
                textStyle = TextStyle(fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, color = TextPrimary),
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_per_pixel_code")
            )

            if (syntaxError != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ErrorCoral.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, ErrorCoral)
                ) {
                    Text(
                        text = syntaxError,
                        style = MaterialTheme.typography.labelMedium,
                        color = ErrorCoral,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onApply(
                            name, decay, zoom, warp, gamma, waveMode,
                            additiveWaves, invert, solarize, perFrameCode, perPixelCode, false
                        )
                    },
                    border = BorderStroke(1.dp, ElectricCyan),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("editor_hot_reload_button")
                ) {
                    Text("Hot Reload", color = ElectricCyan)
                }
                Button(
                    onClick = {
                        onApply(
                            name, decay, zoom, warp, gamma, waveMode,
                            additiveWaves, invert, solarize, perFrameCode, perPixelCode, true
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("editor_save_preset_button")
                ) {
                    Text("Save Custom")
                }
            }
        }
    }
}

@Composable
private fun ParameterSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Text(
                text = String.format(Locale.US, "%.3f", value),
                style = MaterialTheme.typography.labelMedium,
                color = ElectricCyan
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = ElectricCyan,
                activeTrackColor = ElectricCyan,
                inactiveTrackColor = CarbonElevated
            )
        )
    }
}

@Composable
private fun ToggleBadge(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = CarbonElevated,
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
            Spacer(Modifier.width(4.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}
