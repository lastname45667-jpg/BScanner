package com.example.feature.tools

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.core.data.DocumentRepository
import com.example.core.firebase.GeminiAiRepository
import com.example.core.firebase.TamperReport
import com.example.core.model.DocumentFilterType
import com.example.core.vision.BitmapLoader
import com.example.core.vision.SpecializedVisionEngine
import com.example.ui.theme.MonoLabelStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "AiLabScreen"

@Composable
fun AiLabScreen(
    mode: AiLabMode,
    initialImagePath: String?,
    sourcePageId: Long?,
    repository: DocumentRepository,
    aiRepository: GeminiAiRepository,
    onBack: () -> Unit,
    onSavedToVault: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceFile by remember { mutableStateOf(initialImagePath?.takeIf { it.isNotBlank() }?.let { File(it) }) }
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var outputBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var elaHeatmapBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var tamperReport by remember { mutableStateOf<TamperReport?>(null) }
    var isRunning by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var currentMode by remember { mutableStateOf(mode) }

    LaunchedEffect(initialImagePath) {
        if (!initialImagePath.isNullOrBlank()) {
            val f = File(initialImagePath)
            sourceFile = f
            sourceBitmap = withContext(Dispatchers.IO) { BitmapLoader.loadBitmapFromFile(f.absolutePath) }
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val pair = withContext(Dispatchers.IO) {
                    val bmp = BitmapLoader.loadBitmapWithExif(context, uri) ?: return@withContext null
                    val cacheFile = File(context.cacheDir, "ai_input_${System.currentTimeMillis()}.jpg")
                    BitmapLoader.saveBitmapJpeg(bmp, cacheFile, quality = 94)
                    cacheFile to bmp
                }
                if (pair != null) {
                    sourceFile = pair.first
                    sourceBitmap = pair.second
                    outputBitmap = null
                    elaHeatmapBitmap = null
                    tamperReport = null
                    errorMsg = null
                }
            }
        }
    }

    fun executeAiTool() {
        val bmp = sourceBitmap ?: return
        val file = sourceFile
        scope.launch {
            isRunning = true
            errorMsg = null
            outputBitmap = null
            tamperReport = null
            try {
                when (currentMode) {
                    AiLabMode.CLEANUP -> {
                        outputBitmap = aiRepository.editDocumentImageWithAi(
                            bmp,
                            "Clean this scanned document image: remove shadows, uneven lighting, glare, creases, bleed-through text, moire screen lines, and any fingers on edges while keeping all printed text crisp and readable on a clean paper background."
                        )
                    }
                    AiLabMode.HANDWRITING_ERASER -> {
                        outputBitmap = aiRepository.editDocumentImageWithAi(
                            bmp,
                            "Erase all handwritten pen and pencil annotations, checkmarks, underlines, and scribbles from this exam or worksheet while preserving every printed question, diagram, and printed text intact."
                        )
                    }
                    AiLabMode.OLD_PHOTO_RESTORE -> {
                        outputBitmap = aiRepository.editDocumentImageWithAi(
                            bmp,
                            "Restore this old or damaged photograph: remove scratches, dust, noise, motion blur, and fold creases, sharpen facial and structural details, and colorize black-and-white tones naturally and realistically."
                        )
                    }
                    AiLabMode.TAMPER_DETECT -> {
                        val targetFile = file ?: withContext(Dispatchers.IO) {
                            File(context.cacheDir, "ela_tmp_${System.currentTimeMillis()}.jpg").also {
                                BitmapLoader.saveBitmapJpeg(bmp, it, 92)
                            }
                        }
                        val (heatmap, exif) = SpecializedVisionEngine.computeElaHeatmap(context, targetFile)
                        elaHeatmapBitmap = heatmap
                        tamperReport = aiRepository.analyzeDocumentTampering(bmp, heatmap, exif)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                errorMsg = "AI processing timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI tool failed: $currentMode", e)
                errorMsg = e.localizedMessage ?: "AI processing failed."
            } finally {
                isRunning = false
            }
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("ailab_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Column {
                    Text(currentMode.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(currentMode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Mode selector pills
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                AiLabMode.entries.forEach { m ->
                    val selected = m == currentMode
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f),
                        onClick = { currentMode = m }
                    ) {
                        Text(
                            text = when (m) {
                                AiLabMode.CLEANUP -> "Cleanup"
                                AiLabMode.HANDWRITING_ERASER -> "Erase Ink"
                                AiLabMode.OLD_PHOTO_RESTORE -> "Restore"
                                AiLabMode.TAMPER_DETECT -> "Tamper"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ailab_pick_btn")
            ) {
                Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (sourceBitmap == null) "Select Photo / Scan" else "Choose Different Image")
            }

            sourceBitmap?.let { src ->
                Button(
                    onClick = ::executeAiTool,
                    enabled = !isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("ailab_run_btn")
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(if (currentMode == AiLabMode.TAMPER_DETECT) "Running ELA & Forensics…" else "Synthesizing AI Result (30–60s)…")
                    } else {
                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Run ${currentMode.title}")
                    }
                }

                Text("Original Input", style = MaterialTheme.typography.labelMedium)
                Image(
                    bitmap = src.asImageBitmap(),
                    contentDescription = "Source image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                )
            }

            errorMsg?.let { err ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            elaHeatmapBitmap?.let { ela ->
                Text("Error Level Analysis (ELA) Heatmap", style = MaterialTheme.typography.titleSmall)
                Image(
                    bitmap = ela.asImageBitmap(),
                    contentDescription = "ELA Heatmap",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                )
            }

            tamperReport?.let { report ->
                val verdictColor = when (report.verdict) {
                    "Authentic" -> Color(0xFF059669)
                    "Suspicious" -> Color(0xFFD97706)
                    else -> Color(0xFFDC2626)
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = verdictColor.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, verdictColor, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${report.verdict} (${report.confidencePercent}% confidence)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = verdictColor
                        )
                        Text(report.summary, style = MaterialTheme.typography.bodyMedium)
                        report.anomalies.forEach { anomaly ->
                            Text("• $anomaly", style = MonoLabelStyle)
                        }
                    }
                }
            }

            outputBitmap?.let { out ->
                Text("AI Processed Result", style = MaterialTheme.typography.titleSmall)
                Image(
                    bitmap = out.asImageBitmap(),
                    contentDescription = "AI Enhanced Result",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    if (sourcePageId != null) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.replacePageProcessedBitmap(sourcePageId, out, alsoReplaceOriginal = false)
                                    onBack()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("Replace Page")
                        }
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val id = repository.saveProcessedBitmapsAsDocument(
                                    title = currentMode.title,
                                    bitmaps = listOf(out),
                                    filter = DocumentFilterType.ORIGINAL
                                )
                                onSavedToVault(id)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ailab_save_btn")
                    ) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save New Doc")
                    }
                }
            }
        }
    }
}
