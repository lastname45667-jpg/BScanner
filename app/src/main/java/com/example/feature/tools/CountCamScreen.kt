package com.example.feature.tools

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CenterFocusStrong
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.firebase.CountCamPin
import com.example.core.firebase.GeminiAiRepository
import com.example.core.vision.BitmapLoader
import com.example.core.vision.SpecializedVisionEngine
import com.example.ui.theme.CyanViewfinder
import com.example.ui.theme.MonoLabelStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val TAG = "CountCamScreen"

@Composable
fun CountCamScreen(
    aiRepository: GeminiAiRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val pins = remember { mutableStateListOf<CountCamPin>() }
    var categoryName by remember { mutableStateOf("Inventory Items") }
    var notesText by remember { mutableStateOf("") }
    var isAnalyzing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { BitmapLoader.loadBitmapWithExif(context, uri) }
                if (bmp != null) {
                    sourceBitmap = bmp
                    pins.clear()
                    errorMsg = null
                    notesText = ""
                }
            }
        }
    }

    fun runGeminiCount() {
        val bmp = sourceBitmap ?: return
        scope.launch {
            isAnalyzing = true
            errorMsg = null
            try {
                val res = aiRepository.countObjectsInImage(bmp)
                pins.clear()
                pins.addAll(res.pins)
                categoryName = res.category
                notesText = res.notes
            } catch (e: TimeoutCancellationException) {
                errorMsg = "CountCam AI timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "CountCam AI failed", e)
                errorMsg = e.localizedMessage ?: "CountCam AI analysis failed."
            } finally {
                isAnalyzing = false
            }
        }
    }

    fun runMlKitLocalCount() {
        val bmp = sourceBitmap ?: return
        scope.launch {
            isAnalyzing = true
            errorMsg = null
            try {
                val coords = SpecializedVisionEngine.detectObjectsMlKit(bmp)
                pins.clear()
                coords.forEachIndexed { idx, (x, y) ->
                    pins.add(CountCamPin(label = "${idx + 1}", xNorm = x, yNorm = y))
                }
                categoryName = "Detected Objects"
                notesText = "On-device ML Kit detected ${coords.size} object(s). Tap image to add or tap pins to remove."
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "ML Kit object detection failed."
            } finally {
                isAnalyzing = false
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
                IconButton(onClick = onBack, modifier = Modifier.testTag("countcam_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("CountCam AI Counter", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Automatic numbered pins on repetitive inventory", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "${pins.size}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("countcam_pick_btn")
            ) {
                Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (sourceBitmap == null) "Select Photo to Count" else "Choose Another Photo")
            }

            if (sourceBitmap != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = ::runGeminiCount,
                        enabled = !isAnalyzing,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("countcam_ai_btn")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI CountCam")
                    }
                    OutlinedButton(
                        onClick = ::runMlKitLocalCount,
                        enabled = !isAnalyzing,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("countcam_mlkit_btn")
                    ) {
                        Icon(Icons.Filled.CenterFocusStrong, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ML Kit Fast")
                    }
                }
            }

            if (isAnalyzing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text("Detecting and numbering objects…")
                }
            }

            errorMsg?.let { msg ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Text(msg, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                }
            }

            sourceBitmap?.let { bmp ->
                val aspect = (bmp.width.toFloat().coerceAtLeast(1f) / bmp.height.toFloat().coerceAtLeast(1f))
                    .coerceIn(0.55f, 1.8f)

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "CountCam photo",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    val xN = (offset.x / size.width).coerceIn(0f, 1f)
                                    val yN = (offset.y / size.height).coerceIn(0f, 1f)
                                    pins.add(CountCamPin("${pins.size + 1}", xN, yN))
                                }
                            }
                    )

                    val density = LocalDensity.current
                    val halfPinPx = with(density) { 14.dp.roundToPx() }
                    val bw = constraints.maxWidth.toFloat()
                    val bh = constraints.maxHeight.toFloat()
                    pins.forEachIndexed { idx, pin ->
                        val px = (pin.xNorm * bw).roundToInt() - halfPinPx
                        val py = (pin.yNorm * bh).roundToInt() - halfPinPx
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(px, py) }
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0F172A).copy(alpha = 0.88f))
                                .border(2.dp, CyanViewfinder, CircleShape)
                                .clickable { pins.removeAt(idx) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MonoLabelStyle,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("$categoryName: ${pins.size} total", style = MaterialTheme.typography.titleMedium)
                        Text(
                            notesText.ifBlank { "Tap photo to add a numbered pin, or tap any pin to remove it." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
