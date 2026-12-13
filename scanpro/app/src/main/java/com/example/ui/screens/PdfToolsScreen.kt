package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.DocumentImageProcessor
import com.example.model.DocType
import com.example.model.PdfToolType
import com.example.model.ScanDocument
import com.example.model.SharePermission
import com.example.model.UiState
import com.example.ui.components.formatFileSize
import com.example.ui.viewmodel.PdfToolOutcome
import com.example.ui.viewmodel.PdfToolkitViewModel
import com.example.ui.viewmodel.WorkspaceViewModel
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsScreen(
    documentsState: UiState<List<ScanDocument>>,
    initialTool: PdfToolType?,
    onClearInitialTool: () -> Unit,
    pdfToolkitViewModel: PdfToolkitViewModel,
    workspaceViewModel: WorkspaceViewModel,
    onOpenPdfEditor: (ScanDocument) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val outcome by pdfToolkitViewModel.outcome.collectAsStateWithLifecycle()

    val docs = (documentsState as? UiState.Success)?.data?.filter { !it.trashed } ?: emptyList()
    val pdfDocs = remember(docs) {
        docs.filter { it.localPdfPath.isNotBlank() && File(it.localPdfPath).exists() }
    }

    var selectedCategory by remember { mutableStateOf("All") }
    var activeTool by remember(initialTool) { mutableStateOf(initialTool) }

    val categories = listOf("All", "Convert", "Organize", "Edit", "Security", "Optimize", "Export")
    val filteredTools = remember(selectedCategory) {
        if (selectedCategory == "All") PdfToolType.entries
        else PdfToolType.entries.filter { it.category == selectedCategory }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Column {
                    Text("Complete PDF Toolkit")
                    Text(
                        "23 native PDF & document utilities",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(categories) { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat) }
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filteredTools, key = { it.name }) { tool ->
                PdfToolCard(
                    tool = tool,
                    onClick = {
                        pdfToolkitViewModel.resetOutcome()
                        activeTool = tool
                    }
                )
            }
        }
    }

    if (activeTool != null) {
        val tool = activeTool!!
        ModalBottomSheet(
            onDismissRequest = {
                activeTool = null
                onClearInitialTool()
                pdfToolkitViewModel.resetOutcome()
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            PdfToolWorkspaceSheet(
                tool = tool,
                pdfDocs = pdfDocs,
                outcome = outcome,
                pdfToolkitViewModel = pdfToolkitViewModel,
                workspaceViewModel = workspaceViewModel,
                onOpenPdfEditor = { doc ->
                    activeTool = null
                    onClearInitialTool()
                    onOpenPdfEditor(doc)
                },
                onClose = {
                    activeTool = null
                    onClearInitialTool()
                    pdfToolkitViewModel.resetOutcome()
                }
            )
        }
    }
}

