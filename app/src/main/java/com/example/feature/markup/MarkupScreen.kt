package com.example.feature.markup

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.model.NormalizedPoint
import com.example.ui.theme.CyanViewfinder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkupScreen(
    viewModel: MarkupViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val page = uiState.page

    var selectedTool by remember { mutableStateOf(MarkupTool.PEN) }
    var selectedColorArgb by remember { mutableIntStateOf(0xFF1D4ED8.toInt()) }
    var strokeWidthNorm by remember { mutableFloatStateOf(0.008f) }

    var activePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var activeShapeStart by remember { mutableStateOf<NormalizedPoint?>(null) }
    var activeShapeEnd by remember { mutableStateOf<NormalizedPoint?>(null) }

    var pendingTextPoint by remember { mutableStateOf<NormalizedPoint?>(null) }
    var pendingStampPoint by remember { mutableStateOf<NormalizedPoint?>(null) }
    var pendingSigPoint by remember { mutableStateOf<NormalizedPoint?>(null) }
    var showSignatureSheet by remember { mutableStateOf(false) }
    var showCreateSignaturePad by remember { mutableStateOf(false) }
    var activeSignaturePath by remember { mutableStateOf<String?>(null) }
    var signatureScale by remember { mutableFloatStateOf(0.36f) }

    val signatureCache = remember { mutableMapOf<String, Bitmap>() }
    fun getSignatureBmp(path: String): Bitmap? =
        signatureCache.getOrPut(path) { BitmapFactory.decodeFile(path) ?: return null }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("markup_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
                Text(
                    text = "Annotate & E-Sign",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = viewModel::undo,
                    enabled = uiState.annotations.isNotEmpty()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, "Undo", tint = Color.White)
                }
                IconButton(
                    onClick = viewModel::redo,
                    enabled = uiState.redoStack.isNotEmpty()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Redo, "Redo", tint = Color.White)
                }
                Button(
                    onClick = { viewModel.bakeAndSave(onBack) },
                    enabled = !uiState.isSaving,
                    modifier = Modifier.testTag("markup_save_button")
                ) {
                    if (uiState.isSaving) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Check, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            }

            // Document Canvas Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (page == null) {
                    CircularProgressIndicator(color = CyanViewfinder)
                } else {
                    val aspect = (page.width.toFloat().coerceAtLeast(1f) / page.height.toFloat().coerceAtLeast(1f))
                        .coerceIn(0.45f, 1.8f)

                    BoxWithConstraints(
                        modifier = Modifier
                            .aspectRatio(aspect)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                    ) {
                        AsyncImage(
                            model = File(page.processedImagePath),
                            contentDescription = "Page to annotate",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(selectedTool, selectedColorArgb, strokeWidthNorm, activeSignaturePath, signatureScale) {
                                    detectTapGestures { offset ->
                                        val pt = offset.toNormalized(size.width.toFloat(), size.height.toFloat())
                                        when (selectedTool) {
                                            MarkupTool.TEXT -> pendingTextPoint = pt
                                            MarkupTool.STAMP -> pendingStampPoint = pt
                                            MarkupTool.SIGNATURE -> {
                                                val path = activeSignaturePath
                                                if (path != null) {
                                                    val bmp = getSignatureBmp(path)
                                                    val ratio = if (bmp != null) {
                                                        bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                                                    } else 2.4f
                                                    viewModel.addAnnotation(
                                                        MarkupItem.SignatureOverlay(
                                                            imagePath = path,
                                                            center = pt,
                                                            widthNorm = signatureScale,
                                                            aspectRatio = ratio
                                                        )
                                                    )
                                                } else {
                                                    pendingSigPoint = pt
                                                    showSignatureSheet = true
                                                }
                                            }
                                            else -> {}
                                        }
                                    }
                                }
                                .pointerInput(selectedTool, selectedColorArgb, strokeWidthNorm) {
                                    if (selectedTool in listOf(
                                            MarkupTool.PEN,
                                            MarkupTool.HIGHLIGHTER,
                                            MarkupTool.RECTANGLE,
                                            MarkupTool.CIRCLE,
                                            MarkupTool.ARROW
                                        )
                                    ) {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                val norm = start.toNormalized(size.width.toFloat(), size.height.toFloat())
                                                if (selectedTool == MarkupTool.PEN || selectedTool == MarkupTool.HIGHLIGHTER) {
                                                    activePoints = listOf(norm)
                                                } else {
                                                    activeShapeStart = norm
                                                    activeShapeEnd = norm
                                                }
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val norm = change.position.toNormalized(size.width.toFloat(), size.height.toFloat())
                                                if (selectedTool == MarkupTool.PEN || selectedTool == MarkupTool.HIGHLIGHTER) {
                                                    activePoints = activePoints + norm
                                                } else {
                                                    activeShapeEnd = norm
                                                }
                                            },
                                            onDragEnd = {
                                                if (selectedTool == MarkupTool.PEN || selectedTool == MarkupTool.HIGHLIGHTER) {
                                                    if (activePoints.size >= 2) {
                                                        val isHl = selectedTool == MarkupTool.HIGHLIGHTER
                                                        viewModel.addAnnotation(
                                                            MarkupItem.Freehand(
                                                                points = activePoints,
                                                                colorArgb = selectedColorArgb,
                                                                strokeWidthNorm = if (isHl) strokeWidthNorm * 3.4f else strokeWidthNorm,
                                                                isHighlighter = isHl
                                                            )
                                                        )
                                                    }
                                                    activePoints = emptyList()
                                                } else {
                                                    val s = activeShapeStart
                                                    val e = activeShapeEnd
                                                    if (s != null && e != null) {
                                                        viewModel.addAnnotation(
                                                            MarkupItem.Shape(
                                                                tool = selectedTool,
                                                                start = s,
                                                                end = e,
                                                                colorArgb = selectedColorArgb,
                                                                strokeWidthNorm = strokeWidthNorm
                                                            )
                                                        )
                                                    }
                                                    activeShapeStart = null
                                                    activeShapeEnd = null
                                                }
                                            }
                                        )
                                    }
                                }
                        ) {
                            val w = size.width
                            val h = size.height

                            fun drawItem(item: MarkupItem) {
                                when (item) {
                                    is MarkupItem.Freehand -> {
                                        if (item.points.size < 2) return
                                        val path = Path().apply {
                                            moveTo(item.points.first().x * w, item.points.first().y * h)
                                            for (i in 1 until item.points.size) {
                                                lineTo(item.points[i].x * w, item.points[i].y * h)
                                            }
                                        }
                                        drawPath(
                                            path = path,
                                            color = Color(item.colorArgb).copy(alpha = if (item.isHighlighter) 0.4f else 1f),
                                            style = Stroke(
                                                width = (item.strokeWidthNorm * w).coerceAtLeast(3f),
                                                cap = StrokeCap.Round,
                                                join = StrokeJoin.Round
                                            )
                                        )
                                    }
                                    is MarkupItem.Shape -> {
                                        val sx = item.start.x * w
                                        val sy = item.start.y * h
                                        val ex = item.end.x * w
                                        val ey = item.end.y * h
                                        val stroke = Stroke(width = (item.strokeWidthNorm * w).coerceAtLeast(4f), cap = StrokeCap.Round)
                                        val c = Color(item.colorArgb)
                                        when (item.tool) {
                                            MarkupTool.RECTANGLE -> drawRect(
                                                color = c,
                                                topLeft = Offset(minOf(sx, ex), minOf(sy, ey)),
                                                size = Size(kotlin.math.abs(ex - sx), kotlin.math.abs(ey - sy)),
                                                style = stroke
                                            )
                                            MarkupTool.CIRCLE -> drawOval(
                                                color = c,
                                                topLeft = Offset(minOf(sx, ex), minOf(sy, ey)),
                                                size = Size(kotlin.math.abs(ex - sx), kotlin.math.abs(ey - sy)),
                                                style = stroke
                                            )
                                            MarkupTool.ARROW -> {
                                                drawLine(c, Offset(sx, sy), Offset(ex, ey), strokeWidth = stroke.width, cap = StrokeCap.Round)
                                                val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                                                val head = (w * 0.032f).coerceIn(14f, 36f)
                                                drawLine(
                                                    c, Offset(ex, ey),
                                                    Offset(ex - (head * cos(angle - Math.PI / 6)).toFloat(), ey - (head * sin(angle - Math.PI / 6)).toFloat()),
                                                    strokeWidth = stroke.width, cap = StrokeCap.Round
                                                )
                                                drawLine(
                                                    c, Offset(ex, ey),
                                                    Offset(ex - (head * cos(angle + Math.PI / 6)).toFloat(), ey - (head * sin(angle + Math.PI / 6)).toFloat()),
                                                    strokeWidth = stroke.width, cap = StrokeCap.Round
                                                )
                                            }
                                            else -> {}
                                        }
                                    }
                                    is MarkupItem.TextOverlay -> {
                                        val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                            color = item.colorArgb
                                            textSize = (w * 0.042f).coerceIn(18f, 44f)
                                            isFakeBoldText = true
                                            textAlign = AndroidPaint.Align.CENTER
                                        }
                                        val bg = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                            color = android.graphics.Color.argb(215, 255, 255, 255)
                                        }
                                        val tw = p.measureText(item.text)
                                        val cx = item.center.x * w
                                        val cy = item.center.y * h
                                        drawContext.canvas.nativeCanvas.drawRoundRect(
                                            cx - tw / 2f - 12f, cy - p.textSize - 6f, cx + tw / 2f + 12f, cy + 10f,
                                            10f, 10f, bg
                                        )
                                        drawContext.canvas.nativeCanvas.drawText(item.text, cx, cy, p)
                                    }
                                    is MarkupItem.StampOverlay -> {
                                        val cx = item.center.x * w
                                        val cy = item.center.y * h
                                        rotate(-12f, pivot = Offset(cx, cy)) {
                                            val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                                color = item.colorArgb
                                                textSize = (w * 0.045f).coerceIn(20f, 44f)
                                                isFakeBoldText = true
                                                textAlign = AndroidPaint.Align.CENTER
                                            }
                                            val dp = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                                color = item.colorArgb
                                                textSize = (w * 0.024f).coerceIn(12f, 24f)
                                                textAlign = AndroidPaint.Align.CENTER
                                            }
                                            val boxW = maxOf(p.measureText(item.label), dp.measureText(item.dateText)) + 36f
                                            val boxH = p.textSize + dp.textSize + 28f
                                            drawRoundRect(
                                                color = Color(item.colorArgb),
                                                topLeft = Offset(cx - boxW / 2f, cy - boxH / 2f),
                                                size = Size(boxW, boxH),
                                                style = Stroke(width = 4f)
                                            )
                                            drawContext.canvas.nativeCanvas.drawText(item.label, cx, cy - 2f, p)
                                            drawContext.canvas.nativeCanvas.drawText(item.dateText, cx, cy + dp.textSize + 6f, dp)
                                        }
                                    }
                                    is MarkupItem.SignatureOverlay -> {
                                        val bmp = getSignatureBmp(item.imagePath) ?: return
                                        val targetW = w * item.widthNorm
                                        val targetH = targetW / item.aspectRatio
                                        val cx = item.center.x * w
                                        val cy = item.center.y * h
                                        drawImage(
                                            image = bmp.asImageBitmap(),
                                            dstOffset = androidx.compose.ui.unit.IntOffset((cx - targetW / 2f).toInt(), (cy - targetH / 2f).toInt()),
                                            dstSize = androidx.compose.ui.unit.IntSize(targetW.toInt().coerceAtLeast(1), targetH.toInt().coerceAtLeast(1))
                                        )
                                    }
                                }
                            }

                            uiState.annotations.forEach { drawItem(it) }

                            if (activePoints.size >= 2) {
                                val isHl = selectedTool == MarkupTool.HIGHLIGHTER
                                drawItem(
                                    MarkupItem.Freehand(
                                        points = activePoints,
                                        colorArgb = selectedColorArgb,
                                        strokeWidthNorm = if (isHl) strokeWidthNorm * 3.4f else strokeWidthNorm,
                                        isHighlighter = isHl
                                    )
                                )
                            }
                            if (activeShapeStart != null && activeShapeEnd != null) {
                                drawItem(
                                    MarkupItem.Shape(
                                        tool = selectedTool,
                                        start = activeShapeStart!!,
                                        end = activeShapeEnd!!,
                                        colorArgb = selectedColorArgb,
                                        strokeWidthNorm = strokeWidthNorm
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Markup & Signature Toolbar
            Surface(color = ObsidianSurface, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (selectedTool == MarkupTool.SIGNATURE) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            OutlinedButton(onClick = { showSignatureSheet = true }) {
                                Text(if (activeSignaturePath == null) "Choose / Draw Signature" else "Change Signature")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(150.dp)) {
                                Text("Size", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = signatureScale,
                                    onValueChange = { signatureScale = it },
                                    valueRange = 0.18f..0.65f
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            listOf(
                                0xFF1D4ED8.toInt(),
                                0xFFDC2626.toInt(),
                                0xFF0F172A.toInt(),
                                0xFF059669.toInt(),
                                0xFFFACC15.toInt()
                            ).forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (selectedColorArgb == argb) 2.5.dp else 1.dp,
                                            color = if (selectedColorArgb == argb) CyanViewfinder else Color.White.copy(alpha = 0.4f),
                                            shape = CircleShape
                                        )
                                        .clickable { selectedColorArgb = argb }
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = when (selectedTool) {
                                    MarkupTool.TEXT -> "Tap page to place text"
                                    MarkupTool.STAMP -> "Tap page to place stamp"
                                    else -> "Draw on page"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(MarkupTool.entries) { tool ->
                            FilterChip(
                                selected = selectedTool == tool,
                                onClick = {
                                    selectedTool = tool
                                    if (tool == MarkupTool.SIGNATURE && activeSignaturePath == null) {
                                        showSignatureSheet = true
                                    }
                                },
                                label = { Text(tool.label) }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingTextPoint?.let { pt ->
        var textInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingTextPoint = null },
            title = { Text("Add Text Callout") },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Annotation Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addAnnotation(MarkupItem.TextOverlay(textInput.trim(), pt, selectedColorArgb))
                        pendingTextPoint = null
                    },
                    enabled = textInput.isNotBlank()
                ) { Text("Place") }
            },
            dismissButton = {
                TextButton(onClick = { pendingTextPoint = null }) { Text("Cancel") }
            }
        )
    }

    pendingStampPoint?.let { pt ->
        val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        AlertDialog(
            onDismissRequest = { pendingStampPoint = null },
            title = { Text("Select Status Stamp") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("APPROVED", "PAID", "CONFIDENTIAL", "VERIFIED", "DRAFT").forEach { label ->
                        OutlinedButton(
                            onClick = {
                                viewModel.addAnnotation(MarkupItem.StampOverlay(label, today, pt, selectedColorArgb))
                                pendingStampPoint = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("$label • $today")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingStampPoint = null }) { Text("Close") }
            }
        )
    }

    if (showSignatureSheet) {
        ModalBottomSheet(onDismissRequest = { showSignatureSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Saved Signatures", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Button(onClick = { showCreateSignaturePad = true }) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Signature")
                    }
                }

                if (uiState.savedSignatures.isEmpty()) {
                    Text(
                        "No saved signatures yet. Tap \"New Signature\" to draw with finger or stylus.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.savedSignatures.forEach { sig ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    activeSignaturePath = sig.imagePath
                                    showSignatureSheet = false
                                    pendingSigPoint?.let { pt ->
                                        val bmp = getSignatureBmp(sig.imagePath)
                                        val ratio = if (bmp != null) bmp.width.toFloat() / bmp.height.coerceAtLeast(1) else 2.4f
                                        viewModel.addAnnotation(
                                            MarkupItem.SignatureOverlay(sig.imagePath, pt, signatureScale, ratio)
                                        )
                                        pendingSigPoint = null
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val bmp = remember(sig.imagePath) { BitmapFactory.decodeFile(sig.imagePath) }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = sig.name,
                                        modifier = Modifier
                                            .size(width = 110.dp, height = 46.dp)
                                            .background(Color.White, RoundedCornerShape(8.dp))
                                            .padding(4.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(sig.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                IconButton(onClick = { viewModel.deleteSignature(sig) }) {
                                    Icon(Icons.Filled.DeleteOutline, "Delete signature", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSignaturePad) {
        SignatureCaptureDialog(
            onDismiss = { showCreateSignaturePad = false },
            onSaveSignature = { name, bmp ->
                showCreateSignaturePad = false
                viewModel.saveReusableSignature(name, bmp) { savedPath ->
                    activeSignaturePath = savedPath
                    showSignatureSheet = false
                    pendingSigPoint?.let { pt ->
                        val ratio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                        viewModel.addAnnotation(MarkupItem.SignatureOverlay(savedPath, pt, signatureScale, ratio))
                        pendingSigPoint = null
                    }
                }
            }
        )
    }
}

@Composable
private fun SignatureCaptureDialog(
    onDismiss: () -> Unit,
    onSaveSignature: (String, Bitmap) -> Unit
) {
    var sigName by remember { mutableStateOf("My Signature") }
    var inkColor by remember { mutableIntStateOf(0xFF0F172A.toInt()) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(Size(600f, 260f)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw E-Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = sigName,
                    onValueChange = { sigName = it },
                    label = { Text("Signature Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        padSize = Size(size.width.toFloat(), size.height.toFloat())
                                        currentStroke = listOf(start)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        currentStroke = currentStroke + change.position
                                    },
                                    onDragEnd = {
                                        if (currentStroke.size >= 2) {
                                            strokes.add(currentStroke)
                                        }
                                        currentStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        padSize = size
                        fun drawStroke(pts: List<Offset>) {
                            if (pts.size < 2) return
                            val p = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                            }
                            drawPath(
                                path = p,
                                color = Color(inkColor),
                                style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                        strokes.forEach { drawStroke(it) }
                        drawStroke(currentStroke)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0xFF0F172A.toInt(), 0xFF1D4ED8.toInt()).forEach { argb ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (inkColor == argb) 2.dp else 1.dp,
                                        color = if (inkColor == argb) CyanViewfinder else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { inkColor = argb }
                            )
                        }
                    }
                    TextButton(onClick = { strokes.clear(); currentStroke = emptyList() }) {
                        Text("Clear")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val outW = 900
                    val outH = 380
                    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val canvas = AndroidCanvas(bmp)
                    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = inkColor
                        style = AndroidPaint.Style.STROKE
                        strokeCap = AndroidPaint.Cap.ROUND
                        strokeJoin = AndroidPaint.Join.ROUND
                        strokeWidth = 11f
                    }
                    val sx = outW / padSize.width.coerceAtLeast(1f)
                    val sy = outH / padSize.height.coerceAtLeast(1f)
                    strokes.forEach { pts ->
                        if (pts.size >= 2) {
                            val path = AndroidPath().apply {
                                moveTo(pts.first().x * sx, pts.first().y * sy)
                                for (i in 1 until pts.size) lineTo(pts[i].x * sx, pts[i].y * sy)
                            }
                            canvas.drawPath(path, paint)
                        }
                    }
                    onSaveSignature(sigName, bmp)
                },
                enabled = strokes.isNotEmpty()
            ) { Text("Save PNG") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
