package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AiSessionSummary
import com.example.model.AiTaskType
import com.example.model.ExtractedEntitiesResult
import com.example.model.ScanDocument
import com.example.model.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.formatTimestamp
import com.example.ui.viewmodel.AiAssistantViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    documentsState: UiState<List<ScanDocument>>,
    initialDocumentId: String?,
    aiSessions: List<AiSessionSummary>,
    aiViewModel: AiAssistantViewModel,
    onScanNow: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val docs = (documentsState as? UiState.Success)?.data?.filter { !it.trashed } ?: emptyList()

    var selectedDocId by remember(initialDocumentId, docs) {
        mutableStateOf(
            initialDocumentId?.takeIf { id -> docs.any { it.id == id } }
                ?: docs.firstOrNull()?.id
                ?: ""
        )
    }
    val selectedDoc = docs.firstOrNull { it.id == selectedDocId }

    var selectedTask by remember { mutableStateOf(AiTaskType.SUMMARIZE) }
    var targetLanguage by remember { mutableStateOf("Spanish") }
    var questionInput by remember { mutableStateOf("") }

    val taskState by aiViewModel.taskState.collectAsStateWithLifecycle()
    val streamingText by aiViewModel.streamingText.collectAsStateWithLifecycle()
    val entitiesState by aiViewModel.entitiesState.collectAsStateWithLifecycle()
    val chatMessages by aiViewModel.chatMessages.collectAsStateWithLifecycle()
    val isChatSending by aiViewModel.isChatSending.collectAsStateWithLifecycle()

    LaunchedEffect(selectedDocId) {
        aiViewModel.resetOutput()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("AI Document Assistant")
                        Text(
                            "Powered by live document OCR & vision context",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        )

        if (docs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                EmptyStateCard(
                    title = "No documents for AI analysis",
                    subtitle = "Scan or import a document first so the AI assistant can summarize, translate, extract entities, and answer questions.",
                    actionLabel = "Scan Document",
                    onAction = onScanNow
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Document Selector
            item {
                Text("1. Choose Document Context", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(docs, key = { it.id }) { doc ->
                        FilterChip(
                            selected = doc.id == selectedDoc?.id,
                            onClick = { selectedDocId = doc.id },
                            label = { Text(doc.title) },
                            modifier = Modifier.testTag("ai_doc_chip_${doc.id}")
                        )
                    }
                }
            }

            // AI Task Chips
            item {
                Text("2. Select AI Capability", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AiTaskType.entries) { task ->
                        FilterChip(
                            selected = selectedTask == task,
                            onClick = { selectedTask = task },
                            label = { Text(task.label) },
                            modifier = Modifier.testTag("ai_task_chip_${task.name}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    selectedTask.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (selectedTask == AiTaskType.TRANSLATE) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Spanish", "Urdu", "Arabic", "Hindi", "French", "German", "English")) { lang ->
                            FilterChip(
                                selected = targetLanguage == lang,
                                onClick = { targetLanguage = lang },
                                label = { Text(lang) }
                            )
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        selectedDoc?.let { aiViewModel.runTask(it, selectedTask, targetLanguage) }
                    },
                    enabled = selectedDoc != null && taskState !is UiState.Loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("ai_run_task_button")
                ) {
                    if (taskState is UiState.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Analyzing Document...")
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Run ${selectedTask.label}")
                    }
                }
            }

            // Structured Entities Output
            when (val ent = entitiesState) {
                is UiState.Success -> item {
                    EntitiesResultCard(ent.data)
                }
                is UiState.Error -> item {
                    ErrorBanner(ent.message)
                }
                else -> {}
            }

            // Streaming / Completed Text Output
            when (val st = taskState) {
                is UiState.Error -> item { ErrorBanner(st.message) }
                is UiState.Success -> {
                    val content = streamingText.ifBlank { st.data }
                    if (content.isNotBlank() && selectedTask != AiTaskType.EXTRACT_ENTITIES) {
                        item {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${selectedTask.label} Output",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(onClick = { clipboard.setText(AnnotatedString(content)) }) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy AI result")
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(content, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                UiState.Loading -> {}
            }

            // Interactive Document Q&A Chat
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("3. Ask Questions About This Document", style = MaterialTheme.typography.titleMedium)

                        chatMessages.forEach { turn ->
                            val isUser = turn.role == "user"
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = if (isUser) "You" else "HK CamScan AI",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(turn.message, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = questionInput,
                                onValueChange = { questionInput = it },
                                placeholder = { Text("Ask about clauses, totals, deadlines...") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ai_chat_input")
                            )
                            IconButton(
                                onClick = {
                                    val doc = selectedDoc ?: return@IconButton
                                    val q = questionInput
                                    questionInput = ""
                                    aiViewModel.sendChatQuestion(doc, q)
                                },
                                enabled = !isChatSending && questionInput.isNotBlank() && selectedDoc != null,
                                modifier = Modifier.testTag("ai_chat_send")
                            ) {
                                if (isChatSending) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send question", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }

            // Recent Cloud-Saved AI History
            if (aiSessions.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Recent AI Sessions", style = MaterialTheme.typography.titleMedium)
                    }
                }
                items(aiSessions.take(8), key = { it.id }) { session ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(session.documentTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(formatTimestamp(session.createdAt), style = MaterialTheme.typography.labelSmall)
                            }
                            Text(
                                "${session.taskType} • ${session.prompt}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(session.response.take(260), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntitiesResultCard(data: ExtractedEntitiesResult) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Structured Document Extraction", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (data.summary.isNotBlank()) Text(data.summary, style = MaterialTheme.typography.bodyMedium)
            if (data.names.isNotEmpty()) EntityRow("Names & Entities", data.names)
            if (data.dates.isNotEmpty()) EntityRow("Dates & Deadlines", data.dates)
            if (data.amounts.isNotEmpty()) EntityRow("Amounts & Totals", data.amounts)
            if (data.actionItems.isNotEmpty()) EntityRow("Action Items", data.actionItems)
        }
    }
}

@Composable
private fun EntityRow(label: String, items: List<String>) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        items.forEach { entry ->
            Text("• $entry", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(12.dp)
        )
    }
}