@Composable
private fun PdfToolCard(
    tool: PdfToolType,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pdf_tool_${tool.name}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = toolIcon(tool),
                        contentDescription = tool.title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = tool.category,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PdfToolWorkspaceSheet(
    tool: PdfToolType,
    pdfDocs: List<ScanDocument>,
    outcome: PdfToolOutcome,
    pdfToolkitViewModel: PdfToolkitViewModel,
    workspaceViewModel: WorkspaceViewModel,
    onOpenPdfEditor: (ScanDocument) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var selectedDoc by remember { mutableStateOf(pdfDocs.firstOrNull()) }
    var externalPdfPath by remember { mutableStateOf<String?>(null) }
    var externalPdfTitle by remember { mutableStateOf("External PDF") }
    val selectedMergePaths = remember { mutableStateListOf<String>() }
    val pickedImagePaths = remember { mutableStateListOf<String>() }

    var startPage by remember { mutableStateOf("1") }
    var endPage by remember { mutableStateOf("1") }
    var qualityPercent by remember { mutableFloatStateOf(70f) }
    var rotateDegrees by remember { mutableIntStateOf(90) }
    var pageIndicesInput by remember { mutableStateOf("1") }
    var reorderInput by remember { mutableStateOf("1") }
    var passwordInput by remember { mutableStateOf("") }
    var watermarkInput by remember { mutableStateOf("CONFIDENTIAL") }
    var outputTitle by remember { mutableStateOf("${tool.title} Output") }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val paths = uris.mapNotNull { DocumentImageProcessor.copyUriToLocalImage(context, it)?.absolutePath }
                pickedImagePaths.addAll(paths)
            }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Picked PDF"
                val file = pdfToolkitViewModel.pdfEngine.importPdfFromUri(uri, name)
                if (file != null) {
                    externalPdfPath = file.absolutePath
                    externalPdfTitle = name
                    if (tool == PdfToolType.MERGE_PDFS) {
                        selectedMergePaths.add(file.absolutePath)
                    }
                }
            }
        }
    }

    val activePdfPath = externalPdfPath ?: selectedDoc?.localPdfPath
    val activePdfName = if (externalPdfPath != null) externalPdfTitle else (selectedDoc?.title ?: "Document")

    val isVisualStudioTool = tool in setOf(
        PdfToolType.ANNOTATE_PDF,
        PdfToolType.HIGHLIGHT_PDF,
        PdfToolType.DRAW_PDF,
        PdfToolType.ADD_TEXT_PDF,
        PdfToolType.INSERT_IMAGE_PDF,
        PdfToolType.DIGITAL_SIGNATURE
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(tool.title, style = MaterialTheme.typography.headlineSmall)
            Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Source Selector
        if (tool == PdfToolType.IMAGE_TO_PDF) {
            item {
                OutlinedButton(
                    onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().testTag("tool_pick_images")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Select Images (${pickedImagePaths.size} chosen)")
                }
            }
        } else if (tool == PdfToolType.MERGE_PDFS) {
            item {
                Text("Select 2 or more PDFs to merge:", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                pdfDocs.forEach { doc ->
                    val checked = doc.localPdfPath in selectedMergePaths
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selectedMergePaths.remove(doc.localPdfPath)
                                else selectedMergePaths.add(doc.localPdfPath)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = {
                            if (it) selectedMergePaths.add(doc.localPdfPath)
                            else selectedMergePaths.remove(doc.localPdfPath)
                        })
                        Text("${doc.title} (${doc.pageCount} pg)", modifier = Modifier.weight(1f))
                    }
                }
                OutlinedButton(
                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ Pick Additional Device PDF (${selectedMergePaths.size} selected)")
                }
            }
        } else {
            item {
                Text("Source PDF Document:", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                if (pdfDocs.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(pdfDocs, key = { it.id }) { doc ->
                            FilterChip(
                                selected = externalPdfPath == null && selectedDoc?.id == doc.id,
                                onClick = {
                                    externalPdfPath = null
                                    selectedDoc = doc
                                },
                                label = { Text("${doc.title} (${doc.pageCount}p)") }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                OutlinedButton(
                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (externalPdfPath != null) "Using: $externalPdfTitle" else "Pick PDF from Device")
                }
            }
        }

        // Tool-specific controls
        when (tool) {
            PdfToolType.SPLIT_PDF -> item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = startPage,
                        onValueChange = { if (it.all(Char::isDigit)) startPage = it },
                        label = { Text("Start Page") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endPage,
                        onValueChange = { if (it.all(Char::isDigit)) endPage = it },
                        label = { Text("End Page") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            PdfToolType.COMPRESS_PDF -> item {
                Column {
                    Text("JPEG Compression Quality: ${qualityPercent.roundToInt()}%", style = MaterialTheme.typography.titleSmall)
                    Slider(value = qualityPercent, onValueChange = { qualityPercent = it }, valueRange = 25f..95f)
                }
            }

            PdfToolType.ROTATE_PAGES -> item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(90, 180, 270).forEach { deg ->
                            FilterChip(
                                selected = rotateDegrees == deg,
                                onClick = { rotateDegrees = deg },
                                label = { Text("${deg}°") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = pageIndicesInput,
                        onValueChange = { pageIndicesInput = it },
                        label = { Text("Pages (e.g. 1,3 or leave blank for all)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            PdfToolType.DELETE_PAGES -> item {
                OutlinedTextField(
                    value = pageIndicesInput,
                    onValueChange = { pageIndicesInput = it },
                    label = { Text("Pages to delete (1-based, e.g. 2,4)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            PdfToolType.REORDER_PAGES -> item {
                OutlinedTextField(
                    value = reorderInput,
                    onValueChange = { reorderInput = it },
                    label = { Text("New page order (1-based, e.g. 2,1,3)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            PdfToolType.ADD_PAGES -> item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Pick Images to Insert (${pickedImagePaths.size} selected)")
                    }
                    OutlinedTextField(
                        value = pageIndicesInput,
                        onValueChange = { if (it.all(Char::isDigit)) pageIndicesInput = it },
                        label = { Text("Insert before page # (1-based)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            PdfToolType.PROTECT_PDF, PdfToolType.UNLOCK_PDF -> item {
                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = { passwordInput = it },
                    label = { Text(if (tool == PdfToolType.PROTECT_PDF) "New PDF Password (min 4 chars)" else "Current PDF Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            PdfToolType.WATERMARK_PDF -> item {
                OutlinedTextField(
                    value = watermarkInput,
                    onValueChange = { watermarkInput = it },
                    label = { Text("Watermark Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            else -> {}
        }

        if (!isVisualStudioTool && tool != PdfToolType.PRINT_PDF && tool != PdfToolType.SHARE_PDF) {
            item {
                OutlinedTextField(
                    value = outputTitle,
                    onValueChange = { outputTitle = it },
                    label = { Text("Output Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Primary Execute Action
        item {
            Button(
                onClick = {
                    if (isVisualStudioTool) {
                        val target = selectedDoc
                        if (target != null) {
                            onOpenPdfEditor(target)
                        } else {
                            workspaceViewModel.postMessage("Import or scan a PDF first to open the PDF Studio Editor.")
                        }
                        return@Button
                    }

                    if (tool == PdfToolType.PRINT_PDF) {
                        if (activePdfPath != null) {
                            pdfToolkitViewModel.printPdf(context, File(activePdfPath), activePdfName)
                        } else {
                            workspaceViewModel.postMessage("Select a PDF to print.")
                        }
                        return@Button
                    }

                    if (tool == PdfToolType.SHARE_PDF) {
                        if (activePdfPath != null) {
                            pdfToolkitViewModel.shareFile(context, File(activePdfPath), "application/pdf")
                            selectedDoc?.let { workspaceViewModel.updateShareLink(it, SharePermission.VIEW, true) }
                        } else {
                            workspaceViewModel.postMessage("Select a PDF to share.")
                        }
                        return@Button
                    }

                    pdfToolkitViewModel.runTool {
                        val engine = pdfToolkitViewModel.pdfEngine
                        when (tool) {
                            PdfToolType.IMAGE_TO_PDF -> {
                                require(pickedImagePaths.isNotEmpty()) { "Select at least 1 image first." }
                                val f = engine.imagesToPdf(pickedImagePaths.toList(), outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Created PDF (${formatFileSize(f.length())})")
                            }
                            PdfToolType.PDF_TO_IMAGES -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val files = engine.pdfToImages(path)
                                PdfToolOutcome.ImagesExported(files, "Exported ${files.size} page image(s)")
                            }
                            PdfToolType.PDF_TO_WORD -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val docx = engine.pdfToWord(path, outputTitle, pdfToolkitViewModel.ocrEngine)
                                PdfToolOutcome.DocxExported(docx, outputTitle)
                            }
                            PdfToolType.PDF_TO_TEXT -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val txt = engine.pdfToText(path)
                                PdfToolOutcome.TextExtracted(txt.ifBlank { "No embedded text found (try OCR on scanned pages)." }, activePdfName)
                            }
                            PdfToolType.MERGE_PDFS -> {
                                val f = engine.mergePdfs(selectedMergePaths.toList(), outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Merged ${selectedMergePaths.size} PDFs (${formatFileSize(f.length())})")
                            }
                            PdfToolType.SPLIT_PDF -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val s = startPage.toIntOrNull() ?: 1
                                val e = endPage.toIntOrNull() ?: s
                                val f = engine.splitPdf(path, s, e, outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Extracted pages $s–$e")
                            }
                            PdfToolType.COMPRESS_PDF -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val f = engine.compressPdf(path, qualityPercent.roundToInt(), outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Compressed size: ${formatFileSize(f.length())}")
                            }
                            PdfToolType.ROTATE_PAGES -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val set = parseOneBasedIndices(pageIndicesInput)
                                val f = engine.rotatePdfPages(path, rotateDegrees, set, outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Rotated pages by ${rotateDegrees}°")
                            }
                            PdfToolType.DELETE_PAGES -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val set = parseOneBasedIndices(pageIndicesInput)
                                require(set.isNotEmpty()) { "Enter at least one page number to delete." }
                                val f = engine.deletePdfPages(path, set, outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Removed ${set.size} page(s)")
                            }
                            PdfToolType.REORDER_PAGES -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val order = reorderInput.split(",").mapNotNull { it.trim().toIntOrNull()?.minus(1) }
                                require(order.isNotEmpty()) { "Enter comma-separated page numbers (e.g. 2,1)." }
                                val f = engine.reorderPdfPages(path, order, outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Reordered ${order.size} page(s)")
                            }
                            PdfToolType.ADD_PAGES -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                require(pickedImagePaths.isNotEmpty()) { "Select images to add." }
                                val insertIdx = (pageIndicesInput.toIntOrNull() ?: 1) - 1
                                val f = engine.addImagesToPdf(path, pickedImagePaths.toList(), insertIdx, outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Added ${pickedImagePaths.size} page(s)")
                            }
                            PdfToolType.PROTECT_PDF -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val f = engine.protectPdfWithPassword(path, passwordInput, outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Encrypted PDF with 128-bit protection")
                            }
                            PdfToolType.UNLOCK_PDF -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val f = engine.removePasswordFromPdf(path, passwordInput, outputTitle)
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Password protection removed")
                            }
                            PdfToolType.WATERMARK_PDF -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val f = engine.applyEditsToPdf(
                                    pdfPath = path,
                                    targetPageIndex = 0,
                                    watermarkText = watermarkInput,
                                    title = outputTitle
                                )
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Watermark applied to all pages")
                            }
                            PdfToolType.PAGE_NUMBERS_PDF -> {
                                val path = activePdfPath ?: error("Select a PDF first.")
                                val f = engine.applyEditsToPdf(
                                    pdfPath = path,
                                    targetPageIndex = 0,
                                    addPageNumbers = true,
                                    title = outputTitle
                                )
                                PdfToolOutcome.PdfCreated(f, outputTitle, "Added page numbers to all pages")
                            }
                            else -> PdfToolOutcome.Idle
                        }
                    }
                },
                enabled = outcome !is PdfToolOutcome.Running,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("pdf_tool_execute_btn")
            ) {
                if (outcome is PdfToolOutcome.Running) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Processing PDF...")
                } else {
                    Text(
                        when {
                            isVisualStudioTool -> "Open Interactive PDF Studio"
                            tool == PdfToolType.PRINT_PDF -> "Send to Android Print"
                            tool == PdfToolType.SHARE_PDF -> "Share PDF & Enable Cloud Link"
                            else -> "Run ${tool.title}"
                        }
                    )
                }
            }
        }

        // Result Display
        when (val res = outcome) {
            is PdfToolOutcome.PdfCreated -> item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(res.summary, style = MaterialTheme.typography.titleSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    workspaceViewModel.registerGeneratedPdfDocument(
                                        title = res.title,
                                        pdfFile = res.file,
                                        docType = DocType.PDF,
                                        actionLabel = tool.title
                                    )
                                    onClose()
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Save to Library") }
                            OutlinedButton(
                                onClick = { pdfToolkitViewModel.shareFile(context, res.file, "application/pdf") },
                                modifier = Modifier.weight(1f)
                            ) { Text("Share") }
                        }
                    }
                }
            }

            is PdfToolOutcome.ImagesExported -> item {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(res.summary, style = MaterialTheme.typography.titleSmall)
                        res.files.firstOrNull()?.let { first ->
                            Button(onClick = { pdfToolkitViewModel.shareFile(context, first, "image/jpeg") }) {
                                Text("Share First Page Image")
                            }
                        }
                    }
                }
            }

            is PdfToolOutcome.DocxExported -> item {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Word document ready: ${res.file.name}", style = MaterialTheme.typography.titleSmall)
                        Button(onClick = {
                            pdfToolkitViewModel.shareFile(
                                context,
                                res.file,
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                            )
                        }) {
                            Text("Share / Open .docx")
                        }
                    }
                }
            }

            is PdfToolOutcome.TextExtracted -> item {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Extracted Text", style = MaterialTheme.typography.titleSmall)
                            IconButton(onClick = { clipboard.setText(AnnotatedString(res.text)) }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy text")
                            }
                        }
                        Text(res.text.take(1500), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            is PdfToolOutcome.Error -> item {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer) {
                    Text(
                        text = res.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            else -> {}
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

private fun parseOneBasedIndices(raw: String): Set<Int> {
    if (raw.isBlank()) return emptySet()
    return raw.split(",").mapNotNull { it.trim().toIntOrNull()?.minus(1) }.filter { it >= 0 }.toSet()
}

private fun toolIcon(tool: PdfToolType): ImageVector = when (tool) {
    PdfToolType.IMAGE_TO_PDF -> Icons.Filled.PictureAsPdf
    PdfToolType.PDF_TO_IMAGES -> Icons.Filled.Image
    PdfToolType.PDF_TO_WORD -> Icons.Filled.Description
    PdfToolType.PDF_TO_TEXT -> Icons.Filled.TextFields
    PdfToolType.MERGE_PDFS -> Icons.Filled.MergeType
    PdfToolType.SPLIT_PDF -> Icons.Filled.CallSplit
    PdfToolType.COMPRESS_PDF -> Icons.Filled.Compress
    PdfToolType.ROTATE_PAGES -> Icons.AutoMirrored.Filled.RotateRight
    PdfToolType.DELETE_PAGES -> Icons.Filled.DeleteSweep
    PdfToolType.REORDER_PAGES -> Icons.Filled.SwapVert
    PdfToolType.ADD_PAGES -> Icons.Filled.PostAdd
    PdfToolType.PROTECT_PDF -> Icons.Filled.Lock
    PdfToolType.UNLOCK_PDF -> Icons.Filled.LockOpen
    PdfToolType.ANNOTATE_PDF -> Icons.Filled.NoteAdd
    PdfToolType.HIGHLIGHT_PDF -> Icons.Filled.Highlight
    PdfToolType.DRAW_PDF -> Icons.Filled.Draw
    PdfToolType.ADD_TEXT_PDF -> Icons.Filled.TextFields
    PdfToolType.INSERT_IMAGE_PDF -> Icons.Filled.AddPhotoAlternate
    PdfToolType.WATERMARK_PDF -> Icons.Filled.BrandingWatermark
    PdfToolType.PAGE_NUMBERS_PDF -> Icons.Filled.FormatListNumbered
    PdfToolType.DIGITAL_SIGNATURE -> Icons.Filled.Edit
    PdfToolType.PRINT_PDF -> Icons.Filled.Print
    PdfToolType.SHARE_PDF -> Icons.Filled.Share
}
