package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class PlanTier { FREE, PRO }
enum class DocType { SCAN, PDF, IMPORTED }
enum class SharePermission { PRIVATE, VIEW, COMMENT }
enum class SortOption(val label: String) { DATE_DESC("Newest"), NAME_ASC("Name A–Z"), SIZE_DESC("Largest") }
enum class LibraryViewMode { GRID, LIST }

enum class EnhancementFilter(val label: String) {
    ORIGINAL("Original"),
    AUTO_ENHANCE("Auto Enhance"),
    MAGIC_COLOR("Magic Color"),
    BLACK_WHITE("B&W Scan"),
    GRAYSCALE("Grayscale"),
    DOC_CLARITY("Clarity"),
    REMOVE_SHADOWS("No Shadows"),
    REMOVE_NOISE("Denoise"),
    HIGH_CONTRAST("Contrast+")
}

enum class AiTaskType(val label: String, val description: String) {
    SUMMARIZE("Summarize", "Executive summary of key takeaways"),
    EXPLAIN("Explain Simply", "Break down complex legal or technical terms"),
    KEY_POINTS("Key Points", "Bulleted action items & highlights"),
    STUDY_NOTES("Study Notes", "Structured revision notes & definitions"),
    QUIZ("Generate Quiz", "Practice questions with answers from document"),
    TRANSLATE("Translate", "Translate text into target language"),
    EXTRACT_ENTITIES("Extract Data", "Extract names, dates, and monetary amounts"),
    DRAFT_EMAIL("Draft Email", "Compose a professional email from this document")
}

enum class PdfToolType(
    val title: String,
    val subtitle: String,
    val category: String
) {
    IMAGE_TO_PDF("Image to PDF", "Convert photos or scans into a multi-page PDF", "Convert"),
    PDF_TO_IMAGES("PDF to Images", "Export every PDF page as crisp PNG/JPEG images", "Convert"),
    PDF_TO_WORD("PDF to Word", "Extract content into an editable .docx file", "Convert"),
    PDF_TO_TEXT("PDF to Text", "Extract clean plain text from PDF pages", "Convert"),
    MERGE_PDFS("Merge PDFs", "Combine multiple PDF documents into one", "Organize"),
    SPLIT_PDF("Split PDF", "Extract a page range or split into separate PDFs", "Organize"),
    COMPRESS_PDF("Compress PDF", "Reduce PDF file size while keeping readability", "Optimize"),
    ROTATE_PAGES("Rotate Pages", "Rotate all or selected PDF pages by 90°/180°/270°", "Organize"),
    DELETE_PAGES("Delete Pages", "Remove unwanted pages from a PDF document", "Organize"),
    REORDER_PAGES("Reorder Pages", "Rearrange page sequence in a PDF", "Organize"),
    ADD_PAGES("Add PDF Pages", "Insert scanned images or PDF pages into a PDF", "Organize"),
    PROTECT_PDF("Password Protect", "Encrypt PDF with a password", "Security"),
    UNLOCK_PDF("Remove Password", "Decrypt an authorized password-protected PDF", "Security"),
    ANNOTATE_PDF("PDF Annotations", "Add callout notes and margin annotations", "Edit"),
    HIGHLIGHT_PDF("PDF Highlighting", "Highlight key lines on PDF pages", "Edit"),
    DRAW_PDF("PDF Drawing", "Freehand pen & markup strokes on PDF pages", "Edit"),
    ADD_TEXT_PDF("Add Text to PDF", "Place custom text blocks onto any page", "Edit"),
    INSERT_IMAGE_PDF("Insert Image", "Embed stamps, logos, or photos into a PDF", "Edit"),
    WATERMARK_PDF("PDF Watermark", "Stamp diagonal text watermarks across pages", "Edit"),
    PAGE_NUMBERS_PDF("Page Numbering", "Add formatted page numbers to every page", "Edit"),
    DIGITAL_SIGNATURE("Digital Signature", "Draw and sign directly onto any PDF page", "Security"),
    PRINT_PDF("Print PDF", "Send document directly to Android Print services", "Export"),
    SHARE_PDF("Share PDF", "Share PDF file or manage cloud share link", "Export")
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val planTier: String = PlanTier.FREE.name,
    val storageUsedBytes: Long = 0L,
    val storageLimitBytes: Long = 524_288_000L, // 500 MB Free tier
    val scanCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScanFolder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val colorHex: String = "#06B6D4",
    val iconName: String = "folder",
    val documentCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScanDocument(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val folderId: String = "",
    val docType: String = DocType.SCAN.name,
    val pageCount: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val ocrText: String = "",
    val detectedLanguage: String = "English",
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    val trashed: Boolean = false,
    val offlineCached: Boolean = true,
    val thumbnailBase64: String = "",
    val localPdfPath: String = "",
    val localPagePaths: List<String> = emptyList(),
    val shareEnabled: Boolean = false,
    val sharePermission: String = SharePermission.PRIVATE.name,
    val shareToken: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DocumentHistoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val action: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AiSessionSummary(
    @DocumentId val id: String = "",
    val userId: String = "",
    val documentId: String = "",
    val documentTitle: String = "",
    val taskType: String = "",
    val prompt: String = "",
    val response: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedLink(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val documentId: String = "",
    val title: String = "",
    val ocrText: String = "",
    val permission: String = SharePermission.VIEW.name,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class CapturedPageDraft(
    val id: String,
    val originalPath: String,
    val processedPath: String,
    val corners: List<NormalizedPoint> = listOf(
        NormalizedPoint(0.08f, 0.08f),
        NormalizedPoint(0.92f, 0.08f),
        NormalizedPoint(0.92f, 0.92f),
        NormalizedPoint(0.08f, 0.92f)
    ),
    val filter: EnhancementFilter = EnhancementFilter.AUTO_ENHANCE,
    val brightness: Float = 0f,
    val contrast: Float = 1.0f,
    val sharpness: Float = 0f,
    val rotationDegrees: Int = 0
)

data class NormalizedPoint(val x: Float, val y: Float)

data class ExtractedEntitiesResult(
    val summary: String = "",
    val names: List<String> = emptyList(),
    val dates: List<String> = emptyList(),
    val amounts: List<String> = emptyList(),
    val actionItems: List<String> = emptyList()
)
