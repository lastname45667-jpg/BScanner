package com.example.feature.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Panorama
import androidx.compose.material.icons.filled.Portrait
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MonoLabelStyle

enum class SmartCaptureMode(val title: String, val subtitle: String) {
    BOOK_SPLIT("Book Scan", "Split dual-page open spreads into two flat pages"),
    ID_CARD_A4("ID Card & Passport", "Guided front & back composite onto printable A4"),
    MEGA_PANORAMA("Mega Scan Stitch", "Combine overlapping poster/whiteboard tiles")
}

enum class AiLabMode(val title: String, val subtitle: String, val badge: String) {
    CLEANUP("AI Image Cleanup", "Erase shadows, glare, creases & finger edges", "IMAGE AI"),
    HANDWRITING_ERASER("Handwriting Eraser", "Clean handwritten ink off printed worksheets", "IMAGE AI"),
    OLD_PHOTO_RESTORE("Photo Restoration", "Denoise, deblur, remove scratches & colorize", "IMAGE AI"),
    TAMPER_DETECT("Tamper Forensics", "Error Level Analysis (ELA) + AI integrity check", "FORENSICS")
}

private data class ToolTile(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit
)

@Composable
fun ToolsHubScreen(
    onOpenCaptureMode: (SmartCaptureMode) -> Unit,
    onOpenIdPhotoMaker: () -> Unit,
    onOpenCountCam: () -> Unit,
    onOpenQrStudio: () -> Unit,
    onOpenAiLab: (AiLabMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val tiles = listOf(
        ToolTile(
            id = "book_scan",
            title = SmartCaptureMode.BOOK_SPLIT.title,
            subtitle = SmartCaptureMode.BOOK_SPLIT.subtitle,
            badge = "CAPTURE",
            icon = Icons.AutoMirrored.Filled.MenuBook,
            accent = Color(0xFF1D4ED8),
            onClick = { onOpenCaptureMode(SmartCaptureMode.BOOK_SPLIT) }
        ),
        ToolTile(
            id = "id_card",
            title = SmartCaptureMode.ID_CARD_A4.title,
            subtitle = SmartCaptureMode.ID_CARD_A4.subtitle,
            badge = "CAPTURE",
            icon = Icons.Filled.Badge,
            accent = Color(0xFF06B6D4),
            onClick = { onOpenCaptureMode(SmartCaptureMode.ID_CARD_A4) }
        ),
        ToolTile(
            id = "mega_scan",
            title = SmartCaptureMode.MEGA_PANORAMA.title,
            subtitle = SmartCaptureMode.MEGA_PANORAMA.subtitle,
            badge = "STITCH",
            icon = Icons.Filled.Panorama,
            accent = Color(0xFF059669),
            onClick = { onOpenCaptureMode(SmartCaptureMode.MEGA_PANORAMA) }
        ),
        ToolTile(
            id = "id_photo",
            title = "ID Photo Maker",
            subtitle = "ML Kit portrait cutout + White/Blue/Red backdrop",
            badge = "ML KIT",
            icon = Icons.Filled.Portrait,
            accent = Color(0xFF7C3AED),
            onClick = onOpenIdPhotoMaker
        ),
        ToolTile(
            id = "countcam",
            title = "CountCam Counter",
            subtitle = "AI numbered pins on pipes, boxes & inventory",
            badge = "AI VISION",
            icon = Icons.Filled.Calculate,
            accent = Color(0xFFD97706),
            onClick = onOpenCountCam
        ),
        ToolTile(
            id = "qr_studio",
            title = "QR Scan & Studio",
            subtitle = "Decode barcodes or generate shareable QR PNGs",
            badge = "QR / BAR",
            icon = Icons.Filled.QrCodeScanner,
            accent = Color(0xFF0EA5E9),
            onClick = onOpenQrStudio
        ),
        ToolTile(
            id = "ai_cleanup",
            title = AiLabMode.CLEANUP.title,
            subtitle = AiLabMode.CLEANUP.subtitle,
            badge = AiLabMode.CLEANUP.badge,
            icon = Icons.Filled.AutoFixHigh,
            accent = Color(0xFF2563EB),
            onClick = { onOpenAiLab(AiLabMode.CLEANUP) }
        ),
        ToolTile(
            id = "hw_eraser",
            title = AiLabMode.HANDWRITING_ERASER.title,
            subtitle = AiLabMode.HANDWRITING_ERASER.subtitle,
            badge = AiLabMode.HANDWRITING_ERASER.badge,
            icon = Icons.Filled.CleaningServices,
            accent = Color(0xFFEC4899),
            onClick = { onOpenAiLab(AiLabMode.HANDWRITING_ERASER) }
        ),
        ToolTile(
            id = "photo_restore",
            title = AiLabMode.OLD_PHOTO_RESTORE.title,
            subtitle = AiLabMode.OLD_PHOTO_RESTORE.subtitle,
            badge = AiLabMode.OLD_PHOTO_RESTORE.badge,
            icon = Icons.Filled.ColorLens,
            accent = Color(0xFF10B981),
            onClick = { onOpenAiLab(AiLabMode.OLD_PHOTO_RESTORE) }
        ),
        ToolTile(
            id = "tamper_detect",
            title = AiLabMode.TAMPER_DETECT.title,
            subtitle = AiLabMode.TAMPER_DETECT.subtitle,
            badge = AiLabMode.TAMPER_DETECT.badge,
            icon = Icons.Filled.VerifiedUser,
            accent = Color(0xFFDC2626),
            onClick = { onOpenAiLab(AiLabMode.TAMPER_DETECT) }
        )
    )

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text(
                    text = "Scan & AI Studio",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Specialized capture modes, ML Kit & Gemini AI tools",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val cols = if (maxWidth >= 700.dp) 3 else 2
                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(tiles, key = { it.id }) { tile ->
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
                                    RoundedCornerShape(18.dp)
                                )
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(onClick = tile.onClick)
                                .testTag("tool_tile_${tile.id}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(tile.accent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(tile.icon, contentDescription = null, tint = tile.accent, modifier = Modifier.size(22.dp))
                                    }
                                    Text(
                                        text = tile.badge,
                                        style = MonoLabelStyle,
                                        color = tile.accent
                                    )
                                }
                                Text(
                                    text = tile.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tile.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    minLines = 2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
