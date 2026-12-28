package com.example.ui.screens

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.StorageHelper
import com.example.domain.model.AppPreferences
import com.example.domain.model.HomeTab
import com.example.domain.model.PdfDocument
import com.example.domain.model.SortDirection
import com.example.domain.model.SortField
import com.example.domain.model.SortOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class PdfListRowModel(
    val doc: PdfDocument,
    val metaText: String,
    val gridMetaText: String,
    val pageBadgeText: String
)

@Immutable
data class PdfListSnapshot(
    val rows: List<PdfListRowModel> = emptyList(),
    val docs: List<PdfDocument> = emptyList(),
    val allRows: List<PdfListRowModel> = emptyList(),
    val allDocs: List<PdfDocument> = emptyList()
)

private val RowDateFormatter = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MM/dd HH:mm", Locale.US)
}

@Immutable
data class HomeUiState(
    val selectedTab: HomeTab = HomeTab.ALL,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val sortOption: SortOption = SortOption(),
    val isGridView: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val isSyncing: Boolean = false,
    val statusMessage: String? = null
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState

    val preferences: StateFlow<AppPreferences> = container.preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

    private data class QueryCriteria(
        val selectedTab: HomeTab,
        val searchQuery: String,
        val sortOption: SortOption
    )

    private val queryCriteriaFlow = _uiState
        .map { QueryCriteria(it.selectedTab, it.searchQuery, it.sortOption) }
        .distinctUntilChanged()

    // Observe Room ONCE (instead of 4 separate SQLite queries) and filter/sort/format off the Main thread.
    private val snapshotFlow: StateFlow<PdfListSnapshot> = combine(
        container.pdfRepository.allPdfs.distinctUntilChanged(),
        queryCriteriaFlow
    ) { all, criteria ->
        val q = criteria.searchQuery.trim().lowercase(Locale.US)
        fun filterByQuery(list: List<PdfDocument>): List<PdfDocument> =
            if (q.isEmpty()) list else list.filter { it.displayName.lowercase(Locale.US).contains(q) }

        val dateFmt = RowDateFormatter.get()
        fun toRowModel(doc: PdfDocument): PdfListRowModel {
            val dateStr = dateFmt?.format(Date(doc.modifiedAt)).orEmpty()
            val sizeStr = StorageHelper.formatFileSize(doc.fileSizeBytes)
            val badge = when {
                doc.isPasswordProtected -> "Lock"
                doc.isCorrupted -> "—"
                doc.pageCount > 0 -> "${doc.pageCount}"
                else -> "Lock"
            }
            val gridStatus = when {
                doc.isPasswordProtected -> "Locked"
                doc.isCorrupted -> "Error"
                doc.pageCount > 0 -> "${doc.pageCount}p"
                else -> "Locked"
            }
            return PdfListRowModel(
                doc = doc,
                metaText = "$dateStr   $sizeStr",
                gridMetaText = "$sizeStr • $gridStatus",
                pageBadgeText = badge
            )
        }

        val allSorted = applySort(filterByQuery(all), criteria.sortOption, HomeTab.ALL)
        val allRows = allSorted.map(::toRowModel)

        val (tabSorted, tabRows) = if (criteria.selectedTab == HomeTab.ALL) {
            allSorted to allRows
        } else {
            val base = when (criteria.selectedTab) {
                HomeTab.CREATED -> all.filter { it.isCreatedByApp }
                HomeTab.RECENT -> all.filter { it.lastOpenedAt > 0L }
                HomeTab.FAVORITES -> all.filter { it.isFavorite }
                HomeTab.ALL -> all
            }
            val s = applySort(filterByQuery(base), criteria.sortOption, criteria.selectedTab)
            s to s.map(::toRowModel)
        }
        PdfListSnapshot(rows = tabRows, docs = tabSorted, allRows = allRows, allDocs = allSorted)
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PdfListSnapshot())

    val listSnapshot: StateFlow<PdfListSnapshot> = snapshotFlow

    val displayedRows: StateFlow<List<PdfListRowModel>> = snapshotFlow
        .map { it.rows }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val displayedDocs: StateFlow<List<PdfDocument>> = snapshotFlow
        .map { it.docs }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var syncJob: Job? = null
    private var lastSyncAtMs: Long = 0L
    private var isMerging = false

    init {
        viewModelScope.launch {
            preferences
                .map { it.isGridView }
                .distinctUntilChanged()
                .collect { isGrid ->
                    _uiState.update { it.copy(isGridView = isGrid) }
                }
        }
        refreshDevicePdfs(force = true)
    }

    fun refreshDevicePdfs(force: Boolean = false) {
        if (syncJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && lastSyncAtMs > 0L && (now - lastSyncAtMs) < SYNC_COOLDOWN_MS) return
        lastSyncAtMs = now
        syncJob = viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            try {
                container.pdfRepository.syncWithDevice()
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep existing library intact if storage access is temporarily unavailable
            } finally {
                _uiState.update { it.copy(isSyncing = false) }
            }
        }
    }

    fun selectTab(tab: HomeTab) {
        _uiState.update { it.copy(selectedTab = tab, selectedIds = emptySet(), isSelectionMode = false) }
    }

    fun setSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun commitRecentSearch(query: String) {
        viewModelScope.launch {
            container.preferencesRepository.addRecentSearch(query)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            container.preferencesRepository.clearRecentSearches()
        }
    }

    fun setSortOption(option: SortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun toggleGridView() {
        val next = !_uiState.value.isGridView
        _uiState.update { it.copy(isGridView = next) }
        viewModelScope.launch {
            container.preferencesRepository.setGridView(next)
        }
    }

    fun toggleSelectionMode(initialId: Long? = null) {
        _uiState.update { state ->
            if (state.isSelectionMode && initialId == null) {
                state.copy(isSelectionMode = false, selectedIds = emptySet())
            } else {
                val ids = if (initialId != null) state.selectedIds + initialId else state.selectedIds
                state.copy(isSelectionMode = true, selectedIds = ids)
            }
        }
    }

    fun toggleItemSelected(id: Long) {
        _uiState.update { state ->
            val next = if (id in state.selectedIds) state.selectedIds - id else state.selectedIds + id
            state.copy(
                isSelectionMode = next.isNotEmpty(),
                selectedIds = next
            )
        }
    }

    fun selectAll(docs: List<PdfDocument>) {
        _uiState.update { state ->
            state.copy(isSelectionMode = true, selectedIds = docs.map { it.id }.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(isSelectionMode = false, selectedIds = emptySet()) }
    }

    fun toggleFavorite(doc: PdfDocument) {
        viewModelScope.launch {
            container.pdfRepository.setFavorite(doc.id, !doc.isFavorite)
        }
    }

    fun favoriteSelected(docs: List<PdfDocument>) {
        val ids = _uiState.value.selectedIds
        val targets = docs.filter { it.id in ids }
        if (targets.isEmpty()) {
            clearSelection()
            return
        }
        viewModelScope.launch {
            targets.forEach {
                container.pdfRepository.setFavorite(it.id, true)
            }
            clearSelection()
            showMessage("Added ${targets.size} PDF(s) to Favorites")
        }
    }

    fun renameDocument(doc: PdfDocument, newName: String) {
        if (newName.isBlank()) {
            showMessage("Please enter a valid file name.")
            return
        }
        viewModelScope.launch {
            val renamed = container.pdfRepository.renameDocument(doc, newName)
            if (renamed != null) {
                showMessage("Renamed to ${renamed.displayName}")
            } else {
                showMessage("Could not rename this PDF. Check storage permissions.")
            }
        }
    }

    fun deleteDocuments(docs: List<PdfDocument>) {
        if (docs.isEmpty()) {
            clearSelection()
            return
        }
        viewModelScope.launch {
            container.pdfRepository.deleteDocuments(docs)
            clearSelection()
            showMessage("Deleted ${docs.size} PDF(s)")
        }
    }

    fun mergeSelected(docs: List<PdfDocument>, outputName: String, onDone: (PdfDocument) -> Unit) {
        if (isMerging) return
        val selected = docs.filter { it.id in _uiState.value.selectedIds }
        if (selected.size < 2) {
            showMessage("Select at least 2 PDFs to merge.")
            return
        }
        isMerging = true
        viewModelScope.launch {
            try {
                container.pdfEditorEngine.mergePdfs(selected, outputName)
                    .onSuccess { res ->
                        val created = container.pdfRepository.registerCreatedPdf(
                            filePath = res.filePath,
                            contentUri = res.contentUri,
                            displayName = res.displayName,
                            fileSizeBytes = res.fileSizeBytes,
                            pageCount = res.pageCount,
                            isPasswordProtected = false
                        )
                        clearSelection()
                        onDone(created)
                    }
                    .onFailure {
                        showMessage(it.message ?: "Merge failed.")
                    }
            } finally {
                isMerging = false
            }
        }
    }

    fun importExternalPdfs(uris: List<Uri>, onFirstImported: ((PdfDocument) -> Unit)? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var first: PdfDocument? = null
            var count = 0
            for (uri in uris) {
                val doc = container.pdfRepository.importSafPdf(uri)
                if (doc != null) {
                    if (first == null) first = doc
                    count++
                }
            }
            if (count > 0) {
                showMessage("Imported $count PDF(s)")
                if (count == 1 && first != null) {
                    onFirstImported?.invoke(first)
                }
            } else {
                showMessage("Selected file could not be read as a valid PDF.")
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun showMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    private fun applySort(list: List<PdfDocument>, sort: SortOption, tab: HomeTab): List<PdfDocument> {
        if (tab == HomeTab.RECENT && sort.field == SortField.MODIFIED_DATE && sort.direction == SortDirection.DESCENDING) {
            return list.sortedByDescending { it.lastOpenedAt }
        }
        val comparator = when (sort.field) {
            SortField.NAME -> compareBy<PdfDocument> { it.displayName.lowercase(Locale.ROOT) }
            SortField.MODIFIED_DATE -> compareBy { it.modifiedAt }
            SortField.CREATED_DATE -> compareBy { it.createdAt }
            SortField.FILE_SIZE -> compareBy { it.fileSizeBytes }
        }
        return if (sort.direction == SortDirection.ASCENDING) {
            list.sortedWith(comparator)
        } else {
            list.sortedWith(comparator.reversed())
        }
    }

    companion object {
        private const val SYNC_COOLDOWN_MS = 4_000L

        fun factory(container: AppContainer) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return HomeViewModel(container) as T
            }
        }
    }
}
