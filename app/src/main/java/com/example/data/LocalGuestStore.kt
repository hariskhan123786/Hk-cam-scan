package com.example.data

import android.content.Context
import com.example.model.AiSessionSummary
import com.example.model.DocumentHistoryEntry
import com.example.model.ScanDocument
import com.example.model.ScanFolder
import com.example.model.SharePermission
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class LocalGuestStore(private val context: Context) {

    private val mutex = Mutex()
    private val storeFile: File = File(context.filesDir, "hk_camscan_guest_workspace.json")

    private val _folders = MutableStateFlow<List<ScanFolder>>(emptyList())
    val foldersFlow: StateFlow<List<ScanFolder>> = _folders.asStateFlow()

    private val _documents = MutableStateFlow<List<ScanDocument>>(emptyList())
    val documentsFlow: StateFlow<List<ScanDocument>> = _documents.asStateFlow()

    private val _aiSessions = MutableStateFlow<List<AiSessionSummary>>(emptyList())
    val aiSessionsFlow: StateFlow<List<AiSessionSummary>> = _aiSessions.asStateFlow()

    private val _historyMap = MutableStateFlow<Map<String, List<DocumentHistoryEntry>>>(emptyMap())

    init {
        loadFromDiskSync()
    }

    fun observeHistory(docId: String): Flow<List<DocumentHistoryEntry>> =
        _historyMap.map { it[docId].orEmpty() }

    private fun nowTs(): Timestamp = Timestamp(System.currentTimeMillis() / 1000L, 0)

    suspend fun createFolder(name: String, colorHex: String, iconName: String): Result<String> {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Folder name cannot be empty."))
        return mutex.withLock {
            val id = "gf_${UUID.randomUUID().toString().take(10)}"
            val now = nowTs()
            val folder = ScanFolder(
                id = id,
                userId = "guest",
                name = clean,
                colorHex = colorHex.take(12).ifBlank { "#06B6D4" },
                iconName = iconName.take(40).ifBlank { "folder" },
                documentCount = 0L,
                createdAt = now,
                updatedAt = now
            )
            _folders.value = (_folders.value + folder).sortedBy { it.name.lowercase() }
            persistLocked()
            Result.success(id)
        }
    }

    suspend fun renameFolder(folderId: String, newName: String): Result<Unit> {
        val clean = newName.trim().take(60)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Invalid folder name."))
        return mutex.withLock {
            _folders.value = _folders.value.map {
                if (it.id == folderId) it.copy(name = clean, updatedAt = nowTs()) else it
            }.sortedBy { it.name.lowercase() }
            persistLocked()
            Result.success(Unit)
        }
    }

    suspend fun deleteFolder(folderId: String): Result<Unit> = mutex.withLock {
        _folders.value = _folders.value.filterNot { it.id == folderId }
        persistLocked()
        Result.success(Unit)
    }

    suspend fun saveNewDocument(doc: ScanDocument, historyAction: String = "Created"): Result<String> = mutex.withLock {
        val id = "gd_${UUID.randomUUID().toString().take(12)}"
        val now = nowTs()
        val stored = doc.copy(
            id = id,
            userId = "guest",
            title = doc.title.trim().take(120).ifBlank { "Scanned Document" },
            createdAt = now,
            updatedAt = now
        )
        _documents.value = listOf(stored) + _documents.value
        appendHistoryLocked(id, historyAction, "${stored.pageCount} page(s), ${stored.docType}")
        persistLocked()
        Result.success(id)
    }

    suspend fun updateDocumentFields(
        docId: String,
        updates: Map<String, Any>,
        historyAction: String? = null,
        historyDetails: String = ""
    ): Result<Unit> = mutex.withLock {
        val now = nowTs()
        _documents.value = _documents.value.map { d ->
            if (d.id != docId) d
            else d.copy(
                title = (updates["title"] as? String) ?: d.title,
                folderId = (updates["folderId"] as? String) ?: d.folderId,
                favorite = (updates["favorite"] as? Boolean) ?: d.favorite,
                trashed = (updates["trashed"] as? Boolean) ?: d.trashed,
                offlineCached = (updates["offlineCached"] as? Boolean) ?: d.offlineCached,
                tags = (updates["tags"] as? List<*>)?.filterIsInstance<String>() ?: d.tags,
                ocrText = (updates["ocrText"] as? String) ?: d.ocrText,
                detectedLanguage = (updates["detectedLanguage"] as? String) ?: d.detectedLanguage,
                localPdfPath = (updates["localPdfPath"] as? String) ?: d.localPdfPath,
                pageCount = (updates["pageCount"] as? Long) ?: d.pageCount,
                fileSizeBytes = (updates["fileSizeBytes"] as? Long) ?: d.fileSizeBytes,
                thumbnailBase64 = (updates["thumbnailBase64"] as? String) ?: d.thumbnailBase64,
                updatedAt = now
            )
        }.sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
        if (!historyAction.isNullOrBlank()) {
            appendHistoryLocked(docId, historyAction, historyDetails)
        }
        persistLocked()
        Result.success(Unit)
    }

    suspend fun duplicateDocument(source: ScanDocument): Result<String> {
        val copyDoc = source.copy(
            id = "",
            title = "${source.title.take(110)} (Copy)",
            shareEnabled = false,
            sharePermission = SharePermission.PRIVATE.name,
            shareToken = ""
        )
        return saveNewDocument(copyDoc, historyAction = "Duplicated")
    }

    suspend fun permanentlyDeleteDocument(doc: ScanDocument): Result<Unit> = mutex.withLock {
        _documents.value = _documents.value.filterNot { it.id == doc.id }
        _historyMap.value = _historyMap.value - doc.id
        persistLocked()
        Result.success(Unit)
    }

    suspend fun saveAiSession(
        documentId: String,
        documentTitle: String,
        taskType: String,
        prompt: String,
        response: String
    ): Result<Unit> = mutex.withLock {
        val entry = AiSessionSummary(
            id = "ga_${UUID.randomUUID().toString().take(10)}",
            userId = "guest",
            documentId = documentId,
            documentTitle = documentTitle.ifBlank { "Untitled" },
            taskType = taskType,
            prompt = prompt.take(4000),
            response = response.take(100_000),
            createdAt = nowTs()
        )
        _aiSessions.value = listOf(entry) + _aiSessions.value
        if (documentId.isNotBlank()) {
            appendHistoryLocked(documentId, "AI $taskType", prompt.take(120))
        }
        persistLocked()
        Result.success(Unit)
    }

    suspend fun exportUserDataJson(context: Context): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, "hk_camscan_guest_export_${System.currentTimeMillis()}.json")
        val root = serializeWorkspaceJson(
            folders = _folders.value,
            docs = _documents.value,
            aiSessions = _aiSessions.value,
            history = _historyMap.value
        )
        file.writeText(root.toString(2), Charsets.UTF_8)
        file
    }

    suspend fun clearAll(): Unit = mutex.withLock {
        _folders.value = emptyList()
        _documents.value = emptyList()
        _aiSessions.value = emptyList()
        _historyMap.value = emptyMap()
        if (storeFile.exists()) storeFile.delete()
    }

    /**
     * Migrates any documents, folders, and AI sessions created in Guest Mode into the user's
     * authenticated Cloud Firestore account upon sign-in, then clears local guest staging.
     */
    suspend fun migrateToCloudIfNeeded(scanRepository: ScanRepository): Int {
        val snapshotFolders: List<ScanFolder>
        val snapshotDocs: List<ScanDocument>
        val snapshotSessions: List<AiSessionSummary>
        mutex.withLock {
            snapshotFolders = _folders.value
            snapshotDocs = _documents.value
            snapshotSessions = _aiSessions.value
        }
        if (snapshotFolders.isEmpty() && snapshotDocs.isEmpty() && snapshotSessions.isEmpty()) {
            return 0
        }

        val folderIdMap = mutableMapOf<String, String>()
        for (folder in snapshotFolders) {
            val res = scanRepository.createFolder(folder.name, folder.colorHex, folder.iconName)
            res.onSuccess { newId -> folderIdMap[folder.id] = newId }
        }

        var migratedCount = 0
        val docIdMap = mutableMapOf<String, String>()
        for (doc in snapshotDocs.reversed()) {
            val mappedFolderId = folderIdMap[doc.folderId] ?: ""
            val res = scanRepository.saveNewDocument(
                doc.copy(id = "", folderId = mappedFolderId),
                historyAction = "Synced from Guest Mode"
            )
            if (res.isSuccess) {
                migratedCount++
                docIdMap[doc.id] = res.getOrNull().orEmpty()
            }
        }

        for (session in snapshotSessions.reversed()) {
            val mappedDocId = docIdMap[session.documentId] ?: session.documentId
            scanRepository.saveAiSession(
                documentId = mappedDocId,
                documentTitle = session.documentTitle,
                taskType = session.taskType,
                prompt = session.prompt,
                response = session.response
            )
        }

        if (migratedCount == snapshotDocs.size) {
            clearAll()
        }
        return migratedCount
    }

    private fun appendHistoryLocked(docId: String, action: String, details: String) {
        val current = _historyMap.value[docId].orEmpty()
        val entry = DocumentHistoryEntry(
            id = "gh_${UUID.randomUUID().toString().take(8)}",
            userId = "guest",
            action = action,
            details = details,
            createdAt = nowTs()
        )
        _historyMap.value = _historyMap.value + (docId to (listOf(entry) + current))
    }

    private suspend fun persistLocked() = withContext(Dispatchers.IO) {
        val root = serializeWorkspaceJson(
            folders = _folders.value,
            docs = _documents.value,
            aiSessions = _aiSessions.value,
            history = _historyMap.value
        )
        storeFile.writeText(root.toString(), Charsets.UTF_8)
    }

    private fun loadFromDiskSync() {
        if (!storeFile.exists()) return
        try {
            val root = JSONObject(storeFile.readText(Charsets.UTF_8))
            val foldersArr = root.optJSONArray("folders") ?: JSONArray()
            val parsedFolders = (0 until foldersArr.length()).map { i ->
                val o = foldersArr.getJSONObject(i)
                val ts = Timestamp(o.optLong("updatedAtSec", 0L), 0)
                ScanFolder(
                    id = o.optString("id"),
                    userId = "guest",
                    name = o.optString("name"),
                    colorHex = o.optString("colorHex", "#06B6D4"),
                    iconName = o.optString("iconName", "folder"),
                    createdAt = ts,
                    updatedAt = ts
                )
            }

            val docsArr = root.optJSONArray("documents") ?: JSONArray()
            val parsedDocs = (0 until docsArr.length()).map { i ->
                val o = docsArr.getJSONObject(i)
                val cTs = Timestamp(o.optLong("createdAtSec", 0L), 0)
                val uTs = Timestamp(o.optLong("updatedAtSec", 0L), 0)
                val tagsArr = o.optJSONArray("tags") ?: JSONArray()
                val pagePathsArr = o.optJSONArray("localPagePaths") ?: JSONArray()
                ScanDocument(
                    id = o.optString("id"),
                    userId = "guest",
                    title = o.optString("title"),
                    folderId = o.optString("folderId"),
                    docType = o.optString("docType", "SCAN"),
                    pageCount = o.optLong("pageCount", 1L),
                    fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                    ocrText = o.optString("ocrText"),
                    detectedLanguage = o.optString("detectedLanguage", "English"),
                    tags = (0 until tagsArr.length()).map { tagsArr.getString(it) },
                    favorite = o.optBoolean("favorite", false),
                    trashed = o.optBoolean("trashed", false),
                    offlineCached = o.optBoolean("offlineCached", true),
                    thumbnailBase64 = o.optString("thumbnailBase64"),
                    localPdfPath = o.optString("localPdfPath"),
                    localPagePaths = (0 until pagePathsArr.length()).map { pagePathsArr.getString(it) },
                    createdAt = cTs,
                    updatedAt = uTs
                )
            }

            val aiArr = root.optJSONArray("aiSessions") ?: JSONArray()
            val parsedAi = (0 until aiArr.length()).map { i ->
                val o = aiArr.getJSONObject(i)
                AiSessionSummary(
                    id = o.optString("id"),
                    userId = "guest",
                    documentId = o.optString("documentId"),
                    documentTitle = o.optString("documentTitle"),
                    taskType = o.optString("taskType"),
                    prompt = o.optString("prompt"),
                    response = o.optString("response"),
                    createdAt = Timestamp(o.optLong("createdAtSec", 0L), 0)
                )
            }

            val histObj = root.optJSONObject("history") ?: JSONObject()
            val parsedHist = mutableMapOf<String, List<DocumentHistoryEntry>>()
            histObj.keys().forEach { docId ->
                val arr = histObj.optJSONArray(docId) ?: JSONArray()
                parsedHist[docId] = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    DocumentHistoryEntry(
                        id = o.optString("id"),
                        userId = "guest",
                        action = o.optString("action"),
                        details = o.optString("details"),
                        createdAt = Timestamp(o.optLong("createdAtSec", 0L), 0)
                    )
                }
            }

            _folders.value = parsedFolders
            _documents.value = parsedDocs
            _aiSessions.value = parsedAi
            _historyMap.value = parsedHist
        } catch (_: Exception) {
            // Keep empty in-memory defaults if file is unreadable
        }
    }

    private fun serializeWorkspaceJson(
        folders: List<ScanFolder>,
        docs: List<ScanDocument>,
        aiSessions: List<AiSessionSummary>,
        history: Map<String, List<DocumentHistoryEntry>>
    ): JSONObject {
        return JSONObject().apply {
            put("folders", JSONArray().apply {
                folders.forEach { f ->
                    put(JSONObject().apply {
                        put("id", f.id)
                        put("name", f.name)
                        put("colorHex", f.colorHex)
                        put("iconName", f.iconName)
                        put("updatedAtSec", f.updatedAt?.seconds ?: 0L)
                    })
                }
            })
            put("documents", JSONArray().apply {
                docs.forEach { d ->
                    put(JSONObject().apply {
                        put("id", d.id)
                        put("title", d.title)
                        put("folderId", d.folderId)
                        put("docType", d.docType)
                        put("pageCount", d.pageCount)
                        put("fileSizeBytes", d.fileSizeBytes)
                        put("ocrText", d.ocrText)
                        put("detectedLanguage", d.detectedLanguage)
                        put("tags", JSONArray(d.tags))
                        put("favorite", d.favorite)
                        put("trashed", d.trashed)
                        put("offlineCached", d.offlineCached)
                        put("thumbnailBase64", d.thumbnailBase64)
                        put("localPdfPath", d.localPdfPath)
                        put("localPagePaths", JSONArray(d.localPagePaths))
                        put("createdAtSec", d.createdAt?.seconds ?: 0L)
                        put("updatedAtSec", d.updatedAt?.seconds ?: 0L)
                    })
                }
            })
            put("aiSessions", JSONArray().apply {
                aiSessions.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("documentId", s.documentId)
                        put("documentTitle", s.documentTitle)
                        put("taskType", s.taskType)
                        put("prompt", s.prompt)
                        put("response", s.response)
                        put("createdAtSec", s.createdAt?.seconds ?: 0L)
                    })
                }
            })
            put("history", JSONObject().apply {
                history.forEach { (docId, entries) ->
                    put(docId, JSONArray().apply {
                        entries.forEach { h ->
                            put(JSONObject().apply {
                                put("id", h.id)
                                put("action", h.action)
                                put("details", h.details)
                                put("createdAtSec", h.createdAt?.seconds ?: 0L)
                            })
                        }
                    })
                }
            })
        }
    }
}
