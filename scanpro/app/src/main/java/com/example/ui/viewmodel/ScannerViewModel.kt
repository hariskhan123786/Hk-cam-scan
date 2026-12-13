package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.DocumentImageProcessor
import com.example.model.CapturedPageDraft
import com.example.model.EnhancementFilter
import com.example.model.NormalizedPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class ScannerViewModel : ViewModel() {

    private val _pages = MutableStateFlow<List<CapturedPageDraft>>(emptyList())
    val pages: StateFlow<List<CapturedPageDraft>> = _pages.asStateFlow()

    private val _selectedPageIndex = MutableStateFlow(0)
    val selectedPageIndex: StateFlow<Int> = _selectedPageIndex.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _detectedCorners = MutableStateFlow(defaultCorners())
    val detectedCorners: StateFlow<List<NormalizedPoint>> = _detectedCorners.asStateFlow()

    private val _edgeConfidence = MutableStateFlow(0f)
    val edgeConfidence: StateFlow<Float> = _edgeConfidence.asStateFlow()

    fun updateLiveEdgeDetection(corners: List<NormalizedPoint>, confidence: Float) {
        _detectedCorners.value = corners
        _edgeConfidence.value = confidence
    }

    fun clearSession() {
        _pages.value = emptyList()
        _selectedPageIndex.value = 0
    }

    fun selectPage(index: Int) {
        if (index in _pages.value.indices) {
            _selectedPageIndex.value = index
        }
    }

    fun addCapturedFile(
        context: Context,
        rawImagePath: String,
        defaultFilter: EnhancementFilter = EnhancementFilter.AUTO_ENHANCE,
        onAdded: (Int) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val draft = withContext(Dispatchers.Default) {
                    val bmp = DocumentImageProcessor.decodeSampledBitmap(rawImagePath, 1800, 1800)
                        ?: return@withContext null
                    val detection = DocumentImageProcessor.detectDocumentCorners(bmp)
                    val cropped = DocumentImageProcessor.warpPerspective(bmp, detection.corners, 0)
                    val enhanced = DocumentImageProcessor.applyEnhancement(cropped, defaultFilter)
                    val procFile = DocumentImageProcessor.saveBitmapToScanFile(context, enhanced)
                    bmp.recycle()
                    cropped.recycle()
                    enhanced.recycle()

                    CapturedPageDraft(
                        id = UUID.randomUUID().toString().take(12),
                        originalPath = rawImagePath,
                        processedPath = procFile.absolutePath,
                        corners = detection.corners,
                        filter = defaultFilter
                    )
                }
                if (draft != null) {
                    val updated = _pages.value + draft
                    _pages.value = updated
                    _selectedPageIndex.value = updated.lastIndex
                    onAdded(updated.lastIndex)
                }
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun importImagesToSession(
        context: Context,
        uris: List<Uri>,
        defaultFilter: EnhancementFilter = EnhancementFilter.AUTO_ENHANCE,
        onComplete: () -> Unit = {}
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val newDrafts = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        val local = DocumentImageProcessor.copyUriToLocalImage(context, uri) ?: return@mapNotNull null
                        val bmp = DocumentImageProcessor.decodeSampledBitmap(local.absolutePath, 1800, 1800)
                            ?: return@mapNotNull null
                        val detection = DocumentImageProcessor.detectDocumentCorners(bmp)
                        val cropped = DocumentImageProcessor.warpPerspective(bmp, detection.corners, 0)
                        val enhanced = DocumentImageProcessor.applyEnhancement(cropped, defaultFilter)
                        val procFile = DocumentImageProcessor.saveBitmapToScanFile(context, enhanced)
                        bmp.recycle()
                        cropped.recycle()
                        enhanced.recycle()
                        CapturedPageDraft(
                            id = UUID.randomUUID().toString().take(12),
                            originalPath = local.absolutePath,
                            processedPath = procFile.absolutePath,
                            corners = detection.corners,
                            filter = defaultFilter
                        )
                    }
                }
                if (newDrafts.isNotEmpty()) {
                    val updated = _pages.value + newDrafts
                    _pages.value = updated
                    _selectedPageIndex.value = updated.lastIndex
                    onComplete()
                }
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun updateCropAndRotation(
        context: Context,
        index: Int,
        corners: List<NormalizedPoint>,
        rotationDegrees: Int
    ) {
        val current = _pages.value.getOrNull(index) ?: return
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val newPath = withContext(Dispatchers.Default) {
                    val orig = DocumentImageProcessor.decodeSampledBitmap(current.originalPath, 1800, 1800)
                        ?: return@withContext null
                    val warped = DocumentImageProcessor.warpPerspective(orig, corners, rotationDegrees)
                    val enhanced = DocumentImageProcessor.applyEnhancement(
                        warped,
                        current.filter,
                        current.brightness,
                        current.contrast,
                        current.sharpness
                    )
                    val out = DocumentImageProcessor.saveBitmapToScanFile(context, enhanced)
                    orig.recycle()
                    warped.recycle()
                    enhanced.recycle()
                    out.absolutePath
                }
                if (newPath != null) {
                    _pages.value = _pages.value.toMutableList().apply {
                        this[index] = current.copy(
                            corners = corners,
                            rotationDegrees = rotationDegrees,
                            processedPath = newPath
                        )
                    }
                }
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun applyEnhancementToPage(
        context: Context,
        index: Int,
        filter: EnhancementFilter,
        brightness: Float,
        contrast: Float,
        sharpness: Float
    ) {
        val current = _pages.value.getOrNull(index) ?: return
        viewModelScope.launch {
            _isProcessing.value = true
            try {
                val newPath = withContext(Dispatchers.Default) {
                    val orig = DocumentImageProcessor.decodeSampledBitmap(current.originalPath, 1800, 1800)
                        ?: return@withContext null
                    val warped = DocumentImageProcessor.warpPerspective(
                        orig,
                        current.corners,
                        current.rotationDegrees
                    )
                    val enhanced = DocumentImageProcessor.applyEnhancement(
                        warped,
                        filter,
                        brightness,
                        contrast,
                        sharpness
                    )
                    val out = DocumentImageProcessor.saveBitmapToScanFile(context, enhanced)
                    orig.recycle()
                    warped.recycle()
                    enhanced.recycle()
                    out.absolutePath
                }
                if (newPath != null) {
                    _pages.value = _pages.value.toMutableList().apply {
                        this[index] = current.copy(
                            filter = filter,
                            brightness = brightness,
                            contrast = contrast,
                            sharpness = sharpness,
                            processedPath = newPath
                        )
                    }
                }
            } finally {
                _isProcessing.value = false
            }
        }
    }

    fun resetPageToOriginal(context: Context, index: Int) {
        applyEnhancementToPage(
            context = context,
            index = index,
            filter = EnhancementFilter.ORIGINAL,
            brightness = 0f,
            contrast = 1.0f,
            sharpness = 0f
        )
    }

    fun deletePage(index: Int) {
        if (index !in _pages.value.indices) return
        val updated = _pages.value.toMutableList().apply { removeAt(index) }
        _pages.value = updated
        _selectedPageIndex.value = (_selectedPageIndex.value).coerceIn(0, (updated.size - 1).coerceAtLeast(0))
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val list = _pages.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _pages.value = list
        _selectedPageIndex.value = toIndex
    }

    companion object {
        fun defaultCorners() = listOf(
            NormalizedPoint(0.08f, 0.08f),
            NormalizedPoint(0.92f, 0.08f),
            NormalizedPoint(0.92f, 0.92f),
            NormalizedPoint(0.08f, 0.92f)
        )
    }
}
