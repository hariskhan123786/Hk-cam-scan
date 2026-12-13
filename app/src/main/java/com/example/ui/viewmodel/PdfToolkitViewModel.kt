package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.OcrEngine
import com.example.engine.PdfToolkitEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface PdfToolOutcome {
    data object Idle : PdfToolOutcome
    data object Running : PdfToolOutcome
    data class PdfCreated(val file: File, val title: String, val summary: String) : PdfToolOutcome
    data class ImagesExported(val files: List<File>, val summary: String) : PdfToolOutcome
    data class TextExtracted(val text: String, val title: String) : PdfToolOutcome
    data class DocxExported(val file: File, val title: String) : PdfToolOutcome
    data class Error(val message: String) : PdfToolOutcome
}

class PdfToolkitViewModel(
    val pdfEngine: PdfToolkitEngine,
    val ocrEngine: OcrEngine
) : ViewModel() {

    private val _outcome = MutableStateFlow<PdfToolOutcome>(PdfToolOutcome.Idle)
    val outcome: StateFlow<PdfToolOutcome> = _outcome.asStateFlow()

    fun resetOutcome() {
        _outcome.value = PdfToolOutcome.Idle
    }

    fun runTool(block: suspend () -> PdfToolOutcome) {
        viewModelScope.launch {
            _outcome.value = PdfToolOutcome.Running
            try {
                _outcome.value = block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _outcome.value = PdfToolOutcome.Error(e.localizedMessage ?: "PDF operation failed.")
            }
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        pdfEngine.shareFile(context, file, mimeType)
    }

    fun printPdf(context: Context, file: File, title: String) {
        pdfEngine.printPdf(context, file.absolutePath, title)
    }
}
