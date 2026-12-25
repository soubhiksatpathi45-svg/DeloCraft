package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    application: Application,
    private val container: AppContainer
) : AndroidViewModel(application) {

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
    private var estimateJob: Job? = null
    private var persistDraftJob: Job? = null
    private val draftMutex = Mutex()
    private val inFlightDraftPaths = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    init {
        viewModelScope.launch {
            val draft = draftMutex.withLock {
                container.pdfRepository.loadDraftWorkspace()
            }
            if (draft.isNotEmpty() && _images.value.isEmpty()) {
                _hasSavedDraft.value = true
            }
        }
    }

    fun restoreDraftWorkspace() {
        viewModelScope.launch {
            val draft = draftMutex.withLock {
                container.pdfRepository.loadDraftWorkspace()
            }
            _images.update { current ->
                if (current.isEmpty()) {
                    draft
                } else {
                    current + draft.filter { d ->
                        current.none { it.id == d.id || it.sourcePath == d.sourcePath }
                    }
                }
            }
            _hasSavedDraft.value = false
            persistLatestDraft()
        }
    }

    fun dismissDraft() {
        persistDraftJob?.cancel()
        persistDraftJob = null
        viewModelScope.launch {
            _hasSavedDraft.value = false
            draftMutex.withLock {
                container.pdfRepository.clearDraftWorkspace()
                pruneOrphanedDraftFiles(_images.value)
            }
        }
    }

    fun addUris(uris: List<Uri>, replaceExisting: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val trackedPaths = java.util.Collections.synchronizedList(mutableListOf<String>())
            try {
                val added = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        materializeImageUri(uri)?.also { trackedPaths.add(it.sourcePath) }
                    }
                }
                if (added.isEmpty()) return@launch
                _hasSavedDraft.value = false
                _images.update { prev ->
                    if (replaceExisting) added else prev + added
                }
                persistLatestDraft()
            } finally {
                trackedPaths.forEach { inFlightDraftPaths.remove(it) }
            }
        }
    }

    fun addFilePaths(paths: List<String>, replaceExisting: Boolean = false) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            val trackedPaths = java.util.Collections.synchronizedList(mutableListOf<String>())
            try {
                val added = withContext(Dispatchers.IO) {
                    paths.mapNotNull { path ->
                        val f = File(path)
                        if (!f.exists() || f.length() <= 0L) return@mapNotNull null
                        val durableFile = ensureDurableDraftFile(f) ?: return@mapNotNull null
                        inFlightDraftPaths.add(durableFile.absolutePath)
                        trackedPaths.add(durableFile.absolutePath)
                        WorkspaceImage(
                            id = UUID.randomUUID().toString(),
                            sourcePath = durableFile.absolutePath,
                            displayName = f.name,
                            sizeBytes = durableFile.length(),
                            dateAddedMs = durableFile.lastModified()
                        )
                    }
                }
                if (added.isEmpty()) return@launch
                _hasSavedDraft.value = false
                _images.update { prev ->
                    if (replaceExisting) added else prev + added
                }
                persistLatestDraft()
            } finally {
                trackedPaths.forEach { inFlightDraftPaths.remove(it) }
            }
        }
    }

    fun removeImage(id: String) {
        _images.update { list ->
            list.filterNot { it.id == id }
        }
        persistLatestDraft()
    }

    fun moveImage(fromIndex: Int, toIndex: Int) {
        _images.update { list ->
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return@update list
            val mutable = list.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            mutable
        }
        persistLatestDraft()
    }

    fun rotateImage90(id: String) {
        _images.update { list ->
            list.map { img ->
                if (img.id == id) {
                    val rot = (img.editConfig.rotationDegrees + 90) % 360
                    img.copy(editConfig = img.editConfig.copy(rotationDegrees = rot))
                } else img
            }
        }
        persistLatestDraft()
    }

    fun updateImageEdit(id: String, editConfig: ImageEditConfig) {
        _images.update { list ->
            list.map { if (it.id == id) it.copy(editConfig = editConfig) else it }
        }
        persistLatestDraft(debounceMs = 220L)
    }

    fun renameImage(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        _images.update { list ->
            list.map { if (it.id == id) it.copy(displayName = trimmed) else it }
        }
        persistLatestDraft()
    }

    fun applyFilterToAll(
        filter: DocumentFilter,
        brightness: Float = 0f,
        contrast: Float = 1f,
        saturation: Float = 1f,
        details: Float = 0f
    ) {
        _images.update { list ->
            list.map { img ->
                img.copy(
                    editConfig = img.editConfig.copy(
                        filter = filter,
                        brightness = brightness,
                        contrast = contrast,
                        saturation = saturation,
                        details = details
                    )
                )
            }
        }
        persistLatestDraft()
    }

    fun applyCompressionToAll(
        tier: CompressionTier?,
        scalePercent: Int,
        targetDpi: com.example.domain.model.TargetDpiOption
    ) {
        _images.update { list ->
            list.map { img ->
                img.copy(
                    editConfig = img.editConfig.copy(
                        compressionTierOverride = tier,
                        scalePercent = scalePercent,
                        targetDpi = targetDpi
                    )
                )
            }
        }
        persistLatestDraft()
    }

    fun sortImages(sortOption: SortOption) {
        _images.update { list ->
            val comparator = when (sortOption.field) {
                SortField.NAME -> compareBy<WorkspaceImage> { it.displayName.lowercase(java.util.Locale.ROOT) }
                SortField.MODIFIED_DATE, SortField.CREATED_DATE -> compareBy { it.dateAddedMs }
                SortField.FILE_SIZE -> compareBy { it.sizeBytes }
            }
            if (sortOption.direction == SortDirection.ASCENDING) {
                list.sortedWith(comparator)
            } else {
                list.sortedWith(comparator.reversed())
            }
        }
        persistLatestDraft()
    }

    fun clearWorkspace() {
        activeConversionJob?.cancel()
        activeConversionJob = null
        persistDraftJob?.cancel()
        persistDraftJob = null
        _conversionState.value = ConversionProgressState(isConverting = false)
        _images.value = emptyList()
        _draftConfig.value = null
        _estimatedSizeBytes.value = 0L
        _hasSavedDraft.value = false
        viewModelScope.launch {
            draftMutex.withLock {
                container.pdfRepository.clearDraftWorkspace()
                pruneOrphanedDraftFiles(emptyList())
            }
        }
    }

    fun updateDraftConfig(config: ConversionConfig) {
        _draftConfig.value = config
    }

    fun refreshSizeEstimate(
        tier: CompressionTier,
        customQuality: Int? = null,
        reduceSizeFurther: Boolean = false
    ) {
        val current = _images.value
        estimateJob?.cancel()
        if (current.isEmpty()) {
            _estimatedSizeBytes.value = 0L
            return
        }
        estimateJob = viewModelScope.launch {
            val computed = container.pdfGeneratorEngine.estimateOutputSizeBytes(
                images = current,
                tier = tier,
                customJpegQuality = customQuality,
                reduceSizeFurther = reduceSizeFurther
            )
            _estimatedSizeBytes.value = computed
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
                activeConversionJob = null
                clearWorkspace()
                onSuccess(savedDoc)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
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

    private fun persistLatestDraft(debounceMs: Long = 0L) {
        persistDraftJob?.cancel()
        persistDraftJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            draftMutex.withLock {
                val snapshot = _images.value
                container.pdfRepository.saveDraftWorkspace(snapshot)
                pruneOrphanedDraftFiles(snapshot)
            }
        }
    }

    private fun ensureDurableDraftFile(source: File): File? {
        val draftsDir = container.storageHelper.workspaceDraftsDir
        if (source.parentFile == draftsDir) return source
        // Copy temp camera/crop files into durable workspaceDraftsDir so cache pruning won't wipe drafts
        val ext = source.extension.ifBlank { "jpg" }
        val dest = File(draftsDir, "ws_${UUID.randomUUID()}.$ext")
        inFlightDraftPaths.add(dest.absolutePath)
        val copied = runCatching {
            source.inputStream().use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.exists() && dest.length() > 0L
        }.getOrDefault(false)
        if (!copied) {
            inFlightDraftPaths.remove(dest.absolutePath)
            dest.delete()
            return if (source.exists()) source else null
        }
        if (source.parentFile == container.storageHelper.tempDir) {
            source.delete()
        }
        return dest
    }

    private fun pruneOrphanedDraftFiles(activeImages: List<WorkspaceImage>) {
        val draftsDir = container.storageHelper.workspaceDraftsDir
        val activePaths = activeImages.map { it.sourcePath }.toSet()
        draftsDir.listFiles()?.forEach { file ->
            if (file.isFile &&
                file.absolutePath !in activePaths &&
                file.absolutePath !in inFlightDraftPaths
            ) {
                file.delete()
            }
        }
    }

    private fun materializeImageUri(uri: Uri): WorkspaceImage? {
        var name = "Image_${System.currentTimeMillis()}.jpg"
        var size = 0L
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = c.getLong(sizeIdx)
                }
            }
        }
        val dest = File(container.storageHelper.workspaceDraftsDir, "imp_${UUID.randomUUID()}.img")
        inFlightDraftPaths.add(dest.absolutePath)
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.exists() && dest.length() > 0
        }.getOrDefault(false)

        if (!copied) {
            inFlightDraftPaths.remove(dest.absolutePath)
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
                return SharedWorkspaceViewModel(context.applicationContext as Application, container) as T
            }
        }
    }
}
