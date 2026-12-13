package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class OcrLanguageMode(val label: String) {
    AUTO_ENGLISH("English / Latin (On-Device)"),
    HINDI("Hindi / Devanagari (On-Device)"),
    URDU_ARABIC_AI("Urdu / Arabic / Multilingual (Gemini Vision)"),
    MULTI_STRUCTURED_AI("Structured Layout & Headings (Gemini Vision)")
}

data class OcrExtractionResult(
    val text: String,
    val detectedLanguage: String,
    val headings: List<String>,
    val engineUsed: String
)

class OcrEngine(private val context: Context) {

    private val primaryVisionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackVisionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    suspend fun recognizeFromBitmaps(
        bitmaps: List<Bitmap>,
        mode: OcrLanguageMode
    ): OcrExtractionResult {
        if (bitmaps.isEmpty()) {
            return OcrExtractionResult("", "Unknown", emptyList(), "None")
        }

        return when (mode) {
            OcrLanguageMode.AUTO_ENGLISH -> runOnDeviceOcr(bitmaps, useDevanagari = false)
            OcrLanguageMode.HINDI -> runOnDeviceOcr(bitmaps, useDevanagari = true)
            OcrLanguageMode.URDU_ARABIC_AI, OcrLanguageMode.MULTI_STRUCTURED_AI ->
                runGeminiVisionOcr(bitmaps, mode)
        }
    }

    private suspend fun runOnDeviceOcr(
        bitmaps: List<Bitmap>,
        useDevanagari: Boolean
    ): OcrExtractionResult = withContext(Dispatchers.Default) {
        val recognizer = if (useDevanagari) {
            TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        } else {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        }
        try {
            val allParagraphs = mutableListOf<String>()
            val detectedHeadings = mutableListOf<String>()
            val langCounts = mutableMapOf<String, Int>()

            bitmaps.forEachIndexed { pageIndex, bmp ->
                val inputImage = InputImage.fromBitmap(bmp, 0)
                val visionText: Text = recognizer.process(inputImage).await()
                if (bitmaps.size > 1 && visionText.text.isNotBlank()) {
                    allParagraphs += "--- Page ${pageIndex + 1} ---"
                }
                val heights = visionText.textBlocks.flatMap { it.lines }
                    .mapNotNull { it.boundingBox?.height() }
                val avgHeight = if (heights.isNotEmpty()) heights.average() else 24.0

                for (block in visionText.textBlocks) {
                    val blockText = block.lines.joinToString("\n") { it.text }.trim()
                    if (blockText.isNotEmpty()) {
                        allParagraphs += blockText
                    }
                    for (line in block.lines) {
                        val lang = line.recognizedLanguage
                        if (lang.isNotBlank() && lang != "und") {
                            langCounts[lang] = (langCounts[lang] ?: 0) + 1
                        }
                        val lineHeight = line.boundingBox?.height() ?: 0
                        if (lineHeight > avgHeight * 1.25 && line.text.length in 3..80) {
                            detectedHeadings += line.text.trim()
                        }
                    }
                }
            }

            val topLangCode = langCounts.maxByOrNull { it.value }?.key
            val languageName = when {
                useDevanagari -> "Hindi"
                topLangCode == "en" -> "English"
                topLangCode == "es" -> "Spanish"
                topLangCode == "fr" -> "French"
                topLangCode == "de" -> "German"
                !topLangCode.isNullOrBlank() -> topLangCode.uppercase()
                else -> "English"
            }

            OcrExtractionResult(
                text = allParagraphs.joinToString("\n\n").trim(),
                detectedLanguage = languageName,
                headings = detectedHeadings.distinct(),
                engineUsed = if (useDevanagari) "ML Kit Devanagari" else "ML Kit On-Device"
            )
        } finally {
            recognizer.close()
        }
    }

    private suspend fun runGeminiVisionOcr(
        bitmaps: List<Bitmap>,
        mode: OcrLanguageMode
    ): OcrExtractionResult {
        val scaledImages = bitmaps.take(6).map { bmp ->
            val maxDim = 1400
            if (bmp.width > maxDim || bmp.height > maxDim) {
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
        }

        val instruction = if (mode == OcrLanguageMode.URDU_ARABIC_AI) {
            "Transcribe ALL text from these scanned document pages accurately. Support Urdu, Arabic, English, Hindi, or any script shown. Preserve paragraph breaks and headings. On the very first line output `LANGUAGE: <detected language name>`, then a blank line, then the full transcribed text only."
        } else {
            "Extract ALL text from these document images while preserving headings (prefix headings with `# `), bullet lists, tables as readable lines, and paragraph breaks. On the very first line output `LANGUAGE: <detected language name>`, then a blank line, then the extracted document text."
        }

        val promptContent = content {
            text(instruction)
            scaledImages.forEach { image(it) }
        }

        val rawResponse = runWithFallback { model ->
            val sb = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString()
        }

        val lines = rawResponse.lines()
        val firstLine = lines.firstOrNull().orEmpty()
        val detectedLang = if (firstLine.startsWith("LANGUAGE:", ignoreCase = true)) {
            firstLine.substringAfter(":").trim().ifBlank { "Multilingual" }
        } else {
            "Multilingual"
        }
        val body = if (firstLine.startsWith("LANGUAGE:", ignoreCase = true)) {
            lines.drop(1).joinToString("\n").trim()
        } else {
            rawResponse.trim()
        }
        val headings = body.lines()
            .filter { it.trimStart().startsWith("#") }
            .map { it.trimStart('#', ' ') }
            .filter { it.isNotBlank() }

        return OcrExtractionResult(
            text = body,
            detectedLanguage = detectedLang,
            headings = headings,
            engineUsed = "Gemini Multimodal OCR"
        )
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(25_000L) { block(primaryVisionModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w("OcrEngine", "Primary Vision OCR timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransient(e)) throw e
            Log.w("OcrEngine", "Primary Vision OCR transient error; falling back", e)
        }
        return withTimeout(35_000L) { block(fallbackVisionModel) }
    }

    private fun isTransient(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) return false
            return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                listOf("unavailable", "overloaded", "quota", "rate limit", "deadline exceeded").any { it in msg }
        }
        return false
    }

    suspend fun exportToTxt(title: String, text: String): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = title.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(40).ifBlank { "document" }
        val file = File(dir, "${safeName}_${UUID.randomUUID().toString().take(6)}.txt")
        file.writeText(text, Charsets.UTF_8)
        file
    }

    suspend fun exportToDocx(title: String, text: String): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = title.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(40).ifBlank { "document" }
        val file = File(dir, "${safeName}_${UUID.randomUUID().toString().take(6)}.docx")

        fun escapeXml(input: String): String = input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        val paragraphsXml = buildString {
            append("<w:p><w:r><w:rPr><w:b/><w:sz w:val=\"32\"/></w:rPr><w:t>")
            append(escapeXml(title))
            append("</w:t></w:r></w:p>")
            text.split("\n").forEach { line ->
                append("<w:p><w:r><w:t xml:space=\"preserve\">")
                append(escapeXml(line))
                append("</w:t></w:r></w:p>")
            }
        }

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val docRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"/>"""

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $paragraphsXml
    <w:sectPr/>
  </w:body>
</w:document>"""

        ZipOutputStream(FileOutputStream(file)).use { zos ->
            fun addEntry(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            addEntry("[Content_Types].xml", contentTypes)
            addEntry("_rels/.rels", rels)
            addEntry("word/_rels/document.xml.rels", docRels)
            addEntry("word/document.xml", documentXml)
        }
        file
    }
}
