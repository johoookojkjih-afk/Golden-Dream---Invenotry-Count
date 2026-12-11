package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.InventoryItem
import com.example.ui.theme.ErpDangerButton
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.erpSoftCardShadow
import com.example.ui.theme.tabularMono
import com.example.util.AuditIncompleteItemWarning
import com.example.util.AuditReadinessReport
import com.example.util.QuantityAndSortUtils.formatDisplayQty

@Composable
fun AuditReadinessDialog(
    report: AuditReadinessReport,
    sessionTitle: String,
    isSessionLocked: Boolean = false,
    showLockAction: Boolean = false,
    canBulkConfirmZero: Boolean = false,
    blindCountMode: Boolean = false,
    isMutating: Boolean = false,
    onBulkConfirmZero: (List<InventoryItem>, () -> Unit) -> Unit = { _, done -> done() },
    onShowPendingOnly: () -> Unit,
    onInspectOrFixItem: (String) -> Unit,
    onConfirmLock: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val semantic = LocalErpSemanticColors.current
    val haptics = LocalHapticFeedback.current
    var selectedPendingIds by remember(report.pendingSkus) { mutableStateOf<Set<String>>(emptySet()) }
    var showConfirmBulkZeroDialog by remember { mutableStateOf(false) }
    val selectedPendingItems = remember(report.pendingSkus, selectedPendingIds) {
        report.pendingSkus.filter { it.id in selectedPendingIds }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = ErpTokens.DialogShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .widthIn(max = 560.dp)
                .erpSoftCardShadow(shape = ErpTokens.DialogShape, elevation = 4.dp)
                .testTag("audit_readiness_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = if (report.isReadyToLock) semantic.matchBg else semantic.overageBg,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = if (report.isReadyToLock) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.AutoMirrored.Rounded.FactCheck
                            },
                            contentDescription = "Pre-Lock Audit Check",
                            tint = if (report.isReadyToLock) semantic.matchFg else semantic.overageFg,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pre-Lock Audit Readiness",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = sessionTitle.ifBlank { "Continuous Stocktake" } +
                                if (isSessionLocked) " · Locked" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("audit_readiness_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close audit readiness checklist",
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                // Body
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Ready-to-lock overall status banner
                    item(key = "readiness_status_banner") {
                        Surface(
                            color = if (report.isReadyToLock) semantic.matchBg else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (report.isReadyToLock) semantic.matchFg.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (report.isReadyToLock) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = if (report.isReadyToLock) semantic.matchFg else semantic.overageFg,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (report.isReadyToLock) {
                                            "All Clear — Ready to Lock Session"
                                        } else {
                                            "Review Items Before Locking"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (report.isReadyToLock) semantic.matchFg else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${report.countedSkus} of ${report.totalSkus} SKUs counted · " +
                                            "${report.pendingSkus.size} pending · ${report.incompleteWarnings.size} missing · " +
                                            "${report.recountRequiredItems.size} recount",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = if (report.isReadyToLock) semantic.matchFg.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // 1. Uncounted / Pending SKUs card + Show Pending Only button
                    item(key = "pending_skus_card") {
                        val hasPending = report.pendingSkus.isNotEmpty()
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("audit_pending_skus_card"),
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "UNCOUNTED / PENDING SKUS",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = if (hasPending) {
                                                "${report.pendingSkus.size} SKUs waiting to be counted"
                                            } else {
                                                "0 SKUs pending — 100% counted"
                                            },
                                            style = MaterialTheme.typography.titleSmall.tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        val scopedPending = report.scopedPendingCount
                                        if (scopedPending != null && scopedPending != report.pendingSkus.size) {
                                            Text(
                                                text = "$scopedPending pending inside current session scope",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Surface(
                                        color = if (hasPending) semantic.pendingBg else semantic.matchBg,
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            text = report.pendingSkus.size.toString(),
                                            style = MaterialTheme.typography.titleMedium.tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = if (hasPending) semantic.pendingFg else semantic.matchFg,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }

                                if (hasPending) {
                                    FilledTonalButton(
                                        onClick = {
                                            onDismiss()
                                            onShowPendingOnly()
                                        },
                                        shape = ErpTokens.ButtonShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(ErpTokens.ButtonHeight)
                                            .testTag("audit_show_pending_only_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FilterList,
                                            contentDescription = null,
                                            modifier = Modifier.size(ErpTokens.IconInline),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Show Pending Only (${report.pendingSkus.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }

                                    if (canBulkConfirmZero && !isSessionLocked) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                        )
                                        val allPendingSelected = report.pendingSkus.isNotEmpty() &&
                                            report.pendingSkus.all { it.id in selectedPendingIds }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "SUPERVISOR BULK ZERO-COUNT",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                TextButton(
                                                    onClick = {
                                                        selectedPendingIds = if (allPendingSelected) {
                                                            emptySet()
                                                        } else {
                                                            report.pendingSkus.map { it.id }.toSet()
                                                        }
                                                    },
                                                    enabled = !isMutating,
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier.testTag("audit_pending_select_all_button"),
                                                ) {
                                                    Text(if (allPendingSelected) "Clear All" else "Select All")
                                                }
                                            }
                                        }
                                        Text(
                                            text = "Check SKUs confirmed empty on shelf, then tap Confirm Selected as Zero (0):",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (canBulkConfirmZero && !isSessionLocked && report.pendingSkus.isNotEmpty()) {
                        items(
                            items = report.pendingSkus,
                            key = { pendingItem -> "audit_pending_check_${pendingItem.id}" },
                        ) { pendingItem ->
                            val isChecked = pendingItem.id in selectedPendingIds
                            val uom = pendingItem.uom.ifBlank { "pcs" }
                            Surface(
                                onClick = {
                                    if (!isMutating) {
                                        selectedPendingIds = if (isChecked) {
                                            selectedPendingIds - pendingItem.id
                                        } else {
                                            selectedPendingIds + pendingItem.id
                                        }
                                    }
                                },
                                color = if (isChecked) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    width = if (isChecked) 1.25.dp else 1.dp,
                                    color = if (isChecked) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("audit_pending_row_${pendingItem.id}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = null,
                                        enabled = !isMutating,
                                        modifier = Modifier.testTag("audit_pending_checkbox_${pendingItem.id}"),
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(6.dp),
                                            ) {
                                                Text(
                                                    text = pendingItem.sku.ifBlank { "—" },
                                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                                                )
                                            }
                                            Text(
                                                text = if (blindCountMode) {
                                                    "ERP: Hidden (Blind)"
                                                } else {
                                                    "ERP: ${formatDisplayQty(pendingItem.inStockQty)} $uom"
                                                },
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = pendingItem.name.ifBlank { "Unnamed SKU" },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "audit_bulk_confirm_zero_action") {
                            ErpPrimaryButton(
                                onClick = { showConfirmBulkZeroDialog = true },
                                enabled = selectedPendingItems.isNotEmpty() && !isMutating,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("audit_bulk_confirm_zero_button"),
                            ) {
                                Text(
                                    text = if (selectedPendingItems.isEmpty()) {
                                        "Select Pending SKUs to Mark Zero (0)"
                                    } else {
                                        "Confirm Selected as Zero (0) (${selectedPendingItems.size})"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 2. Missing Batch or Location Warnings section header
                    item(key = "missing_batch_location_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "MISSING BATCH OR LOCATION WARNINGS (${report.incompleteWarnings.size})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (report.incompleteWarnings.isNotEmpty()) semantic.overageFg else semantic.matchFg,
                            )
                            if (report.incompleteWarnings.isNotEmpty()) {
                                Text(
                                    text = "Tap row to fix",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (report.incompleteWarnings.isEmpty()) {
                        item(key = "missing_batch_location_clear") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = semantic.matchFg,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = if (report.countedSkus == 0) {
                                            "No counted entries to audit yet."
                                        } else {
                                            "All counted SKUs have a batch number and location assigned."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(
                            items = report.incompleteWarnings,
                            key = { warning -> "audit_warn_${warning.item.id}" },
                        ) { warning ->
                            AuditIncompleteWarningRow(
                                warning = warning,
                                onClick = {
                                    onDismiss()
                                    onInspectOrFixItem(warning.item.id)
                                },
                            )
                        }
                    }

                    // 3. Tolerance Recount Verification Required section
                    item(key = "recount_required_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "RECOUNT VERIFICATION REQUIRED (${report.recountRequiredItems.size})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (report.recountRequiredItems.isNotEmpty()) semantic.recountFg else semantic.matchFg,
                            )
                            if (report.recountRequiredItems.isNotEmpty()) {
                                Text(
                                    text = "Tap row to verify",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (report.recountRequiredItems.isEmpty()) {
                        item(key = "recount_required_clear") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = semantic.matchFg,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "No unverified tolerance recounts pending.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(
                            items = report.recountRequiredItems,
                            key = { item -> "audit_recount_${item.id}" },
                        ) { recountItem ->
                            val uom = recountItem.uom.ifBlank { "pcs" }
                            Surface(
                                onClick = {
                                    onDismiss()
                                    onInspectOrFixItem(recountItem.id)
                                },
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, semantic.recountBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("audit_recount_row_${recountItem.id}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(6.dp),
                                            ) {
                                                Text(
                                                    text = recountItem.sku.ifBlank { "—" },
                                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                            Text(
                                                text = "Count: ${formatDisplayQty(recountItem.physicalCountQty ?: 0.0)} $uom",
                                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = recountItem.name.ifBlank { "Unnamed SKU" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            WarningTagBadge(
                                                icon = Icons.Rounded.Flag,
                                                label = "RECOUNT REQUIRED",
                                                bg = semantic.recountBg,
                                                fg = semantic.recountFg,
                                            )
                                            if (recountItem.varianceReason.isNotBlank()) {
                                                Text(
                                                    text = recountItem.varianceReason,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Verify recount for ${recountItem.sku}",
                                        tint = semantic.recountFg,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom sticky bar
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ErpSecondaryButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("audit_readiness_dismiss_button"),
                    ) {
                        Text("Close", style = MaterialTheme.typography.labelLarge)
                    }
                    if (showLockAction && onConfirmLock != null && !isSessionLocked) {
                        ErpDangerButton(
                            onClick = {
                                onDismiss()
                                onConfirmLock()
                            },
                            modifier = Modifier
                                .weight(1.25f)
                                .testTag("audit_readiness_lock_anyway_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(ErpTokens.IconInline),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (report.isReadyToLock) "Lock Session" else "Lock Anyway",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConfirmBulkZeroDialog && selectedPendingItems.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { if (!isMutating) showConfirmBulkZeroDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Confirm ${selectedPendingItems.size} SKU(s) as Zero (0)?") },
            text = {
                Text(
                    "Logs a verified physical count of 0 into item records and Count History for all ${selectedPendingItems.size} selected pending SKU(s)."
                )
            },
            confirmButton = {
                ErpPrimaryButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val targets = selectedPendingItems
                        showConfirmBulkZeroDialog = false
                        onBulkConfirmZero(targets) {
                            selectedPendingIds = emptySet()
                        }
                    },
                    enabled = !isMutating,
                    modifier = Modifier.testTag("audit_confirm_bulk_zero_submit_button"),
                ) {
                    Text(if (isMutating) "Saving…" else "Confirm Zero (0)", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmBulkZeroDialog = false },
                    enabled = !isMutating,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}

@Composable
private fun AuditIncompleteWarningRow(
    warning: AuditIncompleteItemWarning,
    onClick: () -> Unit,
) {
    val semantic = LocalErpSemanticColors.current
    val item = warning.item
    val uom = item.uom.ifBlank { "pcs" }
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("audit_warning_row_${item.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = item.sku.ifBlank { "—" },
                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = "Count: ${formatDisplayQty(item.physicalCountQty ?: 0.0)} $uom",
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = item.name.ifBlank { "Unnamed SKU" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (warning.missingBatch) {
                        WarningTagBadge(
                            icon = Icons.Rounded.Science,
                            label = "Missing Batch",
                            bg = semantic.overageBg,
                            fg = semantic.overageFg,
                        )
                    }
                    if (warning.missingLocation) {
                        WarningTagBadge(
                            icon = Icons.Rounded.LocationOff,
                            label = "Missing Location",
                            bg = semantic.shortBg,
                            fg = semantic.shortFg,
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Inspect ${item.sku}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun WarningTagBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    bg: Color,
    fg: Color,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                fontWeight = FontWeight.Bold,
                color = fg,
            )
        }
    }
}
