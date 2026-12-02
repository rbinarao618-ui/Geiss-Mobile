package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ZipImportProgress
import com.example.geiss.engine.AiPresetGenState
import com.example.geiss.engine.MilkPreset
import com.example.ui.theme.AcidLime
import com.example.ui.theme.CarbonContainer
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetBrowserSheet(
    presets: List<MilkPreset>,
    activePreset: MilkPreset,
    favoriteIds: Set<String>,
    autoCycleEnabled: Boolean,
    cycleIntervalSeconds: Int,
    zipProgress: ZipImportProgress?,
    aiGenState: AiPresetGenState,
    onSelectPreset: (MilkPreset) -> Unit,
    onRandomPreset: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDeleteCustomPreset: (MilkPreset) -> Unit,
    onToggleAutoCycle: (Boolean) -> Unit,
    onChangeCycleInterval: (Int) -> Unit,
    onImportMilkFile: () -> Unit,
    onImportZipFile: () -> Unit,
    onLaunchLiveWallpaper: () -> Unit,
    onGenerateAiPreset: (String) -> Unit,
    onClearAiError: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var aiPrompt by remember { mutableStateOf("") }

    val categories = remember(presets) {
        listOf("All", "Favorites") + presets.map { it.category }.distinct()
    }

    val filtered = remember(presets, searchQuery, selectedCategory, favoriteIds) {
        presets.filter { p ->
            val matchesCat = when (selectedCategory) {
                "All" -> true
                "Favorites" -> p.id in favoriteIds
                else -> p.category == selectedCategory
            }
            val matchesQuery = searchQuery.isBlank() ||
                p.name.contains(searchQuery, ignoreCase = true) ||
                p.author.contains(searchQuery, ignoreCase = true)
            matchesCat && matchesQuery
        }
    }

    val promptIdeas = remember {
        listOf("Solar Flare Vortex", "Retro 80s Grid", "Deep Sea Bioluminescence", "Acid Kaleidoscope")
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
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MilkDrop Presets",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "${presets.size} .milk engines loaded",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = onLaunchLiveWallpaper,
                    border = BorderStroke(1.dp, PlasmaMagenta),
                    modifier = Modifier.testTag("sheet_live_wallpaper_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Wallpaper,
                        contentDescription = stringResource(R.string.cd_live_wallpaper),
                        tint = PlasmaMagenta,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Wallpaper", color = PlasmaMagenta)
                }
            }

            Spacer(Modifier.height(10.dp))

            // AI Preset Generator Prompt Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonContainer.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = AcidLime,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "AI Preset Generator",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = aiPrompt,
                            onValueChange = {
                                aiPrompt = it
                                if (aiGenState is AiPresetGenState.Error) onClearAiError()
                            },
                            placeholder = { Text("Describe a visual (e.g. neon warp tunnel)...") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_preset_prompt_input")
                        )
                        Button(
                            onClick = { onGenerateAiPreset(aiPrompt) },
                            enabled = aiGenState !is AiPresetGenState.Loading && aiPrompt.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AcidLime,
                                contentColor = ObsidianVoid
                            ),
                            modifier = Modifier.testTag("ai_preset_generate_button")
                        ) {
                            if (aiGenState is AiPresetGenState.Loading) {
                                CircularProgressIndicator(
                                    color = ObsidianVoid,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text("Create")
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(promptIdeas) { idea ->
                            FilterChip(
                                selected = false,
                                onClick = { aiPrompt = idea },
                                label = { Text(idea, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    if (aiGenState is AiPresetGenState.Error) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = aiGenState.message,
                            style = MaterialTheme.typography.labelMedium,
                            color = ErrorCoral
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRandomPreset,
                    border = BorderStroke(1.dp, ElectricCyan),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("random_preset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = stringResource(R.string.cd_random_preset),
                        tint = ElectricCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Dice", color = ElectricCyan)
                }
                Button(
                    onClick = onImportMilkFile,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_milk_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileUpload,
                        contentDescription = stringResource(R.string.cd_import_milk),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(".milk")
                }
                Button(
                    onClick = onImportZipFile,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PlasmaMagenta,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_zip_presets_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderZip,
                        contentDescription = stringResource(R.string.cd_import_zip),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(".zip")
                }
            }

            if (zipProgress != null) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CarbonContainer,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Unpacking ${zipProgress.archiveName} (${zipProgress.processedCount}): ${zipProgress.currentEntryName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            color = ElectricCyan,
                            trackColor = CarbonElevated,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Auto-cycle settings bar
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CarbonElevated,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Auto-Cycle Presets (${cycleIntervalSeconds}s)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                        }
                        Switch(
                            checked = autoCycleEnabled,
                            onCheckedChange = onToggleAutoCycle,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianVoid,
                                checkedTrackColor = ElectricCyan
                            ),
                            modifier = Modifier.testTag("preset_autocycle_switch")
                        )
                    }
                    if (autoCycleEnabled) {
                        Slider(
                            value = cycleIntervalSeconds.toFloat(),
                            onValueChange = { onChangeCycleInterval(it.toInt()) },
                            valueRange = 6f..60f,
                            colors = SliderDefaults.colors(
                                thumbColor = ElectricCyan,
                                activeTrackColor = ElectricCyan
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search presets or authors...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("preset_search_input")
            )

            Spacer(Modifier.height(8.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(categories) { cat ->
                    val selected = cat == selectedCategory
                    FilterChip(
                        selected = selected,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                            selectedLabelColor = ElectricCyan
                        )
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 320.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No matching .milk presets",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextSecondary
                            )
                            Text(
                                text = "Generate one with AI above, or import a .milk / .zip file.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { preset ->
                        val isActive = preset.id == activePreset.id
                        val isFav = preset.id in favoriteIds
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isActive) CarbonContainer else CarbonElevated,
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = if (isActive) ElectricCyan else GlassBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("preset_card_${preset.id}")
                                .clickable { onSelectPreset(preset) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isActive) ElectricCyan else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = preset.author,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "• ${preset.category}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isActive) AcidLime else TextMuted
                                        )
                                    }
                                }
                                if (preset.isUserImported) {
                                    IconButton(onClick = { onDeleteCustomPreset(preset) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete custom preset",
                                            tint = PlasmaMagenta
                                        )
                                    }
                                }
                                IconButton(onClick = { onToggleFavorite(preset.id) }) {
                                    Icon(
                                        imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = stringResource(R.string.cd_favorite_preset),
                                        tint = if (isFav) AcidLime else TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
