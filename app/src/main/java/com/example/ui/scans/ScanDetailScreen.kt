package com.example.ui.scans

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.AttachedScanItemEntity
import com.example.data.local.DraftAttachedScanItem
import com.example.data.local.PrivateScanSearchUtils
import com.example.data.local.ScannedDocumentWithItems
import com.example.data.model.InventoryItem
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpDangerButton
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.DocumentScanImageProcessor
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.ScanFilterMode
import com.example.util.ScanTextExtractor
import com.example.util.SharedScanUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScanDetailDialog(
    documentWithItems: ScannedDocumentWithItems,
    imageFile: File,
    inventoryItems: List<InventoryItem> = emptyList(),
    isExtractingText: Boolean = false,
    shareCandidatePages: List<ScannedDocumentWithItems> = listOf(documentWithItems),
    isOnline: Boolean = true,
    blindCountMode: Boolean = false,
    isSharingToChat: Boolean = false,
    onShareToChat: (
        selectedPages: List<ScannedDocumentWithItems>,
        onResult: (Result<String>) -> Unit,
    ) -> Unit = { _, _ -> },
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit,
    onRenameScan: (newTitle: String, onDone: () -> Unit) -> Unit,
    onUpdateExtractedText: (newText: String, onDone: () -> Unit) -> Unit = { _, done -> done() },
    onRescanExtractedText: () -> Unit = {},
    onCopyExtractedText: (String) -> Unit = {},
    onDeleteScan: () -> Unit,
    onSaveAttachedItem: (
        existingItemId: String?,
        itemName: String,
        quantityValue: String,
        unitOfMeasure: String,
        notes: String,
        isChecked: Boolean,
        existingCreatedAt: Long?,
        onDone: () -> Unit,
    ) -> Unit,
    onSaveAttachedItemsBatch: (
        drafts: List<DraftAttachedScanItem>,
        onDone: () -> Unit,
    ) -> Unit = { _, done -> done() },
    onToggleItemChecked: (itemId: String, isChecked: Boolean) -> Unit,
    onDeleteAttachedItem: (itemId: String) -> Unit,
) {
    val semantic = LocalErpSemanticColors.current
    val layout = rememberErpLayoutMetrics()
    val doc = documentWithItems.document
    val items = remember(documentWithItems.attachedItems) {
        documentWithItems.attachedItems.sortedWith(
            compareBy<AttachedScanItemEntity> { it.isChecked }.thenBy { it.createdAt },
        )
    }

    var showRenameDialog by remember { mutableStateOf(false) }
    var showEditExtractedTextDialog by remember { mutableStateOf(false) }
    var showDeleteScanDialog by remember { mutableStateOf(false) }
    var showMultiInventoryPicker by remember { mutableStateOf(false) }
    var showFullscreenZoom by remember { mutableStateOf(false) }
    var isExtractedExpanded by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<AttachedScanItemEntity?>(null) }
    var deletingItem by remember { mutableStateOf<AttachedScanItemEntity?>(null) }
    var showAddItemDialog by remember { mutableStateOf(false) }
    var showSelectSharePagesDialog by remember(doc.id) { mutableStateOf(false) }
    var showShareConfirmDialog by remember(doc.id) { mutableStateOf(false) }
    var pendingSharePages by remember(doc.id) { mutableStateOf<List<ScannedDocumentWithItems>>(emptyList()) }
    var shareFeedback by remember(doc.id) { mutableStateOf<Pair<Boolean, String>?>(null) }
    val dialogSnackbarHostState = remember { SnackbarHostState() }
    val dialogScope = rememberCoroutineScope()

    val showShareBannerAndSnackbar: (Boolean, String) -> Unit = { isError, msg ->
        shareFeedback = isError to msg
        dialogScope.launch {
            dialogSnackbarHostState.currentSnackbarData?.dismiss()
            dialogSnackbarHostState.showSnackbar(msg)
        }
    }

    val startShareToChatFlow: () -> Unit = {
        if (!isSharingToChat) {
            if (!isOnline) {
                val offlineMsg = "Connect to the internet to share scan images in Team Chat"
                showShareBannerAndSnackbar(true, offlineMsg)
                onShowMessage(offlineMsg)
            } else {
                val candidates = shareCandidatePages.ifEmpty { listOf(documentWithItems) }
                if (candidates.size > SharedScanUtils.MAX_SHARED_SCAN_PAGES) {
                    val defaultSelection = buildList {
                        add(documentWithItems)
                        candidates.forEach { cand ->
                            if (size < SharedScanUtils.MAX_SHARED_SCAN_PAGES && cand.document.id != documentWithItems.document.id) {
                                add(cand)
                            }
                        }
                    }
                    pendingSharePages = defaultSelection
                    showSelectSharePagesDialog = true
                } else {
                    pendingSharePages = candidates
                    showShareConfirmDialog = true
                }
            }
        }
    }

    val loadedBitmap by produceState<Bitmap?>(initialValue = null, key1 = imageFile.absolutePath) {
        value = withContext(Dispatchers.IO) {
            if (imageFile.exists()) {
                DocumentScanImageProcessor.decodeFileBitmap(
                    filePath = imageFile.absolutePath,
                    maxDimensionPx = 1800,
                )
            } else {
                null
            }
        }
    }

    val filterMode = remember(doc.filterMode) { ScanFilterMode.fromCode(doc.filterMode) }
    val dateText = remember(doc.createdAt) {
        SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(Date(doc.createdAt))
    }
    val checkedCount = items.count { it.isChecked }
    val ocrLineCount = remember(doc.extractedText) {
        ScanTextExtractor.countNonEmptyLines(doc.extractedText)
    }

    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler {
            if (showFullscreenZoom) {
                showFullscreenZoom = false
            } else {
                onBack()
            }
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = dialogSnackbarHostState) },
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("scan_detail_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to scans",
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = doc.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$dateText · ${filterMode.shortLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { showRenameDialog = true },
                            modifier = Modifier.testTag("scan_detail_rename_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Rename scan",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(
                            onClick = { showDeleteScanDialog = true },
                            modifier = Modifier.testTag("scan_detail_delete_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete scan",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter,
            ) {
                val isWidePane = maxWidth >= 760.dp

                val previewStageCard: @Composable () -> Unit = {
                    ErpCard(
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(semantic.studioCanvas)
                                    .clickable(enabled = loadedBitmap?.let { !it.isRecycled } == true) {
                                        showFullscreenZoom = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                val bmp = loadedBitmap?.takeUnless { it.isRecycled }
                                if (bmp == null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(210.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (imageFile.exists()) {
                                            CircularProgressIndicator(color = semantic.studioOnDark)
                                        } else {
                                            Text(
                                                text = "Private image file unavailable",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                } else {
                                    val imgBitmap = remember(bmp) { bmp.asImageBitmap() }
                                    Image(
                                        bitmap = imgBitmap,
                                        contentDescription = doc.title,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 190.dp, max = 330.dp)
                                            .padding(8.dp),
                                    )
                                    Surface(
                                        color = semantic.studioOverlayScrim,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(0.75.dp, semantic.studioOnDark.copy(alpha = 0.25f)),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(10.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ZoomIn,
                                                contentDescription = "Zoom scan image",
                                                tint = semantic.studioOnDark,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = "Tap to Zoom",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StoredPrivatelyBadge()
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = ErpTokens.ChipShape,
                                ) {
                                    Text(
                                        text = filterMode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .padding(bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ErpPrimaryButton(
                                    onClick = startShareToChatFlow,
                                    enabled = !isSharingToChat && imageFile.exists(),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("scan_detail_share_to_chat_button"),
                                ) {
                                    if (isSharingToChat) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Sharing to chat…", maxLines = 1)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Share to chat", maxLines = 1)
                                    }
                                }

                                val currentFeedback = shareFeedback
                                if (currentFeedback != null) {
                                    val (isErr, msg) = currentFeedback
                                    Surface(
                                        color = if (isErr) MaterialTheme.colorScheme.errorContainer else semantic.matchBg,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isErr) MaterialTheme.colorScheme.error else semantic.matchFg.copy(alpha = 0.35f),
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("scan_detail_share_feedback_banner"),
                                    ) {
                                        Text(
                                            text = msg,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else semantic.matchFg,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val extractedTextCard: @Composable () -> Unit = {
                    ErpCard(
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scan_extracted_text_card"),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.extracted_text_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (ocrLineCount > 0) {
                                        Surface(
                                            color = semantic.matchBg,
                                            shape = ErpTokens.ChipShape,
                                        ) {
                                            Text(
                                                text = "$ocrLineCount ${if (ocrLineCount == 1) "line" else "lines"}",
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                fontWeight = FontWeight.Bold,
                                                color = semantic.matchFg,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }

                                if (doc.extractedText.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onCopyExtractedText(doc.extractedText) },
                                            modifier = Modifier
                                                .size(40.dp)
                                                .testTag("copy_extracted_text_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = stringResource(R.string.copy_text_action),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = { showEditExtractedTextDialog = true },
                                            modifier = Modifier
                                                .size(40.dp)
                                                .testTag("edit_extracted_text_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit text",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = onRescanExtractedText,
                                            enabled = !isExtractingText,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .testTag("rescan_extracted_text_button"),
                                        ) {
                                            if (isExtractingText) {
                                                CircularProgressIndicator(
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.DocumentScanner,
                                                    contentDescription = "Re-scan text",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (doc.extractedText.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        val bodyScroll = rememberScrollState()
                                        Box(
                                            modifier = if (isExtractedExpanded) {
                                                Modifier.fillMaxWidth()
                                            } else {
                                                Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 150.dp)
                                                    .verticalScroll(bodyScroll)
                                            },
                                        ) {
                                            SelectionContainer {
                                                Text(
                                                    text = doc.extractedText,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontSize = 12.5.sp,
                                                        lineHeight = 18.sp,
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("scan_extracted_text_body"),
                                                )
                                            }
                                        }
                                        if (ocrLineCount > 5) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End,
                                            ) {
                                                TextButton(
                                                    onClick = { isExtractedExpanded = !isExtractedExpanded },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                ) {
                                                    Text(
                                                        text = if (isExtractedExpanded) "Show Less" else "Show All ($ocrLineCount lines)",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    Icon(
                                                        imageVector = if (isExtractedExpanded) {
                                                            Icons.Rounded.ExpandLess
                                                        } else {
                                                            Icons.Rounded.ExpandMore
                                                        },
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "No text collected from this picture yet. Extract readable text offline or enter details manually.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ErpPrimaryButton(
                                        onClick = onRescanExtractedText,
                                        enabled = !isExtractingText,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("extract_text_now_button"),
                                    ) {
                                        if (isExtractingText) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Scanning…", maxLines = 1)
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.DocumentScanner,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.extract_text_action), maxLines = 1)
                                        }
                                    }
                                    ErpSecondaryButton(
                                        onClick = { showEditExtractedTextDialog = true },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("add_extracted_text_manually_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add Text", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                val attachedItemsWorkspaceCard: @Composable () -> Unit = {
                    ErpCard(
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Checklist,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "${stringResource(R.string.attached_items_title)} (${items.size})",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    if (items.isNotEmpty()) {
                                        val allChecked = checkedCount == items.size
                                        Surface(
                                            color = if (allChecked) semantic.matchBg else semantic.accentBg,
                                            shape = ErpTokens.ChipShape,
                                        ) {
                                            Text(
                                                text = "$checkedCount/${items.size} Checked",
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                fontWeight = FontWeight.Bold,
                                                color = if (allChecked) semantic.matchFg else semantic.accentFg,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ErpPrimaryButton(
                                        onClick = { showMultiInventoryPicker = true },
                                        enabled = inventoryItems.isNotEmpty(),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1.25f)
                                            .testTag("choose_inventory_multi_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Inventory2,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (inventoryItems.isNotEmpty()) {
                                                "Choose Inventory"
                                            } else {
                                                "No Inventory"
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    ErpSecondaryButton(
                                        onClick = { showAddItemDialog = true },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("add_attached_item_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Add Custom", maxLines = 1)
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                            if (items.isEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = ErpTokens.ChipShape,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Checklist,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(9.dp)
                                                .size(20.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "No items linked to this scan",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "Multi-select inventory items or add a custom line. Qty and UOM stay cleanly separated.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            } else {
                                val itemsById = remember(items) { items.associateBy { it.id } }
                                AttachedScanItemsErpTable(
                                    rows = items.map { entity ->
                                        AttachedItemTableRowUi(
                                            id = entity.id,
                                            itemName = entity.itemName,
                                            quantityValue = entity.quantityValue,
                                            unitOfMeasure = entity.unitOfMeasure,
                                            notes = entity.notes,
                                            isChecked = entity.isChecked,
                                        )
                                    },
                                    showCheckColumn = true,
                                    docked = true,
                                    onToggleChecked = onToggleItemChecked,
                                    onEditRow = { rowId ->
                                        editingItem = itemsById[rowId]
                                    },
                                    onDeleteRow = { rowId ->
                                        deletingItem = itemsById[rowId]
                                    },
                                )
                            }
                        }
                    }
                }

                if (isWidePane) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 1100.dp)
                            .fillMaxSize()
                            .padding(horizontal = layout.screenHorizontalPad, vertical = layout.screenTopPad),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        LazyColumn(
                            modifier = Modifier.weight(0.45f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item(key = "scan_preview_card") { previewStageCard() }
                            item(key = "extracted_text_card") { extractedTextCard() }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(0.55f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item(key = "attached_items_workspace") { attachedItemsWorkspaceCard() }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 880.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = layout.screenHorizontalPad,
                            vertical = layout.screenTopPad,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "scan_preview_card") { previewStageCard() }
                        item(key = "extracted_text_card") { extractedTextCard() }
                        item(key = "attached_items_workspace") { attachedItemsWorkspaceCard() }
                    }
                }
            }
        }
    }

    val zoomBitmap = loadedBitmap?.takeUnless { it.isRecycled }
    if (showFullscreenZoom && zoomBitmap != null) {
        FullscreenZoomScanDialog(
            title = doc.title,
            bitmap = zoomBitmap,
            onDismiss = { showFullscreenZoom = false },
        )
    }

    if (showRenameDialog) {
        var renameValue by remember(doc.id, doc.title) { mutableStateOf(doc.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Rename Private Scan") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    label = { Text("Document Title") },
                    singleLine = true,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_scan_input"),
                )
            },
            confirmButton = {
                ErpPrimaryButton(
                    onClick = {
                        onRenameScan(renameValue) {
                            showRenameDialog = false
                        }
                    },
                    enabled = renameValue.trim().isNotEmpty(),
                    modifier = Modifier.testTag("confirm_rename_scan_button"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRenameDialog = false },
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showDeleteScanDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteScanDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete Private Scan?") },
            text = {
                Text(
                    "This permanently removes \"${doc.title}\", its private image file, and all ${items.size} attached items from this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                ErpDangerButton(
                    onClick = {
                        showDeleteScanDialog = false
                        onDeleteScan()
                    },
                    modifier = Modifier.testTag("confirm_delete_scan_button"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteScanDialog = false },
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val activeEditItem = editingItem
    if (showAddItemDialog || activeEditItem != null) {
        AttachedItemEditorDialog(
            existingItem = activeEditItem,
            inventoryItems = inventoryItems,
            onDismiss = {
                showAddItemDialog = false
                editingItem = null
            },
            onSave = { name, qtyValue, unitOfMeasure, notes, checked ->
                onSaveAttachedItem(
                    activeEditItem?.id,
                    name,
                    qtyValue,
                    unitOfMeasure,
                    notes,
                    checked,
                    activeEditItem?.createdAt,
                ) {
                    showAddItemDialog = false
                    editingItem = null
                }
            },
            onDelete = if (activeEditItem != null) {
                {
                    showAddItemDialog = false
                    editingItem = null
                    deletingItem = activeEditItem
                }
            } else {
                null
            },
        )
    }

    if (showMultiInventoryPicker) {
        MultiSelectInventoryForScanDialog(
            inventoryItems = inventoryItems,
            saveButtonLabel = "Save to Scan",
            onDismiss = { showMultiInventoryPicker = false },
            onSaveDrafts = { drafts ->
                onSaveAttachedItemsBatch(drafts) {
                    showMultiInventoryPicker = false
                }
            },
        )
    }

    val activeDeleteItem = deletingItem
    if (activeDeleteItem != null) {
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Remove Attached Item?") },
            text = {
                Text(
                    "Remove \"${activeDeleteItem.itemName}\" from this scan's checklist?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                ErpDangerButton(
                    onClick = {
                        onDeleteAttachedItem(activeDeleteItem.id)
                        deletingItem = null
                    },
                    modifier = Modifier.testTag("confirm_delete_attached_item_button"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deletingItem = null },
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showEditExtractedTextDialog) {
        var editedText by remember(doc.id, doc.extractedText) { mutableStateOf(doc.extractedText) }
        AlertDialog(
            onDismissRequest = { showEditExtractedTextDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Edit Extracted Text") },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    label = { Text("Details from Picture") },
                    placeholder = { Text("Invoice #, SKU codes, quantities, remarks…") },
                    minLines = 5,
                    maxLines = 10,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_extracted_text_input"),
                )
            },
            confirmButton = {
                ErpPrimaryButton(
                    onClick = {
                        onUpdateExtractedText(editedText) {
                            showEditExtractedTextDialog = false
                        }
                    },
                    modifier = Modifier.testTag("save_extracted_text_dialog_button"),
                ) {
                    Text("Save Text")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEditExtractedTextDialog = false },
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showSelectSharePagesDialog) {
        val candidates = shareCandidatePages.ifEmpty { listOf(documentWithItems) }
        val selectedIds = remember(candidates, pendingSharePages) {
            mutableStateListOf<String>().apply {
                pendingSharePages.forEach { add(it.document.id) }
            }
        }
        AlertDialog(
            onDismissRequest = { showSelectSharePagesDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Choose up to 5 pages") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "This scan has ${candidates.size} pages. Select up to ${SharedScanUtils.MAX_SHARED_SCAN_PAGES} pages to share in Team Chat (${selectedIds.size}/${SharedScanUtils.MAX_SHARED_SCAN_PAGES} selected).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = candidates,
                            key = { it.document.id },
                        ) { candidate ->
                            val isChecked = candidate.document.id in selectedIds
                            val canSelectMore = selectedIds.size < SharedScanUtils.MAX_SHARED_SCAN_PAGES
                            Surface(
                                onClick = {
                                    if (isChecked) {
                                        selectedIds.remove(candidate.document.id)
                                    } else if (canSelectMore) {
                                        selectedIds.add(candidate.document.id)
                                    }
                                },
                                color = if (isChecked) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                },
                                shape = ErpTokens.ButtonShape,
                                border = BorderStroke(
                                    1.dp,
                                    if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        enabled = isChecked || canSelectMore,
                                        onCheckedChange = { checked ->
                                            if (checked && canSelectMore && !isChecked) {
                                                selectedIds.add(candidate.document.id)
                                            } else if (!checked) {
                                                selectedIds.remove(candidate.document.id)
                                            }
                                        },
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = candidate.document.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val attachedLabel = if (candidate.attachedItems.isNotEmpty()) {
                                            "${candidate.attachedItems.size} attached item(s)"
                                        } else {
                                            "No attached items"
                                        }
                                        Text(
                                            text = attachedLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                ErpPrimaryButton(
                    onClick = {
                        val chosen = candidates.filter { it.document.id in selectedIds }
                            .take(SharedScanUtils.MAX_SHARED_SCAN_PAGES)
                        if (chosen.isNotEmpty()) {
                            pendingSharePages = chosen
                            showSelectSharePagesDialog = false
                            showShareConfirmDialog = true
                        }
                    },
                    enabled = selectedIds.isNotEmpty() && selectedIds.size <= SharedScanUtils.MAX_SHARED_SCAN_PAGES,
                    modifier = Modifier.testTag("confirm_select_share_pages_button"),
                ) {
                    Text("Continue (${selectedIds.size})")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSelectSharePagesDialog = false },
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showShareConfirmDialog) {
        val pagesToConfirm = pendingSharePages.ifEmpty { listOf(documentWithItems) }
        val totalAttached = pagesToConfirm.sumOf { it.attachedItems.size }
        val pageSummary = if (pagesToConfirm.size == 1) "1 page" else "${pagesToConfirm.size} pages"
        AlertDialog(
            onDismissRequest = { if (!isSharingToChat) showShareConfirmDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Share this scan with the whole team?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = buildString {
                            append("This will post $pageSummary")
                            if (totalAttached > 0) {
                                append(" and $totalAttached attached item(s)")
                            }
                            append(" to Team Chat. Shared scans expire automatically after 30 days.")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (blindCountMode) {
                        Text(
                            text = "Blind count mode is active: ERP stock balances will not be included.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.infoFg,
                        )
                    }
                }
            },
            confirmButton = {
                ErpPrimaryButton(
                    onClick = {
                        if (!isOnline) {
                            showShareConfirmDialog = false
                            val offlineMsg = "Connect to the internet to share scan images in Team Chat"
                            showShareBannerAndSnackbar(true, offlineMsg)
                            onShowMessage(offlineMsg)
                        } else if (!isSharingToChat) {
                            shareFeedback = null
                            showShareConfirmDialog = false
                            onShareToChat(pagesToConfirm) { result ->
                                result
                                    .onSuccess { msg -> showShareBannerAndSnackbar(false, msg) }
                                    .onFailure { err ->
                                        showShareBannerAndSnackbar(
                                            true,
                                            err.localizedMessage ?: "Unable to share scan in Team Chat.",
                                        )
                                    }
                            }
                        }
                    },
                    enabled = !isSharingToChat,
                    modifier = Modifier.testTag("confirm_share_scan_dialog_button"),
                ) {
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showShareConfirmDialog = false },
                    enabled = !isSharingToChat,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier.testTag("cancel_share_scan_dialog_button"),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun FullscreenZoomScanDialog(
    title: String,
    bitmap: Bitmap,
    onDismiss: () -> Unit,
) {
    val semantic = LocalErpSemanticColors.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        offset = if (nextScale > 1.01f) {
            offset + panChange
        } else {
            Offset.Zero
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler { onDismiss() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(semantic.studioBackdrop),
        ) {
            val imgBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imgBitmap,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
                    .transformable(state = transformState),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = semantic.studioOverlayScrim,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = semantic.studioOnDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    onClick = onDismiss,
                    color = semantic.studioOverlayScrim,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close zoom view",
                            tint = semantic.studioOnDark,
                        )
                    }
                }
            }

            if (scale > 1.05f) {
                Surface(
                    onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    },
                    color = semantic.studioOverlayScrim,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, semantic.studioOnDark.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 28.dp),
                ) {
                    Text(
                        text = "Reset Zoom",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = semantic.studioOnDark,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachedItemEditorDialog(
    existingItem: AttachedScanItemEntity?,
    inventoryItems: List<InventoryItem>,
    onDismiss: () -> Unit,
    onSave: (
        itemName: String,
        quantityValue: String,
        unitOfMeasure: String,
        notes: String,
        isChecked: Boolean,
    ) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var itemName by remember(existingItem) { mutableStateOf(existingItem?.itemName.orEmpty()) }
    var quantityValue by remember(existingItem) { mutableStateOf(existingItem?.quantityValue.orEmpty()) }
    var unitOfMeasure by remember(existingItem) { mutableStateOf(existingItem?.unitOfMeasure.orEmpty()) }
    var notes by remember(existingItem) { mutableStateOf(existingItem?.notes.orEmpty()) }
    var isChecked by remember(existingItem) { mutableStateOf(existingItem?.isChecked ?: false) }
    var showInventoryPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ErpTokens.DialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (existingItem == null) "Attach Item to Scan" else "Edit Attached Item",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ErpSecondaryButton(
                    onClick = { showInventoryPicker = true },
                    enabled = inventoryItems.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pick_from_inventory_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Inventory2,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (inventoryItems.isNotEmpty()) {
                            "Choose from Inventory (${inventoryItems.size} items)"
                        } else {
                            "No Inventory Items Loaded"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedTextField(
                    value = itemName,
                    onValueChange = { itemName = it },
                    label = { Text("Item Name *") },
                    placeholder = { Text("Pick from inventory or type custom name") },
                    singleLine = true,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("attached_item_name_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = quantityValue,
                        onValueChange = { quantityValue = it },
                        label = { Text("Qty") },
                        placeholder = { Text("e.g. 12") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = ErpTokens.ButtonShape,
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("attached_item_qty_input"),
                    )
                    OutlinedTextField(
                        value = unitOfMeasure,
                        onValueChange = { unitOfMeasure = it },
                        label = { Text("UOM") },
                        placeholder = { Text("e.g. PCS") },
                        singleLine = true,
                        shape = ErpTokens.ButtonShape,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("attached_item_uom_input"),
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    placeholder = { Text("Batch #, rack, or remarks…") },
                    minLines = 2,
                    maxLines = 4,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("attached_item_notes_input"),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ErpTokens.ButtonShape)
                        .clickable { isChecked = !isChecked }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { isChecked = it },
                        modifier = Modifier.testTag("attached_item_dialog_checkbox"),
                    )
                    Text(
                        text = if (isChecked) "Checked / Verified" else "Unchecked",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (existingItem != null && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        shape = ErpTokens.ButtonShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dialog_delete_attached_item_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Delete Attached Item",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        },
        confirmButton = {
            ErpPrimaryButton(
                onClick = { onSave(itemName, quantityValue, unitOfMeasure, notes, isChecked) },
                enabled = itemName.trim().isNotEmpty(),
                modifier = Modifier.testTag("save_attached_item_button"),
            ) {
                Text(if (existingItem == null) "Attach Item" else "Save Changes")
            }
        },
        dismissButton = {
            ErpSecondaryButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_attached_item_button"),
            ) {
                Text("Cancel")
            }
        },
    )

    if (showInventoryPicker) {
        InventoryItemPickerForScanDialog(
            items = inventoryItems,
            onDismiss = { showInventoryPicker = false },
            onSelectItem = { picked ->
                itemName = if (picked.sku.isNotBlank()) "${picked.name} (${picked.sku})" else picked.name
                if (quantityValue.isBlank()) {
                    quantityValue = "1"
                }
                if (picked.uom.isNotBlank()) {
                    unitOfMeasure = picked.uom.trim()
                }
                if (notes.isBlank() && picked.location.isNotBlank()) {
                    notes = "Loc: ${picked.location}"
                }
                showInventoryPicker = false
            },
        )
    }
}

@Composable
private fun InventoryItemPickerForScanDialog(
    items: List<InventoryItem>,
    onDismiss: () -> Unit,
    onSelectItem: (InventoryItem) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(items, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) {
            items
        } else {
            items.filter { item ->
                item.sku.lowercase().contains(q) ||
                    item.name.lowercase().contains(q) ||
                    item.category.lowercase().contains(q) ||
                    item.warehouseName.lowercase().contains(q)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ErpTokens.DialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Choose Inventory Item",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "${filtered.size} of ${items.size} items",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close inventory picker")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search SKU, Item Name, or Category…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_inventory_picker_search"),
                )

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No matching inventory items",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = filtered,
                            key = { it.id },
                        ) { item ->
                            Surface(
                                onClick = { onSelectItem(item) },
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = ErpTokens.ButtonShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("scan_pick_inventory_item_${item.id}"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = ErpTokens.ChipShape,
                                        ) {
                                            Text(
                                                text = item.sku,
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                        if (item.uom.isNotBlank()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = ErpTokens.ChipShape,
                                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
                                            ) {
                                                Text(
                                                    text = "UOM: ${item.uom}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        Text(
                                            text = "Stock: ${formatDisplayQty(item.inStockQty)}",
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = listOfNotNull(
                                        item.category.takeIf { it.isNotBlank() },
                                        item.warehouseName.takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (meta.isNotBlank()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = ErpTokens.ButtonShape,
            ) {
                Text("Close")
            }
        },
    )
}

@Composable
fun StoredPrivatelyBadge(modifier: Modifier = Modifier) {
    val semantic = LocalErpSemanticColors.current
    Surface(
        color = semantic.infoBg,
        shape = ErpTokens.ChipShape,
        border = BorderStroke(0.75.dp, semantic.infoFg.copy(alpha = 0.25f)),
        modifier = modifier.testTag("stored_privately_badge"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = semantic.infoFg,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = stringResource(R.string.stored_privately_badge),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = semantic.infoFg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
