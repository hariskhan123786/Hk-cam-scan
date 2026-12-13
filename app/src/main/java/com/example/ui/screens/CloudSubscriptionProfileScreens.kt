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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.BiometricLockHelper
import com.example.core.PreferencesManager
import com.example.core.ThemeMode
import com.example.core.UserPreferences
import com.example.engine.PdfToolkitEngine
import com.example.model.EnhancementFilter
import com.example.model.ScanDocument
import com.example.model.SharePermission
import com.example.model.SharedLink
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.components.StorageQuotaBar
import com.example.ui.components.formatFileSize
import com.example.ui.viewmodel.WorkspaceViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudStorageScreen(
    userProfile: UserProfile?,
    isGuest: Boolean,
    documentsState: UiState<List<ScanDocument>>,
    sharedLinks: List<SharedLink>,
    workspaceViewModel: WorkspaceViewModel,
    onBack: () -> Unit,
    onSignInClick: () -> Unit,
    onOpenSubscription: () -> Unit
) {
    BackHandler { onBack() }

    val clipboard = LocalClipboardManager.current
    val docs = (documentsState as? UiState.Success)?.data?.filter { !it.trashed } ?: emptyList()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cloud Sync & Sharing") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                StorageQuotaBar(
                    usedBytes = userProfile?.storageUsedBytes ?: 0L,
                    limitBytes = userProfile?.storageLimitBytes ?: 524_288_000L,
                    planTier = userProfile?.planTier ?: "FREE",
                    onClick = onOpenSubscription
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isGuest) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (isGuest) Icons.Filled.CloudQueue else Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = if (isGuest) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    if (isGuest) "Guest Mode (Local Storage)" else "Cloud Firestore Sync Active",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    if (isGuest) "${docs.size} document(s) saved locally. Sign in with Google to sync & keep your history across devices."
                                    else "${docs.size} active documents synced with offline persistence enabled.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isGuest) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (isGuest) {
                            Button(
                                onClick = onSignInClick,
                                modifier = Modifier.fillMaxWidth().testTag("cloud_sign_in_btn")
                            ) {
                                Text("Sign in with Google to Sync")
                            }
                        }
                    }
                }
            }

            item {
                Text("Shared Links (${sharedLinks.count { it.active }})", style = MaterialTheme.typography.titleMedium)
            }

            if (sharedLinks.isEmpty()) {
                item {
                    Card(shape = RoundedCornerShape(16.dp)) {
                        Text(
                            "No shared links created yet. Enable sharing from any document's options menu.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(sharedLinks, key = { it.id }) { link ->
                    val matchingDoc = docs.firstOrNull { it.id == link.documentId }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(link.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Token: ${link.id} • ${if (link.active) link.permission else "REVOKED"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString("https://hkcamscan.app/share/${link.id}"))
                                    workspaceViewModel.postMessage("Share link copied")
                                }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy link")
                                }
                            }
                            if (matchingDoc != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = link.active && link.permission == SharePermission.VIEW.name,
                                        onClick = { workspaceViewModel.updateShareLink(matchingDoc, SharePermission.VIEW, true) },
                                        label = { Text("Can View") }
                                    )
                                    FilterChip(
                                        selected = link.active && link.permission == SharePermission.COMMENT.name,
                                        onClick = { workspaceViewModel.updateShareLink(matchingDoc, SharePermission.COMMENT, true) },
                                        label = { Text("Can Comment") }
                                    )
                                    if (link.active) {
                                        TextButton(onClick = {
                                            workspaceViewModel.updateShareLink(matchingDoc, SharePermission.PRIVATE, false)
                                        }) {
                                            Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Revoke")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text("Offline Access Controls", style = MaterialTheme.typography.titleMedium)
            }

            items(docs.take(10), key = { it.id }) { doc ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(doc.title, style = MaterialTheme.typography.titleSmall)
                        Text(formatFileSize(doc.fileSizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = doc.offlineCached,
                        onCheckedChange = { workspaceViewModel.toggleOfflineCache(doc) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionPlansScreen(
    currentPlanTier: String,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    var showBillingNotice by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("HK CamScan Plans") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Free Plan (Current: ${currentPlanTier == "FREE"})", style = MaterialTheme.typography.titleLarge)
                        Text("$0 / month", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        Text("• Unlimited CameraX document scanning & edge detection")
                        Text("• 500 MB encrypted cloud sync vault")
                        Text("• On-device OCR, DOCX/TXT export & all 23 PDF tools")
                        Text("• Standard Gemini AI summarization & Q&A")
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("HK CamScan Pro", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                        Text("$7.99 / month", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text("• 50 GB encrypted cloud storage", color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text("• Batch high-throughput AI vision OCR (Arabic, Urdu, Hindi)", color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text("• Unlimited multi-document AI study & legal workflows", color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = { showBillingNotice = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("upgrade_pro_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            )
                        ) {
                            Text("Subscribe via Google Play Billing")
                        }
                    }
                }
            }
        }
    }

    if (showBillingNotice) {
        AlertDialog(
            onDismissRequest = { showBillingNotice = false },
            title = { Text("Google Play Billing Required") },
            text = {
                Text("Paid subscriptions are processed exclusively through Google Play Store in production releases with verified Play Billing product IDs. Your Free workspace remains fully functional.")
            },
            confirmButton = {
                Button(onClick = { showBillingNotice = false }) { Text("OK") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    userProfile: UserProfile?,
    isGuest: Boolean,
    documentsCount: Int,
    onSignInClick: () -> Unit,
    onOpenCloudStorage: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onSignOut: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            TopAppBar(title = { Text("Profile & Account") })
        }

        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(64.dp).clip(CircleShape),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        if (!userProfile?.photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = userProfile?.photoUrl,
                                contentDescription = "User photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    userProfile?.displayName?.take(1)?.uppercase() ?: if (isGuest) "G" else "H",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            userProfile?.displayName?.ifBlank { if (isGuest) "Guest User" else "HK CamScan User" }
                                ?: if (isGuest) "Guest User" else "HK CamScan User",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            userProfile?.email?.ifBlank { "Local device workspace" } ?: "Local device workspace",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "$documentsCount active docs • ${userProfile?.planTier ?: if (isGuest) "GUEST" else "FREE"} tier",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            StorageQuotaBar(
                usedBytes = userProfile?.storageUsedBytes ?: 0L,
                limitBytes = userProfile?.storageLimitBytes ?: 524_288_000L,
                planTier = userProfile?.planTier ?: "FREE",
                onClick = onOpenCloudStorage
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    ProfileMenuRow(Icons.Filled.CloudQueue, "Cloud Sync & Shared Links", onOpenCloudStorage, "profile_cloud_btn")
                    ProfileMenuRow(Icons.Filled.WorkspacePremium, "Subscription Plans", onOpenSubscription, "profile_plans_btn")
                    ProfileMenuRow(Icons.Filled.Settings, "Scanner & App Settings", onOpenSettings, "profile_settings_btn")
                    ProfileMenuRow(Icons.Filled.Shield, "Privacy, App Lock & Data Export", onOpenPrivacy, "profile_privacy_btn")
                }
            }
        }

        item {
            if (isGuest) {
                Button(
                    onClick = onSignInClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("profile_sign_in_btn")
                ) {
                    Text("Sign in with Google to Sync & Keep History")
                }
            } else {
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("profile_sign_out_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ProfileMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    preferencesManager: PreferencesManager,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("App & Scanner Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text("Appearance Theme", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ThemeMode.entries) { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { scope.launch { preferencesManager.setThemeMode(mode) } },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            item {
                Text("Default Enhancement Filter", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EnhancementFilter.entries) { filter ->
                        FilterChip(
                            selected = preferences.defaultFilter == filter.name,
                            onClick = { scope.launch { preferencesManager.setDefaultFilter(filter.name) } },
                            label = { Text(filter.label) }
                        )
                    }
                }
            }

            item {
                Text("Scan Resolution Quality", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("HIGH", "MEDIUM", "COMPACT").forEach { q ->
                        FilterChip(
                            selected = preferences.scanQuality == q,
                            onClick = { scope.launch { preferencesManager.setScanQuality(q) } },
                            label = { Text(q) }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Capture on Steady Document", style = MaterialTheme.typography.titleSmall)
                        Text("Automatically triggers shutter when live edges lock onto a page", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = preferences.autoCaptureEnabled,
                        onCheckedChange = { scope.launch { preferencesManager.setAutoCapture(it) } }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySecurityScreen(
    isGuest: Boolean,
    preferences: UserPreferences,
    preferencesManager: PreferencesManager,
    workspaceViewModel: WorkspaceViewModel,
    pdfEngine: PdfToolkitEngine,
    onBack: () -> Unit,
    onAccountDeleted: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val biometricAvailable = remember { BiometricLockHelper.isBiometricAvailable(context) }

    var showPinDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Privacy & Security") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("App Lock Gate", style = MaterialTheme.typography.titleSmall)
                                    Text("Require PIN or biometrics on launch", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(
                                checked = preferences.appLockEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && preferences.pinHash.isBlank() && !biometricAvailable) {
                                        showPinDialog = true
                                    } else {
                                        scope.launch {
                                            preferencesManager.setAppLock(enabled, preferences.biometricEnabled)
                                        }
                                    }
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Biometric Unlock", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        if (biometricAvailable) "Fingerprint / face unlock ready" else "No biometric hardware enrolled on device",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = preferences.biometricEnabled,
                                enabled = biometricAvailable,
                                onCheckedChange = { bio ->
                                    scope.launch {
                                        preferencesManager.setAppLock(preferences.appLockEnabled || bio, bio)
                                    }
                                }
                            )
                        }

                        OutlinedButton(
                            onClick = { showPinDialog = true },
                            modifier = Modifier.fillMaxWidth().testTag("privacy_set_pin_btn")
                        ) {
                            Text(if (preferences.pinHash.isBlank()) "Set Security PIN" else "Change Security PIN")
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        scope.launch {
                            val exportFile = workspaceViewModel.exportAllDataJson(context)
                            pdfEngine.shareFile(context, exportFile, "application/json", "Export HK CamScan Data")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("privacy_export_data_btn")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Export All Account Data (JSON)")
                }
            }

            item {
                OutlinedButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier.fillMaxWidth().testTag("privacy_delete_account_btn")
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (isGuest) "Clear Local Guest Data" else "Delete Cloud Data & Account",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Configure 4–6 Digit PIN") },
            text = {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                    label = { Text("Enter PIN (min 4 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pinInput.length >= 4) {
                            scope.launch {
                                preferencesManager.setPin(pinInput)
                                preferencesManager.setAppLock(true, preferences.biometricEnabled)
                                showPinDialog = false
                            }
                        }
                    },
                    enabled = pinInput.length >= 4
                ) { Text("Save PIN") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(if (isGuest) "Clear All Local Guest Data?" else "Delete All Cloud Data?") },
            text = {
                Text(
                    if (isGuest) "This permanently removes your local documents, folders, and AI session history from this device."
                    else "This permanently deletes your Firestore documents, folders, AI sessions, shared links, and profile record. This action cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            isDeleting = true
                            val res = workspaceViewModel.deleteAccountAndData()
                            isDeleting = false
                            showDeleteDialog = false
                            if (res.isSuccess) {
                                onAccountDeleted()
                            } else {
                                workspaceViewModel.postMessage(res.exceptionOrNull()?.message ?: "Deletion failed")
                            }
                        }
                    },
                    enabled = !isDeleting,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isDeleting) "Deleting..." else "Delete Permanently")
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }
}
