package com.example.ui.scans

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.local.PrivateScanSearchUtils
import com.example.data.local.ScannedDocumentSearchResult
import com.example.data.local.ScannedDocumentWithItems
import com.example.data.model.InventoryItem
import com.example.ui.inventory.ErpEmptyState
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.DocumentScanImageProcessor
import com.example.util.ScanFilterMode
import com.example.util.ScanTextExtractor
import com.example.util.SharedScanPageInput
import com.example.util.SharedScanUtils
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ScanQuickFilter(val label: String) {
    ALL("All"),
    HAS_ITEMS("Linked Items"),
    HAS_TEXT("With OCR Text"),
    PENDING_CHECK("Pending Check"),
}

@Stable
class PrivateScanFlowController(
    val viewModel: PrivateScansViewModel,
    val launchCamera: () -> Unit,
    val launchGallery: () -> Unit,
)

@Composable
fun rememberPrivateScanHost(
    inventoryItems: List<InventoryItem> = emptyList(),
    isOnline: Boolean = true,
    blindCountMode: Boolean = false,
    isSharingToChat: Boolean = false,
    onShareScanToChat: (
        pages: List<SharedScanPageInput>,
        onResult: (Result<String>) -> Unit,
    ) -> Unit = { _, _ -> },
    onShowMessage: (String) -> Unit,
    onScanSaved: (documentId: String) -> Unit = {},
): Pair<PrivateScanFlowController, PrivateScansUiState> {
    val viewModel: PrivateScansViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) as Application
                PrivateScansViewModel(app)
            }
        },
    )

    val context = LocalContext.current
    val currentOnShowMessage = androidx.compose.runtime.rememberUpdatedState(onShowMessage)
    val currentOnScanSaved = androidx.compose.runtime.rememberUpdatedState(onScanSaved)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selectedDocument by viewModel.selectedDocument.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val isExtractingText by viewModel.isExtractingText.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { msg ->
            currentOnShowMessage.value(msg)
        }
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var editorSourceUri by remember { mutableStateOf<Uri?>(null) }
    var editorSourceIsTempCamera by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val capturedUri = pendingCameraUri
        if (success && capturedUri != null) {
            editorSourceUri = capturedUri
            editorSourceIsTempCamera = true
        } else {
            viewModel.cleanupTempCapture(capturedUri)
        }
        pendingCameraUri = null
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            editorSourceUri = uri
            editorSourceIsTempCamera = false
        }
    }

    val launchLegacyCamera: () -> Unit = {
        runCatching {
            val uri = viewModel.createTempCameraCaptureUri()
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        }.onFailure { err ->
            pendingCameraUri?.let { viewModel.cleanupTempCapture(it) }
            pendingCameraUri = null
            currentOnShowMessage.value(err.localizedMessage ?: "No camera app available on this device")
        }
    }

    val scannerOptions = remember {
        GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(10)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
    }

    val documentScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        when (result.resultCode) {
            Activity.RESULT_OK -> {
                val scanningResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
                val pageUris = scanningResult?.pages.orEmpty().map { it.imageUri }
                if (pageUris.isEmpty()) {
                    currentOnShowMessage.value("No scanned pages returned")
                } else {
                    val baseTitle = "Scan ${SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date())}"
                    viewModel.saveScannedPages(
                        pageUris = pageUris,
                        baseTitle = baseTitle,
                        onSaved = { firstDocId ->
                            viewModel.selectDocument(firstDocId)
                            currentOnScanSaved.value(firstDocId)
                        },
                    )
                }
            }
            Activity.RESULT_CANCELED -> Unit
            else -> {
                currentOnShowMessage.value("Document scanner unavailable — using standard capture")
                launchLegacyCamera()
            }
        }
    }

    val launchCamera: () -> Unit = {
        val activity = context.findActivity()
        if (activity == null) {
            currentOnShowMessage.value("Document scanner unavailable — using standard capture")
            launchLegacyCamera()
        } else {
            runCatching {
                GmsDocumentScanning.getClient(scannerOptions)
                    .getStartScanIntent(activity)
                    .addOnSuccessListener { intentSender ->
                        runCatching {
                            documentScannerLauncher.launch(
                                IntentSenderRequest.Builder(intentSender).build(),
                            )
                        }.onFailure { err ->
                            currentOnShowMessage.value(
                                err.localizedMessage?.let {
                                    "Document scanner unavailable ($it) — using standard capture"
                                } ?: "Document scanner unavailable — using standard capture",
                            )
                            launchLegacyCamera()
                        }
                    }
                    .addOnFailureListener { err ->
                        currentOnShowMessage.value(
                            err.localizedMessage?.let {
                                "Document scanner unavailable ($it) — using standard capture"
                            } ?: "Document scanner unavailable — using standard capture",
                        )
                        launchLegacyCamera()
                    }
            }.onFailure { err ->
                currentOnShowMessage.value(
                    err.localizedMessage?.let {
                        "Document scanner unavailable ($it) — using standard capture"
                    } ?: "Document scanner unavailable — using standard capture",
                )
                launchLegacyCamera()
            }
        }
    }

    val launchGallery: () -> Unit = {
        runCatching {
            pickPhotoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        }.onFailure { err ->
            currentOnShowMessage.value(err.localizedMessage ?: "Unable to open photo picker")
        }
    }

    val activeEditorUri = editorSourceUri
    if (activeEditorUri != null) {
        val cleanupCurrentEditorCapture = {
            if (editorSourceIsTempCamera) {
                viewModel.cleanupTempCapture(activeEditorUri)
            }
            editorSourceUri = null
            editorSourceIsTempCamera = false
        }
        ScanEditorDialog(
            sourceUri = activeEditorUri,
            inventoryItems = inventoryItems,
            isSaving = isSaving,
            onDismiss = cleanupCurrentEditorCapture,
            onSave = { title, sourceBitmap, quarterTurns, cropRect, filterMode, initialAttachedItems ->
                viewModel.saveEditedScan(
                    title = title,
                    sourceBitmap = sourceBitmap,
                    quarterTurns = quarterTurns,
                    cropRect = cropRect,
                    filterMode = filterMode,
                    initialAttachedItems = initialAttachedItems,
                    onSaved = { newId ->
                        cleanupCurrentEditorCapture()
                        viewModel.selectDocument(newId)
                        onScanSaved(newId)
                    },
                )
            },
        )
    }

    val activeDetail = selectedDocument
    if (activeDetail != null) {
        val allScans = remember(uiState.results) {
            uiState.results.map { it.documentWithItems }
        }
        val shareCandidatePages = remember(activeDetail, allScans) {
            SharedScanUtils.resolveSharePageGroup(
                selected = activeDetail,
                allScans = allScans,
            )
        }
        ScanDetailDialog(
            documentWithItems = activeDetail,
            imageFile = viewModel.resolvePrivateImageFile(activeDetail.document.imageFileName),
            inventoryItems = inventoryItems,
            isExtractingText = isExtractingText,
            shareCandidatePages = shareCandidatePages,
            isOnline = isOnline,
            blindCountMode = blindCountMode,
            isSharingToChat = isSharingToChat,
            onShareToChat = { selectedPages, onResult ->
                val pageInputs = selectedPages.map { pageDoc ->
                    SharedScanPageInput(
                        documentId = pageDoc.document.id,
                        title = pageDoc.document.title,
                        imageFile = viewModel.resolvePrivateImageFile(pageDoc.document.imageFileName),
                        attachedItems = pageDoc.attachedItems,
                    )
                }
                onShareScanToChat(pageInputs, onResult)
            },
            onShowMessage = onShowMessage,
            onBack = { viewModel.selectDocument(null) },
            onRenameScan = { newTitle, done ->
                viewModel.renameScan(activeDetail.document.id, newTitle, done)
            },
            onUpdateExtractedText = { updatedText, done ->
                viewModel.updateExtractedText(activeDetail.document.id, updatedText, done)
            },
            onRescanExtractedText = {
                viewModel.rescanExtractedText(activeDetail.document.id)
            },
            onCopyExtractedText = { textToCopy ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Extracted Scan Details", textToCopy))
                    onShowMessage("Extracted text copied to clipboard")
                }
            },
            onDeleteScan = {
                viewModel.deleteScan(activeDetail.document.id)
            },
            onSaveAttachedItem = { existingId, name, qtyValue, unitOfMeasure, notes, checked, createdAt, done ->
                viewModel.saveAttachedItem(
                    documentId = activeDetail.document.id,
                    existingItemId = existingId,
                    itemName = name,
                    quantityValue = qtyValue,
                    unitOfMeasure = unitOfMeasure,
                    notes = notes,
                    isChecked = checked,
                    existingCreatedAt = createdAt,
                    onDone = done,
                )
            },
            onSaveAttachedItemsBatch = { drafts, done ->
                viewModel.saveAttachedItemsBatch(
                    documentId = activeDetail.document.id,
                    drafts = drafts,
                    onDone = done,
                )
            },
            onToggleItemChecked = { itemId, checked ->
                viewModel.toggleAttachedItemChecked(activeDetail.document.id, itemId, checked)
            },
            onDeleteAttachedItem = { itemId ->
                viewModel.deleteAttachedItem(activeDetail.document.id, itemId)
            },
        )
    }

    val controller = remember(viewModel) {
        PrivateScanFlowController(
            viewModel = viewModel,
            launchCamera = launchCamera,
            launchGallery = launchGallery,
        )
    }
    return controller to uiState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanSourcePickerSheet(
    savedScanCount: Int,
    onTakePhoto: () -> Unit,
    onUploadImage: () -> Unit,
    onViewSavedScans: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ErpTokens.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("chat_scan_source_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Scan or Upload Document",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Crop, enhance, extract text & link inventory items",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close scanner options")
                }
            }

            StoredPrivatelyBadge()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ErpPrimaryButton(
                    onClick = {
                        onDismiss()
                        onTakePhoto()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_sheet_take_photo_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(ErpTokens.IconInline),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.take_photo_action), maxLines = 1)
                }
                ErpSecondaryButton(
                    onClick = {
                        onDismiss()
                        onUploadImage()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_sheet_upload_image_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(ErpTokens.IconInline),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.upload_image_action), maxLines = 1)
                }
            }

            if (onViewSavedScans != null) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onViewSavedScans()
                    },
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_sheet_view_scans_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DocumentScanner,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("View Saved Scans ($savedScanCount)")
                }
            }
        }
    }
}

