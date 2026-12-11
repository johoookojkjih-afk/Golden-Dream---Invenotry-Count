package com.example.ui.inventory

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewCompact
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.data.model.AbcPriorityClass
import com.example.data.model.CountSession
import com.example.data.model.CountSessionStatus
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import com.example.data.model.Workspace
import com.example.notifications.WeeklyStockReminderManager
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.AuditReadinessReport
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.WarehouseMatchUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    activeWorkspace: Workspace?,
    warehouseCount: Int,
    batchCount: Int,
    totalSkus: Int = 0,
    countedSkus: Int = 0,
    varianceSkus: Int = 0,
    totalAudits: Int = 0,
    warehouses: List<Warehouse> = emptyList(),
    categories: List<String> = emptyList(),
    allItems: List<InventoryItem> = emptyList(),
    batchesByItemId: Map<String, List<StockBatch>> = emptyMap(),
    countSessions: List<CountSession> = emptyList(),
    sessionCountedSkus: Int = countedSkus,
    sessionTotalSkus: Int = totalSkus,
    userDisplayName: String,
    userEmail: String,
    isOnline: Boolean,
    isWorkspaceOwner: Boolean = false,
    isSupervisorOrOwner: Boolean = isWorkspaceOwner,
    canOpenCountHistory: Boolean = true,
    canOpenWarehouses: Boolean = true,
    canOpenBatches: Boolean = true,
    isMutating: Boolean = false,
    onToggleBlindCountMode: (Boolean) -> Unit = {},
    onUpdateVarianceTolerance: (Double) -> Unit = {},
    onToggleMemberSupervisorRole: (targetUid: String, isSupervisor: Boolean) -> Unit = { _, _ -> },
    onBulkConfirmZero: (List<InventoryItem>, () -> Unit) -> Unit = { _, done -> done() },
    onStartNewSession: (
        title: String,
        scopeWarehouse: Warehouse?,
        scopeCategory: String?,
        scopeAbcClass: AbcPriorityClass?,
        onComplete: () -> Unit,
    ) -> Unit = { _, _, _, _, done -> done() },
    onToggleSessionLock: (Boolean) -> Unit = {},
    displayDensity: DisplayDensity = DisplayDensity.STANDARD,
    onDisplayDensityChange: (DisplayDensity) -> Unit = {},
    highContrastMode: Boolean = false,
    onHighContrastModeChange: (Boolean) -> Unit = {},
    onExportPhysicalCountCsv: () -> Unit = {},
    onExportCountHistoryCsv: () -> Unit = {},
    onGenerateAuditPdf: () -> Unit = {},
    onOpenWarehouseAbcSetup: () -> Unit = {},
    onOpenCountHistory: () -> Unit = {},
    onOpenWarehouses: () -> Unit,
    onOpenBatches: () -> Unit,
    onOpenTeamWorkspaces: () -> Unit,
    onOpenUserGuide: () -> Unit = {},
    auditReport: AuditReadinessReport? = null,
    onOpenPendingStockCount: () -> Unit = {},
    onOpenCountItem: (String) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    isRefreshing: Boolean = false,
    lastSyncWallTimeMs: Long? = null,
    lastDeltaSummary: String = "",
    onSyncDeltaNow: () -> Unit = {},
    onForceFullResync: () -> Unit = {},
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canSupervise = isSupervisorOrOwner || isWorkspaceOwner
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var showNewSessionDialog by remember { mutableStateOf(false) }
    var weeklyReminderEnabled by remember(context) { mutableStateOf(true) }
    var reminderPrefLoaded by remember(context) { mutableStateOf(false) }
    LaunchedEffect(context) {
        val enabled = withContext(Dispatchers.IO) {
            WeeklyStockReminderManager.isReminderEnabled(context)
        }
        weeklyReminderEnabled = enabled
        reminderPrefLoaded = true
    }
    var pendingTestBeepAfterPermission by remember { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            if (pendingTestBeepAfterPermission) {
                pendingTestBeepAfterPermission = false
                val sent = WeeklyStockReminderManager.showWeeklyStockCheckNotification(context)
                onShowMessage(
                    if (sent) "Weekly reminder beep notification sent"
                    else "Unable to show notification on this device"
                )
            } else {
                WeeklyStockReminderManager.setReminderEnabled(context, true)
                weeklyReminderEnabled = true
                onShowMessage("Monday 9:00 AM stock check reminder enabled")
            }
        } else {
            pendingTestBeepAfterPermission = false
            onShowMessage("Notification permission is required for Monday 9:00 AM audit alerts")
        }
    }
    val semantic = LocalErpSemanticColors.current
    val layout = rememberErpLayoutMetrics()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = layout.screenHorizontalPad,
                end = layout.screenHorizontalPad,
                top = layout.screenTopPad,
                bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(layout.elementGap),
        ) {
            // Count Session Status (Admin gets Start/Lock actions; Team Members get read-only banner)
            item(key = "settings_count_session_management", contentType = "session_card") {
                val ws = activeWorkspace
                val scopeSummary = buildList {
                    if (!ws?.activeSessionScopeWarehouseName.isNullOrBlank()) {
                        add("WH: ${ws?.activeSessionScopeWarehouseName}")
                    }
                    if (!ws?.activeSessionScopeCategory.isNullOrBlank()) {
                        add("Cat: ${ws?.activeSessionScopeCategory}")
                    }
                    if (!ws?.activeSessionScopeAbcClass.isNullOrBlank()) {
                        add("ABC: Class ${ws?.activeSessionScopeAbcClass}")
                    }
                }.joinToString(" · ")

                CountSessionBanner(
                    sessionTitle = ws?.resolvedSessionTitle ?: "Continuous Stocktake",
                    sessionStatus = if (ws?.isSessionLocked == true) {
                        CountSessionStatus.LOCKED.label
                    } else {
                        ws?.activeSessionStatus ?: CountSessionStatus.ACTIVE.label
                    },
                    isSessionLocked = ws?.isSessionLocked == true,
                    scopeLabel = scopeSummary,
                    countedSkus = sessionCountedSkus,
                    totalSkus = sessionTotalSkus,
                    blindCountMode = ws?.blindCountMode == true,
                    isWorkspaceOwner = isWorkspaceOwner,
                    isSupervisorOrOwner = canSupervise,
                    isMutating = isMutating,
                    countSessions = countSessions,
                    auditReport = auditReport,
                    testTagPrefix = "settings_session",
                    onBulkConfirmZero = onBulkConfirmZero,
                    onShowPendingOnly = onOpenPendingStockCount,
                    onInspectOrFixItem = onOpenCountItem,
                    onOpenNewSessionDialog = { showNewSessionDialog = true },
                    onToggleSessionLock = onToggleSessionLock,
                )
            }

            if (!canSupervise && activeWorkspace != null) {
                item(key = "settings_member_role_card", contentType = "settings_card") {
                    ErpCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_team_member_role_card"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    color = semantic.matchBg,
                                    shape = ErpTokens.ButtonShape,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Badge,
                                        contentDescription = null,
                                        tint = semantic.matchFg,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "TEAM MEMBER MODE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.matchFg,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Streamlined Mobile Counting",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Surface(
                                    color = semantic.matchBg,
                                    shape = ErpTokens.ChipShape,
                                ) {
                                    Text(
                                        text = "Worker",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.matchFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Text(
                                text = "Visible modules, Blind Count Mode, CSV exports, and session locks are managed by your workspace Admin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ErpSecondaryButton(
                                onClick = onOpenTeamWorkspaces,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Team & Workspaces")
                            }
                        }
                    }
                }
            }

            // Supervisor / Owner: Reports & Desktop Access Export
            if (canSupervise) {
                item(key = "settings_csv_export", contentType = "settings_card") {
                    ErpCard(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = semantic.accentBg,
                                    shape = ErpTokens.ButtonShape,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        tint = semantic.accentFg,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "REPORTS & ACCESS EXPORT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.accentFg,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Export Physical Count CSV",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }

                            Text(
                                text = "$countedSkus of $totalSkus SKUs counted · $varianceSkus variance(s) · $totalAudits audit snapshot(s). Both exports include UTF-8 BOM for clean Excel & Access display.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            ErpPrimaryButton(
                                onClick = onExportPhysicalCountCsv,
                                enabled = totalSkus > 0,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_export_csv_button"),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export Physical Count CSV")
                            }

                            ErpSecondaryButton(
                                onClick = onExportCountHistoryCsv,
                                enabled = totalAudits > 0,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_export_history_csv_button"),
                            ) {
                                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export Count History CSV ($totalAudits)")
                            }

                            FilledTonalButton(
                                onClick = onGenerateAuditPdf,
                                enabled = countedSkus > 0,
                                shape = ErpTokens.ButtonShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = ErpTokens.ButtonHeight)
                                    .testTag("settings_generate_pdf_audit_button"),
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (countedSkus > 0) {
                                        "Generate PDF Audit Report ($countedSkus SKUs)"
                                    } else {
                                        "Generate PDF Audit Report (Count SKUs first)"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Admin-Only: Desktop MS Access Master Sync Info Card
                item(key = "settings_access_sync", contentType = "settings_card") {
                    ErpCard(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = semantic.primaryLight,
                                    shape = ErpTokens.ButtonShape,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "DESKTOP ACCESS BRIDGE (sync.py)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Read-Only Master Catalog",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }

                            Text(
                                text = "Inventory SKUs, specifications, categories, UoM, package sizes, and ERP Closing Balances sync automatically from your desktop MS Access database.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            activeWorkspace?.let { ws ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = ErpTokens.ChipShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Workspace ID: ${ws.id} · Team Code: ${ws.joinCode}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Admin-Only: Supervisor Audit Controls (Blind Count Mode & Active Session)
                item(key = "settings_supervisor_audit_controls", contentType = "settings_card") {
                    val blindEnabled = activeWorkspace?.blindCountMode == true
                    val sessionLocked = activeWorkspace?.isSessionLocked == true
                    ErpCard(
                        borderColor = if (blindEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_supervisor_audit_card"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = semantic.infoBg,
                                    shape = ErpTokens.ButtonShape,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = semantic.infoFg,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "SUPERVISOR AUDIT CONTROLS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Blind Count Mode",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Switch(
                                    checked = blindEnabled,
                                    enabled = !isMutating,
                                    onCheckedChange = onToggleBlindCountMode,
                                    modifier = Modifier.testTag("settings_blind_count_switch"),
                                )
                            }

                            Text(
                                text = if (blindEnabled) {
                                    "Enabled across workspace: ERP Closing Balances and Variance remain hidden on workers' phones until a count is saved."
                                } else {
                                    "Hide ERP Closing Balances & Variance while workers count so staff enter true physical stock without bias."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                            // Maker-Checker Variance Tolerance % Configuration
                            val currentTolerance = activeWorkspace?.resolvedVarianceTolerancePct
                                ?: Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT
                            var toleranceText by remember(currentTolerance) {
                                mutableStateOf(formatQty(currentTolerance))
                            }
                            LaunchedEffect(currentTolerance) {
                                toleranceText = formatQty(currentTolerance)
                            }
                            val parsedTolerance = toleranceText.replace(',', '.').toDoubleOrNull()
                            val isToleranceValid = parsedTolerance != null &&
                                parsedTolerance >= Workspace.MIN_VARIANCE_TOLERANCE_PCT &&
                                parsedTolerance <= Workspace.MAX_VARIANCE_TOLERANCE_PCT

                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_variance_tolerance_card"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        color = semantic.recountBg,
                                        shape = ErpTokens.ChipShape,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Flag,
                                            contentDescription = null,
                                            tint = semantic.recountFg,
                                            modifier = Modifier
                                                .padding(6.dp)
                                                .size(16.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Variance Tolerance % (Maker-Checker)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "Auto-flags items as RECOUNT REQUIRED when variance exceeds ${formatQty(currentTolerance)}% of ERP balance.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                @OptIn(ExperimentalLayoutApi::class)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    listOf(1.0, 2.0, 5.0, 10.0).forEach { preset ->
                                        val selected = kotlin.math.abs(currentTolerance - preset) < 0.001
                                        FilterChip(
                                            selected = selected,
                                            enabled = !isMutating,
                                            shape = ErpTokens.ChipShape,
                                            onClick = {
                                                toleranceText = formatQty(preset)
                                                onUpdateVarianceTolerance(preset)
                                            },
                                            label = {
                                                Text(
                                                    text = "${formatQty(preset)}%",
                                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                )
                                            },
                                            modifier = Modifier.testTag("tolerance_preset_${preset.toInt()}"),
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    OutlinedTextField(
                                        value = toleranceText,
                                        onValueChange = { next ->
                                            if (next.length <= 6) toleranceText = next
                                        },
                                        label = { Text("Tolerance % (0.1–100)") },
                                        suffix = { Text("%") },
                                        singleLine = true,
                                        enabled = !isMutating,
                                        isError = toleranceText.isNotBlank() && !isToleranceValid,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = ErpTokens.ButtonShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_variance_tolerance_input"),
                                    )
                                    ErpPrimaryButton(
                                        onClick = {
                                            parsedTolerance?.let { onUpdateVarianceTolerance(it) }
                                        },
                                        enabled = !isMutating && isToleranceValid,
                                        modifier = Modifier.testTag("settings_variance_tolerance_apply_button"),
                                    ) {
                                        Text("Apply")
                                    }
                                }
                            }

                            activeWorkspace?.let { ws ->
                                Surface(
                                    color = if (sessionLocked) semantic.overageBg else semantic.matchBg,
                                    shape = ErpTokens.ChipShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Session: ${ws.resolvedSessionTitle}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (sessionLocked) semantic.overageFg else semantic.matchFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = if (sessionLocked) "LOCKED" else "ACTIVE",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (sessionLocked) semantic.overageFg else semantic.matchFg,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Display Density Setting (Standard vs Compact for narrow worker phones)
            item(key = "settings_display_density", contentType = "settings_card") {
                ErpCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                color = semantic.primaryLight,
                                shape = ErpTokens.ButtonShape,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ViewCompact,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "DISPLAY DENSITY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Charts & Card Layout Density",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Text(
                            text = displayDensity.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DisplayDensity.entries.forEach { option ->
                                val selected = displayDensity == option
                                Surface(
                                    onClick = { onDisplayDensityChange(option) },
                                    color = if (selected) {
                                        semantic.primaryLight
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    shape = ErpTokens.ButtonShape,
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_density_${option.name.lowercase()}"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = if (option == DisplayDensity.COMPACT) {
                                                "Tight 360dp fit"
                                            } else {
                                                "Roomy default"
                                            },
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

            // Owner-Only: Team Roles Manager (Promote / Demote Supervisors)
            if (isWorkspaceOwner && activeWorkspace != null) {
                item(key = "settings_team_roles_manager", contentType = "settings_card") {
                    val members = remember(activeWorkspace.id, activeWorkspace.memberUids, activeWorkspace.ownerId) {
                        activeWorkspace.nonOwnerMemberUids()
                            .sortedBy { activeWorkspace.memberDisplayName(it).lowercase() }
                    }
                    ErpCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_team_roles_card"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = semantic.infoBg,
                                    shape = ErpTokens.ButtonShape,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = semantic.infoFg,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "TEAM ROLES MANAGER (OWNER ONLY)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Supervisor Permissions",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }

                            Text(
                                text = "Promote trusted team members to Supervisor so they can start/lock Count Sessions, toggle Blind Mode, approve Tolerance Recounts, bulk-zero missing SKUs, and edit Warehouse & ABC Setup.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (members.isEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = ErpTokens.ChipShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "No teammates joined yet. Share team code ${activeWorkspace.joinCode} in Team & Workspaces to invite staff.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            } else {
                                members.forEachIndexed { idx, memberUid ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                                        )
                                    }
                                    val isSupervisor = activeWorkspace.isSupervisor(memberUid)
                                    val isBlocked = activeWorkspace.isMemberBlocked(memberUid)
                                    val memberName = activeWorkspace.memberDisplayName(memberUid)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                            .testTag("settings_role_row_$memberUid"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = memberName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Surface(
                                                color = when {
                                                    isBlocked -> semantic.overageBg
                                                    isSupervisor -> semantic.infoBg
                                                    else -> semantic.matchBg
                                                },
                                                shape = ErpTokens.ChipShape,
                                            ) {
                                                Text(
                                                    text = when {
                                                        isBlocked -> "Blocked"
                                                        isSupervisor -> "Supervisor"
                                                        else -> "Worker"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = when {
                                                        isBlocked -> semantic.overageFg
                                                        isSupervisor -> semantic.infoFg
                                                        else -> semantic.matchFg
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        Switch(
                                            checked = isSupervisor,
                                            enabled = !isMutating && !isBlocked,
                                            onCheckedChange = { checked ->
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onToggleMemberSupervisorRole(memberUid, checked)
                                            },
                                            modifier = Modifier.testTag("settings_role_switch_$memberUid"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // High-Contrast Daylight Warehouse Mode (Pure White surfaces + sharper outlines & contrast)
            item(key = "settings_high_contrast_mode", contentType = "settings_card") {
                ErpCard(
                    borderColor = if (highContrastMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_high_contrast_card"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                color = semantic.primaryLight,
                                shape = ErpTokens.ButtonShape,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Contrast,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "OUTDOOR & WAREHOUSE CLARITY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "High-Contrast Daylight Mode",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Switch(
                                checked = highContrastMode,
                                onCheckedChange = { checked ->
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onHighContrastModeChange(checked)
                                },
                                modifier = Modifier.testTag("settings_high_contrast_switch"),
                            )
                        }
                        Text(
                            text = if (highContrastMode) {
                                "Active on pure-white surfaces: sharper table borders, deeper ink contrast, and bolder status badges for bright outdoor loading docks."
                            } else {
                                "Sharpens table borders, button outlines, and badge contrast on pure white for bright sunlight or harsh warehouse lighting."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Weekly Stock Check Reminder (Every Monday 9:00 AM)
            item(key = "settings_weekly_reminder", contentType = "settings_card") {
                ErpCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_weekly_reminder_card"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                color = semantic.infoBg,
                                shape = ErpTokens.ButtonShape,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = semantic.infoFg,
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "WEEKLY AUDIT REMINDER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Monday 9:00 AM Stock Check Reminder",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Switch(
                                checked = weeklyReminderEnabled,
                                enabled = reminderPrefLoaded,
                                onCheckedChange = { checked ->
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (checked) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            !WeeklyStockReminderManager.hasNotificationPermission(context)
                                        ) {
                                            pendingTestBeepAfterPermission = false
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            WeeklyStockReminderManager.setReminderEnabled(context, true)
                                            weeklyReminderEnabled = true
                                            onShowMessage("Monday 9:00 AM stock check reminder scheduled")
                                        }
                                    } else {
                                        WeeklyStockReminderManager.setReminderEnabled(context, false)
                                        weeklyReminderEnabled = false
                                        onShowMessage("Monday 9:00 AM stock check reminder paused")
                                    }
                                },
                                modifier = Modifier.testTag("settings_weekly_reminder_switch"),
                            )
                        }

                        Text(
                            text = if (weeklyReminderEnabled) {
                                "Active: Fires every Monday at 9:00 AM with high-priority alert beep & vibration even when Markhor ERP is closed. Tapping opens Stock Count."
                            } else {
                                "Paused: Enable to receive an automatic every-Monday 9:00 AM audit alert for Class A items, closing balances, and expiring chemical lots."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        ErpSecondaryButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !WeeklyStockReminderManager.hasNotificationPermission(context)
                                ) {
                                    pendingTestBeepAfterPermission = true
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    val sent = WeeklyStockReminderManager.showWeeklyStockCheckNotification(context)
                                    onShowMessage(
                                        if (sent) "Test reminder beep notification sent"
                                        else "Unable to show notification on this device"
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_test_reminder_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Test Reminder Beep Now")
                        }
                    }
                }
            }

            // Facilities & Master Setup
            item(key = "settings_erp_setup", contentType = "settings_nav_card") {
                ErpCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "ERP FACILITIES & WORKSPACES",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )

                        if (canSupervise) {
                            SettingsNavigationRow(
                                icon = Icons.Rounded.Tune,
                                title = "Warehouse & ABC Setup",
                                subtitle = "Assign Warehouse / Depot, ABC Cycle Priority, and Min Order Level",
                                onClick = onOpenWarehouseAbcSetup,
                                testTag = "settings_warehouse_abc_setup_row",
                            )
                        }

                        if (canOpenCountHistory) {
                            SettingsNavigationRow(
                                icon = Icons.Rounded.History,
                                title = "Count History Audit Log",
                                subtitle = "$totalAudits immutable count snapshot(s) · Filter by date & variance",
                                onClick = onOpenCountHistory,
                                testTag = "settings_count_history_row",
                            )
                        }

                        if (canOpenWarehouses) {
                            SettingsNavigationRow(
                                icon = Icons.Rounded.Warehouse,
                                title = "Warehouses & Depots",
                                subtitle = "$warehouseCount depot(s) configured",
                                onClick = onOpenWarehouses,
                                testTag = "settings_warehouses_row",
                            )
                        }

                        if (canOpenBatches) {
                            SettingsNavigationRow(
                                icon = Icons.Rounded.Science,
                                title = "Batches & Expiry Ledger",
                                subtitle = "$batchCount tracked lot record(s) with UoM breakdown",
                                onClick = onOpenBatches,
                                testTag = "settings_batches_row",
                            )
                        }

                        SettingsNavigationRow(
                            icon = Icons.Rounded.Group,
                            title = "Team & Workspaces",
                            subtitle = activeWorkspace?.let { "${it.name} · Code ${it.joinCode} · ${it.memberCount} member(s)" }
                                ?: "Join or create a team workspace",
                            onClick = onOpenTeamWorkspaces,
                            testTag = "settings_team_row",
                        )

                        SettingsNavigationRow(
                            icon = Icons.AutoMirrored.Rounded.HelpOutline,
                            title = "User Guide & How to Use",
                            subtitle = "Step-by-step guide for counting, cartons, lots, ABC & offline mode",
                            onClick = onOpenUserGuide,
                            testTag = "settings_user_guide_row",
                        )
                    }
                }
            }

            // Cloud & Offline Mode Status (Cache-First + Delta Sync)
            item(key = "settings_sync_status", contentType = "settings_card") {
                val syncTimeLabel = remember(lastSyncWallTimeMs) {
                    lastSyncWallTimeMs?.let { ts ->
                        SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()).format(Date(ts))
                    } ?: "Not synced yet"
                }
                ErpCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = null,
                                tint = semantic.matchFg,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isOnline) "Cache-First & Delta Sync Connected" else "Offline Cache Active (0 Cloud Reads)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Reads load from local cache first and paginate 20 rows at a time. Pull down or tap Sync Delta Now to pull only changed records.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = buildString {
                                        append("Last cloud sync: $syncTimeLabel")
                                        if (lastDeltaSummary.isNotBlank()) {
                                            append(" · $lastDeltaSummary")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ErpPrimaryButton(
                                onClick = onSyncDeltaNow,
                                enabled = isOnline && !isRefreshing,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_sync_delta_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isRefreshing) "Syncing…" else "Sync Delta Now")
                            }
                            ErpSecondaryButton(
                                onClick = onForceFullResync,
                                enabled = isOnline && !isRefreshing,
                                modifier = Modifier.testTag("settings_resync_page_button"),
                            ) {
                                Text("Reload First 20")
                            }
                        }
                    }
                }
            }

            // Account & Sign Out
            item(key = "settings_account", contentType = "settings_card") {
                ErpCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SIGNED-IN OPERATOR",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = userDisplayName.ifBlank { "Google Account" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (userEmail.isNotBlank()) {
                                Text(
                                    text = userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        ErpSecondaryButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("settings_sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign out")
                        }
                    }
                }
            }

            // App Version Footer
            item(key = "settings_app_version", contentType = "settings_footer") {
                ErpCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_app_version"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Markhor ERP v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.labelMedium.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = BuildConfig.APPLICATION_ID,
                                style = MaterialTheme.typography.bodySmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            color = semantic.infoBg,
                            shape = ErpTokens.ChipShape,
                        ) {
                            Text(
                                text = if (BuildConfig.DEBUG) "DEBUG" else "RELEASE",
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = semantic.infoFg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showNewSessionDialog) {
            NewCountSessionDialog(
                warehouses = warehouses,
                categories = categories,
                isSaving = isMutating,
                skuCountPreview = { scopeWh, scopeCat, scopeAbc ->
                    allItems.count { candidate ->
                        val matchesWh = WarehouseMatchUtils.itemMatchesWarehouseFilter(
                            item = candidate,
                            targetWarehouseId = scopeWh?.id,
                            warehouses = warehouses,
                            batchesForItem = batchesByItemId[candidate.id].orEmpty(),
                        )
                        val matchesCat = scopeCat == null ||
                            candidate.category.equals(scopeCat, ignoreCase = true)
                        val matchesAbc = scopeAbc == null ||
                            candidate.resolvedAbcClass == scopeAbc
                        matchesWh && matchesCat && matchesAbc
                    }
                },
                onDismiss = { showNewSessionDialog = false },
                onStartSession = { title, scopeWh, scopeCat, scopeAbc ->
                    onStartNewSession(title, scopeWh, scopeCat, scopeAbc) {
                        showNewSessionDialog = false
                    }
                },
            )
        }
    }
}

@Composable
private fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = ErpTokens.ButtonShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ErpTokens.ButtonHeight)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
