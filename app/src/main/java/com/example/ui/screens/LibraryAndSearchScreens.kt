package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.PdfToolkitEngine
import com.example.model.LibraryViewMode
import com.example.model.ScanDocument
import com.example.model.ScanFolder
import com.example.model.SharePermission
import com.example.model.SortOption
import com.example.model.UiState
import com.example.ui.components.DocumentListCard
import com.example.ui.components.DocumentThumbnail
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatTimestamp
import com.example.ui.components.parseColorHex
import com.example.ui.viewmodel.WorkspaceViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentLibraryScreen(
    documentsState: UiState<List<ScanDocument>>,
    foldersState: UiState<List<ScanFolder>>,
    workspaceViewModel: WorkspaceViewModel,
    pdfEngine: PdfToolkitEngine,
    onScanClick: () -> Unit,
    onOpenDocument: (ScanDocument) -> Unit,
    onOpenOcr: (ScanDocument) -> Unit,
    onOpenAi: (ScanDocument) -> Unit,
    onOpenFolders: () -> Unit,
    onOpenSearch: () -> Unit
) {
    val allDocs = (documentsState as? UiState.Success)?.data ?: emptyList()
    val folders = (foldersState as? UiState.Success)?.data ?: emptyList()

    var selectedTab by remember { mutableIntStateOf(0) } // 0=All, 1=Favorites, 2=Trash
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var viewMode by remember { mutableStateOf(LibraryViewMode.LIST) }
    var sortOption by remember { mutableStateOf(SortOption.DATE_DESC) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    var activeActionDoc by remember { mutableStateOf<ScanDocument?>(null) }

    val filteredDocs = remember(allDocs, selectedTab, selectedFolderId, sortOption) {
        val base = when (selectedTab) {
            0 -> allDocs.filter { !it.trashed }
            1 -> allDocs.filter { !it.trashed && it.favorite }
            else -> allDocs.filter { it.trashed }
        }.let { list ->
            if (selectedFolderId != null && selectedTab != 2) {
                list.filter { it.folderId == selectedFolderId }
            } else list
        }
        when (sortOption) {
            SortOption.DATE_DESC -> base.sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
            SortOption.NAME_ASC -> base.sortedBy { it.title.lowercase() }
            SortOption.SIZE_DESC -> base.sortedByDescending { it.fileSizeBytes }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Document Library") },
                actions = {
                    IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("lib_search_btn")) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                    IconButton(onClick = onOpenFolders, modifier = Modifier.testTag("lib_folders_btn")) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "Manage folders")
                    }
                    IconButton(onClick = {
                        viewMode = if (viewMode == LibraryViewMode.LIST) LibraryViewMode.GRID else LibraryViewMode.LIST
                    }, modifier = Modifier.testTag("lib_view_toggle")) {
                        Icon(
                            if (viewMode == LibraryViewMode.LIST) Icons.Filled.GridView else Icons.AutoMirrored.Filled.ViewList,
                            contentDescription = "Toggle grid or list layout"
                        )
                    }
                    Box {
                        IconButton(onClick = { sortMenuExpanded = true }, modifier = Modifier.testTag("lib_sort_btn")) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort documents")
                        }
                        DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                            SortOption.entries.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.label) },
                                    onClick = {
                                        sortOption = opt
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onScanClick,
                modifier = Modifier.testTag("lib_scan_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Scan document")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("All Docs") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Favorites") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Trash") })
            }

            if (selectedTab != 2 && folders.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedFolderId == null,
                            onClick = { selectedFolderId = null },
                            label = { Text("All Folders") }
                        )
                    }
                    items(folders, key = { it.id }) { folder ->
                        FilterChip(
                            selected = selectedFolderId == folder.id,
                            onClick = {
                                selectedFolderId = if (selectedFolderId == folder.id) null else folder.id
                            },
                            label = { Text(folder.name) }
                        )
                    }
                }
            }

            if (filteredDocs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    EmptyStateCard(
                        title = when (selectedTab) {
                            1 -> "No starred documents"
                            2 -> "Trash is empty"
                            else -> "No documents yet"
                        },
                        subtitle = if (selectedTab == 2) "Deleted scans stay here until permanently removed." else "Scan or import documents to manage folders, tags, OCR, and cloud sharing.",
                        actionLabel = if (selectedTab == 0) "Scan Document" else null,
                        onAction = if (selectedTab == 0) onScanClick else null
                    )
                }
            } else if (viewMode == LibraryViewMode.LIST) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredDocs, key = { it.id }) { doc ->
                        DocumentListCard(
                            doc = doc,
                            onClick = { onOpenDocument(doc) },
                            onToggleFavorite = { workspaceViewModel.toggleFavorite(doc) },
                            onMoreClick = { activeActionDoc = doc }
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(154.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredDocs, key = { it.id }) { doc ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenDocument(doc) },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                DocumentThumbnail(
                                    doc = doc,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(doc.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${doc.pageCount} pg", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    IconButton(onClick = { activeActionDoc = doc }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Options", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (activeActionDoc != null) {
        DocumentActionSheet(
            doc = activeActionDoc!!,
            folders = folders,
            workspaceViewModel = workspaceViewModel,
            pdfEngine = pdfEngine,
            onDismiss = { activeActionDoc = null },
            onOpenOcr = {
                val target = activeActionDoc!!
                activeActionDoc = null
                onOpenOcr(target)
            },
            onOpenAi = {
                val target = activeActionDoc!!
                activeActionDoc = null
                onOpenAi(target)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentActionSheet(
    doc: ScanDocument,
    folders: List<ScanFolder>,
    workspaceViewModel: WorkspaceViewModel,
    pdfEngine: PdfToolkitEngine,
    onDismiss: () -> Unit,
    onOpenOcr: () -> Unit,
    onOpenAi: () -> Unit
) {
    val context = LocalContext.current
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showTagsDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(doc.title, style = MaterialTheme.typography.titleLarge)
            Text(
                "${doc.pageCount} pages • ${formatFileSize(doc.fileSizeBytes)} • ${doc.detectedLanguage}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            if (!doc.trashed) {
                ActionRowItem(Icons.Filled.Edit, "Rename Document") { showRenameDialog = true }
                ActionRowItem(Icons.AutoMirrored.Filled.DriveFileMove, "Move to Folder") { showMoveDialog = true }
                ActionRowItem(Icons.Filled.Label, "Edit Tags (${doc.tags.size})") { showTagsDialog = true }
                ActionRowItem(Icons.Filled.ContentCopy, "Duplicate Document") {
                    workspaceViewModel.duplicateDocument(doc)
                    onDismiss()
                }
                ActionRowItem(Icons.Filled.Star, if (doc.favorite) "Remove from Favorites" else "Add to Favorites") {
                    workspaceViewModel.toggleFavorite(doc)
                    onDismiss()
                }
                ActionRowItem(Icons.Filled.History, "View Document History") { showHistoryDialog = true }
                ActionRowItem(Icons.Filled.Share, "Share PDF / Enable Cloud Link") {
                    workspaceViewModel.updateShareLink(doc, SharePermission.VIEW, true)
                    val file = File(doc.localPdfPath)
                    if (file.exists()) {
                        pdfEngine.shareFile(context, file, "application/pdf")
                    }
                    onDismiss()
                }
                ActionRowItem(Icons.Filled.Search, "Open OCR Studio") { onOpenOcr() }
                ActionRowItem(Icons.Filled.Edit, "Analyze with AI Assistant") { onOpenAi() }
                ActionRowItem(Icons.Filled.Delete, "Move to Trash", tint = MaterialTheme.colorScheme.error) {
                    workspaceViewModel.trashDocument(doc)
                    onDismiss()
                }
            } else {
                ActionRowItem(Icons.Filled.RestoreFromTrash, "Restore Document") {
                    workspaceViewModel.restoreDocument(doc)
                    onDismiss()
                }
                ActionRowItem(Icons.Filled.DeleteForever, "Delete Permanently", tint = MaterialTheme.colorScheme.error) {
                    workspaceViewModel.permanentlyDeleteDocument(doc)
                    onDismiss()
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }
    }

    if (showRenameDialog) {
        var titleInput by remember { mutableStateOf(doc.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text("New Title") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    workspaceViewModel.renameDocument(doc.id, titleInput)
                    showRenameDialog = false
                    onDismiss()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } }
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text("Move to Folder") },
            text = {
                Column {
                    TextButton(onClick = {
                        workspaceViewModel.moveDocumentToFolder(doc.id, "", "Root Library")
                        showMoveDialog = false
                        onDismiss()
                    }) { Text("Root Library (No Folder)") }
                    folders.forEach { folder ->
                        TextButton(onClick = {
                            workspaceViewModel.moveDocumentToFolder(doc.id, folder.id, folder.name)
                            showMoveDialog = false
                            onDismiss()
                        }) { Text(folder.name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMoveDialog = false }) { Text("Close") } }
        )
    }

    if (showTagsDialog) {
        var tagsText by remember { mutableStateOf(doc.tags.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { showTagsDialog = false },
            title = { Text("Edit Tags") },
            text = {
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Comma-separated tags (e.g. tax, invoice)") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    workspaceViewModel.updateTags(doc.id, tagsText.split(","))
                    showTagsDialog = false
                    onDismiss()
                }) { Text("Save Tags") }
            },
            dismissButton = { TextButton(onClick = { showTagsDialog = false }) { Text("Cancel") } }
        )
    }

    if (showHistoryDialog) {
        val entries by workspaceViewModel.observeHistory(doc.id).collectAsStateWithLifecycle(initialValue = emptyList())
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("Document History") },
            text = {
                if (entries.isEmpty()) {
                    Text("No history events recorded yet.")
                } else {
                    LazyColumn(modifier = Modifier.height(240.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(entries, key = { it.id }) { entry ->
                            Column {
                                Text(entry.action, style = MaterialTheme.typography.titleSmall)
                                Text("${entry.details} • ${formatTimestamp(entry.createdAt)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("Done") } }
        )
    }
}

@Composable
private fun ActionRowItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(modifier = Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderManagerScreen(
    foldersState: UiState<List<ScanFolder>>,
    documentsState: UiState<List<ScanDocument>>,
    workspaceViewModel: WorkspaceViewModel,
    onBack: () -> Unit,
    onOpenDocument: (ScanDocument) -> Unit
) {
    BackHandler { onBack() }

    val folders = (foldersState as? UiState.Success)?.data ?: emptyList()
    val docs = (documentsState as? UiState.Success)?.data?.filter { !it.trashed } ?: emptyList()

    var showCreateDialog by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf<ScanFolder?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(selectedFolder?.name ?: "Folders & Collections") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectedFolder != null) selectedFolder = null else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("create_folder_btn")) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "New Folder")
                    }
                }
            )
        }
    ) { padding ->
        if (selectedFolder != null) {
            val folderDocs = docs.filter { it.folderId == selectedFolder!!.id }
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (folderDocs.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Folder is empty",
                            subtitle = "Use Move to Folder from any document's options menu to place files here."
                        )
                    }
                } else {
                    items(folderDocs, key = { it.id }) { doc ->
                        DocumentListCard(
                            doc = doc,
                            onClick = { onOpenDocument(doc) },
                            onToggleFavorite = { workspaceViewModel.toggleFavorite(doc) },
                            onMoreClick = {}
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (folders.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No folders created yet",
                            subtitle = "Organize receipts, contracts, IDs, and study materials into color-coded collections.",
                            actionLabel = "Create Folder",
                            onAction = { showCreateDialog = true }
                        )
                    }
                } else {
                    items(folders, key = { it.id }) { folder ->
                        val count = docs.count { it.folderId == folder.id }
                        val accent = parseColorHex(folder.colorHex)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedFolder = folder },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(42.dp).clip(CircleShape).background(accent.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Folder, contentDescription = null, tint = accent)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.name, style = MaterialTheme.typography.titleMedium)
                                    Text("$count document(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { workspaceViewModel.deleteFolder(folder.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete folder", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var nameInput by remember { mutableStateOf("") }
        var selectedColor by remember { mutableStateOf("#06B6D4") }
        val palette = listOf("#06B6D4", "#10B981", "#F59E0B", "#EC4899", "#8B5CF6")
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create New Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Folder Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        palette.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(parseColorHex(hex))
                                    .clickable { selectedColor = hex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (nameInput.isNotBlank()) {
                        workspaceViewModel.createFolder(nameInput, selectedColor, "folder")
                        showCreateDialog = false
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    documentsState: UiState<List<ScanDocument>>,
    onBack: () -> Unit,
    onOpenDocument: (ScanDocument) -> Unit
) {
    BackHandler { onBack() }

    val docs = (documentsState as? UiState.Success)?.data?.filter { !it.trashed } ?: emptyList()
    var query by remember { mutableStateOf("") }

    val results = remember(docs, query) {
        val q = query.trim()
        if (q.isEmpty()) docs
        else docs.filter { d ->
            d.title.contains(q, ignoreCase = true) ||
                d.ocrText.contains(q, ignoreCase = true) ||
                d.tags.any { it.contains(q, ignoreCase = true) } ||
                d.detectedLanguage.contains(q, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Search Documents & OCR") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search by title, tags, or recognized OCR text") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_screen_input")
            )
            Spacer(modifier = Modifier.height(14.dp))

            if (results.isEmpty()) {
                EmptyStateCard(
                    title = "No matches found",
                    subtitle = "Try another keyword across document titles, tags, or OCR text."
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(results, key = { it.id }) { doc ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenDocument(doc) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(doc.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${doc.pageCount} pg • ${doc.detectedLanguage}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (query.isNotBlank() && doc.ocrText.contains(query, ignoreCase = true)) {
                                    val idx = doc.ocrText.indexOf(query, ignoreCase = true).coerceAtLeast(0)
                                    val snippet = doc.ocrText.substring(
                                        (idx - 30).coerceAtLeast(0),
                                        (idx + 90).coerceAtMost(doc.ocrText.length)
                                    ).replace('\n', ' ')
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("...$snippet...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
