package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.PdfToolType
import com.example.model.ScanDocument
import com.example.model.ScanFolder
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.components.DocumentListCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FolderChipCard
import com.example.ui.components.ScanProBrandBadge
import com.example.ui.components.StorageQuotaBar

@Composable
fun HomeDashboardScreen(
    userProfile: UserProfile?,
    isGuest: Boolean,
    documentsState: UiState<List<ScanDocument>>,
    foldersState: UiState<List<ScanFolder>>,
    isBusy: Boolean,
    onSignInClick: () -> Unit,
    onScanClick: () -> Unit,
    onImportGallery: (List<Uri>) -> Unit,
    onImportPdf: (Uri, String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenDocument: (ScanDocument) -> Unit,
    onToggleFavorite: (ScanDocument) -> Unit,
    onOpenDocumentActions: (ScanDocument) -> Unit,
    onOpenFolders: () -> Unit,
    onOpenPdfTool: (PdfToolType) -> Unit,
    onOpenCloudStorage: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenDocumentsTab: () -> Unit
) {
    val context = LocalContext.current
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)
    ) { uris ->
        if (uris.isNotEmpty()) onImportGallery(uris)
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Imported PDF"
            onImportPdf(uri, fileName)
        }
    }

    val allDocs = (documentsState as? UiState.Success)?.data?.filter { !it.trashed } ?: emptyList()
    val recentDocs = allDocs.take(5)
    val folders = (foldersState as? UiState.Success)?.data ?: emptyList()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Top Brand + Profile Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScanProBrandBadge(sizeDp = 42)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isGuest) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onSignInClick)
                                .testTag("home_sign_in_chip"),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Sign In",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("home_search_icon")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = "Search documents")
                    }
                    Surface(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenProfile)
                            .testTag("home_profile_avatar"),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        if (!userProfile?.photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = userProfile?.photoUrl,
                                contentDescription = "Profile avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = userProfile?.displayName?.take(1)?.uppercase() ?: "H",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // Welcome & Search Bar Pill
        item {
            Column {
                Text(
                    text = "Welcome back, ${userProfile?.displayName?.substringBefore(' ') ?: "Creator"}",
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenSearch)
                        .testTag("home_search_bar"),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Search document titles, tags, or OCR text...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Hero Scan Card with Custom Artwork
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_scanner),
                        contentDescription = null,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop,
                        alpha = 0.45f
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xE6090E1A),
                                        Color(0xB30F172A),
                                        Color(0x660F172A)
                                    )
                                )
                            )
                    )
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "AI Precision Scanner",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Auto edge detection, shadow removal, OCR & instant PDF export.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFCBD5E1)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = onScanClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("home_scan_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Scan Document")
                            }
                            Surface(
                                modifier = Modifier
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenAiAssistant)
                                    .testTag("home_ai_shortcut"),
                                color = Color(0xFF06B6D4).copy(alpha = 0.22f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.AutoAwesome,
                                        contentDescription = "AI Assistant",
                                        tint = Color(0xFF22D3EE)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Ask AI",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Import Actions Row (Photo Picker + PDF Import + AI Assistant)
        item {
            if (isBusy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Processing document...", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    icon = Icons.Filled.PhotoLibrary,
                    label = "Import Gallery",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_import_gallery"),
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
                QuickActionTile(
                    icon = Icons.Filled.PictureAsPdf,
                    label = "Import PDF",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_import_pdf"),
                    onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) }
                )
                QuickActionTile(
                    icon = Icons.Filled.AutoAwesome,
                    label = "AI Assistant",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_ai_tile"),
                    onClick = onOpenAiAssistant
                )
            }
        }

        // Quick PDF Tools Strip
        item {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Quick PDF Tools", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { onOpenPdfTool(PdfToolType.IMAGE_TO_PDF) }) {
                        Text("All 23 Tools")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                val quickTools = listOf(
                    Triple(PdfToolType.MERGE_PDFS, Icons.Filled.MergeType, "Merge"),
                    Triple(PdfToolType.COMPRESS_PDF, Icons.Filled.Compress, "Compress"),
                    Triple(PdfToolType.PDF_TO_TEXT, Icons.Filled.TextFields, "PDF → Text"),
                    Triple(PdfToolType.DIGITAL_SIGNATURE, Icons.Filled.Draw, "Sign PDF"),
                    Triple(PdfToolType.PROTECT_PDF, Icons.Filled.Lock, "Encrypt")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(quickTools) { (tool, icon, label) ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenPdfTool(tool) }
                                .testTag("quick_tool_${tool.name}"),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 1.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = label,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Folders & Collections
        item {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Folders & Collections", style = MaterialTheme.typography.titleLarge)
                    TextButton(
                        onClick = onOpenFolders,
                        modifier = Modifier.testTag("home_manage_folders")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Manage")
                    }
                }
                if (folders.isEmpty()) {
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenFolders),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = "No folders yet. Tap Manage to organize invoices, IDs, or study notes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(folders, key = { it.id }) { folder ->
                            val count = allDocs.count { it.folderId == folder.id }
                            FolderChipCard(
                                folder = folder,
                                docCount = count,
                                onClick = onOpenFolders
                            )
                        }
                    }
                }
            }
        }

        // Recent Documents
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent Documents", style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = onOpenDocumentsTab,
                    modifier = Modifier.testTag("home_see_all_docs")
                ) {
                    Text("See All (${allDocs.size})")
                }
            }
        }

        if (recentDocs.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Ready for your first scan",
                    subtitle = "Capture crisp multi-page documents with CameraX or import an existing PDF from your device.",
                    actionLabel = "Scan Now",
                    onAction = onScanClick
                )
            }
        } else {
            items(recentDocs, key = { it.id }) { doc ->
                DocumentListCard(
                    doc = doc,
                    onClick = { onOpenDocument(doc) },
                    onToggleFavorite = { onToggleFavorite(doc) },
                    onMoreClick = { onOpenDocumentActions(doc) }
                )
            }
        }

        // Storage Quota Card
        item {
            StorageQuotaBar(
                usedBytes = userProfile?.storageUsedBytes ?: 0L,
                limitBytes = userProfile?.storageLimitBytes ?: 524_288_000L,
                planTier = userProfile?.planTier ?: "FREE",
                onClick = onOpenCloudStorage
            )
        }

        // Premium Subscription Banner
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSubscription)
                    .testTag("home_premium_banner"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.WorkspacePremium,
                        contentDescription = "Pro Plan",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "HK CamScan Pro",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Unlimited batch OCR, 50 GB cloud vault & priority AI",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Button(
                        onClick = onOpenSubscription,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        )
                    ) {
                        Text("Plans")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .height(86.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
