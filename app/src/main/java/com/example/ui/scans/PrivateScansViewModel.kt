package com.example.ui.scans

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.DraftAttachedScanItem
import com.example.data.local.PrivateScanRepository
import com.example.data.local.PrivateScanSearchUtils
import com.example.data.local.ScannedDocumentSearchResult
import com.example.data.local.ScannedDocumentWithItems
import com.example.util.NormalizedCropRect
import com.example.util.ScanFilterMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class PrivateScansUiState(
    val isLoading: Boolean = true,
    val totalCount: Int = 0,
    val searchQuery: String = "",
    val results: List<ScannedDocumentSearchResult> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class PrivateScansViewModel(
    application: Application,
    private val repository: PrivateScanRepository = PrivateScanRepository(application),
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = PrivateScanRepository(application),
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedDocumentId = MutableStateFlow<String?>(null)
    val selectedDocumentId: StateFlow<String?> = _selectedDocumentId.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _isExtractingText = MutableStateFlow(false)
    val isExtractingText: StateFlow<Boolean> = _isExtractingText.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val uiState: StateFlow<PrivateScansUiState> = combine(
        repository.observeAllScans(),
        _searchQuery,
    ) { docs, query ->
        PrivateScansUiState(
            isLoading = false,
            totalCount = docs.size,
            searchQuery = query,
            results = PrivateScanSearchUtils.filterDocuments(docs, query),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = PrivateScansUiState(isLoading = true),
    )

    val selectedDocument: StateFlow<ScannedDocumentWithItems?> = _selectedDocumentId
        .flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(null) else repository.observeScanById(id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null,
        )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectDocument(documentId: String?) {
        _selectedDocumentId.value = documentId
    }

    fun createTempCameraCaptureUri(): Uri = repository.createTempCameraCaptureUri()

    fun cleanupTempCapture(uri: Uri?) {
        repository.cleanupTempCapture(uri)
    }

    fun resolvePrivateImageFile(imageFileName: String): File =
        repository.resolvePrivateImageFile(imageFileName)

    fun saveEditedScan(
        title: String,
        sourceBitmap: Bitmap,
        quarterTurns: Int,
        cropRect: NormalizedCropRect,
        filterMode: ScanFilterMode,
        initialAttachedItems: List<DraftAttachedScanItem> = emptyList(),
        onSaved: (documentId: String) -> Unit,
    ) {
        if (_isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            runCatching {
                repository.saveEditedScan(
                    title = title,
                    sourceBitmap = sourceBitmap,
                    quarterTurns = quarterTurns,
                    cropRect = cropRect,
                    filterMode = filterMode,
                    initialAttachedItems = initialAttachedItems,
                )
            }.onSuccess { outcome ->
                _isSaving.value = false
                val msg = when {
                    initialAttachedItems.isNotEmpty() && outcome.extractedText.isNotBlank() ->
                        "Scan, text & ${initialAttachedItems.size} items saved privately"
                    initialAttachedItems.isNotEmpty() ->
                        "Scan & ${initialAttachedItems.size} items saved privately"
                    outcome.extractedText.isNotBlank() ->
                        "Scan & extracted text saved privately in app"
                    else ->
                        "Scan saved privately in app"
                }
                _snackbarMessages.tryEmit(msg)
                onSaved(outcome.documentId)
            }.onFailure { err ->
                _isSaving.value = false
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Failed to save private scan")
            }
        }
    }

    fun saveScannedPages(
        pageUris: List<Uri>,
        baseTitle: String,
        onSaved: (firstDocumentId: String) -> Unit,
    ) {
        if (pageUris.isEmpty() || _isSaving.value) return
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val batchOutcome = repository.saveScannedPagesFromUris(
                    pageUris = pageUris,
                    baseTitle = baseTitle,
                )
                val saved = batchOutcome.savedOutcomes
                if (saved.isNotEmpty()) {
                    val msg = when {
                        batchOutcome.failedCount > 0 ->
                            "Saved ${saved.size} scan(s); ${batchOutcome.failedCount} page(s) failed (${batchOutcome.errorMessage ?: "storage error"})"
                        saved.size == 1 && saved.first().extractedText.isNotBlank() ->
                            "Scan & extracted text saved privately in app"
                        saved.size == 1 ->
                            "Scan saved privately in app"
                        saved.any { it.extractedText.isNotBlank() } ->
                            "${saved.size} scanned pages & extracted text saved privately"
                        else ->
                            "${saved.size} scanned pages saved privately in app"
                    }
                    _snackbarMessages.tryEmit(msg)
                    onSaved(saved.first().documentId)
                } else {
                    _snackbarMessages.tryEmit(batchOutcome.errorMessage ?: "Failed to save scanned document")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarMessages.tryEmit(e.localizedMessage ?: "Failed to save scanned document")
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun updateExtractedText(documentId: String, extractedText: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                repository.updateExtractedText(documentId, extractedText)
            }.onSuccess {
                _snackbarMessages.tryEmit("Extracted text saved privately")
                onDone()
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to save text")
            }
        }
    }

    fun rescanExtractedText(documentId: String) {
        if (_isExtractingText.value) return
        viewModelScope.launch {
            _isExtractingText.value = true
            runCatching {
                repository.rescanTextFromSavedImage(documentId)
            }.onSuccess { extracted ->
                _isExtractingText.value = false
                if (extracted.isNotBlank()) {
                    _snackbarMessages.tryEmit("Details extracted & saved as text")
                } else {
                    _snackbarMessages.tryEmit("No readable text detected in this picture")
                }
            }.onFailure { err ->
                _isExtractingText.value = false
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to extract text from scan")
            }
        }
    }

    fun renameScan(documentId: String, newTitle: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                repository.renameScan(documentId, newTitle)
            }.onSuccess {
                _snackbarMessages.tryEmit("Scan title updated")
                onDone()
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to rename scan")
            }
        }
    }

    fun deleteScan(documentId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                repository.deleteScan(documentId)
            }.onSuccess {
                if (_selectedDocumentId.value == documentId) {
                    _selectedDocumentId.value = null
                }
                _snackbarMessages.tryEmit("Private scan deleted")
                onDeleted()
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to delete scan")
            }
        }
    }

    fun saveAttachedItem(
        documentId: String,
        existingItemId: String?,
        itemName: String,
        quantityValue: String,
        unitOfMeasure: String,
        notes: String,
        isChecked: Boolean,
        existingCreatedAt: Long? = null,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            runCatching {
                repository.saveAttachedItem(
                    documentId = documentId,
                    existingItemId = existingItemId,
                    itemName = itemName,
                    quantityValue = quantityValue,
                    unitOfMeasure = unitOfMeasure,
                    notes = notes,
                    isChecked = isChecked,
                    existingCreatedAt = existingCreatedAt,
                )
            }.onSuccess {
                _snackbarMessages.tryEmit(
                    if (existingItemId == null) "Item attached to scan" else "Attached item updated",
                )
                onDone()
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to save attached item")
            }
        }
    }

    fun saveAttachedItemsBatch(
        documentId: String,
        drafts: List<DraftAttachedScanItem>,
        onDone: () -> Unit = {},
    ) {
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                repository.saveAttachedItemsBatch(documentId, drafts)
            }.onSuccess { savedCount ->
                val label = if (savedCount == 1) "1 item attached to scan" else "$savedCount items attached to scan"
                _snackbarMessages.tryEmit(label)
                onDone()
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to save attached items")
            }
        }
    }

    fun toggleAttachedItemChecked(documentId: String, itemId: String, isChecked: Boolean) {
        viewModelScope.launch {
            runCatching {
                repository.toggleAttachedItemChecked(documentId, itemId, isChecked)
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to update item status")
            }
        }
    }

    fun deleteAttachedItem(documentId: String, itemId: String) {
        viewModelScope.launch {
            runCatching {
                repository.deleteAttachedItem(documentId, itemId)
            }.onSuccess {
                _snackbarMessages.tryEmit("Attached item removed")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to remove attached item")
            }
        }
    }
}
