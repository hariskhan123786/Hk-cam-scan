package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.model.AiSessionSummary
import com.example.model.DocumentHistoryEntry
import com.example.model.PlanTier
import com.example.model.ScanDocument
import com.example.model.ScanFolder
import com.example.model.SharePermission
import com.example.model.SharedLink
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class ScanRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun foldersCol(uid: String) = userDoc(uid).collection("folders")
    private fun docsCol(uid: String) = userDoc(uid).collection("documents")
    private fun aiSessionsCol(uid: String) = userDoc(uid).collection("ai_sessions")
    private fun sharedLinksCol() = db.collection("shared_links")

    suspend fun ensureUserProfile(): Result<UserProfile> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val snap = userDoc(uid).get().await()
            if (snap.exists()) {
                val existing = snap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfile(userId = uid)
                Result.success(existing)
            } else {
                val user = auth.currentUser
                val name = user?.displayName?.take(80)?.ifBlank { "HK CamScan User" } ?: "HK CamScan User"
                val email = user?.email?.take(120) ?: ""
                val photoUrl = user?.photoUrl?.toString()?.take(500)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to name,
                    "email" to email,
                    "photoUrl" to photoUrl,
                    "planTier" to PlanTier.FREE.name,
                    "storageUsedBytes" to 0L,
                    "storageLimitBytes" to 524_288_000L,
                    "scanCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>

                userDoc(uid).set(payload).await()
                val createdSnap = userDoc(uid).get().await()
                val created = createdSnap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfile(userId = uid, displayName = name, email = email)
                Result.success(created)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            userDoc(userId).snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    fun observeFolders(userId: String): Flow<List<ScanFolder>> = flow {
        val path = "users/$userId/folders"
        emitAll(
            foldersCol(userId).snapshots()
                .map { snap ->
                    snap.toObjects(ScanFolder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase() }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeDocuments(userId: String): Flow<List<ScanDocument>> = flow {
        val path = "users/$userId/documents"
        emitAll(
            docsCol(userId).snapshots()
                .map { snap ->
                    snap.toObjects(ScanDocument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeDocumentHistory(userId: String, docId: String): Flow<List<DocumentHistoryEntry>> = flow {
        val path = "users/$userId/documents/$docId/history"
        emitAll(
            docsCol(userId).document(docId).collection("history").snapshots()
                .map { snap ->
                    snap.toObjects(DocumentHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeAiSessions(userId: String): Flow<List<AiSessionSummary>> = flow {
        val path = "users/$userId/ai_sessions"
        emitAll(
            aiSessionsCol(userId).snapshots()
                .map { snap ->
                    snap.toObjects(AiSessionSummary::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeSharedLinks(userId: String): Flow<List<SharedLink>> = flow {
        val path = "shared_links"
        emitAll(
            sharedLinksCol()
                .whereEqualTo("ownerId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SharedLink::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndLog(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun createFolder(name: String, colorHex: String = "#06B6D4", iconName: String = "folder"): Result<String> {
        var path = "users/unknown/folders"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "Folder name cannot be empty." }
            val ref = foldersCol(uid).document()
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "colorHex" to colorHex.take(12).ifBlank { "#06B6D4" },
                "iconName" to iconName.take(40).ifBlank { "folder" },
                "documentCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameFolder(folderId: String, newName: String): Result<Unit> {
        var path = "users/unknown/folders/$folderId"
        return try {
            val uid = requireUserId()
            val cleanName = newName.trim().take(60)
            require(folderId.isNotBlank() && cleanName.isNotEmpty()) { "Invalid folder name." }
            val ref = foldersCol(uid).document(folderId)
            path = ref.path
            ref.update(
                mapOf(
                    "name" to cleanName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFolder(folderId: String): Result<Unit> {
        var path = "users/unknown/folders/$folderId"
        return try {
            val uid = requireUserId()
            val ref = foldersCol(uid).document(folderId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveNewDocument(doc: ScanDocument, historyAction: String = "Created"): Result<String> {
        var path = "users/unknown/documents"
        return try {
            val uid = requireUserId()
            val ref = docsCol(uid).document()
            path = ref.path
            val safeTitle = doc.title.trim().take(120).ifBlank { "Scanned Document" }
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "folderId" to doc.folderId.take(128),
                "docType" to doc.docType,
                "pageCount" to doc.pageCount.coerceIn(0L, 500L),
                "fileSizeBytes" to doc.fileSizeBytes.coerceAtLeast(0L),
                "ocrText" to doc.ocrText.take(200_000),
                "detectedLanguage" to doc.detectedLanguage.take(40).ifBlank { "English" },
                "tags" to doc.tags.take(15),
                "favorite" to doc.favorite,
                "trashed" to doc.trashed,
                "offlineCached" to doc.offlineCached,
                "thumbnailBase64" to doc.thumbnailBase64.take(120_000),
                "localPdfPath" to doc.localPdfPath.take(350),
                "localPagePaths" to doc.localPagePaths.take(100),
                "shareEnabled" to doc.shareEnabled,
                "sharePermission" to doc.sharePermission,
                "shareToken" to doc.shareToken.take(64),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            appendHistory(uid, ref.id, historyAction, "${doc.pageCount} page(s), ${doc.docType}")
            updateUserStorageCounters(uid, deltaBytes = doc.fileSizeBytes, deltaScans = 1L)
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDocumentFields(
        docId: String,
        updates: Map<String, Any>,
        historyAction: String? = null,
        historyDetails: String = ""
    ): Result<Unit> {
        var path = "users/unknown/documents/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID must not be blank." }
            val ref = docsCol(uid).document(docId)
            path = ref.path
            val safeUpdates = updates.toMutableMap().apply {
                remove("id")
                remove("userId")
                remove("createdAt")
                put("updatedAt", FieldValue.serverTimestamp())
            }
            ref.update(safeUpdates).await()
            if (!historyAction.isNullOrBlank()) {
                appendHistory(uid, docId, historyAction, historyDetails)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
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

    suspend fun permanentlyDeleteDocument(doc: ScanDocument): Result<Unit> {
        var path = "users/unknown/documents/${doc.id}"
        return try {
            val uid = requireUserId()
            val ref = docsCol(uid).document(doc.id)
            path = ref.path
            ref.delete().await()
            if (doc.shareToken.isNotBlank()) {
                runCatching { sharedLinksCol().document(doc.shareToken).delete().await() }
            }
            updateUserStorageCounters(uid, deltaBytes = -doc.fileSizeBytes.coerceAtLeast(0L), deltaScans = 0L)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createOrUpdateShareLink(
        doc: ScanDocument,
        permission: SharePermission,
        active: Boolean
    ): Result<String> {
        var path = "shared_links"
        return try {
            val uid = requireUserId()
            val token = doc.shareToken.ifBlank {
                "sp_${UUID.randomUUID().toString().replace("-", "").take(18)}"
            }
            val linkRef = sharedLinksCol().document(token)
            path = linkRef.path
            val existing = linkRef.get().await()
            if (existing.exists()) {
                linkRef.update(
                    mapOf(
                        "title" to doc.title.take(120).ifBlank { "Shared Document" },
                        "ocrText" to doc.ocrText.take(200_000),
                        "permission" to if (permission == SharePermission.PRIVATE) SharePermission.VIEW.name else permission.name,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                linkRef.set(
                    mapOf(
                        "ownerId" to uid,
                        "documentId" to doc.id,
                        "title" to doc.title.take(120).ifBlank { "Shared Document" },
                        "ocrText" to doc.ocrText.take(200_000),
                        "permission" to if (permission == SharePermission.PRIVATE) SharePermission.VIEW.name else permission.name,
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            docsCol(uid).document(doc.id).update(
                mapOf(
                    "shareEnabled" to active,
                    "sharePermission" to if (active) permission.name else SharePermission.PRIVATE.name,
                    "shareToken" to token,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendHistory(uid, doc.id, "Cloud Share Updated", if (active) "Link active (${permission.name})" else "Link disabled")
            Result.success(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveAiSession(
        documentId: String,
        documentTitle: String,
        taskType: String,
        prompt: String,
        response: String
    ): Result<Unit> {
        var path = "users/unknown/ai_sessions"
        return try {
            val uid = requireUserId()
            val ref = aiSessionsCol(uid).document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "documentId" to documentId.take(128),
                    "documentTitle" to documentTitle.take(120).ifBlank { "Untitled" },
                    "taskType" to taskType.take(40).ifBlank { "AI" },
                    "prompt" to prompt.take(4000),
                    "response" to response.take(100_000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (documentId.isNotBlank()) {
                appendHistory(uid, documentId, "AI $taskType", prompt.take(120))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun exportUserDataJson(context: Context, docs: List<ScanDocument>, folders: List<ScanFolder>): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "exports").apply { mkdirs() }
            val file = File(dir, "hk_camscan_export_${System.currentTimeMillis()}.json")
            val root = JSONObject().apply {
                put("exportedAt", System.currentTimeMillis())
                put("userId", auth.currentUser?.uid ?: "")
                put("email", auth.currentUser?.email ?: "")
                put("folders", JSONArray().apply {
                    folders.forEach { f ->
                        put(JSONObject().apply {
                            put("id", f.id)
                            put("name", f.name)
                            put("colorHex", f.colorHex)
                        })
                    }
                })
                put("documents", JSONArray().apply {
                    docs.forEach { d ->
                        put(JSONObject().apply {
                            put("id", d.id)
                            put("title", d.title)
                            put("docType", d.docType)
                            put("pageCount", d.pageCount)
                            put("fileSizeBytes", d.fileSizeBytes)
                            put("detectedLanguage", d.detectedLanguage)
                            put("ocrText", d.ocrText)
                        })
                    }
                })
            }
            file.writeText(root.toString(2), Charsets.UTF_8)
            file
        }

    suspend fun deleteAllUserCloudData(): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val docSnaps = docsCol(uid).get().await()
            docSnaps.documents.forEach { it.reference.delete().await() }
            val folderSnaps = foldersCol(uid).get().await()
            folderSnaps.documents.forEach { it.reference.delete().await() }
            val aiSnaps = aiSessionsCol(uid).get().await()
            aiSnaps.documents.forEach { it.reference.delete().await() }
            val linkSnaps = sharedLinksCol().whereEqualTo("ownerId", uid).get().await()
            linkSnaps.documents.forEach { it.reference.delete().await() }
            userDoc(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun appendHistory(uid: String, docId: String, action: String, details: String) {
        try {
            val ref = docsCol(uid).document(docId).collection("history").document()
            ref.set(
                mapOf(
                    "userId" to uid,
                    "action" to action.take(60).ifBlank { "Updated" },
                    "details" to details.take(300),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ScanRepository", "Non-fatal history append error: ${e.message}")
        }
    }

    private suspend fun updateUserStorageCounters(uid: String, deltaBytes: Long, deltaScans: Long) {
        try {
            val snap = userDoc(uid).get().await()
            if (snap.exists()) {
                val currentBytes = snap.getLong("storageUsedBytes") ?: 0L
                val currentScans = snap.getLong("scanCount") ?: 0L
                userDoc(uid).update(
                    mapOf(
                        "storageUsedBytes" to (currentBytes + deltaBytes).coerceAtLeast(0L),
                        "scanCount" to (currentScans + deltaScans).coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ScanRepository", "Storage counter update failed: ${e.message}")
        }
    }

    private fun unwrapAndLog(error: Throwable, op: OperationType, path: String, userId: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(ex, op, path)
        }
    }
}