@Composable
fun PrivateScansTabContent(
    controller: PrivateScanFlowController,
    uiState: PrivateScansUiState,
    modifier: Modifier = Modifier,
) {
    val layout = rememberErpLayoutMetrics()
    val semantic = LocalErpSemanticColors.current
    var quickFilter by remember { mutableStateOf(ScanQuickFilter.ALL) }

    if (uiState.isLoading) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val totalLinkedItems = remember(uiState.results) {
        uiState.results.sumOf { it.documentWithItems.attachedItems.size }
    }
    val pendingLinkedItems = remember(uiState.results) {
        uiState.results.sumOf { r -> r.documentWithItems.attachedItems.count { !it.isChecked } }
    }
    val filteredResults = remember(uiState.results, quickFilter) {
        when (quickFilter) {
            ScanQuickFilter.ALL -> uiState.results
            ScanQuickFilter.HAS_ITEMS -> uiState.results.filter { it.documentWithItems.attachedItems.isNotEmpty() }
            ScanQuickFilter.HAS_TEXT -> uiState.results.filter { it.documentWithItems.document.extractedText.isNotBlank() }
            ScanQuickFilter.PENDING_CHECK -> uiState.results.filter { r ->
                r.documentWithItems.attachedItems.any { !it.isChecked }
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("chat_scanned_docs_list"),
        contentPadding = PaddingValues(
            start = layout.screenHorizontalPad,
            end = layout.screenHorizontalPad,
            top = layout.elementGap,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "private_scans_actions_card") {
            ErpCard(
                contentPadding = PaddingValues(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StoredPrivatelyBadge()
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VaultStatPill(
                                label = "${uiState.totalCount} ${if (uiState.totalCount == 1) "Doc" else "Docs"}",
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                            if (totalLinkedItems > 0) {
                                VaultStatPill(
                                    label = "$totalLinkedItems Items",
                                    containerColor = semantic.accentBg,
                                    contentColor = semantic.accentFg,
                                )
                            }
                            if (pendingLinkedItems > 0) {
                                VaultStatPill(
                                    label = "$pendingLinkedItems Open",
                                    containerColor = semantic.shortBg,
                                    contentColor = semantic.shortFg,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ErpPrimaryButton(
                            onClick = controller.launchCamera,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("private_scans_take_photo_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.take_photo_action), maxLines = 1)
                        }
                        ErpSecondaryButton(
                            onClick = controller.launchGallery,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("private_scans_upload_image_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.upload_image_action), maxLines = 1)
                        }
                    }
                }
            }
        }

        item(key = "private_scans_search_and_filter") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = controller.viewModel::updateSearchQuery,
                    placeholder = {
                        Text(
                            text = "Search document title, OCR text, or items…",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search scanned documents",
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { controller.viewModel.updateSearchQuery("") },
                                modifier = Modifier.testTag("private_scans_clear_search_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    singleLine = true,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("private_scans_search_input"),
                )

                if (uiState.totalCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ScanQuickFilter.entries.forEach { filter ->
                            val selected = quickFilter == filter
                            FilterChip(
                                selected = selected,
                                onClick = { quickFilter = filter },
                                label = {
                                    Text(
                                        text = filter.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                }
            }
        }

        if (uiState.totalCount == 0) {
            item(key = "private_scans_empty_state") {
                ErpEmptyState(
                    icon = Icons.Rounded.DocumentScanner,
                    title = "No scanned documents yet",
                    subtitle = "Capture receipts, invoices, or delivery notes privately on device with automatic text extraction and item linking.",
                    actionLabel = stringResource(R.string.take_photo_action),
                    onAction = controller.launchCamera,
                    secondaryActionLabel = stringResource(R.string.upload_image_action),
                    onSecondaryAction = controller.launchGallery,
                    actionTestTag = "empty_take_photo_button",
                    secondaryActionTestTag = "empty_upload_image_button",
                )
            }
        } else if (filteredResults.isEmpty()) {
            item(key = "private_scans_no_search_results") {
                ErpEmptyState(
                    icon = Icons.Rounded.SearchOff,
                    title = "No matching documents",
                    subtitle = if (uiState.searchQuery.isNotBlank()) {
                        "No saved document, text detail, or attached item matched \"${uiState.searchQuery}\"."
                    } else {
                        "No documents match the \"${quickFilter.label}\" filter."
                    },
                    actionLabel = "Reset Filters",
                    onAction = {
                        quickFilter = ScanQuickFilter.ALL
                        controller.viewModel.updateSearchQuery("")
                    },
                    actionTestTag = "clear_scan_search_empty_button",
                )
            }
        } else {
            item(key = "private_scans_count_row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${filteredResults.size} of ${uiState.totalCount} documents",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Tap any card to inspect",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(
                items = filteredResults,
                key = { it.documentWithItems.document.id },
            ) { result ->
                PrivateScanCard(
                    result = result,
                    imageFile = controller.viewModel.resolvePrivateImageFile(
                        result.documentWithItems.document.imageFileName,
                    ),
                    onClick = {
                        controller.viewModel.selectDocument(result.documentWithItems.document.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun VaultStatPill(
    label: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
) {
    Surface(
        color = containerColor,
        shape = ErpTokens.ChipShape,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.tabularMono(),
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrivateScanCard(
    result: ScannedDocumentSearchResult,
    imageFile: File,
    onClick: () -> Unit,
) {
    val semantic = LocalErpSemanticColors.current
    val doc = result.documentWithItems.document
    val attachedCount = result.documentWithItems.attachedItems.size
    val checkedCount = result.documentWithItems.attachedItems.count { it.isChecked }
    val allChecked = attachedCount > 0 && checkedCount == attachedCount
    val filterMode = remember(doc.filterMode) { ScanFilterMode.fromCode(doc.filterMode) }
    val dateLabel = remember(doc.updatedAt) {
        SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(doc.updatedAt))
    }

    val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = imageFile.absolutePath) {
        value = withContext(Dispatchers.IO) {
            if (imageFile.exists()) {
                DocumentScanImageProcessor.decodeFileBitmap(
                    filePath = imageFile.absolutePath,
                    maxDimensionPx = 320,
                )
            } else {
                null
            }
        }
    }

    ErpCard(
        onClick = onClick,
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("private_scan_card_${doc.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Document-proportioned framed thumbnail
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.size(width = 62.dp, height = 82.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val bmp = thumbnail?.takeUnless { it.isRecycled }
                    if (bmp != null) {
                        val imgBitmap = remember(bmp) { bmp.asImageBitmap() }
                        Image(
                            bitmap = imgBitmap,
                            contentDescription = doc.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.stored_privately_badge),
                        tint = semantic.infoFg,
                        modifier = Modifier.size(14.dp),
                    )
                }

                Text(
                    text = "$dateLabel · ${filterMode.shortLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val previewCallout = when {
                    result.matchedAttachedItemNames.isNotEmpty() ->
                        "Item match: ${result.matchedAttachedItemNames.joinToString(", ")}" to MaterialTheme.colorScheme.primary
                    !result.matchedExtractedTextSnippet.isNullOrBlank() ->
                        "Text match: ${result.matchedExtractedTextSnippet}" to semantic.matchFg
                    doc.extractedText.isNotBlank() -> {
                        val firstLine = doc.extractedText.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                        if (firstLine.isNotEmpty()) {
                            firstLine to MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            null
                        }
                    }
                    else -> null
                }

                if (previewCallout != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = previewCallout.first,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = previewCallout.second,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        color = when {
                            allChecked -> semantic.matchBg
                            attachedCount > 0 -> semantic.accentBg
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = ErpTokens.ChipShape,
                        modifier = Modifier.testTag("scan_linked_items_badge_${doc.id}"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        ) {
                            Icon(
                                imageVector = if (allChecked) Icons.Rounded.CheckCircle else Icons.Rounded.Checklist,
                                contentDescription = null,
                                tint = when {
                                    allChecked -> semantic.matchFg
                                    attachedCount > 0 -> semantic.accentFg
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = buildString {
                                    append(PrivateScanSearchUtils.formatLinkedItemsBadge(attachedCount))
                                    if (attachedCount > 0) {
                                        append(" · $checkedCount/$attachedCount")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    allChecked -> semantic.matchFg
                                    attachedCount > 0 -> semantic.accentFg
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }

                    if (doc.extractedText.isNotBlank()) {
                        val lineCount = remember(doc.extractedText) {
                            ScanTextExtractor.countNonEmptyLines(doc.extractedText)
                        }
                        Surface(
                            color = semantic.matchBg,
                            shape = ErpTokens.ChipShape,
                            modifier = Modifier.testTag("scan_text_saved_badge_${doc.id}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = semantic.matchFg,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = if (lineCount == 1) "1 Line OCR" else "$lineCount Lines OCR",
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    fontWeight = FontWeight.SemiBold,
                                    color = semantic.matchFg,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Open scan details",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
