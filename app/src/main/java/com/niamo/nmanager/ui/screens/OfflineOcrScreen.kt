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
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.niamo.nmanager.filesystem.NManagerStorage
import com.niamo.nmanager.ocr.OcrCachedImage
import com.niamo.nmanager.ocr.OcrDiagnosticEntry
import com.niamo.nmanager.ocr.OcrEngineException
import com.niamo.nmanager.ocr.OcrErrorKind
import com.niamo.nmanager.ocr.OcrExtractionResult
import com.niamo.nmanager.ocr.OcrLoadedPreview
import com.niamo.nmanager.ocr.OcrScript
import com.niamo.nmanager.ocr.OcrScriptModelInfo
import com.niamo.nmanager.ocr.OfflineOcrEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    var cachedImage by remember { mutableStateOf<OcrCachedImage?>(null) }
    var loadedPreview by remember { mutableStateOf<OcrLoadedPreview?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var extraRotation by remember { mutableIntStateOf(0) }
    var showPreview by remember { mutableStateOf(true) }
    var showBoxes by remember { mutableStateOf(true) }
    var extractedText by remember { mutableStateOf("") }
    var lastResult by remember { mutableStateOf<OcrExtractionResult?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var processingLabel by remember { mutableStateOf("") }
    var errorKind by remember { mutableStateOf<OcrErrorKind?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var diagnostics by remember { mutableStateOf<List<OcrDiagnosticEntry>>(emptyList()) }
    var showCoverageDialog by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showModelManager by remember { mutableStateOf(false) }
    var bengaliStatus by remember { mutableStateOf(OfflineOcrEngine.inspectBengaliModel(context)) }
    var scriptModels by remember { mutableStateOf<List<OcrScriptModelInfo>>(OfflineOcrEngine.listScriptModels(context)) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    fun recycleAllBitmaps(keepPreview: android.graphics.Bitmap? = null, keepResult: android.graphics.Bitmap? = null) {
        loadedPreview?.bitmap?.let { bmp ->
            if (bmp !== keepPreview && bmp !== keepResult && !bmp.isRecycled) bmp.recycle()
        }
        lastResult?.previewBitmap?.let { bmp ->
            if (bmp !== keepPreview && bmp !== keepResult && !bmp.isRecycled) bmp.recycle()
        }
    }

    fun clearAll() {
        activeJob?.cancel()
        activeJob = null
        recycleAllBitmaps()
        cachedImage?.file?.let { f -> runCatching { f.delete() } }
        cachedImage = null
        loadedPreview = null
        lastResult = null
        extractedText = ""
        errorKind = null
        errorMessage = null
        diagnostics = emptyList()
        extraRotation = 0
        isProcessing = false
        processingLabel = ""
    }

    DisposableEffect(Unit) {
        onDispose {
            activeJob?.cancel()
            recycleAllBitmaps()
            cachedImage?.file?.let { f -> runCatching { f.delete() } }
        }
    }

    fun refreshModels() {
        bengaliStatus = OfflineOcrEngine.inspectBengaliModel(context)
        scriptModels = OfflineOcrEngine.listScriptModels(context)
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        onMessage("Copied $label.")
    }

    fun recordError(stage: String, err: Throwable) {
        val kind = (err as? OcrEngineException)?.kind ?: OcrErrorKind.OCR_PROCESSING_FAILED
        val msg = err.message ?: kind.label
        errorKind = kind
        errorMessage = msg
        diagnostics = diagnostics + OcrDiagnosticEntry(stage, ok = false, detail = "${kind.label}: $msg")
        onMessage("${kind.label}: $msg")
    }

    /**
     * Runs OCR directly against the already-cached local image file (never re-opens a content URI).
     */
    fun runOcrOnCached(cached: OcrCachedImage, script: OcrScript, rotDeg: Int) {
        activeJob?.cancel()
        errorKind = null
        errorMessage = null
        isProcessing = true
        processingLabel = "Loading preview…"
        val prevPreviewBmp = loadedPreview?.bitmap
        val prevResultBmp = lastResult?.previewBitmap

        activeJob = scope.launch {
            try {
                // Step 1: Always decode preview independently so user sees the image even if OCR fails or script is unavailable
                val preview = OfflineOcrEngine.loadPreviewFromCached(cached, rotDeg)
                loadedPreview = preview
                diagnostics = preview.diagnostics
                if (prevPreviewBmp != null && prevPreviewBmp !== preview.bitmap && prevPreviewBmp !== prevResultBmp && !prevPreviewBmp.isRecycled) {
                    prevPreviewBmp.recycle()
                }

                if (!script.isBundledMlKit) {
                    refreshModels()
                    errorKind = OcrErrorKind.MODEL_UNAVAILABLE
                    val msg = if (!bengaliStatus.isPresent) {
                        "Bengali OCR model is not installed. Import ben.traineddata in Script Model Manager (ML Kit v2 does not bundle Bengali). No fake OCR text is generated."
                    } else {
                        "ben.traineddata (${bengaliStatus.sizeBytes / 1024} KB) is saved locally, but this APK build lacks the native Tesseract runtime required to run it. Switch to a bundled script for instant offline OCR."
                    }
                    errorMessage = msg
                    diagnostics = diagnostics + OcrDiagnosticEntry("Model Check", ok = false, detail = msg)
                    return@launch
                }

                // Step 2: Run bundled ML Kit v2 OCR
                processingLabel = "Running ${script.displayName} OCR on device…"
                val result = OfflineOcrEngine.recognizeFromCached(context, cached, script, rotDeg)
                lastResult = result
                extractedText = result.text
                diagnostics = result.diagnostics
                if (prevResultBmp != null && prevResultBmp !== result.previewBitmap && prevResultBmp !== preview.bitmap && !prevResultBmp.isRecycled) {
                    prevResultBmp.recycle()
                }
                if (result.text.isBlank()) {
                    onMessage("No text detected using ${script.displayName}. Try rotating or choosing another script.")
                } else {
                    onMessage("Extracted ${result.blockCount} block(s), ${result.lineCount} line(s) offline.")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                recordError("OCR Pipeline", t)
            } finally {
                isProcessing = false
                processingLabel = ""
            }
        }
    }

    /**
     * Caches a newly picked URI ONCE in app-private storage, cleans up previous cache,
     * shows preview immediately, and runs OCR.
     */
    fun handlePickedUri(uri: Uri) {
        activeJob?.cancel()
        errorKind = null
        errorMessage = null
        extractedText = ""
        lastResult = null
        extraRotation = 0
        isProcessing = true
        processingLabel = "Importing selected image safely…"

        val oldCached = cachedImage
        val oldPreview = loadedPreview
        val oldResult = lastResult

        activeJob = scope.launch {
            try {
                val cached = OfflineOcrEngine.cacheSelectedImage(context, uri)
                cachedImage = cached
                diagnostics = cached.diagnostics
                withContext(Dispatchers.IO) {
                    OfflineOcrEngine.cleanupOldCachedImages(context, keepFile = cached.file)
                }
                if (oldCached != null && oldCached.file.canonicalPath != cached.file.canonicalPath) {
                    runCatching { oldCached.file.delete() }
                }

                processingLabel = "Decoding image preview…"
                val preview = OfflineOcrEngine.loadPreviewFromCached(cached, 0)
                loadedPreview = preview
                diagnostics = preview.diagnostics
                oldPreview?.bitmap?.let { if (it !== preview.bitmap && !it.isRecycled) it.recycle() }
                oldResult?.previewBitmap?.let { if (it !== preview.bitmap && !it.isRecycled) it.recycle() }

                if (!selectedScript.isBundledMlKit) {
                    refreshModels()
                    errorKind = OcrErrorKind.MODEL_UNAVAILABLE
                    errorMessage = "Image loaded successfully (${preview.originalWidth}×${preview.originalHeight}px). ${bengaliStatus.note}"
                    diagnostics = diagnostics + OcrDiagnosticEntry("Model Check", ok = false, detail = bengaliStatus.note)
                    return@launch
                }

                processingLabel = "Running ${selectedScript.displayName} OCR on device…"
                val result = OfflineOcrEngine.recognizeFromCached(context, cached, selectedScript, 0)
                lastResult = result
                extractedText = result.text
                diagnostics = result.diagnostics
                if (result.text.isBlank()) {
                    onMessage("Image loaded (${preview.originalWidth}×${preview.originalHeight}px), but no text was detected.")
                } else {
                    onMessage("Extracted ${result.blockCount} block(s), ${result.lineCount} line(s) offline.")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                recordError("Image Import", t)
            } finally {
                isProcessing = false
                processingLabel = ""
            }
        }
    }

    fun rotateCached(deltaDegrees: Int) {
        val cached = cachedImage ?: return
        val nextRot = ((extraRotation + deltaDegrees) % 360 + 360) % 360
        extraRotation = nextRot
        activeJob?.cancel()
        isProcessing = true
        processingLabel = "Rotating preview to ${nextRot}°…"
        val prevBmp = loadedPreview?.bitmap
        activeJob = scope.launch {
            try {
                val preview = OfflineOcrEngine.loadPreviewFromCached(cached, nextRot)
                loadedPreview = preview
                diagnostics = preview.diagnostics
                if (prevBmp != null && prevBmp !== preview.bitmap && !prevBmp.isRecycled) prevBmp.recycle()
                if (selectedScript.isBundledMlKit) {
                    processingLabel = "Re-running OCR at ${nextRot}°…"
                    val prevResBmp = lastResult?.previewBitmap
                    val result = OfflineOcrEngine.recognizeFromCached(context, cached, selectedScript, nextRot)
                    lastResult = result
                    extractedText = result.text
                    diagnostics = result.diagnostics
                    if (prevResBmp != null && prevResBmp !== result.previewBitmap && !prevResBmp.isRecycled) {
                        prevResBmp.recycle()
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                recordError("Rotate Image", t)
            } finally {
                isProcessing = false
                processingLabel = ""
            }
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
            handlePickedUri(uri)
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
                recordError("Camera Launch", err)
            }
        } else {
            errorKind = OcrErrorKind.URI_ACCESS_DENIED
            errorMessage = "Camera permission denied. Enable Camera permission in Settings or pick from Gallery."
            onMessage("Camera permission denied.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) handlePickedUri(uri)
    }

    val legacyGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) handlePickedUri(uri)
    }

    val documentImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) handlePickedUri(uri)
    }

    val bengaliModelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            OfflineOcrEngine.importBengaliModel(context, uri)
                .onSuccess { file ->
                    refreshModels()
                    onMessage("Imported ${file.name} (${file.length() / 1024} KB).")
                }
                .onFailure { err ->
                    recordError("Import Model", err)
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
                            "Cached URI Pipeline • EXIF • Multi-Script",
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
                        onClick = {
                            refreshModels()
                            showModelManager = true
                        },
                        modifier = Modifier.testTag("ocr_model_manager_button"),
                    ) {
                        Icon(Icons.Filled.Storage, contentDescription = "Script Model Manager")
                    }
                    IconButton(
                        onClick = { showDiagnosticsDialog = true },
                        modifier = Modifier.testTag("ocr_diagnostics_button"),
                    ) {
                        Icon(Icons.Filled.BugReport, contentDescription = "OCR Diagnostics")
                    }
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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
                            TextButton(
                                onClick = {
                                    refreshModels()
                                    showModelManager = true
                                },
                                modifier = Modifier.testTag("ocr_open_models_chip"),
                            ) {
                                Text("Models")
                            }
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
                                    errorKind = null
                                    errorMessage = null
                                    if (script == OcrScript.BENGALI) {
                                        refreshModels()
                                    } else {
                                        cachedImage?.let { cached -> runOcrOnCached(cached, script, extraRotation) }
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
                                TextButton(
                                    onClick = {
                                        OfflineOcrEngine.removeBengaliModel(context)
                                        refreshModels()
                                        onMessage("Removed ben.traineddata")
                                    },
                                    modifier = Modifier.testTag("ocr_remove_bengali_btn")
                                ) { Text("Remove") }
                            }
                        }
                    }
                }
            }

            // Input buttons: Gallery, Camera, File, Legacy Gallery fallback
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        runCatching {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }.onFailure {
                            // Fallback seamlessly if Photo Picker is unavailable on older ROMs
                            legacyGalleryLauncher.launch("image/*")
                        }
                    },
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
                                recordError("Camera Launch", err)
                            }
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("ocr_pick_camera_button"),
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Camera", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { documentImageLauncher.launch(arrayOf("image/*")) },
                    modifier = Modifier.weight(1f).testTag("ocr_pick_file_button"),
                ) {
                    Icon(Icons.Filled.Screenshot, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("File", maxLines = 1)
                }
            }

            if (isProcessing) {
                com.niamo.nmanager.ui.components.GlobalAnimationBar(modifier = Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        processingLabel.ifBlank { "Processing image…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            activeJob?.cancel()
                            isProcessing = false
                            processingLabel = ""
                            onMessage("OCR job cancelled.")
                        },
                        modifier = Modifier.testTag("ocr_cancel_job_btn"),
                    ) { Text("Cancel") }
                }
            }

            errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                errorKind?.label ?: "OCR Notice",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (cachedImage != null && selectedScript.isBundledMlKit) {
                                TextButton(
                                    onClick = { runOcrOnCached(cachedImage!!, selectedScript, extraRotation) },
                                    modifier = Modifier.testTag("ocr_error_retry_btn"),
                                ) {
                                    Text("Retry OCR")
                                }
                            }
                            TextButton(
                                onClick = { showDiagnosticsDialog = true },
                                modifier = Modifier.testTag("ocr_error_diagnostics_btn"),
                            ) {
                                Text("Diagnostics")
                            }
                            TextButton(
                                onClick = { legacyGalleryLauncher.launch("image/*") },
                                modifier = Modifier.testTag("ocr_error_legacy_gallery_btn"),
                            ) {
                                Text("Pick via System")
                            }
                        }
                    }
                }
            }

            // Image preview + bounding box overlay + controls
            val previewBmp = loadedPreview?.bitmap?.takeIf { !it.isRecycled }
                ?: lastResult?.previewBitmap?.takeIf { !it.isRecycled }
            if (cachedImage != null) {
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    cachedImage?.displayName ?: "Selected Image",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    loadedPreview?.let {
                                        "${it.originalWidth}×${it.originalHeight}px • ${cachedImage?.mimeType} • ${it.exifRotationApplied}°"
                                    } ?: "${cachedImage?.mimeType} • ${(cachedImage?.sizeBytes ?: 0L) / 1024} KB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                                IconButton(
                                    onClick = { showPreview = !showPreview },
                                    modifier = Modifier.testTag("ocr_eye_preview_btn")
                                ) {
                                    Icon(
                                        if (showPreview) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                        contentDescription = if (showPreview) "Hide preview" else "Show preview"
                                    )
                                }
                                IconButton(
                                    enabled = !isProcessing,
                                    onClick = { rotateCached(90) },
                                    modifier = Modifier.testTag("ocr_rotate_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90 degrees")
                                }
                                IconButton(
                                    enabled = !isProcessing && extraRotation != 0,
                                    onClick = { rotateCached(-extraRotation) },
                                    modifier = Modifier.testTag("ocr_reset_rotation_btn")
                                ) {
                                    Icon(Icons.Filled.RestartAlt, contentDescription = "Reset rotation")
                                }
                                IconButton(
                                    enabled = !isProcessing && selectedScript.isBundledMlKit,
                                    onClick = {
                                        cachedImage?.let { runOcrOnCached(it, selectedScript, extraRotation) }
                                    },
                                    modifier = Modifier.testTag("ocr_extract_btn")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = "Re-extract text")
                                }
                            }
                        }

                        if (showPreview && previewBmp != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                FilterChip(
                                    selected = showBoxes,
                                    onClick = { showBoxes = !showBoxes },
                                    leadingIcon = {
                                        Icon(Icons.Filled.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Boxes") },
                                    modifier = Modifier.testTag("ocr_toggle_boxes_chip"),
                                )
                            }
                            val ratio = (previewBmp.width.toFloat() / previewBmp.height.coerceAtLeast(1).toFloat())
                                .coerceIn(0.4f, 3.0f)
                            val boxColor = MaterialTheme.colorScheme.primary
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 320.dp),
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
                        } else if (!showPreview) {
                            Text(
                                "Preview hidden (tap the eye icon above to show).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            // Action strip: Extract / Retry / Clear
            if (cachedImage != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !isProcessing && selectedScript.isBundledMlKit,
                        onClick = { cachedImage?.let { runOcrOnCached(it, selectedScript, extraRotation) } },
                        modifier = Modifier.weight(1f).testTag("ocr_run_extract_btn")
                    ) {
                        Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Extract Text")
                    }
                    OutlinedButton(
                        onClick = { clearAll() },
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

            // Individual detected text blocks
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

    if (showModelManager) {
        AlertDialog(
            onDismissRequest = { showModelManager = false },
            title = { Text("Script Model Manager") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    scriptModels.forEach { info ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        info.script.displayName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (info.offlineReady) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.errorContainer,
                                    ) {
                                        Text(
                                            info.statusLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (info.offlineReady) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    info.sizeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    info.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (info.canImport || info.canDelete) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (info.canImport) {
                                            TextButton(
                                                onClick = { bengaliModelPicker.launch(arrayOf("*/*")) },
                                                modifier = Modifier.testTag("ocr_model_import_${info.script.name.lowercase()}"),
                                            ) {
                                                Text(if (info.installed) "Replace" else "Import")
                                            }
                                        }
                                        if (info.canDelete) {
                                            TextButton(
                                                onClick = {
                                                    OfflineOcrEngine.removeBengaliModel(context)
                                                    refreshModels()
                                                    onMessage("Removed ben.traineddata")
                                                },
                                                modifier = Modifier.testTag("ocr_model_delete_${info.script.name.lowercase()}"),
                                            ) {
                                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Remove")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelManager = false }) { Text("Close") }
            },
        )
    }

    if (showDiagnosticsDialog) {
        AlertDialog(
            onDismissRequest = { showDiagnosticsDialog = false },
            title = { Text("OCR Pipeline Diagnostics") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (diagnostics.isEmpty()) {
                        Text(
                            "Select an image to view URI validation, stream caching, bitmap decoding, and OCR diagnostics.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        diagnostics.forEach { entry ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    if (entry.ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (entry.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp).padding(top = 2.dp),
                                )
                                Column {
                                    Text(entry.stage, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        entry.detail,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                if (diagnostics.isNotEmpty()) {
                    TextButton(onClick = {
                        val logText = diagnostics.joinToString("\n") {
                            "[${if (it.ok) "OK" else "FAIL"}] ${it.stage}: ${it.detail}"
                        }
                        copyToClipboard("OCR diagnostics", logText)
                    }) { Text("Copy") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiagnosticsDialog = false }) { Text("Close") }
            },
        )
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
