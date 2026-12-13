package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.model.NormalizedPoint
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class PdfStroke(
    val points: List<NormalizedPoint>,
    val colorInt: Int,
    val strokeWidth: Float
)

data class PdfHighlightBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val colorInt: Int
)

data class PdfTextOverlay(
    val text: String,
    val x: Float,
    val y: Float,
    val fontSize: Float = 16f,
    val isAnnotation: Boolean = false
)

class PdfToolkitEngine(private val context: Context) {

    @Volatile
    private var pdfBoxInitialized = false

    private fun ensurePdfBox() {
        if (!pdfBoxInitialized) {
            synchronized(this) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    pdfBoxInitialized = true
                }
            }
        }
    }

    private fun pdfDir(): File = File(context.filesDir, "pdfs").apply { mkdirs() }
    private fun exportsDir(): File = File(context.filesDir, "exports").apply { mkdirs() }

    private fun newPdfFile(prefix: String): File {
        val safe = prefix.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(36).ifBlank { "scanpro" }
        return File(pdfDir(), "${safe}_${UUID.randomUUID().toString().take(8)}.pdf")
    }

    suspend fun importPdfFromUri(uri: Uri, titleHint: String = "Imported"): File? = withContext(Dispatchers.IO) {
        try {
            val outFile = newPdfFile(titleHint)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            if (outFile.length() == 0L) {
                outFile.delete()
                return@withContext null
            }
            outFile
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getPdfPageCount(pdfPath: String): Int = withContext(Dispatchers.IO) {
        val file = File(pdfPath)
        if (!file.exists()) return@withContext 0
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        } catch (_: Exception) {
            try {
                ensurePdfBox()
                PDDocument.load(file).use { it.numberOfPages }
            } catch (_: Exception) {
                0
            }
        }
    }

    suspend fun renderPdfPage(pdfPath: String, pageIndex: Int, targetWidth: Int = 1080): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = File(pdfPath)
            if (!file.exists()) return@withContext null
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (pageIndex !in 0 until renderer.pageCount) return@withContext null
                        renderer.openPage(pageIndex).use { page ->
                            val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                            val w = (page.width * scale).toInt().coerceIn(200, 2200)
                            val h = (page.height * scale).toInt().coerceIn(200, 3000)
                            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bitmap)
                            canvas.drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

    // 1. Image to PDF
    suspend fun imagesToPdf(imagePaths: List<String>, title: String): File = withContext(Dispatchers.IO) {
        ensurePdfBox()
        val outFile = newPdfFile(title)
        PDDocument().use { doc ->
            for (path in imagePaths) {
                val bmp = DocumentImageProcessor.decodeSampledBitmap(path, 1650, 2200) ?: continue
                val pageRect = PDRectangle(PDRectangle.A4.width, PDRectangle.A4.height)
                val page = PDPage(pageRect)
                doc.addPage(page)

                val pdImage = JPEGFactory.createFromImage(doc, bmp, 0.88f)
                val scale = minOf(pageRect.width / bmp.width, pageRect.height / bmp.height)
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val x = (pageRect.width - drawW) / 2f
                val y = (pageRect.height - drawH) / 2f

                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(pdImage, x, y, drawW, drawH)
                }
                bmp.recycle()
            }
            doc.save(outFile)
        }
        outFile
    }

    // 2. PDF to Images
    suspend fun pdfToImages(pdfPath: String): List<File> = withContext(Dispatchers.IO) {
        val file = File(pdfPath)
        if (!file.exists()) return@withContext emptyList()
        val outFiles = mutableListOf<File>()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val w = (page.width * 2).coerceIn(600, 1800)
                        val h = (page.height * 2).coerceIn(800, 2400)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val outImg = File(exportsDir(), "page_${i + 1}_${UUID.randomUUID().toString().take(6)}.jpg")
                        FileOutputStream(outImg).use { fos -> bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos) }
                        bmp.recycle()
                        outFiles += outImg
                    }
                }
            }
        }
        outFiles
    }

    // 3. PDF to Word (.docx)
    suspend fun pdfToWord(pdfPath: String, title: String, ocrEngine: OcrEngine): File = withContext(Dispatchers.IO) {
        val extracted = pdfToText(pdfPath)
        val finalText = if (extracted.isNotBlank()) {
            extracted
        } else {
            val imgs = pdfToImages(pdfPath).mapNotNull { DocumentImageProcessor.decodeSampledBitmap(it.absolutePath, 1400, 1400) }
            val ocr = ocrEngine.recognizeFromBitmaps(imgs, OcrLanguageMode.AUTO_ENGLISH)
            imgs.forEach { it.recycle() }
            ocr.text
        }
        ocrEngine.exportToDocx(title, finalText)
    }

    // 4. PDF to Text
    suspend fun pdfToText(pdfPath: String): String = withContext(Dispatchers.IO) {
        ensurePdfBox()
        val file = File(pdfPath)
        if (!file.exists()) return@withContext ""
        PDDocument.load(file).use { doc ->
            PDFTextStripper().getText(doc).trim()
        }
    }

    // 5. Merge PDFs
    suspend fun mergePdfs(pdfPaths: List<String>, title: String): File = withContext(Dispatchers.IO) {
        ensurePdfBox()
        require(pdfPaths.size >= 2) { "Select at least 2 PDF files to merge." }
        val outFile = newPdfFile(title)
        val merger = PDFMergerUtility()
        merger.destinationFileName = outFile.absolutePath
        pdfPaths.forEach { path ->
            val f = File(path)
            if (f.exists()) merger.addSource(f)
        }
        merger.mergeDocuments(MemoryUsageSetting.setupMainMemoryOnly())
        outFile
    }

    // 6. Split PDF
    suspend fun splitPdf(pdfPath: String, startPage1Based: Int, endPage1Based: Int, title: String): File =
        withContext(Dispatchers.IO) {
            ensurePdfBox()
            val outFile = newPdfFile(title)
            PDDocument.load(File(pdfPath)).use { source ->
                val maxP = source.numberOfPages
                val start = startPage1Based.coerceIn(1, maxP)
                val end = endPage1Based.coerceIn(start, maxP)
                PDDocument().use { target ->
                    for (p in (start - 1) until end) {
                        target.importPage(source.getPage(p))
                    }
                    target.save(outFile)
                }
            }
            outFile
        }

    // 7. Compress PDF
    suspend fun compressPdf(pdfPath: String, qualityPercent: Int, title: String): File =
        withContext(Dispatchers.IO) {
            ensurePdfBox()
            val outFile = newPdfFile(title)
            val quality = (qualityPercent.coerceIn(25, 95)) / 100f
            val file = File(pdfPath)
            PDDocument().use { outDoc ->
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { page ->
                                val scale = if (qualityPercent <= 50) 1.2f else 1.5f
                                val w = (page.width * scale).toInt().coerceIn(500, 1400)
                                val h = (page.height * scale).toInt().coerceIn(650, 1900)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val pageRect = PDRectangle(page.width.toFloat(), page.height.toFloat())
                                val pdPage = PDPage(pageRect)
                                outDoc.addPage(pdPage)
                                val pdImg = JPEGFactory.createFromImage(outDoc, bmp, quality)
                                PDPageContentStream(outDoc, pdPage).use { cs ->
                                    cs.drawImage(pdImg, 0f, 0f, pageRect.width, pageRect.height)
                                }
                                bmp.recycle()
                            }
                        }
                    }
                }
                outDoc.save(outFile)
            }
            outFile
        }

    // 8. Rotate PDF pages
    suspend fun rotatePdfPages(
        pdfPath: String,
        degrees: Int,
        pageIndicesZeroBased: Set<Int>,
        title: String
    ): File = withContext(Dispatchers.IO) {
        ensurePdfBox()
        val outFile = newPdfFile(title)
        PDDocument.load(File(pdfPath)).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                if (pageIndicesZeroBased.isEmpty() || i in pageIndicesZeroBased) {
                    val page = doc.getPage(i)
                    page.rotation = ((page.rotation + degrees) % 360 + 360) % 360
                }
            }
            doc.save(outFile)
        }
        outFile
    }

    // 9. Delete PDF pages
    suspend fun deletePdfPages(pdfPath: String, pagesToDeleteZeroBased: Set<Int>, title: String): File =
        withContext(Dispatchers.IO) {
            ensurePdfBox()
            val outFile = newPdfFile(title)
            PDDocument.load(File(pdfPath)).use { doc ->
                val sortedDesc = pagesToDeleteZeroBased.filter { it in 0 until doc.numberOfPages }.sortedDescending()
                require(doc.numberOfPages - sortedDesc.size >= 1) { "Cannot delete all pages from PDF." }
                sortedDesc.forEach { doc.removePage(it) }
                doc.save(outFile)
            }
            outFile
        }

    // 10. Reorder PDF pages
    suspend fun reorderPdfPages(pdfPath: String, newOrderZeroBased: List<Int>, title: String): File =
        withContext(Dispatchers.IO) {
            ensurePdfBox()
            val outFile = newPdfFile(title)
            PDDocument.load(File(pdfPath)).use { source ->
                PDDocument().use { target ->
                    newOrderZeroBased.filter { it in 0 until source.numberOfPages }.forEach { idx ->
                        target.importPage(source.getPage(idx))
                    }
                    target.save(outFile)
                }
            }
            outFile
        }

    // 11. Add PDF pages (images or another PDF)
    suspend fun addImagesToPdf(pdfPath: String, imagePaths: List<String>, insertAtIndex: Int, title: String): File =
        withContext(Dispatchers.IO) {
            ensurePdfBox()
            val outFile = newPdfFile(title)
            PDDocument.load(File(pdfPath)).use { doc ->
                val newPages = mutableListOf<PDPage>()
                for (path in imagePaths) {
                    val bmp = DocumentImageProcessor.decodeSampledBitmap(path, 1650, 2200) ?: continue
                    val rect = PDRectangle(PDRectangle.A4.width, PDRectangle.A4.height)
                    val page = PDPage(rect)
                    val pdImg = JPEGFactory.createFromImage(doc, bmp, 0.88f)
                    val scale = minOf(rect.width / bmp.width, rect.height / bmp.height)
                    val dw = bmp.width * scale
                    val dh = bmp.height * scale
                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImg, (rect.width - dw) / 2f, (rect.height - dh) / 2f, dw, dh)
                    }
                    bmp.recycle()
                    newPages += page
                }
                val tree = doc.pages
                val clampedIdx = insertAtIndex.coerceIn(0, doc.numberOfPages)
                if (clampedIdx >= doc.numberOfPages) {
                    newPages.forEach { doc.addPage(it) }
                } else {
                    val anchor = doc.getPage(clampedIdx)
                    newPages.forEach { tree.insertBefore(it, anchor) }
                }
                doc.save(outFile)
            }
            outFile
        }

    // 12. Password-protect PDF
    suspend fun protectPdfWithPassword(pdfPath: String, password: String, title: String): File =
        withContext(Dispatchers.IO) {
            ensurePdfBox()
            require(password.length >= 4) { "Password must be at least 4 characters." }
            val outFile = newPdfFile(title)
            PDDocument.load(File(pdfPath)).use { doc ->
                val accessPermission = AccessPermission()
                val spp = StandardProtectionPolicy(password, password, accessPermission).apply {
                    encryptionKeyLength = 128
                }
                doc.protect(spp)
                doc.save(outFile)
            }
            outFile
        }

    // 13. Remove password from authorized PDF
    suspend fun removePasswordFromPdf(pdfPath: String, password: String, title: String): File =
        withContext(Dispatchers.IO) {
            ensurePdfBox()
            val outFile = newPdfFile(title)
            PDDocument.load(File(pdfPath), password).use { doc ->
                doc.isAllSecurityToBeRemoved = true
                doc.save(outFile)
            }
            outFile
        }

    // 14–21. Unified PDF Page Editor: Annotations, Highlighting, Drawing, Text, Insert Image, Watermark, Page Numbers, Digital Signature
    suspend fun applyEditsToPdf(
        pdfPath: String,
        targetPageIndex: Int,
        strokes: List<PdfStroke> = emptyList(),
        highlights: List<PdfHighlightBox> = emptyList(),
        textOverlays: List<PdfTextOverlay> = emptyList(),
        insertedImages: List<Pair<String, NormalizedPoint>> = emptyList(),
        signatureBitmap: Bitmap? = null,
        signaturePosition: NormalizedPoint = NormalizedPoint(0.72f, 0.85f),
        watermarkText: String = "",
        addPageNumbers: Boolean = false,
        title: String
    ): File = withContext(Dispatchers.IO) {
        ensurePdfBox()
        val outFile = newPdfFile(title)
        PDDocument.load(File(pdfPath)).use { doc ->
            val totalPages = doc.numberOfPages
            if (targetPageIndex in 0 until totalPages) {
                val page = doc.getPage(targetPageIndex)
                val rect = page.mediaBox
                val pw = rect.width
                val ph = rect.height

                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    // Highlights (15)
                    if (highlights.isNotEmpty()) {
                        val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.35f }
                        cs.setGraphicsStateParameters(gs)
                        highlights.forEach { box ->
                            cs.setNonStrokingColor(
                                Color.red(box.colorInt),
                                Color.green(box.colorInt),
                                Color.blue(box.colorInt)
                            )
                            val x = box.left * pw
                            val y = (1f - box.bottom) * ph
                            val w = (box.right - box.left) * pw
                            val h = (box.bottom - box.top) * ph
                            cs.addRect(x, y, w.coerceAtLeast(10f), h.coerceAtLeast(10f))
                            cs.fill()
                        }
                        val opaqueGs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 1.0f }
                        cs.setGraphicsStateParameters(opaqueGs)
                    }

                    // Freehand Drawing Strokes (16)
                    strokes.forEach { stroke ->
                        if (stroke.points.size >= 2) {
                            cs.setStrokingColor(
                                Color.red(stroke.colorInt),
                                Color.green(stroke.colorInt),
                                Color.blue(stroke.colorInt)
                            )
                            cs.setLineWidth(stroke.strokeWidth)
                            val first = stroke.points.first()
                            cs.moveTo(first.x * pw, (1f - first.y) * ph)
                            stroke.points.drop(1).forEach { pt ->
                                cs.lineTo(pt.x * pw, (1f - pt.y) * ph)
                            }
                            cs.stroke()
                        }
                    }

                    // Text & Callout Annotations (14 & 17)
                    textOverlays.forEach { overlay ->
                        val px = (overlay.x * pw).coerceIn(16f, pw - 80f)
                        val py = ((1f - overlay.y) * ph).coerceIn(24f, ph - 24f)
                        if (overlay.isAnnotation) {
                            val boxW = (overlay.text.length * 7f + 24f).coerceIn(110f, 240f)
                            cs.setNonStrokingColor(254, 243, 199)
                            cs.addRect(px - 6f, py - 10f, boxW, 28f)
                            cs.fill()
                            cs.setStrokingColor(245, 158, 11)
                            cs.setLineWidth(1f)
                            cs.addRect(px - 6f, py - 10f, boxW, 28f)
                            cs.stroke()
                        }
                        cs.beginText()
                        cs.setNonStrokingColor(15, 23, 42)
                        cs.setFont(PDType1Font.HELVETICA_BOLD, overlay.fontSize)
                        cs.newLineAtOffset(px, py)
                        val safeText = overlay.text.replace(Regex("[^\\x20-\\x7E]"), " ")
                        cs.showText(safeText.take(90))
                        cs.endText()
                    }

                    // Inserted Images (18)
                    insertedImages.forEach { (imgPath, pos) ->
                        val bmp = DocumentImageProcessor.decodeSampledBitmap(imgPath, 800, 800)
                        if (bmp != null) {
                            val pdImg = JPEGFactory.createFromImage(doc, bmp, 0.85f)
                            val drawW = (pw * 0.28f)
                            val drawH = drawW * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1))
                            val ix = (pos.x * pw - drawW / 2f).coerceIn(12f, pw - drawW - 12f)
                            val iy = ((1f - pos.y) * ph - drawH / 2f).coerceIn(12f, ph - drawH - 12f)
                            cs.drawImage(pdImg, ix, iy, drawW, drawH)
                            bmp.recycle()
                        }
                    }

                    // Digital Signature (21)
                    if (signatureBitmap != null) {
                        val pdSig = JPEGFactory.createFromImage(doc, signatureBitmap, 0.90f)
                        val sigW = 140f
                        val sigH = 60f
                        val sx = (signaturePosition.x * pw - sigW / 2f).coerceIn(16f, pw - sigW - 16f)
                        val sy = ((1f - signaturePosition.y) * ph - sigH / 2f).coerceIn(28f, ph - sigH - 16f)
                        cs.drawImage(pdSig, sx, sy, sigW, sigH)
                        val stamp = "Signed ${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}"
                        cs.beginText()
                        cs.setNonStrokingColor(71, 85, 105)
                        cs.setFont(PDType1Font.HELVETICA, 8f)
                        cs.newLineAtOffset(sx, (sy - 10f).coerceAtLeast(10f))
                        cs.showText(stamp)
                        cs.endText()
                    }
                }
            }

            // Watermark & Page Numbering across ALL pages (19 & 20)
            if (watermarkText.isNotBlank() || addPageNumbers) {
                val safeWatermark = watermarkText.replace(Regex("[^\\x20-\\x7E]"), " ").take(40)
                for (i in 0 until totalPages) {
                    val p = doc.getPage(i)
                    val r = p.mediaBox
                    PDPageContentStream(doc, p, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        if (safeWatermark.isNotBlank()) {
                            val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.20f }
                            cs.setGraphicsStateParameters(gs)
                            cs.beginText()
                            cs.setNonStrokingColor(100, 116, 139)
                            cs.setFont(PDType1Font.HELVETICA_BOLD, 42f)
                            cs.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(38.0), r.width * 0.18f, r.height * 0.35f))
                            cs.showText(safeWatermark)
                            cs.endText()
                            val opaque = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 1.0f }
                            cs.setGraphicsStateParameters(opaque)
                        }
                        if (addPageNumbers) {
                            val label = "Page ${i + 1} of $totalPages"
                            cs.beginText()
                            cs.setNonStrokingColor(71, 85, 105)
                            cs.setFont(PDType1Font.HELVETICA, 10f)
                            cs.newLineAtOffset(r.width * 0.44f, 18f)
                            cs.showText(label)
                            cs.endText()
                        }
                    }
                }
            }

            doc.save(outFile)
        }
        outFile
    }

    // 22. Print PDF
    fun printPdf(context: Context, pdfPath: String, jobName: String) {
        val file = File(pdfPath)
        if (!file.exists()) return
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print("HKCamScan_$jobName", adapter, PrintAttributes.Builder().build())
    }

    // 23. Share File (PDF / TXT / DOCX / JPG)
    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String = "Share Document") {
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
