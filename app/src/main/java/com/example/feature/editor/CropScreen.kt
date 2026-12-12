package com.example.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.model.DocumentQuad
import com.example.core.model.NormalizedPoint
import com.example.ui.theme.CyanViewfinder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class DragTarget { TL, TR, BR, BL, NONE }

@Composable
fun CropScreen(
    viewModel: CropViewModel,
    onBack: () -> Unit,
    onCropApplied: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sourceBitmap = uiState.sourceBitmap
    var activeTarget by remember { mutableStateOf(DragTarget.NONE) }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianBg)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("crop_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Text(
                    text = stringResource(R.string.crop_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(48.dp))
            }

            // Interactive Crop Canvas + Magnified Loupe
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (sourceBitmap == null) {
                    CircularProgressIndicator(color = CyanViewfinder)
                } else {
                    val density = LocalDensity.current
                    val containerW = with(density) { maxWidth.toPx() }
                    val containerH = with(density) { maxHeight.toPx() }

                    val imgW = sourceBitmap.width.toFloat()
                    val imgH = sourceBitmap.height.toFloat()
                    val scale = min(containerW / imgW, containerH / imgH)
                    val dispW = imgW * scale
                    val dispH = imgH * scale
                    val offsetX = (containerW - dispW) / 2f
                    val offsetY = (containerH - dispH) / 2f
                    val imageRect = Rect(offsetX, offsetY, offsetX + dispW, offsetY + dispH)

                    val latestQuad by rememberUpdatedState(uiState.quad)
                    val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }

                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Document source for perspective crop",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Draggable quad overlay
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(imageRect) {
                                    val touchRadiusPx = 44.dp.toPx()
                                    detectDragGestures(
                                        onDragStart = { startOffset ->
                                            val q = latestQuad
                                            val corners = mapOf(
                                                DragTarget.TL to toCanvas(q.topLeft, imageRect),
                                                DragTarget.TR to toCanvas(q.topRight, imageRect),
                                                DragTarget.BR to toCanvas(q.bottomRight, imageRect),
                                                DragTarget.BL to toCanvas(q.bottomLeft, imageRect)
                                            )
                                            val nearest = corners.minByOrNull { (_, pt) ->
                                                hypot(pt.x - startOffset.x, pt.y - startOffset.y)
                                            }
                                            activeTarget = if (nearest != null &&
                                                hypot(nearest.value.x - startOffset.x, nearest.value.y - startOffset.y) <= touchRadiusPx
                                            ) {
                                                nearest.key
                                            } else {
                                                DragTarget.NONE
                                            }
                                        },
                                        onDragEnd = { activeTarget = DragTarget.NONE },
                                        onDragCancel = { activeTarget = DragTarget.NONE },
                                        onDrag = { change, dragAmount ->
                                            if (activeTarget == DragTarget.NONE) return@detectDragGestures
                                            change.consume()
                                            val q = latestQuad
                                            val dxNorm = dragAmount.x / imageRect.width
                                            val dyNorm = dragAmount.y / imageRect.height

                                            fun clamp(pt: NormalizedPoint): NormalizedPoint =
                                                NormalizedPoint(
                                                    x = (pt.x + dxNorm).coerceIn(0.01f, 0.99f),
                                                    y = (pt.y + dyNorm).coerceIn(0.01f, 0.99f)
                                                )

                                            val updated = when (activeTarget) {
                                                DragTarget.TL -> q.copy(topLeft = clamp(q.topLeft))
                                                DragTarget.TR -> q.copy(topRight = clamp(q.topRight))
                                                DragTarget.BR -> q.copy(bottomRight = clamp(q.bottomRight))
                                                DragTarget.BL -> q.copy(bottomLeft = clamp(q.bottomLeft))
                                                DragTarget.NONE -> q
                                            }
                                            viewModel.updateQuad(updated)
                                        }
                                    )
                                }
                        ) {
                            val q = uiState.quad
                            val tl = toCanvas(q.topLeft, imageRect)
                            val tr = toCanvas(q.topRight, imageRect)
                            val br = toCanvas(q.bottomRight, imageRect)
                            val bl = toCanvas(q.bottomLeft, imageRect)

                            val quadPath = Path().apply {
                                moveTo(tl.x, tl.y)
                                lineTo(tr.x, tr.y)
                                lineTo(br.x, br.y)
                                lineTo(bl.x, bl.y)
                                close()
                            }

                            drawPath(
                                path = quadPath,
                                color = CyanViewfinder.copy(alpha = 0.14f)
                            )
                            drawPath(
                                path = quadPath,
                                color = CyanViewfinder,
                                style = Stroke(width = 2.5.dp.toPx())
                            )

                            val corners = listOf(
                                DragTarget.TL to tl,
                                DragTarget.TR to tr,
                                DragTarget.BR to br,
                                DragTarget.BL to bl
                            )
                            corners.forEach { (target, pt) ->
                                val isActive = target == activeTarget
                                val outerR = if (isActive) 18.dp.toPx() else 14.dp.toPx()
                                drawCircle(
                                    color = CyanViewfinder.copy(alpha = if (isActive) 0.45f else 0.25f),
                                    radius = outerR,
                                    center = pt
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 8.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = CyanViewfinder,
                                    radius = 5.dp.toPx(),
                                    center = pt
                                )
                            }
                        }

                        // Real-time Magnified Loupe when dragging a corner handle
                        if (activeTarget != DragTarget.NONE) {
                            val activeNorm = when (activeTarget) {
                                DragTarget.TL -> uiState.quad.topLeft
                                DragTarget.TR -> uiState.quad.topRight
                                DragTarget.BR -> uiState.quad.bottomRight
                                DragTarget.BL -> uiState.quad.bottomLeft
                                DragTarget.NONE -> uiState.quad.topLeft
                            }
                            val loupeSizePx = with(density) { 104.dp.toPx() }
                            val alignRight = activeNorm.x < 0.5f
                            val loupeX = if (alignRight) containerW - loupeSizePx - 16f else 16f
                            val loupeY = 16f

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(loupeX.roundToInt(), loupeY.roundToInt()) }
                                    .size(104.dp)
                                    .clip(CircleShape)
                                    .background(ObsidianSurface)
                                    .border(2.5.dp, CyanViewfinder, CircleShape)
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val srcW = imageBitmap.width
                                    val srcH = imageBitmap.height
                                    val focusX = (activeNorm.x * srcW).roundToInt()
                                    val focusY = (activeNorm.y * srcH).roundToInt()
                                    val cropHalf = (min(srcW, srcH) * 0.11f).roundToInt().coerceAtLeast(36)

                                    val sx = (focusX - cropHalf).coerceIn(0, (srcW - cropHalf * 2).coerceAtLeast(0))
                                    val sy = (focusY - cropHalf).coerceIn(0, (srcH - cropHalf * 2).coerceAtLeast(0))
                                    val sw = (cropHalf * 2).coerceAtMost(srcW - sx)
                                    val sh = (cropHalf * 2).coerceAtMost(srcH - sy)

                                    if (sw > 0 && sh > 0) {
                                        drawImage(
                                            image = imageBitmap,
                                            srcOffset = IntOffset(sx, sy),
                                            srcSize = IntSize(sw, sh),
                                            dstOffset = IntOffset.Zero,
                                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                                        )
                                    }
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    drawLine(CyanViewfinder, Offset(cx - 14f, cy), Offset(cx + 14f, cy), strokeWidth = 2.dp.toPx())
                                    drawLine(CyanViewfinder, Offset(cx, cy - 14f), Offset(cx, cy + 14f), strokeWidth = 2.dp.toPx())
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Crop Action Bar
            Surface(
                color = ObsidianSurface,
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CropToolAction(
                            icon = Icons.Filled.AutoFixHigh,
                            label = if (uiState.isDetecting) "Detecting…" else "Auto",
                            onClick = viewModel::autoDetectEdges,
                            modifier = Modifier.testTag("crop_auto_button")
                        )
                        CropToolAction(
                            icon = Icons.AutoMirrored.Filled.RotateRight,
                            label = "Rotate 90°",
                            onClick = viewModel::rotate90,
                            modifier = Modifier.testTag("crop_rotate_button")
                        )
                        CropToolAction(
                            icon = Icons.Filled.CropFree,
                            label = "Full Page",
                            onClick = viewModel::resetToFullFrame,
                            modifier = Modifier.testTag("crop_reset_button")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = { viewModel.applyCrop(onCropApplied) },
                        enabled = !uiState.isApplying && sourceBitmap != null,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("crop_apply_button")
                    ) {
                        if (uiState.isApplying) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Warping Perspective…")
                        } else {
                            Icon(Icons.Filled.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Apply Perspective Crop")
                        }
                    }
                }
            }
        }
    }
}

private fun toCanvas(pt: NormalizedPoint, rect: Rect): Offset = Offset(
    x = rect.left + pt.x * rect.width,
    y = rect.top + pt.y * rect.height
)

@Composable
private fun CropToolAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}
