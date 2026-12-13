package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.DocumentImageProcessor
import com.example.model.EnhancementFilter
import com.example.model.NormalizedPoint
import com.example.model.ScanFolder
import com.example.ui.viewmodel.ScannerViewModel
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun ScannerCameraScreen(
    scannerViewModel: ScannerViewModel,
    defaultFilter: EnhancementFilter,
    autoCaptureDefault: Boolean,
    onBack: () -> Unit,
    onOpenCrop: () -> Unit,
    onOpenMultiPagePreview: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val pages by scannerViewModel.pages.collectAsStateWithLifecycle()
    val isProcessing by scannerViewModel.isProcessing.collectAsStateWithLifecycle()
    val detectedCorners by scannerViewModel.detectedCorners.collectAsStateWithLifecycle()
    val edgeConfidence by scannerViewModel.edgeConfidence.collectAsStateWithLifecycle()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scannerViewModel.importImagesToSession(context, uris, defaultFilter) {
                onOpenMultiPagePreview()
            }
        }
    }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var torchEnabled by remember { mutableStateOf(false) }
    var batchMode by remember { mutableStateOf(true) }
    var autoCapture by remember { mutableStateOf(autoCaptureDefault) }
    var zoomRatio by remember { mutableFloatStateOf(0f) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var steadyFrames by remember { mutableIntStateOf(0) }
    var lastAutoCaptureMs by remember { mutableStateOf(0L) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    fun capturePhoto() {
        val capture = imageCaptureRef ?: return
        val outDir = File(context.filesDir, "scans").apply { mkdirs() }
        val outFile = File(outDir, "raw_${UUID.randomUUID()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    scannerViewModel.addCapturedFile(context, outFile.absolutePath, defaultFilter) {
                        if (!batchMode) {
                            onOpenCrop()
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    cameraError = exception.localizedMessage ?: "Capture failed"
                }
            }
        )
    }

    LaunchedEffect(edgeConfidence, autoCapture, isProcessing) {
        if (autoCapture && !isProcessing && edgeConfidence >= 0.62f) {
            steadyFrames++
            val now = System.currentTimeMillis()
            if (steadyFrames >= 3 && now - lastAutoCaptureMs > 3000L) {
                steadyFrames = 0
                lastAutoCaptureMs = now
                capturePhoto()
            }
        } else {
            steadyFrames = 0
        }
    }

    LaunchedEffect(torchEnabled) {
        cameraRef?.cameraControl?.enableTorch(torchEnabled)
    }
    LaunchedEffect(zoomRatio) {
        cameraRef?.cameraControl?.setLinearZoom(zoomRatio)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasPermission) {
            val previewView = remember {
                PreviewView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
            }

            LaunchedEffect(lensFacing) {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                cameraProviderFuture.addListener({
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val imageCapture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                            .build()
                        imageCaptureRef = imageCapture

                        var lastAnalyzed = 0L
                        val imageAnalysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
                            val now = System.currentTimeMillis()
                            if (now - lastAnalyzed > 420L) {
                                lastAnalyzed = now
                                val bmp = yuvProxyToSmallBitmap(proxy)
                                if (bmp != null) {
                                    val result = DocumentImageProcessor.detectDocumentCorners(bmp)
                                    bmp.recycle()
                                    scannerViewModel.updateLiveEdgeDetection(result.corners, result.confidence)
                                }
                            }
                            proxy.close()
                        }

                        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                        cameraProvider.unbindAll()
                        cameraRef = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            imageCapture,
                            imageAnalysis
                        )
                    } catch (e: Exception) {
                        Log.e("ScannerCamera", "Camera bind error", e)
                        cameraError = e.localizedMessage ?: "Camera unavailable"
                    }
                }, ContextCompat.getMainExecutor(context))
            }

            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

            // Real-time Edge Detection & Alignment Grid Overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Subtle rule-of-thirds guide
                val gridColor = Color.White.copy(alpha = 0.16f)
                drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1f)
                drawLine(gridColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1f)

                if (detectedCorners.size == 4) {
                    val path = Path().apply {
                        moveTo(detectedCorners[0].x * w, detectedCorners[0].y * h)
                        lineTo(detectedCorners[1].x * w, detectedCorners[1].y * h)
                        lineTo(detectedCorners[2].x * w, detectedCorners[2].y * h)
                        lineTo(detectedCorners[3].x * w, detectedCorners[3].y * h)
                        close()
                    }
                    val edgeColor = if (edgeConfidence >= 0.55f) Color(0xFF10B981) else Color(0xFF22D3EE)
                    drawPath(path, color = edgeColor.copy(alpha = 0.14f))
                    drawPath(path, color = edgeColor, style = Stroke(width = 4f))
                    detectedCorners.forEach { pt ->
                        drawCircle(color = edgeColor, radius = 10f, center = Offset(pt.x * w, pt.y * h))
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "Camera Permission Needed",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Grant camera access to scan documents live, or import photos directly from your gallery.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.LightGray
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Grant Camera Permission")
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(onClick = {
                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Text("Import from Gallery")
                }
            }
        }

        // Top Bar Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .testTag("scanner_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = autoCapture,
                    onClick = { autoCapture = !autoCapture },
                    label = { Text(if (autoCapture) "Auto ON" else "Manual") }
                )
                FilterChip(
                    selected = batchMode,
                    onClick = { batchMode = !batchMode },
                    label = { Text(if (batchMode) "Batch" else "Single") }
                )
                IconButton(
                    onClick = { torchEnabled = !torchEnabled },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .testTag("scanner_flash_button")
                ) {
                    Icon(
                        if (torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = "Flashlight",
                        tint = if (torchEnabled) Color(0xFFF59E0B) else Color.White
                    )
                }
                IconButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .testTag("scanner_switch_camera")
                ) {
                    Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
                }
            }
        }

        // Camera Error Banner (if emulator has virtual camera quirks)
        if (cameraError != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(cameraError!!, color = MaterialTheme.colorScheme.onErrorContainer)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Text("Import Images Instead")
                    }
                }
            }
        }

        // Bottom Controls Dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.72f))
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            if (hasPermission) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("1x", style = MaterialTheme.typography.labelSmall, color = Color.LightGray)
                    Slider(
                        value = zoomRatio,
                        onValueChange = { zoomRatio = it },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp)
                    )
                    Text("4x", style = MaterialTheme.typography.labelSmall, color = Color.LightGray)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .testTag("scanner_gallery_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = "Import from gallery", tint = Color.White)
                }

                // Shutter Button
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isProcessing) Color.Gray else Color(0xFF06B6D4))
                        .clickable(enabled = hasPermission && !isProcessing) { capturePhoto() }
                        .testTag("scanner_shutter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), color = Color.White, strokeWidth = 2.5.dp)
                    }
                }

                // Captured Pages Pill
                Surface(
                    modifier = Modifier
                        .height(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = pages.isNotEmpty()) { onOpenMultiPagePreview() }
                        .testTag("scanner_pages_button"),
                    color = if (pages.isNotEmpty()) Color(0xFF10B981) else Color.White.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (pages.isEmpty()) "0 Pages" else "Review (${pages.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

private fun yuvProxyToSmallBitmap(proxy: ImageProxy): Bitmap? {
    return try {
        val plane = proxy.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val w = proxy.width
        val h = proxy.height
        val rowStride = plane.rowStride
        val step = (w / 140).coerceAtLeast(1)
        val outW = (w / step).coerceAtLeast(32)
        val outH = (h / step).coerceAtLeast(32)
        val pixels = IntArray(outW * outH)
        for (y in 0 until outH) {
            val srcY = (y * step).coerceAtMost(h - 1)
            for (x in 0 until outW) {
                val srcX = (x * step).coerceAtMost(w - 1)
                val idx = srcY * rowStride + srcX
                val luma = if (idx < buffer.limit()) buffer.get(idx).toInt() and 0xFF else 128
                pixels[y * outW + x] = (0xFF shl 24) or (luma shl 16) or (luma shl 8) or luma
            }
        }
        Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
    } catch (_: Exception) {
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropEditorScreen(
    scannerViewModel: ScannerViewModel,
    onBack: () -> Unit,
    onNextEnhance: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val pages by scannerViewModel.pages.collectAsStateWithLifecycle()
    val index by scannerViewModel.selectedPageIndex.collectAsStateWithLifecycle()
    val isProcessing by scannerViewModel.isProcessing.collectAsStateWithLifecycle()
    val page = pages.getOrNull(index)

    if (page == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val origBitmap = remember(page.originalPath) {
        DocumentImageProcessor.decodeSampledBitmap(page.originalPath, 1200, 1600)
    }
    var corners by remember(page.id) { mutableStateOf(page.corners) }
    var rotation by remember(page.id) { mutableIntStateOf(page.rotationDegrees) }
    var activeCornerIdx by remember { mutableIntStateOf(-1) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Crop & Perspective (Page ${index + 1})") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        rotation = (rotation + 90) % 360
                    }, modifier = Modifier.testTag("crop_rotate_button")) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate 90°")
                    }
                    IconButton(onClick = {
                        origBitmap?.let {
                            corners = DocumentImageProcessor.detectDocumentCorners(it).corners
                        }
                    }, modifier = Modifier.testTag("crop_auto_detect")) {
                        Icon(Icons.Filled.AutoFixHigh, contentDescription = "Auto-detect corners")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scannerViewModel.deletePage(index)
                            onBack()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retake")
                    }
                    Button(
                        onClick = {
                            scannerViewModel.updateCropAndRotation(context, index, corners, rotation)
                            onNextEnhance()
                        },
                        enabled = !isProcessing,
                        modifier = Modifier
                            .weight(1.4f)
                            .testTag("crop_apply_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Apply & Enhance")
                    }
                }
            }
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFF090E1A))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (origBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val nx = start.x / w
                                    val ny = start.y / h
                                    activeCornerIdx = corners.indices.minByOrNull { i ->
                                        hypot((corners[i].x - nx).toDouble(), (corners[i].y - ny).toDouble())
                                    } ?: -1
                                },
                                onDragEnd = { activeCornerIdx = -1 },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    if (activeCornerIdx in 0..3) {
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val pt = corners[activeCornerIdx]
                                        val updated = NormalizedPoint(
                                            (pt.x + dragAmount.x / w).coerceIn(0.02f, 0.98f),
                                            (pt.y + dragAmount.y / h).coerceIn(0.02f, 0.98f)
                                        )
                                        corners = corners.toMutableList().apply { set(activeCornerIdx, updated) }
                                    }
                                }
                            )
                        }
                ) {
                    Image(
                        bitmap = origBitmap.asImageBitmap(),
                        contentDescription = "Captured document for cropping",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        if (corners.size == 4) {
                            val poly = Path().apply {
                                moveTo(corners[0].x * w, corners[0].y * h)
                                lineTo(corners[1].x * w, corners[1].y * h)
                                lineTo(corners[2].x * w, corners[2].y * h)
                                lineTo(corners[3].x * w, corners[3].y * h)
                                close()
                            }
                            drawPath(poly, color = Color(0xFF06B6D4).copy(alpha = 0.15f))
                            drawPath(poly, color = Color(0xFF22D3EE), style = Stroke(width = 4f))
                            corners.forEachIndexed { idx, pt ->
                                val c = Offset(pt.x * w, pt.y * h)
                                drawCircle(
                                    color = if (idx == activeCornerIdx) Color(0xFF10B981) else Color.White,
                                    radius = 18f,
                                    center = c
                                )
                                drawCircle(
                                    color = Color(0xFF06B6D4),
                                    radius = 18f,
                                    center = c,
                                    style = Stroke(width = 4f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageEnhancementScreen(
    scannerViewModel: ScannerViewModel,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val pages by scannerViewModel.pages.collectAsStateWithLifecycle()
    val index by scannerViewModel.selectedPageIndex.collectAsStateWithLifecycle()
    val isProcessing by scannerViewModel.isProcessing.collectAsStateWithLifecycle()
    val page = pages.getOrNull(index)

    if (page == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    var selectedFilter by remember(page.id) { mutableStateOf(page.filter) }
    var brightness by remember(page.id) { mutableFloatStateOf(page.brightness) }
    var contrast by remember(page.id) { mutableFloatStateOf(page.contrast) }
    var sharpness by remember(page.id) { mutableFloatStateOf(page.sharpness) }
    var compareMode by remember { mutableStateOf(false) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }

    val originalBmp = remember(page.originalPath) {
        DocumentImageProcessor.decodeSampledBitmap(page.originalPath, 1000, 1400)
    }
    val processedBmp = remember(page.processedPath) {
        BitmapFactory.decodeFile(page.processedPath)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Image Enhancement") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { compareMode = !compareMode },
                        modifier = Modifier.testTag("enhance_compare_toggle")
                    ) {
                        Icon(
                            Icons.Filled.Compare,
                            contentDescription = "Before/After comparison",
                            tint = if (compareMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = {
                            selectedFilter = EnhancementFilter.ORIGINAL
                            brightness = 0f
                            contrast = 1.0f
                            sharpness = 0f
                            scannerViewModel.resetPageToOriginal(context, index)
                        },
                        modifier = Modifier.testTag("enhance_undo_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Undo edits to original")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(14.dp)
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(EnhancementFilter.entries) { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = {
                                    selectedFilter = filter
                                    scannerViewModel.applyEnhancementToPage(
                                        context, index, filter, brightness, contrast, sharpness
                                    )
                                },
                                label = { Text(filter.label) },
                                modifier = Modifier.testTag("filter_chip_${filter.name}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bright", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(48.dp))
                        Slider(
                            value = brightness,
                            onValueChange = { brightness = it },
                            valueRange = -50f..50f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(22.dp))
                        Text("Contr", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(48.dp))
                        Slider(
                            value = contrast,
                            onValueChange = { contrast = it },
                            valueRange = 0.7f..1.8f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(22.dp))
                        Text("Sharp", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(48.dp))
                        Slider(
                            value = sharpness,
                            onValueChange = { sharpness = it },
                            valueRange = 0f..1.2f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                scannerViewModel.applyEnhancementToPage(
                                    context, index, selectedFilter, brightness, contrast, sharpness
                                )
                            },
                            enabled = !isProcessing,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Preview")
                        }
                        Button(
                            onClick = {
                                scannerViewModel.applyEnhancementToPage(
                                    context, index, selectedFilter, brightness, contrast, sharpness
                                )
                                onDone()
                            },
                            enabled = !isProcessing,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("enhance_done_button")
                        ) {
                            Text("Save Page")
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFF090E1A))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (compareMode && originalBmp != null && processedBmp != null) {
                Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("BEFORE (Original)", style = MaterialTheme.typography.labelSmall, color = Color.LightGray)
                        Text("AFTER (${selectedFilter.label})", style = MaterialTheme.typography.labelSmall, color = Color(0xFF22D3EE))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            bitmap = originalBmp.asImageBitmap(),
                            contentDescription = "Original before enhancement",
                            modifier = Modifier
                                .weight(splitFraction.coerceIn(0.2f, 0.8f))
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Fit
                        )
                        Image(
                            bitmap = processedBmp.asImageBitmap(),
                            contentDescription = "Enhanced preview",
                            modifier = Modifier
                                .weight((1f - splitFraction).coerceIn(0.2f, 0.8f))
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Slider(
                        value = splitFraction,
                        onValueChange = { splitFraction = it },
                        valueRange = 0.25f..0.75f
                    )
                }
            } else if (processedBmp != null) {
                Image(
                    bitmap = processedBmp.asImageBitmap(),
                    contentDescription = "Enhanced document page",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            }

            if (isProcessing) {
                Surface(shape = RoundedCornerShape(16.dp), color = Color.Black.copy(alpha = 0.7f)) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Applying filter...", color = Color.White)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiPagePreviewScreen(
    scannerViewModel: ScannerViewModel,
    folders: List<ScanFolder>,
    isSaving: Boolean,
    onBack: () -> Unit,
    onAddPageCamera: () -> Unit,
    onEditCrop: (Int) -> Unit,
    onEditEnhance: (Int) -> Unit,
    onSaveDocument: (title: String, folderId: String, runAutoOcr: Boolean) -> Unit
) {
    BackHandler { onBack() }

    val pages by scannerViewModel.pages.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf("Scan ${java.text.SimpleDateFormat("MMM d HH:mm", java.util.Locale.US).format(java.util.Date())}") }
    var selectedFolderId by remember { mutableStateOf("") }
    var runAutoOcr by remember { mutableStateOf(true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Multi-Page Preview (${pages.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onAddPageCamera,
                        modifier = Modifier.testTag("multipage_add_page")
                    ) {
                        Icon(Icons.Filled.AddAPhoto, contentDescription = "Add another page")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 4.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Document Title") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("multipage_title_input")
                    )
                    if (folders.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedFolderId.isEmpty(),
                                    onClick = { selectedFolderId = "" },
                                    label = { Text("Root Library") }
                                )
                            }
                            items(folders, key = { it.id }) { folder ->
                                FilterChip(
                                    selected = selectedFolderId == folder.id,
                                    onClick = { selectedFolderId = folder.id },
                                    label = { Text(folder.name) }
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Run Auto-OCR on save", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = runAutoOcr, onCheckedChange = { runAutoOcr = it })
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { onSaveDocument(title, selectedFolderId, runAutoOcr) },
                        enabled = pages.isNotEmpty() && !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("multipage_save_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Saving PDF & Syncing...")
                        } else {
                            Text("Save PDF (${pages.size} Pages)")
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (pages.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No pages in queue", style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(onClick = onAddPageCamera) { Text("Capture Page") }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { idx, draft ->
                    val bmp = remember(draft.processedPath) {
                        DocumentImageProcessor.decodeSampledBitmap(draft.processedPath, 500, 700)
                    }
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    modifier = Modifier
                                        .size(width = 76.dp, height = 104.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Page ${idx + 1}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Filter: ${draft.filter.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = { onEditCrop(idx) }) {
                                        Icon(Icons.Filled.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Crop")
                                    }
                                    TextButton(onClick = { onEditEnhance(idx) }) {
                                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Filter")
                                    }
                                }
                            }
                            Column {
                                IconButton(
                                    onClick = { scannerViewModel.movePage(idx, idx - 1) },
                                    enabled = idx > 0
                                ) {
                                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up")
                                }
                                IconButton(
                                    onClick = { scannerViewModel.movePage(idx, idx + 1) },
                                    enabled = idx < pages.lastIndex
                                ) {
                                    Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down")
                                }
                                IconButton(onClick = { scannerViewModel.deletePage(idx) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete page", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
