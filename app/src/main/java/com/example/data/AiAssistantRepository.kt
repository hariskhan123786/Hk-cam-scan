package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AiTaskType
import com.example.model.ExtractedEntitiesResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiAssistantRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class AiAssistantRepository {

    private fun createTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "You are HK CamScan AI, a precise, helpful document intelligence assistant. " +
                        "Always base your answers strictly on the provided document text or page images. " +
                        "If information is missing from the document, clearly state that it is not found in the document."
                )
            },
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createTextModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createTextModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val entitySchema by lazy {
        Schema.obj(
            properties = mapOf(
                "summary" to Schema.string(description = "One-sentence summary of the document"),
                "names" to Schema.array(
                    items = Schema.string(),
                    description = "People, organizations, and entities mentioned"
                ),
                "dates" to Schema.array(
                    items = Schema.string(),
                    description = "Dates, deadlines, and timeframes mentioned"
                ),
                "amounts" to Schema.array(
                    items = Schema.string(),
                    description = "Monetary amounts, totals, invoices, or key quantities"
                ),
                "actionItems" to Schema.array(
                    items = Schema.string(),
                    description = "Actionable obligations or next steps"
                )
            )
        )
    }

    private fun entityConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = entitySchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryEntityModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = entityConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackEntityModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = entityConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryModel,
        fallback: GenerativeModel = fallbackModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun streamDocumentTask(
        taskType: AiTaskType,
        documentTitle: String,
        documentText: String,
        pageImages: List<Bitmap>,
        targetLanguage: String = "Spanish"
    ): Flow<String> = flow {
        val taskInstruction = when (taskType) {
            AiTaskType.SUMMARIZE -> "Provide a clear, structured executive summary of this document with key takeaways."
            AiTaskType.EXPLAIN -> "Explain this document in plain, everyday language so anyone can understand every clause or concept."
            AiTaskType.KEY_POINTS -> "Extract the most important bullet points, decisions, and obligations from this document."
            AiTaskType.STUDY_NOTES -> "Create well-organized study notes with headings, key definitions, and takeaways from this document."
            AiTaskType.QUIZ -> "Generate 5 thoughtful review questions with concise answers based strictly on this document."
            AiTaskType.TRANSLATE -> "Translate the full content of this document accurately into $targetLanguage, preserving paragraph structure."
            AiTaskType.EXTRACT_ENTITIES -> "List all people/organizations, dates/deadlines, monetary amounts, and key identifiers found in this document."
            AiTaskType.DRAFT_EMAIL -> "Draft a polished, professional email summarizing or responding to the contents of this document."
        }

        val prompt = buildDocumentContent(
            instruction = "$taskInstruction\n\nDocument Title: $documentTitle",
            documentText = documentText,
            pageImages = pageImages
        )

        val accumulated = StringBuilder()
        runWithFallback { model ->
            accumulated.clear()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("AI model returned an empty response.")
        }
    }

    suspend fun askDocumentQuestion(
        documentTitle: String,
        documentText: String,
        pageImages: List<Bitmap>,
        history: List<Pair<String, String>>,
        question: String
    ): String {
        val chatHistory = mutableListOf<Content>()
        val contextContent = buildDocumentContent(
            instruction = "Reference document '$documentTitle' for all following questions.",
            documentText = documentText,
            pageImages = pageImages
        )
        chatHistory += Content(role = "user", parts = contextContent.parts)
        chatHistory += content("model") {
            text("Understood. I have reviewed '$documentTitle' and will answer strictly from its content.")
        }
        history.forEach { (role, msg) ->
            chatHistory += content(role) { text(msg) }
        }

        return runWithFallback { model ->
            val chat = model.startChat(history = chatHistory)
            val sb = StringBuilder()
            chat.sendMessageStream(question).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString().also {
                if (it.isBlank()) throw IllegalStateException("Empty answer received from model.")
            }
        }
    }

    suspend fun extractStructuredEntities(
        documentTitle: String,
        documentText: String,
        pageImages: List<Bitmap>
    ): ExtractedEntitiesResult {
        val prompt = buildDocumentContent(
            instruction = "Extract structured entities (summary, names, dates, amounts, actionItems) from document '$documentTitle'.",
            documentText = documentText,
            pageImages = pageImages
        )

        val jsonString = runWithFallback(
            primary = primaryEntityModel,
            fallback = fallbackEntityModel
        ) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Model returned empty structured output.")
        }

        val json = JSONObject(jsonString)
        fun readList(key: String): List<String> {
            val arr = json.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }
        return ExtractedEntitiesResult(
            summary = json.optString("summary", ""),
            names = readList("names"),
            dates = readList("dates"),
            amounts = readList("amounts"),
            actionItems = readList("actionItems")
        )
    }

    suspend fun translateText(text: String, targetLanguage: String): String {
        val prompt = "Translate the following document text into $targetLanguage. Preserve paragraphs and formatting:\n\n${text.take(15000)}"
        return runWithFallback { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString().ifBlank { throw IllegalStateException("Translation returned empty output.") }
        }
    }

    private fun buildDocumentContent(
        instruction: String,
        documentText: String,
        pageImages: List<Bitmap>
    ): Content = content {
        text(instruction)
        if (documentText.isNotBlank()) {
            text("\n--- Document OCR / Extracted Text ---\n${documentText.take(20000)}")
        }
        pageImages.take(3).forEach { bmp ->
            val maxDim = 1100
            val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * ratio).toInt().coerceAtLeast(100),
                    (bmp.height * ratio).toInt().coerceAtLeast(100),
                    true
                )
            } else {
                bmp
            }
            image(scaled)
        }
    }
}
