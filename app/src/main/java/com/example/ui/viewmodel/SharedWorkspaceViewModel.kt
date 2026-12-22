package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.CompressionTier
import com.example.domain.model.ConversionConfig
import com.example.domain.model.DocumentFilter
import com.example.domain.model.ImageEditConfig
import com.example.domain.model.PdfDocument
import com.example.domain.model.SortDirection
import com.example.domain.model.SortField
import com.example.domain.model.SortOption
import com.example.domain.model.WorkspaceImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class ConversionProgressState(
    val isConverting: Boolean = false,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val errorMessage: String? = null
)

class SharedWorkspaceViewModel(
    private val context: Context,
    private val container: AppContainer
) : ViewModel() {

    private val _images = MutableStateFlow<List<WorkspaceImage>>(emptyList())
    val images: StateFlow<List<WorkspaceImage>> = _images.asStateFlow()

    private val _estimatedSizeBytes = MutableStateFlow(0L)
    val estimatedSizeBytes: StateFlow<Long> = _estimatedSizeBytes.asStateFlow()

    private val _conversionState = MutableStateFlow(ConversionProgressState())
    val conversionState: StateFlow<ConversionProgressState> = _conversionState.asStateFlow()

    private val _hasSavedDraft = MutableStateFlow(false)
    val hasSavedDraft: StateFlow<Boolean> = _hasSavedDraft.asStateFlow()

    private val _draftConfig = MutableStateFlow<ConversionConfig?>(null)
    val draftConfig: StateFlow<ConversionConfig?> = _draftConfig.asStateFlow()

    private var activeConversionJob: Job? = null

    init {
        viewModelScope.launch {
            val draft = container.pdfRepository.loadDraftWorkspace()
            if (draft.isNotEmpty() && _images.value.isEmpty()) {
                _hasSavedDraft.value = true
            }
        }
    }

    fun restoreDraftWorkspace() {
        viewModelScope.launch {
            val draft = container.pdfRepository.loadDraftWorkspace()
            _images.value = draft
            _hasSavedDraft.value = false
        }
    }

    fun dismissDraft() {
        viewModelScope.launch {
            container.pdfRepository.clearDraftWorkspace()
            _hasSavedDraft.value = false
        }
    }

    fun addUris(uris: List<Uri>, replaceExisting: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    materializeImageUri(uri)
                }
            }
            _images.update { prev ->
                val next = if (replaceExisting) added else prev + added
                saveDraftAsync(next)
                next
            }
        }
    }

    fun addFilePaths(paths: List<String>, replaceExisting: Boolean = false) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                paths.mapNotNull { path ->
                    val f = File(path)
                    if (!f.exists()) return@mapNotNull null
                    WorkspaceImage(
                        id = UUID.randomUUID().toString(),
                        sourcePath = f.absolutePath,
                        displayName = f.name,
                        sizeBytes = f.length(),
                        dateAddedMs = f.lastModified()
                    )
                }
            }
            _images.update { prev ->
                val next = if (replaceExisting) added else prev + added
                saveDraftAsync(next)
                next
            }
        }
    }

    fun removeImage(id: String) {
        _images.update { list ->
            val next = list.filterNot { it.id == id }
            saveDraftAsync(next)
            next
        }
    }

    fun moveImage(fromIndex: Int, toIndex: Int) {
        _images.update { list ->
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return@update list
            val mutable = list.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            saveDraftAsync(mutable)
            mutable
        }
    }

    fun rotateImage90(id: String) {
        _images.update { list ->
            val next = list.map { img ->
                if (img.id == id) {
                    val rot = (img.editConfig.rotationDegrees + 90) % 360
                    img.copy(editConfig = img.editConfig.copy(rotationDegrees = rot))
                } else img
            }
            saveDraftAsync(next)
            next
        }
    }

    fun updateImageEdit(id: String, editConfig: ImageEditConfig) {
        _images.update { list ->
            val next = list.map { if (it.id == id) it.copy(editConfig = editConfig) else it }
            saveDraftAsync(next)
            next
        }
    }

    fun applyFilterToAll(
        filter: DocumentFilter,
        brightness: Float = 0f,
        contrast: Float = 1f,
        saturation: Float = 1f
    ) {
        _images.update { list ->
            val next = list.map { img ->
                img.copy(
                    editConfig = img.editConfig.copy(
                        filter = filter,
                        brightness = brightness,
                        contrast = contrast,
                        saturation = saturation
                    )
                )
            }
            saveDraftAsync(next)
            next
        }
    }

    fun applyCompressionToAll(
        tier: CompressionTier?,
        scalePercent: Int,
        targetDpi: com.example.domain.model.TargetDpiOption
    ) {
        _images.update { list ->
            val next = list.map { img ->
                img.copy(
                    editConfig = img.editConfig.copy(
                        compressionTierOverride = tier,
                        scalePercent = scalePercent,
                        targetDpi = targetDpi
                    )
                )
            }
            saveDraftAsync(next)
            next
        }
    }

    fun sortImages(sortOption: SortOption) {
        _images.update { list ->
            val comparator = when (sortOption.field) {
                SortField.NAME -> compareBy<WorkspaceImage> { it.displayName.lowercase() }
                SortField.MODIFIED_DATE, SortField.CREATED_DATE -> compareBy { it.dateAddedMs }
                SortField.FILE_SIZE -> compareBy { it.sizeBytes }
            }
            val sorted = if (sortOption.direction == SortDirection.ASCENDING) {
                list.sortedWith(comparator)
            } else {
                list.sortedWith(comparator.reversed())
            }
            saveDraftAsync(sorted)
            sorted
        }
    }

    fun clearWorkspace() {
        _images.value = emptyList()
        _draftConfig.value = null
        viewModelScope.launch {
            container.pdfRepository.clearDraftWorkspace()
        }
    }

    fun updateDraftConfig(config: ConversionConfig) {
        _draftConfig.value = config
    }

    fun refreshSizeEstimate(tier: CompressionTier, customQuality: Int? = null) {
        val current = _images.value
        viewModelScope.launch {
            _estimatedSizeBytes.value = container.pdfGeneratorEngine.estimateOutputSizeBytes(
                images = current,
                tier = tier,
                customJpegQuality = customQuality
            )
        }
    }

    fun convertToPdf(
        config: ConversionConfig,
        onSuccess: (PdfDocument) -> Unit
    ) {
        val currentImages = _images.value
        if (currentImages.isEmpty()) return

        activeConversionJob?.cancel()
        activeConversionJob = viewModelScope.launch {
            _conversionState.value = ConversionProgressState(
                isConverting = true,
                currentPage = 0,
                totalPages = currentImages.size
            )

            val est = _estimatedSizeBytes.value.coerceAtLeast(256_000L)
            if (!container.storageHelper.hasSufficientStorage(est)) {
                _conversionState.value = ConversionProgressState(
                    isConverting = false,
                    errorMessage = "Insufficient storage space available to save this PDF."
                )
                return@launch
            }

            val result = container.pdfGeneratorEngine.generatePdf(currentImages, config) { cur, total ->
                _conversionState.value = ConversionProgressState(
                    isConverting = true,
                    currentPage = cur,
                    totalPages = total
                )
            }

            result.onSuccess { generated ->
                val savedDoc = container.pdfRepository.registerCreatedPdf(
                    filePath = generated.filePath,
                    contentUri = generated.contentUri,
                    displayName = generated.displayName,
                    fileSizeBytes = generated.fileSizeBytes,
                    pageCount = generated.pageCount,
                    isPasswordProtected = generated.isPasswordProtected,
                    isCreatedByApp = true
                )
                _conversionState.value = ConversionProgressState(isConverting = false)
                clearWorkspace()
                onSuccess(savedDoc)
            }.onFailure { err ->
                _conversionState.value = ConversionProgressState(
                    isConverting = false,
                    errorMessage = err.message ?: "Conversion failed."
                )
            }
        }
    }

    fun cancelConversion() {
        activeConversionJob?.cancel()
        activeConversionJob = null
        _conversionState.value = ConversionProgressState(isConverting = false)
    }

    fun clearConversionError() {
        _conversionState.update { it.copy(errorMessage = null) }
    }

    suspend fun getDefaultPreferences() = container.preferencesRepository.preferences.first()

    private fun saveDraftAsync(list: List<WorkspaceImage>) {
        viewModelScope.launch {
            container.pdfRepository.saveDraftWorkspace(list)
        }
    }

    private fun materializeImageUri(uri: Uri): WorkspaceImage? {
        var name = "Image_${System.currentTimeMillis()}.jpg"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = c.getLong(sizeIdx)
                }
            }
        }
        val dest = File(container.storageHelper.tempDir, "imp_${UUID.randomUUID()}.img")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.exists() && dest.length() > 0
        }.getOrDefault(false)

        if (!copied) {
            dest.delete()
            return null
        }

        return WorkspaceImage(
            id = UUID.randomUUID().toString(),
            sourcePath = dest.absolutePath,
            displayName = name,
            sizeBytes = if (size > 0) size else dest.length(),
            dateAddedMs = System.currentTimeMillis()
        )
    }

    companion object {
        fun factory(context: Context, container: AppContainer) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SharedWorkspaceViewModel(context.applicationContext, container) as T
            }
        }
    }
}
