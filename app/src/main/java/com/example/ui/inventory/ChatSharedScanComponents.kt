package com.example.ui.inventory

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.SharedScanItemRef
import com.example.data.model.TeamMessage
import com.example.ui.theme.tabularMono
import com.example.util.DocumentScanImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val BUBBLE_PREVIEW_MAX_PX = 720
private const val PAGER_FULL_MAX_PX = 1280
private const val DEFAULT_COLLAPSED_ATTACHED_ROWS = 3

private sealed interface ScanPageRenderState {
    data object Loading : ScanPageRenderState
    data class Error(val message: String) : ScanPageRenderState
    data class Ready(val bitmap: Bitmap) : ScanPageRenderState
}

@Composable
internal fun ChatSharedScanBubbleContent(
    message: TeamMessage,
    blindCountMode: Boolean,
    onLoadScanPage: suspend (workspaceId: String, messageId: String, pageIndex: Int) -> Result<File>,
    onOpenFullscreenPager: () -> Unit,
    onTaggedItemClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalPages = message.scanPageCount.coerceAtLeast(1)
    var retryCounter by remember(message.id) { mutableIntStateOf(0) }
    var pageState by remember(message.id) { mutableStateOf<ScanPageRenderState>(ScanPageRenderState.Loading) }

    LaunchedEffect(message.workspaceId, message.id, retryCounter) {
        pageState = ScanPageRenderState.Loading
        val fileResult = onLoadScanPage(message.workspaceId, message.id, 0)
        pageState = fileResult.fold(
            onSuccess = { file ->
                val decoded = withContext(Dispatchers.IO) {
                    DocumentScanImageProcessor.decodeFileBitmap(
                        filePath = file.absolutePath,
                        maxDimensionPx = BUBBLE_PREVIEW_MAX_PX,
                    )
                }
                if (decoded != null) {
                    ScanPageRenderState.Ready(decoded)
                } else {
                    ScanPageRenderState.Error("Unable to decode scan preview")
                }
            },
            onFailure = { err ->
                ScanPageRenderState.Error(
                    err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Scan page unavailable",
                )
            },
        )
    }

    val previewShape = RoundedCornerShape(12.dp)
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (message.scanTitle.isNotBlank()) {
            Text(
                text = message.scanTitle,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                ),
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Fixed 240dp height reserved up front so LazyColumn never jumps during async load.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(previewShape)
                .background(scheme.surfaceVariant)
                .border(1.dp, scheme.outline, previewShape)
                .then(
                    if (pageState is ScanPageRenderState.Ready) {
                        Modifier
                            .clickable(
                                onClickLabel = "Open scan viewer",
                                onClick = onOpenFullscreenPager,
                            )
                            .testTag("chat_scan_preview_${message.id}")
                    } else {
                        Modifier.testTag("chat_scan_preview_box_${message.id}")
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (val current = pageState) {
                is ScanPageRenderState.Loading -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        CircularProgressIndicator(
                            color = scheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = "Loading scan preview…",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            ),
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                is ScanPageRenderState.Error -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = "Scan preview failed to load",
                            tint = scheme.error,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = current.message,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            ),
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        OutlinedButton(
                            onClick = { retryCounter++ },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, scheme.primary),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = scheme.primary,
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("retry_scan_page_${message.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                ),
                            )
                        }
                    }
                }

                is ScanPageRenderState.Ready -> {
                    Image(
                        bitmap = current.bitmap.asImageBitmap(),
                        contentDescription = if (message.scanTitle.isNotBlank()) {
                            "Shared scan: ${message.scanTitle}, page 1 of $totalPages"
                        } else {
                            "Shared scan page 1 of $totalPages"
                        },
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // "1/N" page count badge pinned in top-end corner
            Surface(
                color = scheme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, scheme.outline),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
            ) {
                Text(
                    text = "1/$totalPages",
                    style = MaterialTheme.typography.labelLarge.tabularMono().copy(
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                    ),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        if (message.attachedScanItems.isNotEmpty()) {
            AttachedScanItemsCard(
                messageId = message.id,
                items = message.attachedScanItems,
                blindCountMode = blindCountMode,
                onTaggedItemClick = onTaggedItemClick,
            )
        }
    }
}

@Composable
private fun AttachedScanItemsCard(
    messageId: String,
    items: List<SharedScanItemRef>,
    blindCountMode: Boolean,
    onTaggedItemClick: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var expanded by rememberSaveable(messageId) { mutableStateOf(false) }
    val visibleItems = if (expanded || items.size <= DEFAULT_COLLAPSED_ATTACHED_ROWS) {
        items
    } else {
        items.take(DEFAULT_COLLAPSED_ATTACHED_ROWS)
    }
    val remainingCount = (items.size - DEFAULT_COLLAPSED_ATTACHED_ROWS).coerceAtLeast(0)

    Surface(
        color = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, scheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chat_scan_attached_items_$messageId"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Inventory2,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (items.size == 1) "1 item attached" else "${items.size} items attached",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                }
                if (blindCountMode) {
                    Text(
                        text = "Blind mode",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        ),
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            visibleItems.forEachIndexed { idx, ref ->
                if (idx > 0) {
                    HorizontalDivider(thickness = 0.5.dp, color = scheme.outlineVariant)
                }
                AttachedScanItemRow(
                    item = ref,
                    blindCountMode = blindCountMode,
                    onTaggedItemClick = onTaggedItemClick,
                )
            }

            if (remainingCount > 0) {
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("chat_scan_more_items_$messageId"),
                ) {
                    Text(
                        text = if (expanded) "Show fewer items" else "+$remainingCount more",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachedScanItemRow(
    item: SharedScanItemRef,
    blindCountMode: Boolean,
    onTaggedItemClick: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val canInspect = item.itemId.isNotBlank()
    // SharedScanItemRef only carries scan checklist qty/uom; ERP closing balance is never shown
    // and is additionally masked if blindCountMode is enabled.
    val qtyText = if (blindCountMode && item.qty.isBlank()) {
        ""
    } else {
        listOf(item.qty.trim(), item.uom.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }
    val metaParts = buildList {
        if (item.warehouseName.isNotBlank()) add("WH: ${item.warehouseName}")
        if (item.batchNumber.isNotBlank()) add("Batch: ${item.batchNumber}")
        if (item.expiryDate.isNotBlank()) add("Exp: ${item.expiryDate}")
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (item.sku.isNotBlank() || qtyText.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.sku.isNotBlank()) {
                    Surface(
                        onClick = { if (canInspect) onTaggedItemClick(item.itemId) },
                        enabled = canInspect,
                        color = scheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp),
                        border = if (canInspect) {
                            BorderStroke(1.dp, scheme.primary.copy(alpha = 0.35f))
                        } else {
                            null
                        },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("scan_attached_sku_${item.sku}"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = item.sku,
                                style = MaterialTheme.typography.labelLarge.tabularMono().copy(
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = scheme.onPrimaryContainer,
                            )
                            if (canInspect) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Inspect ${item.sku}",
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                if (qtyText.isNotBlank()) {
                    Text(
                        text = qtyText,
                        style = MaterialTheme.typography.bodyLarge.tabularMono().copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }

        Text(
            text = item.itemName.ifBlank { "Item" },
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (metaParts.isNotEmpty()) {
            Text(
                text = metaParts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                ),
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun FullscreenSharedScanPagerDialog(
    message: TeamMessage,
    onLoadScanPage: suspend (workspaceId: String, messageId: String, pageIndex: Int) -> Result<File>,
    onDismiss: () -> Unit,
) {
    val pageCount = message.scanPageCount.coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })
    val scheme = MaterialTheme.colorScheme
    var currentPageScale by remember { mutableFloatStateOf(1f) }
    var resetZoomSignal by remember { mutableIntStateOf(0) }

    LaunchedEffect(pagerState.currentPage) {
        currentPageScale = 1f
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onDismiss)

        Surface(
            color = scheme.surface,
            contentColor = scheme.onSurface,
            modifier = Modifier
                .fillMaxSize()
                .testTag("fullscreen_scan_pager_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                // Top bar
                Surface(
                    color = scheme.surfaceContainer,
                    border = BorderStroke(1.dp, scheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = message.scanTitle.ifBlank { "Shared Scan" },
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Page ${pagerState.currentPage + 1} / $pageCount",
                                style = MaterialTheme.typography.bodyMedium.tabularMono().copy(
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                ),
                                color = scheme.onSurfaceVariant,
                            )
                        }

                        if (currentPageScale > 1.02f) {
                            TextButton(
                                onClick = { resetZoomSignal++ },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomOutMap,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Reset",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                    ),
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("close_scan_pager_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close scan viewer",
                                tint = scheme.onSurface,
                            )
                        }
                    }
                }

                // Pages 2..N load only when the pager opens / user swipes to them.
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 0,
                    key = { it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(scheme.surfaceVariant),
                ) { pageIndex ->
                    ZoomableSharedScanPage(
                        workspaceId = message.workspaceId,
                        messageId = message.id,
                        pageIndex = pageIndex,
                        totalPages = pageCount,
                        resetZoomSignal = resetZoomSignal,
                        onLoadScanPage = onLoadScanPage,
                        onScaleChanged = { scale ->
                            if (pagerState.currentPage == pageIndex) {
                                currentPageScale = scale
                            }
                        },
                    )
                }

                // Footer hint
                Surface(
                    color = scheme.surfaceContainer,
                    border = BorderStroke(1.dp, scheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (pageCount > 1) {
                            "Swipe between pages · Pinch or double-tap to zoom"
                        } else {
                            "Pinch or double-tap to zoom"
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        ),
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ZoomableSharedScanPage(
    workspaceId: String,
    messageId: String,
    pageIndex: Int,
    totalPages: Int,
    resetZoomSignal: Int,
    onLoadScanPage: suspend (workspaceId: String, messageId: String, pageIndex: Int) -> Result<File>,
    onScaleChanged: (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var retryCounter by remember(messageId, pageIndex) { mutableIntStateOf(0) }
    var pageState by remember(messageId, pageIndex) {
        mutableStateOf<ScanPageRenderState>(ScanPageRenderState.Loading)
    }

    LaunchedEffect(workspaceId, messageId, pageIndex, retryCounter) {
        pageState = ScanPageRenderState.Loading
        val fileResult = onLoadScanPage(workspaceId, messageId, pageIndex)
        pageState = fileResult.fold(
            onSuccess = { file ->
                val decoded = withContext(Dispatchers.IO) {
                    DocumentScanImageProcessor.decodeFileBitmap(
                        filePath = file.absolutePath,
                        maxDimensionPx = PAGER_FULL_MAX_PX,
                    )
                }
                if (decoded != null) {
                    ScanPageRenderState.Ready(decoded)
                } else {
                    ScanPageRenderState.Error("Unable to decode scan page ${pageIndex + 1}")
                }
            },
            onFailure = { err ->
                ScanPageRenderState.Error(
                    err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Could not load scan page ${pageIndex + 1}",
                )
            },
        )
    }

    var scale by remember(messageId, pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(messageId, pageIndex) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(resetZoomSignal) {
        scale = 1f
        offset = Offset.Zero
        onScaleChanged(1f)
    }

    fun clampOffset(candidate: Offset, currentScale: Float): Offset {
        if (currentScale <= 1.02f || containerSize.width == 0 || containerSize.height == 0) {
            return Offset.Zero
        }
        val maxX = ((containerSize.width * (currentScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((containerSize.height * (currentScale - 1f)) / 2f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY),
        )
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        val nextOffset = if (nextScale <= 1.02f) {
            Offset.Zero
        } else {
            clampOffset(offset + panChange, nextScale)
        }
        scale = nextScale
        offset = nextOffset
        onScaleChanged(nextScale)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { containerSize = it },
        contentAlignment = Alignment.Center,
    ) {
        when (val current = pageState) {
            is ScanPageRenderState.Loading -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    CircularProgressIndicator(color = scheme.primary)
                    Text(
                        text = "Loading page ${pageIndex + 1} of $totalPages…",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        ),
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            is ScanPageRenderState.Error -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = "Scan page unavailable",
                        tint = scheme.error,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = current.message,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                        ),
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = { retryCounter++ },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("retry_pager_scan_page_${messageId}_$pageIndex"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Retry",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            ),
                        )
                    }
                }
            }

            is ScanPageRenderState.Ready -> {
                Image(
                    bitmap = current.bitmap.asImageBitmap(),
                    contentDescription = "Scan page ${pageIndex + 1} of $totalPages",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(messageId, pageIndex) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                    onScaleChanged(scale)
                                },
                            )
                        }
                        .transformable(
                            state = transformState,
                            canPan = { scale > 1.02f },
                        )
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }
        }
    }
}
