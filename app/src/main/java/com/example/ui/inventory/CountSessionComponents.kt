package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AssignmentTurnedIn
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AbcPriorityClass
import com.example.data.model.CountSession
import com.example.data.model.CountSessionStatus
import com.example.data.model.InventoryItem
import com.example.data.model.Warehouse
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpDangerButton
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.tabularMono
import com.example.util.AuditReadinessReport
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CountSessionBanner(
    sessionTitle: String,
    sessionStatus: String,
    isSessionLocked: Boolean,
    scopeLabel: String,
    countedSkus: Int,
    totalSkus: Int,
    blindCountMode: Boolean,
    isWorkspaceOwner: Boolean,
    isSupervisorOrOwner: Boolean = isWorkspaceOwner,
    isMutating: Boolean,
    countSessions: List<CountSession> = emptyList(),
    auditReport: AuditReadinessReport? = null,
    testTagPrefix: String = "count_session",
    onBulkConfirmZero: (List<InventoryItem>, () -> Unit) -> Unit = { _, done -> done() },
    onShowPendingOnly: () -> Unit = {},
    onInspectOrFixItem: (String) -> Unit = {},
    onOpenNewSessionDialog: () -> Unit,
    onToggleSessionLock: (locked: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canSupervise = isSupervisorOrOwner || isWorkspaceOwner
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val haptics = LocalHapticFeedback.current
    var showLockConfirm by remember { mutableStateOf(false) }
    var showAuditReadinessDialog by remember { mutableStateOf(false) }
    var showSessionLogDialog by remember { mutableStateOf(false) }

    val statusBg = if (isSessionLocked) semantic.overageBg else semantic.matchBg
    val statusFg = if (isSessionLocked) semantic.overageFg else semantic.matchFg
    val borderColor = if (isSessionLocked) {
        semantic.overageFg.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outline
    }

    ErpCard(
        borderColor = borderColor,
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_banner"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = if (isSessionLocked) semantic.overageBg else MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Icon(
                            imageVector = if (isSessionLocked) Icons.Rounded.Lock else Icons.Rounded.AssignmentTurnedIn,
                            contentDescription = if (isSessionLocked) "Locked count session" else "Active count session",
                            tint = if (isSessionLocked) semantic.overageFg else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(18.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "COUNT SESSION",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = sessionTitle.ifBlank { "Continuous Stocktake" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("${testTagPrefix}_title"),
                        )
                        val metaLine = buildList {
                            add("$countedSkus/$totalSkus SKUs")
                            if (scopeLabel.isNotBlank()) add(scopeLabel)
                        }.joinToString(" · ")
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        color = statusBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("${testTagPrefix}_status_badge"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = if (isSessionLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = statusFg,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = if (isSessionLocked) CountSessionStatus.LOCKED.label else sessionStatus.ifBlank { CountSessionStatus.ACTIVE.label },
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = statusFg,
                            )
                        }
                    }
                    if (blindCountMode) {
                        Surface(
                            color = semantic.infoBg,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("${testTagPrefix}_blind_badge"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = "Blind count mode enabled",
                                    tint = semantic.infoFg,
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = "BLIND MODE",
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.infoFg,
                                )
                            }
                        }
                    }
                }
            }

            if (isSessionLocked) {
                Surface(
                    color = semantic.overageBg.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Session finalized & locked. Staff can view results and export CSVs, but physical counts cannot be overwritten until unlocked or a new session starts.",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.overageFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }

            if (canSupervise || countSessions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canSupervise) {
                        OutlinedButton(
                            onClick = onOpenNewSessionDialog,
                            enabled = !isMutating,
                            shape = ErpTokens.ButtonShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("${testTagPrefix}_new_session_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(ErpTokens.IconInline),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("New Count Session", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { showLockConfirm = true },
                            enabled = !isMutating,
                            shape = ErpTokens.ButtonShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("${testTagPrefix}_lock_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (isSessionLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(ErpTokens.IconInline),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isSessionLocked) "Unlock Session" else "Lock / Finalize",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }
                    if (countSessions.isNotEmpty()) {
                        TextButton(
                            onClick = { showSessionLogDialog = true },
                            shape = ErpTokens.ButtonShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("${testTagPrefix}_history_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                modifier = Modifier.size(ErpTokens.IconInline),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Sessions (${countSessions.size})", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showLockConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isMutating) showLockConfirm = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(if (isSessionLocked) "Unlock count session?" else "Lock & finalize count session?")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (isSessionLocked) {
                            "Reopens \"${sessionTitle.ifBlank { "Continuous Stocktake" }}\" so warehouse staff can enter or update physical counts."
                        } else {
                            "Freezes \"${sessionTitle.ifBlank { "Continuous Stocktake" }}\". Workers can still inspect items and export CSVs, but cannot overwrite finalized physical counts."
                        },
                    )
                    if (!isSessionLocked && auditReport != null) {
                        val ready = auditReport.isReadyToLock
                        Surface(
                            color = if (ready) semantic.matchBg else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (ready) semantic.matchFg.copy(alpha = 0.35f) else semantic.overageFg.copy(alpha = 0.4f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = if (ready) semantic.matchFg else semantic.overageFg,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = if (ready) {
                                            "Audit Readiness: All Clear"
                                        } else {
                                            "${auditReport.pendingSkus.size} Pending · ${auditReport.incompleteWarnings.size} Missing Batch/Loc"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (ready) semantic.matchFg else semantic.overageFg,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        showLockConfirm = false
                                        showAuditReadinessDialog = true
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("${testTagPrefix}_lock_audit_check_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Audit Check")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (isSessionLocked) {
                    ErpPrimaryButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            showLockConfirm = false
                            onToggleSessionLock(false)
                        },
                        enabled = !isMutating,
                        modifier = Modifier.testTag("${testTagPrefix}_confirm_lock_button"),
                    ) {
                        Text("Unlock", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    ErpDangerButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            showLockConfirm = false
                            onToggleSessionLock(true)
                        },
                        enabled = !isMutating,
                        modifier = Modifier.testTag("${testTagPrefix}_confirm_lock_button"),
                    ) {
                        Text("Lock Session", style = MaterialTheme.typography.labelLarge)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLockConfirm = false },
                    enabled = !isMutating,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }

    if (showAuditReadinessDialog && auditReport != null) {
        AuditReadinessDialog(
            report = auditReport,
            sessionTitle = sessionTitle,
            isSessionLocked = isSessionLocked,
            showLockAction = canSupervise && !isSessionLocked,
            canBulkConfirmZero = canSupervise && !isSessionLocked,
            blindCountMode = blindCountMode,
            isMutating = isMutating,
            onBulkConfirmZero = onBulkConfirmZero,
            onShowPendingOnly = onShowPendingOnly,
            onInspectOrFixItem = onInspectOrFixItem,
            onConfirmLock = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggleSessionLock(true)
            },
            onDismiss = { showAuditReadinessDialog = false },
        )
    }

    if (showSessionLogDialog) {
        val formatter = remember { SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()) }
        AlertDialog(
            onDismissRequest = { showSessionLogDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Stocktake Sessions (${countSessions.size})") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    countSessions.forEach { s ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = s.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Surface(
                                        color = if (s.isLocked) semantic.overageBg else semantic.matchBg,
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            text = s.status,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (s.isLocked) semantic.overageFg else semantic.matchFg,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                val scopeParts = listOfNotNull(
                                    s.scopeWarehouseName.takeIf { it.isNotBlank() },
                                    s.scopeCategory.takeIf { it.isNotBlank() },
                                    s.scopeAbcClass.takeIf { it.isNotBlank() }?.let { "Class $it" },
                                ).joinToString(" · ").ifBlank { "All Depots, Categories & Classes" }
                                val startedStr = s.startedAt?.toDate()?.let { formatter.format(it) } ?: "Syncing…"
                                Text(
                                    text = "$scopeParts · ${s.totalTargetSkus} SKUs · $startedStr",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSessionLogDialog = false }) {
                    Text("Close")
                }
            },
        )
    }
}

@Composable
fun NewCountSessionDialog(
    warehouses: List<Warehouse>,
    categories: List<String>,
    isSaving: Boolean,
    skuCountPreview: ((Warehouse?, String?, AbcPriorityClass?) -> Int)? = null,
    onDismiss: () -> Unit,
    onStartSession: (
        title: String,
        scopeWarehouse: Warehouse?,
        scopeCategory: String?,
        scopeAbcClass: AbcPriorityClass?,
    ) -> Unit,
) {
    val defaultMonthLabel = remember {
        SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(Date())
    }
    val shortDayLabel = remember {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date())
    }
    var titleText by remember { mutableStateOf("$defaultMonthLabel Full Stocktake") }
    var selectedWarehouse by remember { mutableStateOf<Warehouse?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedAbcClass by remember { mutableStateOf<AbcPriorityClass?>(null) }

    val matchingCount = skuCountPreview?.invoke(selectedWarehouse, selectedCategory, selectedAbcClass)
    val isTitleValid = titleText.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = ErpTokens.DialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Start New Count Session") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1-Tap Preset for Class A Weekly Cycle Audit
                FilledTonalButton(
                    onClick = {
                        selectedWarehouse = null
                        selectedCategory = null
                        selectedAbcClass = AbcPriorityClass.A
                        titleText = "Class A Weekly Audit ($shortDayLabel)"
                    },
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preset_class_a_weekly_button"),
                ) {
                    Text(
                        text = "1-Tap Preset: Class A Weekly Audit",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedTextField(
                    value = titleText,
                    onValueChange = { if (it.length <= 80) titleText = it },
                    label = { Text("Session Title") },
                    placeholder = { Text("e.g., Nov 2026 Full Stocktake") },
                    singleLine = true,
                    isError = !isTitleValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_session_title_input"),
                )

                val abcOptions = remember {
                    listOf(
                        DropdownOption<AbcPriorityClass?>(null, "All ABC Priorities"),
                    ) + AbcPriorityClass.entries.map { priority ->
                        DropdownOption<AbcPriorityClass?>(
                            value = priority,
                            label = "Class ${priority.code} (${priority.cadenceLabel})",
                            subtitle = priority.description,
                        )
                    }
                }
                SearchableDropdownField(
                    label = "ABC Priority Scope",
                    selectedLabel = selectedAbcClass?.let { "Class ${it.code} (${it.cadenceLabel})" }
                        ?: "All ABC Priorities",
                    options = abcOptions,
                    selectedValue = selectedAbcClass,
                    onSelect = { selectedAbcClass = it },
                    enableSearch = false,
                    fieldTestTag = "session_scope_abc_dropdown",
                )

                val warehouseOptions = remember(warehouses) {
                    listOf(DropdownOption<Warehouse?>(null, "All Depots")) +
                        warehouses.map { wh ->
                            DropdownOption<Warehouse?>(
                                value = wh,
                                label = "${wh.code} · ${wh.name}",
                                subtitle = wh.location,
                            )
                        }
                }
                SearchableDropdownField(
                    label = "Warehouse Scope (Optional)",
                    selectedLabel = selectedWarehouse?.let { "${it.code} · ${it.name}" } ?: "All Depots",
                    options = warehouseOptions,
                    selectedValue = selectedWarehouse,
                    onSelect = { selectedWarehouse = it },
                    enableSearch = warehouses.size > 4,
                    fieldTestTag = "session_scope_wh_dropdown",
                )

                if (categories.isNotEmpty()) {
                    val categoryOptions = remember(categories) {
                        listOf(DropdownOption<String?>(null, "All Categories")) +
                            categories.map { DropdownOption<String?>(it, it) }
                    }
                    SearchableDropdownField(
                        label = "Category Scope (Optional)",
                        selectedLabel = selectedCategory ?: "All Categories",
                        options = categoryOptions,
                        selectedValue = selectedCategory,
                        onSelect = { selectedCategory = it },
                        enableSearch = categories.size > 4,
                        fieldTestTag = "session_scope_cat_dropdown",
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (matchingCount != null) {
                                "Resets $matchingCount matching SKU(s) back to Pending (0%)"
                            } else {
                                "Resets scoped item count statuses back to Pending (0%)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "All previous Count History audit snapshots and ERP Closing Balances remain completely preserved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            ErpPrimaryButton(
                onClick = {
                    onStartSession(
                        titleText.trim(),
                        selectedWarehouse,
                        selectedCategory,
                        selectedAbcClass,
                    )
                },
                enabled = !isSaving && isTitleValid,
                modifier = Modifier.testTag("confirm_start_session_button"),
            ) {
                Text(if (isSaving) "Starting…" else "Start Session", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                shape = ErpTokens.ButtonShape,
            ) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}
