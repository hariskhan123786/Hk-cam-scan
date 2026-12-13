package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.engine.DocumentImageProcessor
import com.example.engine.OcrEngine
import com.example.engine.OcrLanguageMode
import com.example.engine.PdfHighlightBox
import com.example.engine.PdfStroke
import com.example.engine.PdfTextOverlay
import com.example.engine.PdfToolkitEngine
import com.example.model.NormalizedPoint
import com.example.model.ScanDocument
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.WorkspaceViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrResultsScreen(
    doc: ScanDocument,
    workspaceViewModel: WorkspaceViewModel,
    aiViewModel: AiAssistantViewModel,
    ocrEngine: OcrEngine,
    pdfEngine: PdfToolkitEngine,
    onBack: () -> Unit,
    onOpenAi: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var selectedMode by remember { mutableStateOf(OcrLanguageMode.AUTO_ENGLISH) }
    var textValue by remember(doc.id, doc.ocrText) { mutableStateOf(doc.ocrText) }
    var detectedLang by remember(doc.id, doc.detectedLanguage) { mutableStateOf(doc.detectedLanguage) }
    var searchQuery by remember { mutableStateOf("") }
    var targetTranslateLang by remember { mutableStateOf("Urdu") }
    var isRunning by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val matchCount = remember(textValue, searchQuery) {
        if (searchQuery.isBlank()) 0
        else Regex(Regex.escape(searchQuery), RegexOption.IGNORE_CASE).findAll(textValue).count()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("OCR Text Studio") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(textValue))
                            statusText = "Copied recognized text to clipboard"
                        },
                        modifier = Modifier.testTag("ocr_copy_button")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy text")
                    }
                    IconButton(
                        onClick = {
                            workspaceViewModel.updateOcrText(doc.id, textValue)
                            statusText = "Saved edits to cloud"
                        },
                        modifier = Modifier.testTag("ocr_save_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save edited OCR text")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Select OCR Engine & Script", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(OcrLanguageMode.entries) { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                isRunning = true
                                statusText = "Extracting text..."
                                val res = workspaceViewModel.runOcrAndPersist(doc, selectedMode)
                                res.onSuccess { ocr ->
                                    textValue = ocr.text
                                    detectedLang = ocr.detectedLanguage
                                    statusText = "Extracted ${ocr.text.length} chars (${ocr.engineUsed})"
                                }.onFailure { err ->
                                    statusText = "OCR failed: ${err.message}"
                                }
                                isRunning = false
                            }
                        },
                        enabled = !isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_run_button")
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(if (textValue.isBlank()) "Extract Text" else "Re-Run OCR")
                    }

                    OutlinedButton(onClick = onOpenAi) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("AI Studio")
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = "Language: $detectedLang",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    statusText?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search recognized text") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            Text("$matchCount found", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(end = 8.dp))
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                OutlinedTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    label = { Text("Extracted Text (Editable)") },
                    minLines = 10,
                    maxLines = 20,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ocr_editor_field")
                )
            }

            // Translate Bar
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("AI Translation", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("English", "Urdu", "Arabic", "Hindi", "Spanish", "French")) { lang ->
                                FilterChip(
                                    selected = targetTranslateLang == lang,
                                    onClick = { targetTranslateLang = lang },
                                    label = { Text(lang) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (textValue.isBlank()) return@Button
                                scope.launch {
                                    isRunning = true
                                    statusText = "Translating to $targetTranslateLang..."
                                    val res = aiViewModel.translateTextDirectly(textValue, targetTranslateLang)
                                    res.onSuccess { translated ->
                                        textValue = translated
                                        detectedLang = targetTranslateLang
                                        statusText = "Translated to $targetTranslateLang"
                                    }.onFailure { err ->
                                        statusText = "Translation failed: ${err.message}"
                                    }
                                    isRunning = false
                                }
                            },
                            enabled = !isRunning && textValue.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Translate, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Translate to $targetTranslateLang")
                        }
                    }
                }
            }

            // Export TXT & DOCX
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val f = ocrEngine.exportToTxt(doc.title, textValue)
                                pdfEngine.shareFile(context, f, "text/plain", "Export TXT")
                            }
                        },
                        enabled = textValue.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_export_txt")
                    ) {
                        Icon(Icons.Filled.Description, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export TXT")
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val f = ocrEngine.exportToDocx(doc.title, textValue)
                                pdfEngine.shareFile(
                                    context,
                                    f,
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "Export DOCX"
                                )
                            }
                        },
                        enabled = textValue.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ocr_export_docx")
                    ) {
                        Icon(Icons.Filled.Description, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export DOCX")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    doc: ScanDocument,
    pdfEngine: PdfToolkitEngine,
    onBack: () -> Unit,
    onEditPdf: () -> Unit,
    onOpenOcr: () -> Unit,
    onOpenAi: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var pageCount by remember { mutableIntStateOf(doc.pageCount.toInt().coerceAtLeast(1)) }
    var currentPage by remember { mutableIntStateOf(0) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(doc.localPdfPath, currentPage) {
        isLoading = true
        if (doc.localPdfPath.isNotBlank() && File(doc.localPdfPath).exists()) {
            val total = pdfEngine.getPdfPageCount(doc.localPdfPath)
            if (total > 0) pageCount = total
            pageBitmap = pdfEngine.renderPdfPage(doc.localPdfPath, currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)), 1150)
        } else if (doc.localPagePaths.isNotEmpty()) {
            pageCount = doc.localPagePaths.size
            val path = doc.localPagePaths.getOrNull(currentPage)
            pageBitmap = path?.let { DocumentImageProcessor.decodeSampledBitmap(it, 1150, 1600) }
        }
        isLoading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(doc.title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { zoomScale = (zoomScale - 0.25f).coerceAtLeast(1f) }) {
                        Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                    }
                    IconButton(onClick = { zoomScale = (zoomScale + 0.25f).coerceAtMost(2.5f) }) {
                        Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                    }
                    IconButton(onClick = {
                        if (doc.localPdfPath.isNotBlank()) {
                            pdfEngine.printPdf(context, doc.localPdfPath, doc.title)
                        }
                    }, modifier = Modifier.testTag("pdf_viewer_print")) {
                        Icon(Icons.Filled.Print, contentDescription = "Print PDF")
                    }
                    IconButton(onClick = {
                        val file = File(doc.localPdfPath)
                        if (file.exists()) {
                            pdfEngine.shareFile(context, file, "application/pdf", "Share PDF")
                        }
                    }, modifier = Modifier.testTag("pdf_viewer_share")) {
                        Icon(Icons.Filled.Share, contentDescription = "Share PDF")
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
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { if (currentPage > 0) currentPage-- },
                            enabled = currentPage > 0
                        ) { Text("Prev") }
                        Text("Page ${currentPage + 1} of $pageCount", style = MaterialTheme.typography.titleSmall)
                        OutlinedButton(
                            onClick = { if (currentPage < pageCount - 1) currentPage++ },
                            enabled = currentPage < pageCount - 1
                        ) { Text("Next") }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onEditPdf,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_viewer_edit_btn")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit")
                        }
                        OutlinedButton(
                            onClick = onOpenOcr,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_viewer_ocr_btn")
                        ) {
                            Icon(Icons.Filled.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("OCR")
                        }
                        OutlinedButton(
                            onClick = onOpenAi,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pdf_viewer_ai_btn")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Ask AI")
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
            if (isLoading) {
                CircularProgressIndicator()
            } else if (pageBitmap != null) {
                Image(
                    bitmap = pageBitmap!!.asImageBitmap(),
                    contentDescription = "PDF page ${currentPage + 1}",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale),
                    contentScale = ContentScale.Fit
                )
            } else {
                Text(
                    "Local PDF file not cached on this device.\nOCR Text Preview:\n\n${doc.ocrText.take(600)}",
                    color = Color.LightGray,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

private enum class PdfEditorTool(val label: String) {
    DRAW("Draw"),
    HIGHLIGHT("Highlight"),
    TEXT("Add Text"),
    ANNOTATE("Note"),
    IMAGE("Insert Image"),
    SIGNATURE("Sign"),
    WATERMARK("Watermark"),
    PAGE_NUMBERS("Page #")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfEditorScreen(
    doc: ScanDocument,
    pdfEngine: PdfToolkitEngine,
    workspaceViewModel: WorkspaceViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentPage by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var activeTool by remember { mutableStateOf(PdfEditorTool.DRAW) }

    val strokes = remember { mutableStateListOf<PdfStroke>() }
    var activePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    val highlights = remember { mutableStateListOf<PdfHighlightBox>() }
    val textOverlays = remember { mutableStateListOf<PdfTextOverlay>() }
    val insertedImages = remember { mutableStateListOf<Pair<String, NormalizedPoint>>() }

    var watermarkText by remember { mutableStateOf("") }
    var addPageNumbers by remember { mutableStateOf(false) }
    var signatureBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showTextDialog by remember { mutableStateOf(false) }
    var showWatermarkDialog by remember { mutableStateOf(false) }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var pendingTapPos by remember { mutableStateOf(NormalizedPoint(0.5f, 0.5f)) }
    var isSaving by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val file = DocumentImageProcessor.copyUriToLocalImage(context, uri)
                if (file != null) {
                    insertedImages += (file.absolutePath to pendingTapPos)
                }
            }
        }
    }

    LaunchedEffect(doc.localPdfPath, currentPage) {
        if (doc.localPdfPath.isNotBlank()) {
            pageBitmap = pdfEngine.renderPdfPage(doc.localPdfPath, currentPage, 1080)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PDF Studio Editor") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            if (doc.localPdfPath.isBlank()) return@Button
                            scope.launch {
                                isSaving = true
                                val updatedPdf = pdfEngine.applyEditsToPdf(
                                    pdfPath = doc.localPdfPath,
                                    targetPageIndex = currentPage,
                                    strokes = strokes.toList(),
                                    highlights = highlights.toList(),
                                    textOverlays = textOverlays.toList(),
                                    insertedImages = insertedImages.toList(),
                                    signatureBitmap = signatureBitmap,
                                    watermarkText = watermarkText,
                                    addPageNumbers = addPageNumbers,
                                    title = doc.title
                                )
                                workspaceViewModel.updateExistingPdfPath(doc, updatedPdf, "Edited PDF")
                                isSaving = false
                                onBack()
                            }
                        },
                        enabled = !isSaving && doc.localPdfPath.isNotBlank(),
                        modifier = Modifier.testTag("pdf_editor_save_btn")
                    ) {
                        if (isSaving) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("Save PDF")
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
                        .padding(12.dp)
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PdfEditorTool.entries) { tool ->
                            FilterChip(
                                selected = activeTool == tool,
                                onClick = {
                                    activeTool = tool
                                    when (tool) {
                                        PdfEditorTool.WATERMARK -> showWatermarkDialog = true
                                        PdfEditorTool.SIGNATURE -> showSignatureDialog = true
                                        PdfEditorTool.PAGE_NUMBERS -> addPageNumbers = !addPageNumbers
                                        else -> {}
                                    }
                                },
                                leadingIcon = {
                                    val icon = when (tool) {
                                        PdfEditorTool.DRAW -> Icons.Filled.Draw
                                        PdfEditorTool.HIGHLIGHT -> Icons.Filled.Highlight
                                        PdfEditorTool.TEXT -> Icons.Filled.TextFields
                                        PdfEditorTool.ANNOTATE -> Icons.Filled.NoteAdd
                                        PdfEditorTool.IMAGE -> Icons.Filled.AddPhotoAlternate
                                        PdfEditorTool.SIGNATURE -> Icons.Filled.Edit
                                        PdfEditorTool.WATERMARK -> Icons.Filled.BrandingWatermark
                                        PdfEditorTool.PAGE_NUMBERS -> Icons.Filled.FormatListNumbered
                                    }
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = {
                                    Text(
                                        if (tool == PdfEditorTool.PAGE_NUMBERS && addPageNumbers) "Page # ON"
                                        else tool.label
                                    )
                                }
                            )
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
            if (pageBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(activeTool) {
                            detectTapGestures { offset ->
                                val pos = NormalizedPoint(
                                    (offset.x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f),
                                    (offset.y / size.height.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                                )
                                when (activeTool) {
                                    PdfEditorTool.TEXT, PdfEditorTool.ANNOTATE -> {
                                        pendingTapPos = pos
                                        showTextDialog = true
                                    }
                                    PdfEditorTool.HIGHLIGHT -> {
                                        highlights += PdfHighlightBox(
                                            left = (pos.x - 0.18f).coerceAtLeast(0.04f),
                                            top = (pos.y - 0.02f).coerceAtLeast(0.04f),
                                            right = (pos.x + 0.18f).coerceAtMost(0.96f),
                                            bottom = (pos.y + 0.02f).coerceAtMost(0.96f),
                                            colorInt = android.graphics.Color.YELLOW
                                        )
                                    }
                                    PdfEditorTool.IMAGE -> {
                                        pendingTapPos = pos
                                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                    else -> {}
                                }
                            }
                        }
                        .pointerInput(activeTool) {
                            if (activeTool == PdfEditorTool.DRAW) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activePoints = listOf(
                                            NormalizedPoint(start.x / size.width, start.y / size.height)
                                        )
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = NormalizedPoint(
                                            (change.position.x / size.width).coerceIn(0f, 1f),
                                            (change.position.y / size.height).coerceIn(0f, 1f)
                                        )
                                        activePoints = activePoints + pt
                                    },
                                    onDragEnd = {
                                        if (activePoints.size >= 2) {
                                            strokes += PdfStroke(activePoints, android.graphics.Color.CYAN, 3f)
                                        }
                                        activePoints = emptyList()
                                    }
                                )
                            }
                        }
                ) {
                    Image(
                        bitmap = pageBitmap!!.asImageBitmap(),
                        contentDescription = "Editable PDF page",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        highlights.forEach { box ->
                            drawRect(
                                color = Color.Yellow.copy(alpha = 0.38f),
                                topLeft = Offset(box.left * w, box.top * h),
                                size = Size((box.right - box.left) * w, (box.bottom - box.top) * h)
                            )
                        }
                        (strokes + listOfNotNull(
                            if (activePoints.size >= 2) PdfStroke(activePoints, android.graphics.Color.CYAN, 3f) else null
                        )).forEach { stroke ->
                            val path = Path().apply {
                                val f = stroke.points.first()
                                moveTo(f.x * w, f.y * h)
                                stroke.points.drop(1).forEach { lineTo(it.x * w, it.y * h) }
                            }
                            drawPath(path, color = Color(0xFF06B6D4), style = Stroke(width = 6f))
                        }
                        textOverlays.forEach { overlay ->
                            drawCircle(
                                color = if (overlay.isAnnotation) Color(0xFFF59E0B) else Color(0xFF10B981),
                                radius = 12f,
                                center = Offset(overlay.x * w, overlay.y * h)
                            )
                        }
                        if (signatureBitmap != null) {
                            drawCircle(
                                color = Color(0xFF10B981),
                                radius = 16f,
                                center = Offset(0.72f * w, 0.85f * h)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTextDialog) {
        var input by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text(if (activeTool == PdfEditorTool.ANNOTATE) "Add Callout Note" else "Add Text Overlay") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Text content") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (input.isNotBlank()) {
                        textOverlays += PdfTextOverlay(
                            text = input.trim(),
                            x = pendingTapPos.x,
                            y = pendingTapPos.y,
                            isAnnotation = activeTool == PdfEditorTool.ANNOTATE
                        )
                    }
                    showTextDialog = false
                }) { Text("Place") }
            },
            dismissButton = { TextButton(onClick = { showTextDialog = false }) { Text("Cancel") } }
        )
    }

    if (showWatermarkDialog) {
        var input by remember { mutableStateOf(watermarkText) }
        AlertDialog(
            onDismissRequest = { showWatermarkDialog = false },
            title = { Text("Watermark All Pages") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Watermark text (e.g. CONFIDENTIAL)") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    watermarkText = input.trim()
                    showWatermarkDialog = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { showWatermarkDialog = false }) { Text("Cancel") } }
        )
    }

    if (showSignatureDialog) {
        SignaturePadDialog(
            onDismiss = { showSignatureDialog = false },
            onSaveSignature = { bmp ->
                signatureBitmap = bmp
                showSignatureDialog = false
            }
        )
    }
}

