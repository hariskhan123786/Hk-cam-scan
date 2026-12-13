package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LocalGuestStore
import com.example.data.ScanRepository
import com.example.engine.DocumentImageProcessor
import com.example.engine.OcrEngine
import com.example.engine.OcrExtractionResult
import com.example.engine.OcrLanguageMode
import com.example.engine.PdfToolkitEngine
import com.example.model.AiSessionSummary
import com.example.model.CapturedPageDraft
import com.example.model.DocType
import com.example.model.DocumentHistoryEntry
import com.example.model.ScanDocument
import com.example.model.ScanFolder
import com.example.model.SharePermission
import com.example.model.SharedLink
import com.example.model.UiState
import com.example.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class WorkspaceViewModel(
    private val repository: ScanRepository?,
    private val localGuestStore: LocalGuestStore,
    private val pdfEngine: PdfToolkitEngine,
    private val ocrEngine: OcrEngine,
    val currentUserId: String?
) : ViewModel() {

    val isGuestMode: Boolean get() = repository == null || currentUserId == null

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val userProfile: StateFlow<UserProfile?> = if (repository != null && currentUserId != null) {
        repository.observeUserProfile(currentUserId)
            .catch { err ->
                unwrapFirestoreCancellation(err)
                Log.w(TAG, "Profile observe error", err)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)
    } else {
        localGuestStore.documentsFlow
            .map { docs ->
                val usedBytes = docs.sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
                UserProfile(
                    id = "guest",
                    userId = "guest",
                    displayName = "Guest User",
                    email = "Local device workspace • Sign in to sync",
                    planTier = "GUEST",
                    storageUsedBytes = usedBytes,
                    storageLimitBytes = 524_288_000L,
                    scanCount = docs.size.toLong()
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                UserProfile(
                    id = "guest",
                    userId = "guest",
                    displayName = "Guest User",
                    email = "Local device workspace • Sign in to sync",
                    planTier = "GUEST"
                )
            )
    }

    val foldersState: StateFlow<UiState<List<ScanFolder>>> = if (repository != null && currentUserId != null) {
        repository.observeFolders(currentUserId)
            .map<List<ScanFolder>, UiState<List<ScanFolder>>> { UiState.Success(it) }
            .catch { err ->
                val root = unwrapFirestoreCancellation(err)
                emit(UiState.Error(root.message ?: "Failed to load folders"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    } else {
        localGuestStore.foldersFlow
            .map<List<ScanFolder>, UiState<List<ScanFolder>>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    val documentsState: StateFlow<UiState<List<ScanDocument>>> = if (repository != null && currentUserId != null) {
        repository.observeDocuments(currentUserId)
            .map<List<ScanDocument>, UiState<List<ScanDocument>>> { UiState.Success(it) }
            .catch { err ->
                val root = unwrapFirestoreCancellation(err)
                emit(UiState.Error(root.message ?: "Failed to load documents"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    } else {
        localGuestStore.documentsFlow
            .map<List<ScanDocument>, UiState<List<ScanDocument>>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    val aiSessions: StateFlow<List<AiSessionSummary>> = if (repository != null && currentUserId != null) {
        repository.observeAiSessions(currentUserId)
            .catch { err ->
                unwrapFirestoreCancellation(err)
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())
    } else {
        localGuestStore.aiSessionsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())
    }

    val sharedLinks: StateFlow<List<SharedLink>> = if (repository != null && currentUserId != null) {
        repository.observeSharedLinks(currentUserId)
            .catch { err ->
                unwrapFirestoreCancellation(err)
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())
    } else {
        flowOf(emptyList<SharedLink>())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())
    }

    init {
        if (repository != null) {
            viewModelScope.launch {
                repository.ensureUserProfile()
                val migrated = runCatching { localGuestStore.migrateToCloudIfNeeded(repository) }.getOrDefault(0)
                if (migrated > 0) {
                    _statusBanner.value = "Synced $migrated local document(s) to your Google Cloud workspace"
                }
            }
        }
    }

    fun observeHistory(docId: String): Flow<List<DocumentHistoryEntry>> {
        val uid = currentUserId
        return if (repository != null && uid != null) {
            repository.observeDocumentHistory(uid, docId)
                .catch { err ->
                    unwrapFirestoreCancellation(err)
                    emit(emptyList())
                }
        } else {
            localGuestStore.observeHistory(docId)
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun postMessage(msg: String) {
        _statusBanner.value = msg
    }

    fun createFolder(name: String, colorHex: String, iconName: String) {
        viewModelScope.launch {
            val res = repository?.createFolder(name, colorHex, iconName)
                ?: localGuestStore.createFolder(name, colorHex, iconName)
            _statusBanner.value = if (res.isSuccess) "Folder '$name' created" else res.exceptionOrNull()?.message
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        viewModelScope.launch {
            val res = repository?.renameFolder(folderId, newName)
                ?: localGuestStore.renameFolder(folderId, newName)
            _statusBanner.value = if (res.isSuccess) "Folder renamed" else res.exceptionOrNull()?.message
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            val res = repository?.deleteFolder(folderId)
                ?: localGuestStore.deleteFolder(folderId)
            _statusBanner.value = if (res.isSuccess) "Folder deleted" else res.exceptionOrNull()?.message
        }
    }

    fun renameDocument(docId: String, newTitle: String) {
        val clean = newTitle.trim().take(120)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val res = updateFields(
                docId = docId,
                updates = mapOf("title" to clean),
                historyAction = "Renamed",
                historyDetails = "Renamed to $clean"
            )
            _statusBanner.value = if (res.isSuccess) "Renamed to '$clean'" else res.exceptionOrNull()?.message
        }
    }

    fun moveDocumentToFolder(docId: String, folderId: String, folderName: String) {
        viewModelScope.launch {
            val res = updateFields(
                docId = docId,
                updates = mapOf("folderId" to folderId),
                historyAction = "Moved",
                historyDetails = "Moved to $folderName"
            )
            _statusBanner.value = if (res.isSuccess) "Moved to $folderName" else res.exceptionOrNull()?.message
        }
    }

    fun toggleFavorite(doc: ScanDocument) {
        viewModelScope.launch {
            val next = !doc.favorite
            updateFields(
                docId = doc.id,
                updates = mapOf("favorite" to next),
                historyAction = if (next) "Starred" else "Unstarred",
                historyDetails = doc.title
            )
        }
    }

    fun toggleOfflineCache(doc: ScanDocument) {
        viewModelScope.launch {
            val next = !doc.offlineCached
            updateFields(
                docId = doc.id,
                updates = mapOf("offlineCached" to next),
                historyAction = "Offline Access",
                historyDetails = if (next) "Available offline" else "Cloud-only metadata"
            )
        }
    }

    fun updateTags(docId: String, tags: List<String>) {
        val clean = tags.map { it.trim().take(24) }.filter { it.isNotEmpty() }.distinct().take(15)
        viewModelScope.launch {
            val res = updateFields(
                docId = docId,
                updates = mapOf("tags" to clean),
                historyAction = "Tags Updated",
                historyDetails = clean.joinToString(", ")
            )
            _statusBanner.value = if (res.isSuccess) "Tags updated" else res.exceptionOrNull()?.message
        }
    }

    fun trashDocument(doc: ScanDocument) {
        viewModelScope.launch {
            val res = updateFields(
                docId = doc.id,
                updates = mapOf("trashed" to true),
                historyAction = "Moved to Trash",
                historyDetails = doc.title
            )
            _statusBanner.value = if (res.isSuccess) "'${doc.title}' moved to Trash" else res.exceptionOrNull()?.message
        }
    }

    fun restoreDocument(doc: ScanDocument) {
        viewModelScope.launch {
            val res = updateFields(
                docId = doc.id,
                updates = mapOf("trashed" to false),
                historyAction = "Restored",
                historyDetails = doc.title
            )
            _statusBanner.value = if (res.isSuccess) "'${doc.title}' restored" else res.exceptionOrNull()?.message
        }
    }

    fun permanentlyDeleteDocument(doc: ScanDocument) {
        viewModelScope.launch {
            val res = repository?.permanentlyDeleteDocument(doc)
                ?: localGuestStore.permanentlyDeleteDocument(doc)
            _statusBanner.value = if (res.isSuccess) "Deleted permanently" else res.exceptionOrNull()?.message
        }
    }

    fun duplicateDocument(doc: ScanDocument) {
        viewModelScope.launch {
            val res = repository?.duplicateDocument(doc)
                ?: localGuestStore.duplicateDocument(doc)
            _statusBanner.value = if (res.isSuccess) "Document duplicated" else res.exceptionOrNull()?.message
        }
    }

    fun updateShareLink(doc: ScanDocument, permission: SharePermission, active: Boolean) {
        viewModelScope.launch {
            if (repository == null) {
                _statusBanner.value = "Sign in with Google to generate cloud share links. Local PDF sharing is active."
                return@launch
            }
            val res = repository.createOrUpdateShareLink(doc, permission, active)
            _statusBanner.value = if (res.isSuccess) {
                if (active) "Share link enabled (${permission.name})" else "Share link disabled"
            } else {
                res.exceptionOrNull()?.message
            }
        }
    }

    fun importPdfFromUri(uri: Uri, title: String, onSaved: (String) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val pdfFile = pdfEngine.importPdfFromUri(uri, title)
                if (pdfFile == null) {
                    _statusBanner.value = "Could not read selected PDF file."
                    return@launch
                }
                val pageCount = pdfEngine.getPdfPageCount(pdfFile.absolutePath).coerceAtLeast(1)
                val firstPageBmp = pdfEngine.renderPdfPage(pdfFile.absolutePath, 0, 320)
                val thumbB64 = firstPageBmp?.let {
                    DocumentImageProcessor.bitmapToThumbnailBase64(it).also { _ -> it.recycle() }
                } ?: ""
                val extractedText = runCatching { pdfEngine.pdfToText(pdfFile.absolutePath) }.getOrDefault("")
                val doc = ScanDocument(
                    userId = currentUserId ?: "guest",
                    title = title.take(120).ifBlank { "Imported PDF" },
                    docType = DocType.PDF.name,
                    pageCount = pageCount.toLong(),
                    fileSizeBytes = pdfFile.length(),
                    ocrText = extractedText.take(200_000),
                    detectedLanguage = "English",
                    thumbnailBase64 = thumbB64,
                    localPdfPath = pdfFile.absolutePath
                )
                val res = saveDoc(doc, historyAction = "Imported PDF")
                res.onSuccess { id ->
                    _statusBanner.value = "Imported '${doc.title}' ($pageCount pages)"
                    onSaved(id)
                }.onFailure { err ->
                    _statusBanner.value = err.message ?: "Failed to save PDF"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun importImagesFromUris(
        context: Context,
        uris: List<Uri>,
        title: String,
        onSaved: (String) -> Unit = {}
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val localPaths = uris.mapNotNull { uri ->
                    DocumentImageProcessor.copyUriToLocalImage(context, uri)?.absolutePath
                }
                if (localPaths.isEmpty()) {
                    _statusBanner.value = "Failed to import selected images."
                    return@launch
                }
                val pdfFile = pdfEngine.imagesToPdf(localPaths, title)
                val firstBmp = DocumentImageProcessor.decodeSampledBitmap(localPaths.first(), 360, 480)
                val thumbB64 = firstBmp?.let {
                    DocumentImageProcessor.bitmapToThumbnailBase64(it).also { _ -> it.recycle() }
                } ?: ""

                val doc = ScanDocument(
                    userId = currentUserId ?: "guest",
                    title = title.take(120).ifBlank { "Imported Scan" },
                    docType = DocType.IMPORTED.name,
                    pageCount = localPaths.size.toLong(),
                    fileSizeBytes = pdfFile.length(),
                    thumbnailBase64 = thumbB64,
                    localPdfPath = pdfFile.absolutePath,
                    localPagePaths = localPaths
                )
                val res = saveDoc(doc, historyAction = "Imported Images")
                res.onSuccess { id ->
                    _statusBanner.value = "Saved '${doc.title}' (${localPaths.size} pages)"
                    onSaved(id)
                }.onFailure { err ->
                    _statusBanner.value = err.message ?: "Save failed"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun saveScannerPagesAsDocument(
        title: String,
        folderId: String,
        drafts: List<CapturedPageDraft>,
        runAutoOcr: Boolean,
        onSaved: (String) -> Unit
    ) {
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val pagePaths = drafts.map { it.processedPath }
                val pdfFile = pdfEngine.imagesToPdf(pagePaths, title)
                val firstBmp = DocumentImageProcessor.decodeSampledBitmap(pagePaths.first(), 360, 480)
                val thumbB64 = firstBmp?.let {
                    DocumentImageProcessor.bitmapToThumbnailBase64(it).also { _ -> it.recycle() }
                } ?: ""

                var ocrText = ""
                var lang = "English"
                if (runAutoOcr) {
                    val bitmaps = pagePaths.take(6).mapNotNull {
                        DocumentImageProcessor.decodeSampledBitmap(it, 1400, 1400)
                    }
                    if (bitmaps.isNotEmpty()) {
                        val ocrRes = runCatching {
                            ocrEngine.recognizeFromBitmaps(bitmaps, OcrLanguageMode.AUTO_ENGLISH)
                        }.getOrNull()
                        bitmaps.forEach { it.recycle() }
                        if (ocrRes != null) {
                            ocrText = ocrRes.text
                            lang = ocrRes.detectedLanguage
                        }
                    }
                }

                val doc = ScanDocument(
                    userId = currentUserId ?: "guest",
                    title = title.take(120).ifBlank { "Scan ${System.currentTimeMillis() % 10000}" },
                    folderId = folderId,
                    docType = DocType.SCAN.name,
                    pageCount = pagePaths.size.toLong(),
                    fileSizeBytes = pdfFile.length(),
                    ocrText = ocrText.take(200_000),
                    detectedLanguage = lang,
                    thumbnailBase64 = thumbB64,
                    localPdfPath = pdfFile.absolutePath,
                    localPagePaths = pagePaths
                )
                val res = saveDoc(doc, historyAction = "Scanned & Saved")
                res.onSuccess { id ->
                    _statusBanner.value = "Saved '${doc.title}' (${pagePaths.size} pages)"
                    onSaved(id)
                }.onFailure { err ->
                    _statusBanner.value = err.message ?: "Failed to save scan"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    suspend fun runOcrAndPersist(
        doc: ScanDocument,
        mode: OcrLanguageMode
    ): Result<OcrExtractionResult> {
        return try {
            val bitmaps = if (doc.localPagePaths.isNotEmpty()) {
                doc.localPagePaths.take(6).mapNotNull {
                    DocumentImageProcessor.decodeSampledBitmap(it, 1500, 1500)
                }
            } else if (doc.localPdfPath.isNotBlank()) {
                val count = pdfEngine.getPdfPageCount(doc.localPdfPath).coerceAtMost(5)
                (0 until count).mapNotNull { idx ->
                    pdfEngine.renderPdfPage(doc.localPdfPath, idx, 1400)
                }
            } else {
                emptyList()
            }

            if (bitmaps.isEmpty()) {
                return Result.failure(IllegalStateException("No local pages or PDF available to run OCR."))
            }

            val result = ocrEngine.recognizeFromBitmaps(bitmaps, mode)
            bitmaps.forEach { it.recycle() }

            updateFields(
                docId = doc.id,
                updates = mapOf(
                    "ocrText" to result.text.take(200_000),
                    "detectedLanguage" to result.detectedLanguage.take(40)
                ),
                historyAction = "OCR Extracted",
                historyDetails = "${result.engineUsed} (${result.detectedLanguage})"
            )
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun updateOcrText(docId: String, newText: String) {
        viewModelScope.launch {
            val res = updateFields(
                docId = docId,
                updates = mapOf("ocrText" to newText.take(200_000)),
                historyAction = "OCR Edited",
                historyDetails = "${newText.length} characters"
            )
            _statusBanner.value = if (res.isSuccess) "OCR text saved" else res.exceptionOrNull()?.message
        }
    }

    fun registerGeneratedPdfDocument(
        title: String,
        pdfFile: File,
        docType: DocType = DocType.PDF,
        ocrText: String = "",
        actionLabel: String = "PDF Created",
        onSaved: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val pageCount = pdfEngine.getPdfPageCount(pdfFile.absolutePath).coerceAtLeast(1)
            val thumbBmp = pdfEngine.renderPdfPage(pdfFile.absolutePath, 0, 320)
            val thumbB64 = thumbBmp?.let {
                DocumentImageProcessor.bitmapToThumbnailBase64(it).also { _ -> it.recycle() }
            } ?: ""

            val doc = ScanDocument(
                userId = currentUserId ?: "guest",
                title = title.take(120),
                docType = docType.name,
                pageCount = pageCount.toLong(),
                fileSizeBytes = pdfFile.length(),
                ocrText = ocrText.take(200_000),
                thumbnailBase64 = thumbB64,
                localPdfPath = pdfFile.absolutePath
            )
            val res = saveDoc(doc, historyAction = actionLabel)
            res.onSuccess { id ->
                _statusBanner.value = "Saved '$title'"
                onSaved(id)
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "Failed to save PDF"
            }
        }
    }

    fun updateExistingPdfPath(doc: ScanDocument, newPdfFile: File, actionLabel: String) {
        viewModelScope.launch {
            val pageCount = pdfEngine.getPdfPageCount(newPdfFile.absolutePath).coerceAtLeast(1)
            val thumbBmp = pdfEngine.renderPdfPage(newPdfFile.absolutePath, 0, 320)
            val thumbB64 = thumbBmp?.let {
                DocumentImageProcessor.bitmapToThumbnailBase64(it).also { _ -> it.recycle() }
            } ?: doc.thumbnailBase64

            updateFields(
                docId = doc.id,
                updates = mapOf(
                    "localPdfPath" to newPdfFile.absolutePath,
                    "pageCount" to pageCount.toLong(),
                    "fileSizeBytes" to newPdfFile.length(),
                    "thumbnailBase64" to thumbB64
                ),
                historyAction = actionLabel,
                historyDetails = "$pageCount page(s)"
            )
            _statusBanner.value = "$actionLabel applied to '${doc.title}'"
        }
    }

    suspend fun exportAllDataJson(context: Context): File {
        if (repository == null) {
            return localGuestStore.exportUserDataJson(context)
        }
        val docs = (documentsState.value as? UiState.Success)?.data ?: emptyList()
        val folders = (foldersState.value as? UiState.Success)?.data ?: emptyList()
        return repository.exportUserDataJson(context, docs, folders)
    }

    suspend fun deleteAccountAndData(): Result<Unit> {
        localGuestStore.clearAll()
        return repository?.deleteAllUserCloudData() ?: Result.success(Unit)
    }

    private suspend fun saveDoc(doc: ScanDocument, historyAction: String): Result<String> {
        return repository?.saveNewDocument(doc, historyAction)
            ?: localGuestStore.saveNewDocument(doc, historyAction)
    }

    private suspend fun updateFields(
        docId: String,
        updates: Map<String, Any>,
        historyAction: String?,
        historyDetails: String
    ): Result<Unit> {
        return repository?.updateDocumentFields(docId, updates, historyAction, historyDetails)
            ?: localGuestStore.updateDocumentFields(docId, updates, historyAction, historyDetails)
    }

    private fun unwrapFirestoreCancellation(error: Throwable): Throwable {
        val firestoreErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreErr == null && error is CancellationException) throw error
        return firestoreErr ?: error
    }

    private companion object {
        const val TAG = "WorkspaceVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
