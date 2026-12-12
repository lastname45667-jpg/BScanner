package com.example.feature.tools

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.core.model.DocumentFilterType
import com.example.core.vision.BitmapLoader
import com.example.core.vision.IdPhotoBackground
import com.example.core.vision.IdPhotoRatio
import com.example.core.vision.SpecializedVisionEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IdPhotoMakerScreen(
    repository: DocumentRepository,
    onBack: () -> Unit,
    onSavedToVault: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourcePortrait by remember { mutableStateOf<Bitmap?>(null) }
    var resultIdPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var selectedBg by remember { mutableStateOf(IdPhotoBackground.PASSPORT_BLUE) }
    var selectedRatio by remember { mutableStateOf(IdPhotoRatio.EU_35X45) }
    var isProcessing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun regenerate(portrait: Bitmap, bg: IdPhotoBackground, ratio: IdPhotoRatio) {
        scope.launch {
            isProcessing = true
            errorMsg = null
            try {
                val out = SpecializedVisionEngine.makeIdPhotoWithMlKit(
                    portrait = portrait,
                    backgroundColorArgb = bg.argb,
                    targetAspectRatio = ratio.ratio
                )
                resultIdPhoto = out
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Segmentation failed."
            } finally {
                isProcessing = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { BitmapLoader.loadBitmapWithExif(context, uri) }
                if (bmp != null) {
                    sourcePortrait = bmp
                    regenerate(bmp, selectedBg, selectedRatio)
                }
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("id_photo_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Column {
                    Text("ID & Passport Photo Maker", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("ML Kit Portrait Segmentation + Standard Sizing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("id_photo_pick_btn")
            ) {
                Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (sourcePortrait == null) "Select Portrait Photo" else "Choose Different Portrait")
            }

            Text("Background Color", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IdPhotoBackground.entries.forEach { bg ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (selectedBg == bg) 2.dp else 1.dp,
                                color = if (selectedBg == bg) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                selectedBg = bg
                                sourcePortrait?.let { regenerate(it, bg, selectedRatio) }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(bg.argb))
                                .border(1.dp, Color.Gray, CircleShape)
                        )
                        Text(bg.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Text("Passport / Visa Aspect Ratio", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IdPhotoRatio.entries.forEach { ratio ->
                    FilterChip(
                        selected = selectedRatio == ratio,
                        onClick = {
                            selectedRatio = ratio
                            sourcePortrait?.let { regenerate(it, selectedBg, ratio) }
                        },
                        label = { Text(ratio.label) }
                    )
                }
            }

            errorMsg?.let { msg ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp)) {
                    Text(msg, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(10.dp))
                }
            }

            if (isProcessing) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            resultIdPhoto?.let { outBmp ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Image(
                        bitmap = outBmp.asImageBitmap(),
                        contentDescription = "Generated ID Photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(width = 240.dp, height = 290.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    )
                }
                Button(
                    onClick = {
                        scope.launch {
                            isProcessing = true
                            val id = repository.saveProcessedBitmapsAsDocument(
                                title = "ID Photo (${selectedRatio.label})",
                                bitmaps = listOf(outBmp),
                                filter = DocumentFilterType.ORIGINAL
                            )
                            isProcessing = false
                            onSavedToVault(id)
                        }
                    },
                    enabled = !isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("id_photo_save_btn")
                ) {
                    Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save ID Photo to Vault")
                }
            }
        }
    }
}
