package com.niamo.nmanager.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.ocr.OcrExtractionResult
import com.niamo.nmanager.ocr.OcrScript
import com.niamo.nmanager.ocr.OfflineOcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineOcrScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedScript by remember { mutableStateOf(OcrScript.LATIN) }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var extraRotation by remember { mutableIntStateOf(0) }
    var showBoxes by remember { mutableStateOf(true) }
    var extractedText by remember { mutableStateOf("") }
    var lastResult by remember { mutableStateOf<OcrExtractionResult?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showCoverageDialog by remember { mutableStateOf(false) }
    var bengaliStatus by remember { mutableStateOf(OfflineOcrEngine.inspectBengaliModel(context)) }

    DisposableEffect(Unit) {
        onDispose {
            lastResult?.previewBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        onMessage("Copied $label.")
    }

    fun runOcr(uri: Uri, script: OcrScript, rotDeg: Int = extraRotation) {
        selectedImageUri = uri
        errorMessage = null
        isProcessing = true
        val prevBmp = lastResult?.previewBitmap
        scope.launch {
            runCatching {
                OfflineOcrEngine.recognizeFromUri(context, uri, script, rotDeg)
            }.onSuccess { result ->
                lastResult = result
                extractedText = result.text
                if (prevBmp != null && prevBmp !== result.previewBitmap && !prevBmp.isRecycled) {
                    prevBmp.recycle()
                }
                if (result.text.isBlank()) {
                    onMessage("No text detected in this image using ${script.displayName}.")
                } else {
                    onMessage("Extracted ${result.blockCount} block(s), ${result.lineCount} line(s) offline.")
                }
            }.onFailure { err ->
                errorMessage = err.message ?: "OCR failed to process image."
                onMessage("OCR error: $errorMessage")
            }
            isProcessing = false
        }
    }

    fun prepareCameraUri(): Uri {
        val dir = File(context.cacheDir, "ocr_captures").apply { mkdirs() }
        val file = File(dir, "ocr_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "com.niamo.nmanager.fileprovider", file)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            extraRotation = 0
            runOcr(uri, selectedScript, 0)
        } else if (!success) {
            onMessage("Camera capture cancelled.")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runCatching {
                val uri = prepareCameraUri()
                pendingCameraUri = uri
                takePictureLauncher.launch(uri)
            }.onFailure { err ->
                errorMessage = "Could not launch camera: ${err.message}"
                onMessage(errorMessage!!)
            }
        } else {
            errorMessage = "Camera permission denied. Enable Camera permission in Settings or pick from Gallery."
            onMessage("Camera permission denied.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            extraRotation = 0
            runOcr(uri, selectedScript, 0)
        }
    }

    val documentImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            extraRotation = 0
            runOcr(uri, selectedScript, 0)
        }
    }

    val bengaliModelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            OfflineOcrEngine.importBengaliModel(context, uri)
                .onSuccess { file ->
                    bengaliStatus = OfflineOcrEngine.inspectBengaliModel(context)
                    onMessage("Imported ${file.name} (${file.length() / 1024} KB).")
                }
                .onFailure { err ->
                    errorMessage = err.message ?: "Failed to import ben.traineddata"
                    onMessage(errorMessage!!)
                }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Offline OCR",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "Real On-Device Recognition • EXIF Rotation & Boxes",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("ocr_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showCoverageDialog = true },
                        modifier = Modifier.testTag("ocr_coverage_info_button"),
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = "Offline script coverage")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Script selection card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Script Model",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selectedScript.isBundledMlKit) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                        ) {
                            Text(
                                selectedScript.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selectedScript.isBundledMlKit) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OcrScript.entries.forEach { script ->
                            FilterChip(
                                selected = selectedScript == script,
                                onClick = {
                                    selectedScript = script
                                    errorMessage = null
                                    if (script == OcrScript.BENGALI) {
                                        bengaliStatus = OfflineOcrEngine.inspectBengaliModel(context)
                                    } else {
                                        selectedImageUri?.let { uri -> runOcr(uri, script, extraRotation) }
                                    }
                                },
                                label = { Text(script.displayName) },
                                modifier = Modifier.testTag("ocr_script_${script.name.lowercase()}"),
                            )
                        }
                    }
                    Text(
                        selectedScript.languagesCovered,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (selectedScript == OcrScript.BENGALI) {
                        HorizontalDivider()
                        Text(
                            bengaliStatus.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { bengaliModelPicker.launch(arrayOf("*/*")) },
                                modifier = Modifier.testTag("ocr_import_bengali_btn")
                            ) {
                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (bengaliStatus.isPresent) "Replace ben.traineddata" else "Import ben.traineddata")
                            }
                            if (bengaliStatus.isPresent) {
                                TextButton(onClick = {
                                    OfflineOcrEngine.removeBengaliModel(context)
                                    bengaliStatus = OfflineOcrEngine.inspectBengaliModel(context)
                                    onMessage("Removed ben.traineddata")
                                }) { Text("Remove") }
                            }
                        }
                    }
                }
            }

            // Input buttons: Gallery, Camera, File/Screenshot
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    enabled = !isProcessing,
                    modifier = Modifier.weight(1f).testTag("ocr_pick_gallery_button"),
                ) {
                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Gallery", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            runCatching {
                                val uri = prepareCameraUri()
                                pendingCameraUri = uri
                                takePictureLauncher.launch(uri)
                            }.onFailure { err ->
                                errorMessage = "Could not launch camera: ${err.message}"
                            }
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    enabled = !isProcessing,
                    modifier = Modifier.weight(1f).testTag("ocr_pick_camera_button"),
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Camera", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { documentImageLauncher.launch(arrayOf("image/*")) },
                    enabled = !isProcessing,
                    modifier = Modifier.weight(1f).testTag("ocr_pick_file_button"),
                ) {
                    Icon(Icons.Filled.Screenshot, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("File", maxLines = 1)
                }
            }

            if (isProcessing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    "Running ${selectedScript.displayName} OCR on device…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (selectedImageUri != null && selectedScript.isBundledMlKit) {
                            TextButton(onClick = { runOcr(selectedImageUri!!, selectedScript, extraRotation) }) {
                                Text("Retry OCR")
                            }
                        }
                    }
                }
            }

            // Image preview + bounding box overlay + rotation controls
            val previewBmp = lastResult?.previewBitmap?.takeIf { !it.isRecycled }
            if (selectedImageUri != null) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                lastResult?.let {
                                    "${it.imageWidth}×${it.imageHeight}px • Rotated ${it.exifRotationApplied}°"
                                } ?: "Preview",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    onClick = { showBoxes = !showBoxes },
                                    modifier = Modifier.testTag("ocr_toggle_boxes_btn")
                                ) {
                                    Icon(
                                        if (showBoxes) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                        contentDescription = "Toggle bounding boxes"
                                    )
                                }
                                IconButton(
                                    enabled = !isProcessing,
                                    onClick = {
                                        val nextRot = (extraRotation + 90) % 360
                                        extraRotation = nextRot
                                        runOcr(selectedImageUri!!, selectedScript, nextRot)
                                    },
                                    modifier = Modifier.testTag("ocr_rotate_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90 degrees")
                                }
                                IconButton(
                                    enabled = !isProcessing,
                                    onClick = {
                                        runOcr(selectedImageUri!!, selectedScript, extraRotation)
                                    },
                                    modifier = Modifier.testTag("ocr_extract_btn")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Re-extract text")
                                }
                            }
                        }

                        if (previewBmp != null) {
                            val ratio = (previewBmp.width.toFloat() / previewBmp.height.coerceAtLeast(1).toFloat())
                                .coerceIn(0.4f, 3.0f)
                            val boxColor = MaterialTheme.colorScheme.primary
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 300.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(ratio)
                                        .clip(RoundedCornerShape(12.dp))
                                ) {
                                    Image(
                                        bitmap = previewBmp.asImageBitmap(),
                                        contentDescription = "OCR image preview",
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (showBoxes && (lastResult?.blocks?.isNotEmpty() == true)) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            lastResult?.blocks?.forEach { block ->
                                                block.box?.let { b ->
                                                    drawRect(
                                                        color = boxColor.copy(alpha = 0.22f),
                                                        topLeft = Offset(b.left * size.width, b.top * size.height),
                                                        size = Size(
                                                            (b.right - b.left) * size.width,
                                                            (b.bottom - b.top) * size.height
                                                        )
                                                    )
                                                    drawRect(
                                                        color = boxColor,
                                                        topLeft = Offset(b.left * size.width, b.top * size.height),
                                                        size = Size(
                                                            (b.right - b.left) * size.width,
                                                            (b.bottom - b.top) * size.height
                                                        ),
                                                        style = Stroke(width = 2f)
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
            }

            // Action strip: Extract / Clear / Retry
            if (selectedImageUri != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !isProcessing && selectedScript.isBundledMlKit,
                        onClick = { runOcr(selectedImageUri!!, selectedScript, extraRotation) },
                        modifier = Modifier.weight(1f).testTag("ocr_run_extract_btn")
                    ) {
                        Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Extract Text")
                    }
                    OutlinedButton(
                        enabled = !isProcessing,
                        onClick = {
                            lastResult?.previewBitmap?.let { if (!it.isRecycled) it.recycle() }
                            selectedImageUri = null
                            lastResult = null
                            extractedText = ""
                            errorMessage = null
                            extraRotation = 0
                        },
                        modifier = Modifier.testTag("ocr_clear_btn")
                    ) {
                        Icon(Icons.Filled.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }

            // Editable extracted text
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                Icons.Filled.DocumentScanner,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("Extracted Text", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        lastResult?.let { info ->
                            Text(
                                "${info.blockCount} blocks · ${info.lineCount} lines",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = extractedText,
                        onValueChange = { extractedText = it },
                        placeholder = { Text("Real extracted text appears here (never demo text). Line breaks are preserved and editable.") },
                        minLines = 6,
                        maxLines = 16,
                        modifier = Modifier.fillMaxWidth().testTag("ocr_result_field"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { copyToClipboard("all OCR text", extractedText) },
                            enabled = extractedText.isNotBlank(),
                            modifier = Modifier.weight(1f).testTag("ocr_copy_button"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy All", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, extractedText)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(send, "Share extracted text"))
                                }.onFailure { onMessage("No share target available.") }
                            },
                            enabled = extractedText.isNotBlank(),
                            modifier = Modifier.weight(1f).testTag("ocr_share_button"),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share", maxLines = 1)
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val dir = NManagerStorage.ocrExportsDir(context)
                                            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                            val file = File(dir, "ocr_${selectedScript.name.lowercase()}_$stamp.txt")
                                            file.writeText(extractedText)
                                            file
                                        }
                                    }
                                    saved.onSuccess { file ->
                                        onMessage("Saved to ${file.name}")
                                    }.onFailure { err ->
                                        onMessage("Save failed: ${err.message}")
                                    }
                                }
                            },
                            enabled = extractedText.isNotBlank(),
                            modifier = Modifier.weight(1f).testTag("ocr_save_txt_button"),
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("TXT", maxLines = 1)
                        }
                    }
                }
            }

            // Individual detected text blocks (tap to copy any block individually)
            val blocks = lastResult?.blocks.orEmpty()
            if (blocks.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Detected Blocks (tap to copy individual text)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        blocks.forEachIndexed { idx, block ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .clickable { copyToClipboard("block #${idx + 1}", block.text) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Block #${idx + 1} • ${block.lines.size} line(s)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(block.text, style = MaterialTheme.typography.bodySmall)
                                }
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = "Copy block ${idx + 1}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showCoverageDialog) {
        AlertDialog(
            onDismissRequest = { showCoverageDialog = false },
            title = { Text("Offline OCR Script Coverage") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Bundled offline inside this APK (no internet required):",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OcrScript.entries.filter { it.isBundledMlKit }.forEach { script ->
                        Text(
                            "• ${script.displayName}: ${script.languagesCovered}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Not included in ML Kit v2 bundles:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OfflineOcrEngine.unsupportedOfflineScripts.forEach { name ->
                        Text("• $name", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCoverageDialog = false }) { Text("Got it") }
            },
        )
    }
}
