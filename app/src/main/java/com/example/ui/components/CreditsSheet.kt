package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AcidLime
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditsSheet(
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uriHandler = LocalUriHandler.current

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
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Credits & Open Source",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                text = "GeissDrop brings Ryan Geiss's open-source MilkDrop / Geiss feedback visualizer architecture to Android OpenGL ES 2.0.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            CreditLinkCard(
                icon = Icons.Rounded.GraphicEq,
                accentColor = ElectricCyan,
                title = "Ryan Geiss — Geiss & MilkDrop",
                subtitle = "Original creator of the Geiss plugin and Winamp MilkDrop engine, ping-pong feedback warps, and ns-eel equation model.",
                urlLabel = "geisswerks.com",
                onClick = { runCatching { uriHandler.openUri("https://www.geisswerks.com/milkdrop/") } }
            )

            CreditLinkCard(
                icon = Icons.Rounded.Code,
                accentColor = PlasmaMagenta,
                title = "projectM Visualizer Community",
                subtitle = "Open-source cross-platform MilkDrop implementation and .milk preset specification reference.",
                urlLabel = "github.com/projectM-visualizer/projectm",
                onClick = { runCatching { uriHandler.openUri("https://github.com/projectM-visualizer/projectm") } }
            )

            CreditLinkCard(
                icon = Icons.Rounded.AutoAwesome,
                accentColor = AcidLime,
                title = "Classic Preset Heritage",
                subtitle = "Built-in .milk presets inspired by Ryan Geiss, Rovastar, Flexi, Zylot, and Krash. Custom presets powered by Gemini via Firebase AI Logic.",
                urlLabel = "firebase.google.com/docs/ai-logic",
                onClick = { runCatching { uriHandler.openUri("https://firebase.google.com/docs/ai-logic") } }
            )

            CreditLinkCard(
                icon = Icons.Rounded.Wallpaper,
                accentColor = ElectricCyan,
                title = "GeissDrop Mobile Architecture",
                subtitle = "Kotlin • Jetpack Compose • OpenGL ES 2.0 • 512-pt Radix-2 FFT • MediaCodec PCM • Background ZIP Streamer • Android WallpaperService.",
                urlLabel = "developer.android.com/reference/android/service/wallpaper/WallpaperService",
                onClick = {
                    runCatching {
                        uriHandler.openUri("https://developer.android.com/reference/android/service/wallpaper/WallpaperService")
                    }
                }
            )

            Spacer(Modifier.height(4.dp))
            Text(
                text = "Tap any card above to open its upstream project or documentation link.",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun CreditLinkCard(
    icon: ImageVector,
    accentColor: androidx.compose.ui.graphics.Color,
    title: String,
    subtitle: String,
    urlLabel: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CarbonElevated,
        border = BorderStroke(1.dp, GlassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open link",
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = urlLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor
                )
            }
        }
    }
}
