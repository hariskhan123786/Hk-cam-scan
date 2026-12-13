package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiAssistantRepository
import com.example.data.LocalGuestStore
import com.example.data.ScanRepository
import com.example.engine.DocumentImageProcessor
import com.example.engine.PdfToolkitEngine
import com.example.model.AiTaskType
import com.example.model.ExtractedEntitiesResult
import com.example.model.ScanDocument
import com.example.model.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatTurn(
    val role: String,
    val message: String
)

class AiAssistantViewModel(
    private val aiRepository: AiAssistantRepository,
    private val scanRepository: ScanRepository?,
    private val localGuestStore: LocalGuestStore,
    private val pdfEngine: PdfToolkitEngine
) : ViewModel() {

    private val _taskState = MutableStateFlow<UiState<String>>(UiState.Success(""))
    val taskState: StateFlow<UiState<String>> = _taskState.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _entitiesState = MutableStateFlow<UiState<ExtractedEntitiesResult>?>(null)
    val entitiesState: StateFlow<UiState<ExtractedEntitiesResult>?> = _entitiesState.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatTurn>>(emptyList())
    val chatMessages: StateFlow<List<ChatTurn>> = _chatMessages.asStateFlow()

    private val _isChatSending = MutableStateFlow(false)
    val isChatSending: StateFlow<Boolean> = _isChatSending.asStateFlow()

    fun resetOutput() {
        _taskState.value = UiState.Success("")
        _streamingText.value = ""
        _entitiesState.value = null
        _chatMessages.value = emptyList()
    }

    fun runTask(
        doc: ScanDocument,
        taskType: AiTaskType,
        targetLanguage: String = "Spanish"
    ) {
        viewModelScope.launch {
            _taskState.value = UiState.Loading
            _streamingText.value = ""
            _entitiesState.value = null

            val bitmaps = loadContextBitmaps(doc)
            try {
                if (taskType == AiTaskType.EXTRACT_ENTITIES) {
                    _entitiesState.value = UiState.Loading
                    val entities = aiRepository.extractStructuredEntities(
                        documentTitle = doc.title,
                        documentText = doc.ocrText,
                        pageImages = bitmaps
                    )
                    _entitiesState.value = UiState.Success(entities)
                    val formatted = buildString {
                        appendLine("Summary: ${entities.summary}")
                        if (entities.names.isNotEmpty()) appendLine("\nNames/Orgs: ${entities.names.joinToString(", ")}")
                        if (entities.dates.isNotEmpty()) appendLine("\nDates: ${entities.dates.joinToString(", ")}")
                        if (entities.amounts.isNotEmpty()) appendLine("\nAmounts: ${entities.amounts.joinToString(", ")}")
                        if (entities.actionItems.isNotEmpty()) {
                            appendLine("\nAction Items:")
                            entities.actionItems.forEach { appendLine("• $it") }
                        }
                    }
                    _taskState.value = UiState.Success(formatted)
                    saveAiSessionRecord(
                        documentId = doc.id,
                        documentTitle = doc.title,
                        taskType = taskType.name,
                        prompt = taskType.label,
                        response = formatted
                    )
                } else {
                    var finalOutput = ""
                    aiRepository.streamDocumentTask(
                        taskType = taskType,
                        documentTitle = doc.title,
                        documentText = doc.ocrText,
                        pageImages = bitmaps,
                        targetLanguage = targetLanguage
                    ).collect { partial ->
                        finalOutput = partial
                        _streamingText.value = partial
                        _taskState.value = UiState.Success(partial)
                    }
                    if (finalOutput.isNotBlank()) {
                        saveAiSessionRecord(
                            documentId = doc.id,
                            documentTitle = doc.title,
                            taskType = taskType.name,
                            prompt = "${taskType.label}${if (taskType == AiTaskType.TRANSLATE) " ($targetLanguage)" else ""}",
                            response = finalOutput
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI task timed out", e)
                val msg = "AI request timed out. Please check your connection and try again."
                _taskState.value = UiState.Error(msg)
                _entitiesState.value = UiState.Error(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI task failed", e)
                val msg = e.localizedMessage ?: "AI processing failed."
                _taskState.value = UiState.Error(msg)
                if (taskType == AiTaskType.EXTRACT_ENTITIES) {
                    _entitiesState.value = UiState.Error(msg)
                }
            } finally {
                bitmaps.forEach { it.recycle() }
            }
        }
    }

    fun sendChatQuestion(doc: ScanDocument, question: String) {
        val cleanQ = question.trim()
        if (cleanQ.isEmpty() || _isChatSending.value) return
        viewModelScope.launch {
            _isChatSending.value = true
            val historySnapshot = _chatMessages.value.map { it.role to it.message }
            _chatMessages.value = _chatMessages.value + ChatTurn("user", cleanQ)

            val bitmaps = loadContextBitmaps(doc)
            try {
                val answer = aiRepository.askDocumentQuestion(
                    documentTitle = doc.title,
                    documentText = doc.ocrText,
                    pageImages = bitmaps,
                    history = historySnapshot,
                    question = cleanQ
                )
                _chatMessages.value = _chatMessages.value + ChatTurn("model", answer)
                saveAiSessionRecord(
                    documentId = doc.id,
                    documentTitle = doc.title,
                    taskType = "CHAT",
                    prompt = cleanQ,
                    response = answer
                )
            } catch (e: TimeoutCancellationException) {
                _chatMessages.value = _chatMessages.value + ChatTurn(
                    "model",
                    "Error: Request timed out. Please try asking again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat question failed", e)
                _chatMessages.value = _chatMessages.value + ChatTurn(
                    "model",
                    "Error: ${e.localizedMessage ?: "Failed to answer question."}"
                )
            } finally {
                bitmaps.forEach { it.recycle() }
                _isChatSending.value = false
            }
        }
    }

    suspend fun translateTextDirectly(text: String, targetLanguage: String): Result<String> {
        return try {
            val out = aiRepository.translateText(text, targetLanguage)
            Result.success(out)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun loadContextBitmaps(doc: ScanDocument): List<Bitmap> = withContext(Dispatchers.IO) {
        if (doc.localPagePaths.isNotEmpty()) {
            doc.localPagePaths.take(2).mapNotNull {
                DocumentImageProcessor.decodeSampledBitmap(it, 1000, 1000)
            }
        } else if (doc.localPdfPath.isNotBlank()) {
            val count = pdfEngine.getPdfPageCount(doc.localPdfPath).coerceAtMost(2)
            (0 until count).mapNotNull { idx ->
                pdfEngine.renderPdfPage(doc.localPdfPath, idx, 960)
            }
        } else {
            emptyList()
        }
    }

    private suspend fun saveAiSessionRecord(
        documentId: String,
        documentTitle: String,
        taskType: String,
        prompt: String,
        response: String
    ) {
        if (scanRepository != null) {
            scanRepository.saveAiSession(documentId, documentTitle, taskType, prompt, response)
        } else {
            localGuestStore.saveAiSession(documentId, documentTitle, taskType, prompt, response)
        }
    }

    private companion object {
        const val TAG = "AiAssistantVM"
    }
}
