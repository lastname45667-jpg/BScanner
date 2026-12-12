package com.example.feature.tools

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.core.data.DocumentRepository
import com.example.core.model.DocumentFilterType
import com.example.core.vision.BitmapLoader
import com.example.core.vision.SpecializedVisionEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SmartCaptureModesScreen(
    mode: SmartCaptureMode,
    repository: DocumentRepository,
    onBack: () -> Unit,
    onSavedToVault: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val capturedInputs = remember { mutableStateListOf<Bitmap>() }
    val previewOutputs = remember { mutableStateListOf<Bitmap>() }
    var docTitle by remember {
        mutableStateOf(
            when (mode) {
                SmartCaptureMode.BOOK_SPLIT -> "Book Scan"
                SmartCaptureMode.ID_CARD_A4 -> "ID Card A4 Sheet"
                SmartCaptureMode.MEGA_PANORAMA -> "Mega Scan Stitch"
            }
        )
    }
    var stitchHorizontal by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun createCameraOutputUri(ctx: Context): Uri {
        val dir = File(ctx.cacheDir, "mode_captures").apply { mkdirs() }
        val file = File(dir, "cap_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    }

    fun processCurrentInputs() {
        if (capturedInputs.isEmpty()) return
        scope.launch {
            isProcessing = true
            errorMsg = null
            try {
                val results = withContext(Dispatchers.Default) {
                    when (mode) {
                        SmartCaptureMode.BOOK_SPLIT -> {
                            val (left, right) = SpecializedVisionEngine.splitBookSpread(capturedInputs.last())
                            listOf(left, right)
                        }
                        SmartCaptureMode.ID_CARD_A4 -> {
                            val front = capturedInputs[0]
                            val back = capturedInputs.getOrNull(1)
                            listOf(SpecializedVisionEngine.compositeIdCardA4(front, back))
                        }
                        SmartCaptureMode.MEGA_PANORAMA -> {
                            listOf(SpecializedVisionEngine.stitchPanoramaTiles(capturedInputs.toList(), stitchHorizontal))
                        }
                    }
                }
                previewOutputs.clear()
                previewOutputs.addAll(results)
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Processing failed."
            } finally {
                isProcessing = false
            }
        }
    }

    fun addUriToInputs(uri: Uri) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { BitmapLoader.loadBitmapWithExif(context, uri) }
            if (bmp != null) {
                if (mode == SmartCaptureMode.BOOK_SPLIT) capturedInputs.clear()
                if (mode == SmartCaptureMode.ID_CARD_A4 && capturedInputs.size >= 2) {
                    capturedInputs.removeAt(0)
                }
                capturedInputs.add(bmp)
                processCurrentInputs()
            } else {
                errorMsg = "Could not load selected image."
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCameraUri
        if (ok && uri != null) addUriToInputs(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createCameraOutputUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            errorMsg = "Camera permission is required to capture directly. You can still import photos."
        }
    }

    val multiPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(4)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    uris.mapNotNull { BitmapLoader.loadBitmapWithExif(context, it) }
                }
                if (loaded.isNotEmpty()) {
                    if (mode == SmartCaptureMode.BOOK_SPLIT) {
                        capturedInputs.clear()
                        capturedInputs.add(loaded.first())
                    } else {
                        capturedInputs.addAll(loaded)
                    }
                    processCurrentInputs()
                }
            }
        }
    }

    fun launchCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            val uri = createCameraOutputUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("capture_mode_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Column {
                    Text(mode.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Guided instruction banner
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                val hint = when (mode) {
                    SmartCaptureMode.BOOK_SPLIT -> "Capture or pick a dual-page open book spread. ScanForge splits the spine into Left & Right pages."
                    SmartCaptureMode.ID_CARD_A4 -> "Step 1: Capture/pick Front of ID (${capturedInputs.size}/2). Step 2: Capture/pick Back to build an A4 sheet."
                    SmartCaptureMode.MEGA_PANORAMA -> "Capture or pick 2–4 overlapping tiles (${capturedInputs.size} added) and stitch them into a high-res panorama."
                }
                Text(hint, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = ::launchCamera,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("capture_mode_camera_btn")
                ) {
                    Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when (mode) {
                            SmartCaptureMode.ID_CARD_A4 -> if (capturedInputs.isEmpty()) "Capture Front" else "Capture Back"
                            else -> "Camera"
                        }
                    )
                }
                OutlinedButton(
                    onClick = {
                        multiPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("capture_mode_gallery_btn")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import Photo")
                }
            }

            if (mode == SmartCaptureMode.MEGA_PANORAMA && capturedInputs.size >= 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = stitchHorizontal,
                        onClick = { stitchHorizontal = true; processCurrentInputs() },
                        label = { Text("Horizontal Stitch") }
                    )
                    FilterChip(
                        selected = !stitchHorizontal,
                        onClick = { stitchHorizontal = false; processCurrentInputs() },
                        label = { Text("Vertical Stitch") }
                    )
                }
            }

            errorMsg?.let { msg ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp)) {
                    Text(msg, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(10.dp))
                }
            }

            if (isProcessing) {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            if (previewOutputs.isNotEmpty()) {
                Text("Result Preview (${previewOutputs.size} page${if (previewOutputs.size > 1) "s" else ""})", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(previewOutputs) { idx, bmp ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Output page ${idx + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(width = 230.dp, height = 310.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.height(4.dp))
                            Text("Page ${idx + 1}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                OutlinedTextField(
                    value = docTitle,
                    onValueChange = { docTitle = it },
                    label = { Text("Document Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        scope.launch {
                            isProcessing = true
                            try {
                                val filter = if (mode == SmartCaptureMode.BOOK_SPLIT) {
                                    DocumentFilterType.MAGIC_COLOR
                                } else {
                                    DocumentFilterType.ORIGINAL
                                }
                                val id = repository.saveProcessedBitmapsAsDocument(
                                    title = docTitle,
                                    bitmaps = previewOutputs.toList(),
                                    filter = filter
                                )
                                onSavedToVault(id)
                            } finally {
                                isProcessing = false
                            }
                        }
                    },
                    enabled = !isProcessing && docTitle.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("capture_mode_save_btn")
                ) {
                    Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save to Vault")
                }
            }
        }
    }
}
