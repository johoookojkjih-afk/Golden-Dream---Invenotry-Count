package com.example.ui.scans

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Filter
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.DraftAttachedScanItem
import com.example.data.model.InventoryItem
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.util.DocumentScanImageProcessor
import com.example.util.NormalizedCropRect
import com.example.util.ScanFilterMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

private enum class CropDragHandle {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    MOVE_BOX,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanEditorDialog(
    sourceUri: Uri,
    inventoryItems: List<InventoryItem> = emptyList(),
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        sourceBitmap: Bitmap,
        quarterTurns: Int,
        cropRect: NormalizedCropRect,
        filterMode: ScanFilterMode,
        initialAttachedItems: List<DraftAttachedScanItem>,
    ) -> Unit,
) {
    val context = LocalContext.current
    val semantic = LocalErpSemanticColors.current
    val layout = rememberErpLayoutMetrics()

    val defaultTitle = remember(sourceUri) {
        val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        "Scan ${formatter.format(Date())}"
    }

    var titleText by remember(sourceUri) { mutableStateOf(defaultTitle) }
    var quarterTurns by remember(sourceUri) { mutableIntStateOf(0) }
    var filterMode by remember(sourceUri) { mutableStateOf(ScanFilterMode.MAGIC_COLOR) }
    var cropRect by remember(sourceUri) { mutableStateOf(NormalizedCropRect.FULL) }

    val stagedItems = remember(sourceUri) { mutableStateListOf<DraftAttachedScanItem>() }
    var showMultiInventoryPicker by remember { mutableStateOf(false) }

    var loadedBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(sourceUri) { mutableStateOf<String?>(null) }
    var previewBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var isProcessingPreview by remember(sourceUri) { mutableStateOf(false) }

    LaunchedEffect(sourceUri) {
        loadError = null
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                DocumentScanImageProcessor.decodeOrientedBitmap(
                    context = context,
                    uri = sourceUri,
                    maxDimensionPx = 1800,
                )
            }.getOrNull()
        }
        if (decoded == null) {
            loadError = "Unable to decode the selected image. Please choose another photo."
        } else {
            loadedBitmap = decoded
        }
    }

    DisposableEffect(sourceUri) {
        onDispose {
            // Do not manually recycle previewBitmap or loadedBitmap here because Compose/RenderThread
            // or an in-flight save coroutine may still read them during teardown; allow GC to collect.
            previewBitmap = null
            loadedBitmap = null
        }
    }

    LaunchedEffect(loadedBitmap, quarterTurns, filterMode) {
        val base = loadedBitmap?.takeUnless { it.isRecycled } ?: return@LaunchedEffect
        isProcessingPreview = true
        val generated = withContext(Dispatchers.Default) {
            val rotated = DocumentScanImageProcessor.rotateBitmapQuarterTurns(base, quarterTurns)
            try {
                val previewInput = if (maxOf(rotated.width, rotated.height) > 900) {
                    val ratio = 900f / maxOf(rotated.width, rotated.height).toFloat()
                    Bitmap.createScaledBitmap(
                        rotated,
                        (rotated.width * ratio).toInt().coerceAtLeast(1),
                        (rotated.height * ratio).toInt().coerceAtLeast(1),
                        true,
                    )
                } else {
                    rotated
                }
                val filtered = DocumentScanImageProcessor.applyScanFilter(previewInput, filterMode)
                if (previewInput !== rotated && !previewInput.isRecycled) {
                    previewInput.recycle()
                }
                filtered
            } finally {
                if (rotated !== base && !rotated.isRecycled) {
                    rotated.recycle()
                }
            }
        }
        previewBitmap = generated
        isProcessingPreview = false
    }

    val canSave = !isSaving && loadedBitmap?.let { !it.isRecycled } == true && loadError == null
    val triggerSave = {
        val src = loadedBitmap?.takeUnless { it.isRecycled }
        if (src != null && canSave) {
            onSave(
                titleText.trim().ifBlank { defaultTitle },
                src,
                quarterTurns,
                cropRect,
                filterMode,
                stagedItems.toList(),
            )
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = !isSaving,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler(enabled = !isSaving) {
            onDismiss()
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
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
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            onClick = { if (!isSaving) onDismiss() },
                            enabled = !isSaving,
                            modifier = Modifier.testTag("scan_editor_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel scan",
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Crop & Enhance",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Stored Privately in App · Tap Save when ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.infoFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ErpPrimaryButton(
                            onClick = triggerSave,
                            enabled = canSave,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("scan_editor_top_save_button"),
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save", maxLines = 1)
                            }
                        }
                    }
                }
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ErpSecondaryButton(
                            onClick = onDismiss,
                            enabled = !isSaving,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("scan_editor_cancel_button"),
                        ) {
                            Text("Cancel")
                        }
                        ErpPrimaryButton(
                            onClick = triggerSave,
                            enabled = canSave,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("scan_editor_save_button"),
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Saving…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(ErpTokens.IconInline),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (stagedItems.isNotEmpty()) {
                                        "Save Scan (${stagedItems.size} Items)"
                                    } else {
                                        "Save Private Scan"
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = layout.screenHorizontalPad, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. CamScanner-style Dark Studio Crop & Filter Dock Card
                ErpCard(
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val activePreviewBitmap = previewBitmap?.takeUnless { it.isRecycled }
                        if (loadError != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = loadError.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        } else if (activePreviewBitmap == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(290.dp)
                                    .background(semantic.studioCanvas),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = semantic.studioOnDark)
                            }
                        } else {
                            val bmp = activePreviewBitmap
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            val primaryColor = MaterialTheme.colorScheme.primary

                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(300.dp)
                                    .background(semantic.studioCanvas),
                                contentAlignment = Alignment.Center,
                            ) {
                                val containerW = maxWidth
                                val containerH = maxHeight
                                val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                                val boxAspect = containerW.value / containerH.value.coerceAtLeast(1f)
                                val fittedW = if (aspect > boxAspect) containerW else containerH * aspect
                                val fittedH = if (aspect > boxAspect) containerW / aspect else containerH

                                Box(
                                    modifier = Modifier.size(width = fittedW, height = fittedH),
                                ) {
                                    Image(
                                        bitmap = imageBitmap,
                                        contentDescription = "Scan preview",
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize(),
                                    )

                                    CropOverlayCanvas(
                                        cropRect = cropRect,
                                        accentColor = primaryColor,
                                        onCropChange = { updated -> cropRect = updated },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }

                                // Top-left status pill inside studio canvas
                                Surface(
                                    color = semantic.studioOverlayScrim,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(10.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        if (isProcessingPreview) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                color = semantic.studioOnDark,
                                                modifier = Modifier.size(12.dp),
                                            )
                                            Text(
                                                text = "Enhancing…",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.studioOnDark,
                                            )
                                        } else {
                                            Text(
                                                text = if (cropRect.isFullFrame()) {
                                                    "Drag corners to crop"
                                                } else {
                                                    "Crop adjusted"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (cropRect.isFullFrame()) semantic.studioOnDark else semantic.studioCropActive,
                                            )
                                        }
                                    }
                                }

                                if (!cropRect.isFullFrame()) {
                                    Surface(
                                        onClick = { cropRect = NormalizedCropRect.FULL },
                                        color = semantic.studioOverlayScrim,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(0.75.dp, semantic.studioOnDark.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                            .testTag("scan_editor_reset_crop_button"),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CropFree,
                                                contentDescription = null,
                                                tint = semantic.studioOnDark,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = "Reset Crop",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Compact Studio Controls Dock directly under preview
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Filter,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Filter & Orientation",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ScanFilterMode.entries.forEach { mode ->
                                    val selected = filterMode == mode
                                    FilterChip(
                                        selected = selected,
                                        onClick = { filterMode = mode },
                                        label = {
                                            Text(
                                                text = mode.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                                        ),
                                        modifier = Modifier.testTag("scan_filter_${mode.code.lowercase()}"),
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ErpSecondaryButton(
                                    onClick = {
                                        quarterTurns = DocumentScanImageProcessor.normalizeQuarterTurns(quarterTurns - 1)
                                        cropRect = NormalizedCropRect.FULL
                                    },
                                    enabled = !isSaving && loadedBitmap != null,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("scan_editor_rotate_left_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.RotateLeft,
                                        contentDescription = "Rotate left 90 degrees",
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Rotate -90°", maxLines = 1)
                                }
                                ErpSecondaryButton(
                                    onClick = {
                                        quarterTurns = DocumentScanImageProcessor.normalizeQuarterTurns(quarterTurns + 1)
                                        cropRect = NormalizedCropRect.FULL
                                    },
                                    enabled = !isSaving && loadedBitmap != null,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("scan_editor_rotate_right_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                                        contentDescription = "Rotate right 90 degrees",
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Rotate +90°", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // 2. Document Title & Auto-OCR Metadata Card
                ErpCard(
                    contentPadding = PaddingValues(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = titleText,
                            onValueChange = { titleText = it },
                            label = { Text("Document Title") },
                            placeholder = { Text("e.g. Delivery Receipt #402") },
                            singleLine = true,
                            shape = ErpTokens.ButtonShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scan_editor_title_input"),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = semantic.matchFg,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Readable text is extracted automatically on Save and stored privately in app.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // 3. Unified Inventory Linking Card
                ErpCard(
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Checklist,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Link Inventory Items (${stagedItems.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = "Multi-select inventory items now or after saving. Qty and UOM stay separated in a table.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ErpSecondaryButton(
                                onClick = { showMultiInventoryPicker = true },
                                enabled = inventoryItems.isNotEmpty() && !isSaving,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("scan_editor_choose_inventory_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Inventory2,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        inventoryItems.isEmpty() -> "No Inventory Items Loaded"
                                        stagedItems.isEmpty() -> "Choose Inventory Items (${inventoryItems.size})"
                                        else -> "Edit / Add More Inventory Items"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (stagedItems.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            AttachedScanItemsErpTable(
                                rows = stagedItems.map { d ->
                                    AttachedItemTableRowUi(
                                        id = d.tempId,
                                        itemName = d.itemName,
                                        quantityValue = d.quantityValue,
                                        unitOfMeasure = d.unitOfMeasure,
                                        notes = d.notes,
                                        isChecked = d.isChecked,
                                    )
                                },
                                showCheckColumn = false,
                                docked = true,
                                onEditRow = { showMultiInventoryPicker = true },
                                onDeleteRow = { tempId ->
                                    stagedItems.removeAll { it.tempId == tempId }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMultiInventoryPicker) {
        MultiSelectInventoryForScanDialog(
            inventoryItems = inventoryItems,
            initialDrafts = stagedItems.toList(),
            saveButtonLabel = "Save Selection",
            onDismiss = { showMultiInventoryPicker = false },
            onSaveDrafts = { savedDrafts ->
                stagedItems.clear()
                stagedItems.addAll(savedDrafts)
                showMultiInventoryPicker = false
            },
        )
    }
}

@Composable
private fun CropOverlayCanvas(
    cropRect: NormalizedCropRect,
    accentColor: Color,
    onCropChange: (NormalizedCropRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeHandle by remember { mutableStateOf<CropDragHandle?>(null) }
    val latestCropRect by rememberUpdatedState(cropRect)
    val latestOnCropChange by rememberUpdatedState(onCropChange)

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { startOffset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val r = latestCropRect.normalized()
                    val leftX = r.left * w
                    val rightX = r.right * w
                    val topY = r.top * h
                    val bottomY = r.bottom * h
                    val hitRadius = min(w, h) * 0.16f

                    fun dist(ax: Float, ay: Float): Float =
                        kotlin.math.hypot((startOffset.x - ax), (startOffset.y - ay))

                    val corners = listOf(
                        CropDragHandle.TOP_LEFT to dist(leftX, topY),
                        CropDragHandle.TOP_RIGHT to dist(rightX, topY),
                        CropDragHandle.BOTTOM_LEFT to dist(leftX, bottomY),
                        CropDragHandle.BOTTOM_RIGHT to dist(rightX, bottomY),
                    )
                    val nearest = corners.minByOrNull { it.second }
                    activeHandle = when {
                        nearest != null && nearest.second <= hitRadius -> nearest.first
                        startOffset.x in leftX..rightX && startOffset.y in topY..bottomY -> CropDragHandle.MOVE_BOX
                        else -> null
                    }
                },
                onDragEnd = { activeHandle = null },
                onDragCancel = { activeHandle = null },
                onDrag = { change, dragAmount ->
                    val handle = activeHandle ?: return@detectDragGestures
                    change.consume()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val dx = dragAmount.x / w
                    val dy = dragAmount.y / h
                    val minSize = NormalizedCropRect.MIN_CROP_FRACTION
                    val r = latestCropRect

                    val updated = when (handle) {
                        CropDragHandle.TOP_LEFT -> r.copy(
                            left = (r.left + dx).coerceIn(0f, r.right - minSize),
                            top = (r.top + dy).coerceIn(0f, r.bottom - minSize),
                        )
                        CropDragHandle.TOP_RIGHT -> r.copy(
                            right = (r.right + dx).coerceIn(r.left + minSize, 1f),
                            top = (r.top + dy).coerceIn(0f, r.bottom - minSize),
                        )
                        CropDragHandle.BOTTOM_LEFT -> r.copy(
                            left = (r.left + dx).coerceIn(0f, r.right - minSize),
                            bottom = (r.bottom + dy).coerceIn(r.top + minSize, 1f),
                        )
                        CropDragHandle.BOTTOM_RIGHT -> r.copy(
                            right = (r.right + dx).coerceIn(r.left + minSize, 1f),
                            bottom = (r.bottom + dy).coerceIn(r.top + minSize, 1f),
                        )
                        CropDragHandle.MOVE_BOX -> {
                            val boxW = r.right - r.left
                            val boxH = r.bottom - r.top
                            val newLeft = (r.left + dx).coerceIn(0f, 1f - boxW)
                            val newTop = (r.top + dy).coerceIn(0f, 1f - boxH)
                            NormalizedCropRect(
                                left = newLeft,
                                top = newTop,
                                right = newLeft + boxW,
                                bottom = newTop + boxH,
                            )
                        }
                    }.normalized()

                    latestOnCropChange(updated)
                },
            )
        },
    ) {
        val r = latestCropRect.normalized()
        val left = r.left * size.width
        val top = r.top * size.height
        val right = r.right * size.width
        val bottom = r.bottom * size.height
        val maskColor = Color.Black.copy(alpha = 0.45f)

        if (top > 0f) {
            drawRect(maskColor, Offset.Zero, Size(size.width, top))
        }
        if (bottom < size.height) {
            drawRect(maskColor, Offset(0f, bottom), Size(size.width, size.height - bottom))
        }
        if (left > 0f) {
            drawRect(maskColor, Offset(0f, top), Size(left, bottom - top))
        }
        if (right < size.width) {
            drawRect(maskColor, Offset(right, top), Size(size.width - right, bottom - top))
        }

        drawRect(
            color = Color.White,
            topLeft = Offset(left, top),
            size = Size(right - left, bottom - top),
            style = Stroke(width = 2.dp.toPx()),
        )

        val thirdW = (right - left) / 3f
        val thirdH = (bottom - top) / 3f
        for (i in 1..2) {
            val x = left + thirdW * i
            val y = top + thirdH * i
            drawLine(
                color = Color.White.copy(alpha = 0.4f),
                start = Offset(x, top),
                end = Offset(x, bottom),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = Color.White.copy(alpha = 0.4f),
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        val handleRadius = 9.dp.toPx()
        val corners = listOf(
            Offset(left, top),
            Offset(right, top),
            Offset(left, bottom),
            Offset(right, bottom),
        )
        corners.forEach { pt ->
            drawCircle(color = accentColor, radius = handleRadius, center = pt)
            drawCircle(
                color = Color.White,
                radius = handleRadius,
                center = pt,
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}