@Composable
fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSaveSignature: (Bitmap) -> Unit
) {
    val sigStrokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasWidth by remember { mutableFloatStateOf(600f) }
    var canvasHeight by remember { mutableFloatStateOf(260f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw Digital Signature") },
        text = {
            Column {
                Text("Sign inside the pad below:", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    canvasWidth = size.width.toFloat()
                                    canvasHeight = size.height.toFloat()
                                    currentStroke = listOf(start)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke = currentStroke + change.position
                                },
                                onDragEnd = {
                                    if (currentStroke.size >= 2) sigStrokes += currentStroke
                                    currentStroke = emptyList()
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        (sigStrokes + listOf(currentStroke)).forEach { pts ->
                            if (pts.size >= 2) {
                                val p = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(p, color = Color(0xFF0F172A), style = Stroke(width = 6f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val bmp = Bitmap.createBitmap(420, 180, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.parseColor("#0F172A")
                    style = Paint.Style.STROKE
                    strokeWidth = 6f
                }
                val sx = 420f / canvasWidth.coerceAtLeast(1f)
                val sy = 180f / canvasHeight.coerceAtLeast(1f)
                sigStrokes.forEach { pts ->
                    if (pts.size >= 2) {
                        val path = AndroidPath().apply {
                            moveTo(pts.first().x * sx, pts.first().y * sy)
                            pts.drop(1).forEach { lineTo(it.x * sx, it.y * sy) }
                        }
                        canvas.drawPath(path, paint)
                    }
                }
                onSaveSignature(bmp)
            }) { Text("Apply Signature") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
