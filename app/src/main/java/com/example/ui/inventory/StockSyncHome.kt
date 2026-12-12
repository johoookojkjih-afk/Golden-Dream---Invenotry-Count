package com.example.ui.inventory

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.model.InventoryItem
import com.example.data.model.StockActivity
import com.example.data.model.Workspace
import com.example.data.repository.InventoryRepository
import com.example.ui.auth.signOut
import com.example.ui.theme.CompactStockSyncTypography
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.DisplayDensityPreferences
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpDangerButton
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.HighContrastPreferences
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.StockSyncTheme
import com.example.ui.theme.StockSyncTypography
import com.example.util.AuditPdfReportGenerator
import com.example.util.NetworkMonitor
import com.example.util.PhysicalCountCsvExporter
import com.example.util.SharedPrefsSyncCursorStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockSyncHome(
    currentUserId: String,
    requestedDestinationName: String? = null,
    requestedDestinationNonce: Int = 0,
    onConsumeRequestedDestination: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: InventoryViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                InventoryViewModel(
                    repository = InventoryRepository(app),
                    currentUserId = currentUserId,
                    networkMonitor = NetworkMonitor(app),
                    syncCursorStore = SharedPrefsSyncCursorStore(app),
                    chatScanCacheManager = com.example.data.local.ChatScanCacheManager(app),
                )
            }
        },
    )

    val activeWorkspace by viewModel.activeWorkspace.collectAsStateWithLifecycle()
    val workspaces by viewModel.workspaces.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
    val isSharingScan by viewModel.isSharingScan.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val lastSyncWallTimeMs by viewModel.lastSyncWallTimeMs.collectAsStateWithLifecycle()
    val lastDeltaSummary by viewModel.lastDeltaSummary.collectAsStateWithLifecycle()
    val globalSyncStatus by viewModel.globalSyncStatus.collectAsStateWithLifecycle()
    val hasPendingWrites by viewModel.hasPendingWrites.collectAsStateWithLifecycle()

    val isBlockedMember = activeWorkspace?.isMemberBlocked(currentUserId) == true
    val isWorkspaceOwner = activeWorkspace?.isOwner(currentUserId) ?: true
    val isSupervisorOrOwner = activeWorkspace?.isSupervisorOrOwner(currentUserId) ?: true
    val isDestAllowed: (AppDestination) -> Boolean = { dest ->
        activeWorkspace?.isDestinationAllowed(currentUserId, dest.name) ?: true
    }
    val rootDestination = remember(activeWorkspace, currentUserId) {
        val ws = activeWorkspace
        if (ws == null || ws.isSupervisorOrOwner(currentUserId)) {
            AppDestination.DASHBOARD
        } else {
            listOf(
                AppDestination.STOCK_COUNT,
                AppDestination.BATCHES,
                AppDestination.TEAM_CHAT,
                AppDestination.INVENTORY,
                AppDestination.COUNT_HISTORY,
                AppDestination.WAREHOUSES,
                AppDestination.TEAM,
            ).firstOrNull { ws.isDestinationAllowed(currentUserId, it.name) } ?: AppDestination.DASHBOARD
        }
    }

    var currentDestination by remember { mutableStateOf(AppDestination.DASHBOARD) }
    var lastInitWorkspaceRoleKey by remember { mutableStateOf<String?>(null) }
    var inspectingItemId by remember { mutableStateOf<String?>(null) }
    var pendingCountItemId by remember { mutableStateOf<String?>(null) }
    var showAddWarehouseExternal by remember { mutableStateOf(false) }
    var showAddBatchExternal by remember { mutableStateOf(false) }
    var showWorkspaceDropdown by remember { mutableStateOf(false) }
    var showContextHelpDialog by remember { mutableStateOf(false) }
    var showSignOutPendingWarning by remember { mutableStateOf(false) }
    var auditCheckRequestTrigger by remember { mutableIntStateOf(0) }
    var displayDensity by remember(context) { mutableStateOf(DisplayDensityPreferences.load(context)) }
    var highContrastMode by remember(context) { mutableStateOf(HighContrastPreferences.load(context)) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    LaunchedEffect(
        activeWorkspace?.id,
        isSupervisorOrOwner,
        isBlockedMember,
        currentDestination,
        requestedDestinationNonce,
        requestedDestinationName,
    ) {
        val ws = activeWorkspace
        val requestedDest = requestedDestinationName?.let { name ->
            AppDestination.entries.firstOrNull { it.name == name }
        }
        if (ws != null) {
            val roleKey = "${ws.id}:${ws.isSupervisorOrOwner(currentUserId)}"
            if (lastInitWorkspaceRoleKey != roleKey) {
                lastInitWorkspaceRoleKey = roleKey
                if (requestedDest == null) {
                    currentDestination = rootDestination
                    inspectingItemId = null
                }
            }
        }
        if (requestedDest != null && !isBlockedMember) {
            if (ws == null || ws.isDestinationAllowed(currentUserId, requestedDest.name)) {
                currentDestination = requestedDest
                inspectingItemId = null
            } else {
                currentDestination = rootDestination
                inspectingItemId = null
            }
            if (ws != null) {
                onConsumeRequestedDestination()
            }
        } else if (isBlockedMember) {
            inspectingItemId = null
            pendingCountItemId = null
            if (requestedDest != null) onConsumeRequestedDestination()
        } else if (ws != null && !isDestAllowed(currentDestination)) {
            currentDestination = rootDestination
            inspectingItemId = null
        }
    }

    val inventoryState: UiState<InventoryUiModel> = if (!isBlockedMember) {
        viewModel.inventoryState.collectAsStateWithLifecycle().value
    } else {
        UiState.Loading
    }
    val stockCountState: UiState<StockCountUiModel> = if (!isBlockedMember) {
        viewModel.stockCountState.collectAsStateWithLifecycle().value
    } else {
        UiState.Loading
    }
    val warehousesState: UiState<WarehousesUiModel> = if (!isBlockedMember) {
        viewModel.warehousesState.collectAsStateWithLifecycle().value
    } else {
        UiState.Loading
    }
    val batchesState: UiState<BatchesUiModel> = if (!isBlockedMember) {
        viewModel.batchesState.collectAsStateWithLifecycle().value
    } else {
        UiState.Loading
    }
    val dashboardState: UiState<DashboardUiModel> =
        if (!isBlockedMember && currentDestination == AppDestination.DASHBOARD) {
            viewModel.dashboardState.collectAsStateWithLifecycle().value
        } else {
            UiState.Loading
        }
    val activityState: UiState<ActivityFeedUiModel> =
        if (!isBlockedMember && currentDestination == AppDestination.ACTIVITY) {
            viewModel.activityState.collectAsStateWithLifecycle().value
        } else {
            UiState.Loading
        }
    val countHistoryState: UiState<CountHistoryUiModel> = if (
        !isBlockedMember && (
            currentDestination == AppDestination.COUNT_HISTORY ||
                inspectingItemId != null ||
                (currentDestination == AppDestination.SETTINGS && isSupervisorOrOwner)
            )
    ) {
        viewModel.countHistoryState.collectAsStateWithLifecycle().value
    } else {
        UiState.Loading
    }
    val teamChatState: UiState<TeamChatUiModel> =
        if (!isBlockedMember && currentDestination == AppDestination.TEAM_CHAT) {
            viewModel.teamChatState.collectAsStateWithLifecycle().value
        } else {
            UiState.Loading
        }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = viewModel.buildPhysicalCountCsvBytes()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                    } ?: error("Unable to open destination file")
                }
            }
            result.onSuccess {
                snackbarHostState.showSnackbar("Physical Count Reconciliation CSV exported")
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.localizedMessage ?: "Export failed")
            }
        }
    }
    val triggerExportCsv: () -> Unit = {
        exportCsvLauncher.launch(PhysicalCountCsvExporter.suggestedFilename())
    }

    var exportHistoryFilteredOnly by remember { mutableStateOf(false) }
    val exportHistoryCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val filteredFlag = exportHistoryFilteredOnly
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = viewModel.buildCountHistoryCsvBytes(filteredOnly = filteredFlag)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                    } ?: error("Unable to open destination file")
                }
            }
            result.onSuccess {
                snackbarHostState.showSnackbar("Count History Audit CSV exported")
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.localizedMessage ?: "History export failed")
            }
        }
    }
    val triggerExportHistoryCsv: (Boolean) -> Unit = { filteredOnly ->
        exportHistoryFilteredOnly = filteredOnly
        exportHistoryCsvLauncher.launch(PhysicalCountCsvExporter.suggestedHistoryFilename())
    }

    val attemptSignOut: () -> Unit = {
        if (hasPendingWrites) {
            showSignOutPendingWarning = true
        } else {
            signOut(credentialManager = credentialManager, scope = scope)
        }
    }

    LaunchedEffect(currentDestination, inspectingItemId, isBlockedMember, isSupervisorOrOwner) {
        viewModel.setLazyListenersActive(
            historyActive = !isBlockedMember && (
                inspectingItemId != null ||
                    currentDestination == AppDestination.DASHBOARD ||
                    currentDestination == AppDestination.COUNT_HISTORY ||
                    (currentDestination == AppDestination.SETTINGS && isSupervisorOrOwner)
                ),
            chatActive = !isBlockedMember && currentDestination == AppDestination.TEAM_CHAT,
            activityActive = !isBlockedMember && currentDestination == AppDestination.ACTIVITY,
            dashboardActive = !isBlockedMember && currentDestination == AppDestination.DASHBOARD,
        )
    }

    val inventoryModel = (inventoryState as? UiState.Success)?.data
    val availableItems = inventoryModel?.items.orEmpty()
    val availableWarehouses = (warehousesState as? UiState.Success)?.data?.warehouses.orEmpty()
    val availableBatchesCount = (batchesState as? UiState.Success)?.data?.allBatches?.size ?: 0
    val countHistoryModel = (countHistoryState as? UiState.Success)?.data
    val totalAuditsCount = countHistoryModel?.totalAudits ?: 0
    val teamChatMessageCount = (teamChatState as? UiState.Success)?.data?.messages?.size ?: 0
    val countSummary = (stockCountState as? UiState.Success)?.data

    val inspectedItem = inspectingItemId?.let { targetId ->
        availableItems.firstOrNull { it.id == targetId }
    }

    val triggerGenerateAuditPdf: () -> Unit = {
        val targetWorkspace = activeWorkspace
        scope.launch {
            val targetItems = viewModel.getAllItemsForExport()
            val result = withContext(Dispatchers.IO) {
                AuditPdfReportGenerator.generatePdfFile(
                    context = context,
                    workspace = targetWorkspace,
                    items = targetItems,
                )
            }
            result.onSuccess { pdfFile ->
                val sessionLabel = targetWorkspace?.resolvedSessionTitle ?: "Audit"
                val shareIntent = AuditPdfReportGenerator.buildShareIntent(
                    context = context,
                    pdfFile = pdfFile,
                    sessionTitle = sessionLabel,
                )
                runCatching {
                    context.startActivity(Intent.createChooser(shareIntent, "Share PDF Audit Report"))
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.localizedMessage ?: "No PDF viewer or share app available")
                }
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.localizedMessage ?: "Unable to generate PDF audit report")
            }
        }
    }

    val currentUser = Firebase.auth.currentUser
    val displayName = currentUser?.displayName.orEmpty()
    val email = currentUser?.email.orEmpty()

    val openItemHistory: (InventoryItem) -> Unit = { item ->
        viewModel.clearHistoryFilters()
        viewModel.selectHistoryItem(item.id)
        currentDestination = AppDestination.COUNT_HISTORY
    }

    val openHistoryEntry: (com.example.data.model.CountHistory) -> Unit = { entry ->
        viewModel.clearHistoryFilters()
        if (entry.itemId.isNotBlank()) {
            viewModel.selectHistoryItem(entry.itemId)
        } else if (entry.sku.isNotBlank()) {
            viewModel.updateHistorySearchQuery(entry.sku)
        }
        currentDestination = AppDestination.COUNT_HISTORY
    }

    val allowedDestinations = remember(activeWorkspace, currentUserId, isBlockedMember) {
        if (isBlockedMember) {
            emptySet()
        } else {
            AppDestination.entries.filterTo(mutableSetOf()) { dest -> isDestAllowed(dest) }
        }
    }

    val sidebarBody: @Composable (closeDrawer: () -> Unit) -> Unit = { closeDrawer ->
        MarkhorSidebarContent(
            activeWorkspace = activeWorkspace,
            currentDestination = currentDestination,
            isBlockedMember = isBlockedMember,
            isSupervisorOrOwner = isSupervisorOrOwner,
            allowedDestinations = allowedDestinations,
            skuCount = availableItems.size,
            countedSkus = countSummary?.countedSkus ?: 0,
            totalAudits = totalAuditsCount,
            teamChatCount = teamChatMessageCount,
            warehouseCount = availableWarehouses.size,
            batchCount = availableBatchesCount,
            userDisplayName = displayName,
            userEmail = email,
            onSelectDestination = { dest ->
                inspectingItemId = null
                currentDestination = dest
                closeDrawer()
            },
            onSignOut = {
                closeDrawer()
                attemptSignOut()
            },
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val permanentSidebar = maxWidth >= 840.dp
        val compactSyncPill = maxWidth < 400.dp
        val isCompactOrNarrow = displayDensity == DisplayDensity.COMPACT || maxWidth < 370.dp
        val baseDensity = LocalDensity.current
        val clampedDensity = remember(baseDensity, isCompactOrNarrow) {
            if (isCompactOrNarrow) {
                Density(
                    density = baseDensity.density,
                    fontScale = baseDensity.fontScale.coerceAtMost(1.0f),
                )
            } else {
                baseDensity
            }
        }
        val effectiveDensity = if (maxWidth < 370.dp) DisplayDensity.COMPACT else displayDensity
        val activeTypography = if (isCompactOrNarrow) CompactStockSyncTypography else StockSyncTypography

        StockSyncTheme(
            highContrastMode = highContrastMode,
            typography = activeTypography,
        ) {
            CompositionLocalProvider(
                LocalDisplayDensity provides effectiveDensity,
                LocalDensity provides clampedDensity,
            ) {
                if (!isBlockedMember && inspectedItem != null) {
                    ItemDetailScreen(
                        item = inspectedItem,
                        batches = inventoryModel?.batchesByItemId?.get(inspectedItem.id).orEmpty(),
                        itemHistory = countHistoryModel?.historyByItemId?.get(inspectedItem.id).orEmpty(),
                        isMutating = isMutating,
                        blindCountMode = activeWorkspace?.blindCountMode == true,
                        isSessionLocked = activeWorkspace?.isSessionLocked == true,
                        workspaceName = activeWorkspace?.name.orEmpty(),
                        onBack = { inspectingItemId = null },
                        onCountItem = { target ->
                            inspectingItemId = null
                            pendingCountItemId = target.id
                            currentDestination = AppDestination.STOCK_COUNT
                        },
                        onShareToTeamChat = { target, messageText, tag, done ->
                            viewModel.sendTeamMessage(
                                text = messageText,
                                tag = tag,
                                taggedItems = listOf(target),
                                onComplete = done,
                            )
                        },
                        onViewHistory = { target ->
                            inspectingItemId = null
                            viewModel.clearHistoryFilters()
                            viewModel.selectHistoryItem(target.id)
                            currentDestination = AppDestination.COUNT_HISTORY
                        },
                    )
                } else {
                    if (!isBlockedMember && currentDestination != rootDestination) {
                        BackHandler {
                            currentDestination = rootDestination
                        }
                    }

                    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

                    if (!permanentSidebar && drawerState.isOpen) {
                        BackHandler {
                            scope.launch { drawerState.close() }
                        }
                    }

                    val visibleBottomTabs = remember(allowedDestinations, isBlockedMember) {
                        if (isBlockedMember) {
                            emptyList()
                        } else {
                            HomeTab.entries.filter { tab ->
                                tabToDestination(tab) in allowedDestinations
                            }
                        }
                    }

                    val mainScaffold: @Composable () -> Unit = {
                        Scaffold(
                            containerColor = MaterialTheme.colorScheme.background,
                            contentWindowInsets = WindowInsets.safeDrawing,
                            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                            topBar = {
                                Column {
                                    TopAppBar(
                                        expandedHeight = 60.dp,
                                        colors = TopAppBarDefaults.topAppBarColors(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                        ),
                                        navigationIcon = {
                                            if (!permanentSidebar) {
                                                IconButton(
                                                    onClick = { scope.launch { drawerState.open() } },
                                                    modifier = Modifier.testTag("open_sidebar_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Menu,
                                                        contentDescription = "Open navigation sidebar",
                                                        modifier = Modifier.size(ErpTokens.IconStandard),
                                                    )
                                                }
                                            }
                                        },
                                        title = {
                                            Surface(
                                                onClick = { if (workspaces.size > 1) showWorkspaceDropdown = true },
                                                color = if (workspaces.size > 1) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.background
                                                },
                                                shape = ErpTokens.ButtonShape,
                                                border = BorderStroke(
                                                    width = 1.dp,
                                                    color = if (workspaces.size > 1) {
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                                    } else {
                                                        MaterialTheme.colorScheme.outline
                                                    },
                                                ),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                ) {
                                                    Image(
                                                        painter = painterResource(id = R.drawable.markhor_logo),
                                                        contentDescription = "Markhor ERP logo",
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier
                                                            .size(22.dp)
                                                            .clip(RoundedCornerShape(6.dp)),
                                                    )
                                                    Column(modifier = Modifier.weight(1f, fill = false)) {
                                                        val currentWs = activeWorkspace
                                                        Text(
                                                            text = if (isBlockedMember) {
                                                                currentWs?.name ?: "Access Paused"
                                                            } else {
                                                                currentDestination.title
                                                            },
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            text = buildString {
                                                                append(currentWs?.name ?: "Markhor ERP")
                                                                if (currentWs != null && !isBlockedMember) {
                                                                    append(" · ")
                                                                    append(
                                                                        if (currentWs.isSessionLocked) {
                                                                            "Locked"
                                                                        } else {
                                                                            currentWs.resolvedSessionTitle
                                                                        }
                                                                    )
                                                                }
                                                            },
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (isBlockedMember) {
                                                                MaterialTheme.colorScheme.error
                                                            } else {
                                                                MaterialTheme.colorScheme.primary
                                                            },
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    if (workspaces.size > 1) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                                            contentDescription = "Switch workspace",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(ErpTokens.IconInline),
                                                        )
                                                    }
                                                }
                                                DropdownMenu(
                                                    expanded = showWorkspaceDropdown,
                                                    onDismissRequest = { showWorkspaceDropdown = false },
                                                ) {
                                                    workspaces.forEach { ws ->
                                                        DropdownMenuItem(
                                                            text = { Text("${ws.name} (${ws.joinCode})") },
                                                            onClick = {
                                                                showWorkspaceDropdown = false
                                                                inspectingItemId = null
                                                                pendingCountItemId = null
                                                                viewModel.switchWorkspace(ws)
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        actions = {
                                            SyncStatusPill(
                                                status = globalSyncStatus,
                                                compact = compactSyncPill,
                                                modifier = Modifier.padding(end = 2.dp),
                                            )
                                            if (!isBlockedMember && currentDestination == AppDestination.STOCK_COUNT) {
                                                val auditReady = countSummary?.auditReadinessReport?.isReadyToLock ?: true
                                                val semanticTop = LocalErpSemanticColors.current
                                                IconButton(
                                                    onClick = { auditCheckRequestTrigger++ },
                                                    modifier = Modifier.testTag("topbar_audit_check_button"),
                                                ) {
                                                    BadgedBox(
                                                        badge = {
                                                            Badge(
                                                                containerColor = if (auditReady) {
                                                                    semanticTop.matchFg
                                                                } else {
                                                                    semanticTop.overageFg
                                                                },
                                                            )
                                                        },
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                                            contentDescription = "Audit Check",
                                                            tint = if (auditReady) {
                                                                semanticTop.matchFg
                                                            } else {
                                                                MaterialTheme.colorScheme.primary
                                                            },
                                                            modifier = Modifier.size(ErpTokens.IconStandard),
                                                        )
                                                    }
                                                }
                                            }
                                            if (!isBlockedMember && currentDestination in setOf(
                                                    AppDestination.STOCK_COUNT,
                                                    AppDestination.ITEM_SETUP,
                                                    AppDestination.BATCHES,
                                                    AppDestination.COUNT_HISTORY,
                                                    AppDestination.TEAM_CHAT,
                                                )
                                            ) {
                                                IconButton(
                                                    onClick = { showContextHelpDialog = true },
                                                    modifier = Modifier.testTag("topbar_context_help_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                                        contentDescription = "Quick help for ${currentDestination.title}",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(ErpTokens.IconStandard),
                                                    )
                                                }
                                            }
                                            if (!isBlockedMember) {
                                                IconButton(
                                                    onClick = { currentDestination = AppDestination.SETTINGS },
                                                    modifier = Modifier
                                                        .padding(end = 4.dp)
                                                        .testTag("topbar_settings_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Settings,
                                                        contentDescription = "Settings & Reports",
                                                        tint = if (currentDestination == AppDestination.SETTINGS) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        modifier = Modifier.size(ErpTokens.IconStandard),
                                                    )
                                                }
                                            }
                                        },
                                    )
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            },
                            floatingActionButton = {
                                if (activeWorkspace != null && !isBlockedMember) {
                                    when (currentDestination) {
                                        AppDestination.WAREHOUSES -> if (isSupervisorOrOwner && isDestAllowed(AppDestination.WAREHOUSES)) {
                                            ExtendedFloatingActionButton(
                                                onClick = { showAddWarehouseExternal = true },
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = Color.White,
                                                shape = ErpTokens.CardShape,
                                                elevation = FloatingActionButtonDefaults.elevation(
                                                    defaultElevation = ErpTokens.FabElevation,
                                                ),
                                                icon = {
                                                    Icon(
                                                        Icons.Rounded.Add,
                                                        contentDescription = "Add warehouse",
                                                        modifier = Modifier.size(ErpTokens.IconStandard),
                                                    )
                                                },
                                                text = {
                                                    Text(
                                                        "Add Warehouse",
                                                        style = MaterialTheme.typography.labelLarge,
                                                    )
                                                },
                                                modifier = Modifier.testTag("add_warehouse_fab"),
                                            )
                                        }

                                        AppDestination.BATCHES -> if (availableItems.isNotEmpty() && isDestAllowed(AppDestination.BATCHES)) {
                                            ExtendedFloatingActionButton(
                                                onClick = { showAddBatchExternal = true },
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = Color.White,
                                                shape = ErpTokens.CardShape,
                                                elevation = FloatingActionButtonDefaults.elevation(
                                                    defaultElevation = ErpTokens.FabElevation,
                                                ),
                                                icon = {
                                                    Icon(
                                                        Icons.Rounded.Add,
                                                        contentDescription = "Add batch lot",
                                                        modifier = Modifier.size(ErpTokens.IconStandard),
                                                    )
                                                },
                                                text = {
                                                    Text(
                                                        "Add Batch",
                                                        style = MaterialTheme.typography.labelLarge,
                                                    )
                                                },
                                                modifier = Modifier.testTag("add_batch_fab"),
                                            )
                                        }

                                        else -> Unit
                                    }
                                }
                            },
                            bottomBar = {
                                if (!permanentSidebar && !isImeVisible && !isBlockedMember && visibleBottomTabs.size > 1) {
                                    Column {
                                        HorizontalDivider(
                                            thickness = 1.dp,
                                            color = MaterialTheme.colorScheme.outline,
                                        )
                                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                                            visibleBottomTabs.forEach { tab ->
                                                val dest = tabToDestination(tab)
                                                val selected = currentDestination == dest
                                                NavigationBarItem(
                                                    selected = selected,
                                                    onClick = { currentDestination = dest },
                                                    colors = NavigationBarItemDefaults.colors(
                                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    ),
                                                    icon = {
                                                        Icon(
                                                            imageVector = tabIcon(tab, selected),
                                                            contentDescription = tab.label,
                                                            modifier = Modifier.size(ErpTokens.IconBottomNav),
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            text = tab.label,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    },
                                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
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
                        .padding(innerPadding),
                ) {
                    GlobalOfflineSyncBanner(status = globalSyncStatus)
                    val blockedWs = activeWorkspace
                    if (isBlockedMember && blockedWs != null) {
                        BlockedWorkspaceAccessScreen(
                            workspace = blockedWs,
                            workspaces = workspaces,
                            isMutating = isMutating,
                            onSwitchWorkspace = { ws ->
                                inspectingItemId = null
                                pendingCountItemId = null
                                viewModel.switchWorkspace(ws)
                            },
                            onLeaveWorkspace = { viewModel.leaveActiveWorkspace() },
                            onSignOut = attemptSignOut,
                        )
                    } else {
                        key(activeWorkspace?.id) {
                            when (currentDestination) {
                                AppDestination.DASHBOARD -> DashboardScreen(
                                    uiState = dashboardState,
                                    onOpenInventory = { currentDestination = AppDestination.INVENTORY },
                                    onOpenStockCount = { currentDestination = AppDestination.STOCK_COUNT },
                                    onOpenStockCountFiltered = { quickFilter ->
                                        viewModel.clearStockCountFilters()
                                        viewModel.selectCountQuickStatusFilter(quickFilter)
                                        currentDestination = AppDestination.STOCK_COUNT
                                    },
                                    onOpenCountHistory = { currentDestination = AppDestination.COUNT_HISTORY },
                                    onOpenAuditEntry = openHistoryEntry,
                                    onOpenWarehouses = { currentDestination = AppDestination.WAREHOUSES },
                                    onSelectWarehouseInventory = { warehouseId ->
                                        viewModel.openInventoryWithWarehouse(warehouseId)
                                        currentDestination = AppDestination.INVENTORY
                                    },
                                    onSelectCategoryInventory = { category ->
                                        viewModel.openInventoryWithCategory(category)
                                        currentDestination = AppDestination.INVENTORY
                                    },
                                    onSelectAbcClassInventory = { abcClass ->
                                        viewModel.openInventoryWithAbcClass(abcClass)
                                        currentDestination = AppDestination.INVENTORY
                                    },
                                    onSelectLocationInventory = { location ->
                                        viewModel.openInventoryWithLocation(location)
                                        currentDestination = AppDestination.INVENTORY
                                    },
                                    onOpenBatches = { currentDestination = AppDestination.BATCHES },
                                    onOpenBatchesWithFilter = { batchFilter ->
                                        viewModel.updateBatchSearchQuery("")
                                        viewModel.selectBatchFilter(batchFilter)
                                        currentDestination = AppDestination.BATCHES
                                    },
                                    onInspectItem = { itemId ->
                                        if (availableItems.any { it.id == itemId }) {
                                            inspectingItemId = itemId
                                        } else {
                                            scope.launch {
                                                val resolved = viewModel.resolveItemForDeepLink(itemId)
                                                if (resolved != null) {
                                                    inspectingItemId = resolved.id
                                                } else {
                                                    snackbarHostState.showSnackbar("SKU is not currently in this workspace")
                                                }
                                            }
                                        }
                                    },
                                    onShareReorderToTeamChat = { summary ->
                                        viewModel.shareReorderListToTeamChat(summary)
                                    },
                                    isRefreshing = isRefreshing,
                                    onRefresh = viewModel::refreshActiveWorkspace,
                                )

                                AppDestination.INVENTORY -> InventoryListScreen(
                                    uiState = inventoryState,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onQuickStatusSelect = viewModel::selectQuickStatusFilter,
                                    onApplyFilters = viewModel::applyInventoryFilters,
                                    onClearFilters = viewModel::clearInventoryFilters,
                                    onInspectItem = { item -> inspectingItemId = item.id },
                                    isRefreshing = isRefreshing,
                                    onRefresh = viewModel::refreshActiveWorkspace,
                                    onLoadMore = viewModel::loadMoreInventoryItems,
                                )

                                AppDestination.STOCK_COUNT -> StockCountScreen(
                                    uiState = stockCountState,
                                    isMutating = isMutating,
                                    preselectedItemId = pendingCountItemId,
                                    onPreselectedItemConsumed = { pendingCountItemId = null },
                                    auditCheckRequestTrigger = auditCheckRequestTrigger,
                                    onSearchChange = viewModel::updateCountSearchQuery,
                                    onQuickStatusSelect = viewModel::selectCountQuickStatusFilter,
                                    onApplyFilters = viewModel::applyStockCountFilters,
                                    onClearFilters = viewModel::clearStockCountFilters,
                                    onSavePhysicalCount = viewModel::savePhysicalCount,
                                    onUpdateVarianceReason = viewModel::updateItemVarianceReason,
                                    onVerifyRecount = viewModel::verifyAndApproveRecount,
                                    onBulkConfirmZero = viewModel::bulkConfirmPendingZero,
                                    onSaveBatch = { editingBatch, item, batchNo, rcvdDate, mfgDate, expDate, qty, uom, pkgSummary, notes, whId, whName, syncCount, done ->
                                        viewModel.saveBatch(
                                            editingBatch = editingBatch,
                                            item = item,
                                            batchNumber = batchNo,
                                            receivedDate = rcvdDate,
                                            manufactureDate = mfgDate,
                                            expiryDate = expDate,
                                            quantity = qty,
                                            uom = uom,
                                            packageSummary = pkgSummary,
                                            notes = notes,
                                            warehouseId = whId,
                                            warehouseName = whName,
                                            syncItemPhysicalCount = syncCount,
                                            onComplete = done,
                                        )
                                    },
                                    onDeleteBatch = { batch, syncCount ->
                                        viewModel.deleteBatch(batch = batch, syncItemPhysicalCount = syncCount)
                                    },
                                    isRefreshing = isRefreshing,
                                    onRefresh = viewModel::refreshActiveWorkspace,
                                    onLoadMore = viewModel::loadMoreStockCountItems,
                                )

                                AppDestination.ITEM_SETUP -> WarehouseAbcSetupScreen(
                                    uiState = inventoryState,
                                    isMutating = isMutating,
                                    onAssignWarehouseToItems = viewModel::assignWarehouseToItems,
                                    onAssignAbcClassToItems = viewModel::assignAbcClassToItems,
                                    onAssignMinOrderQtyToItems = viewModel::assignMinOrderQtyToItems,
                                    onWarehouseFilterChange = viewModel::ensureWarehouseFilterItemsLoaded,
                                    onLoadMore = viewModel::loadMoreInventoryItems,
                                )

                                AppDestination.TEAM_CHAT -> TeamChatScreen(
                                    uiState = teamChatState,
                                    isMutating = isMutating,
                                    isOnline = isOnline,
                                    isSharingScan = isSharingScan,
                                    onShareScanToChat = viewModel::shareScanPagesToTeamChat,
                                    onLoadScanPage = viewModel::loadChatScanPageFile,
                                    onSendMessage = viewModel::sendTeamMessage,
                                    onDeleteMessage = viewModel::deleteTeamMessage,
                                    onTaggedItemClick = { itemId ->
                                        if (!isDestAllowed(AppDestination.INVENTORY)) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Inventory Master is restricted by Admin")
                                            }
                                        } else if (availableItems.any { it.id == itemId }) {
                                            inspectingItemId = itemId
                                        } else {
                                            scope.launch {
                                                val resolved = viewModel.resolveItemForDeepLink(itemId)
                                                if (resolved != null) {
                                                    inspectingItemId = resolved.id
                                                } else {
                                                    snackbarHostState.showSnackbar("Tagged item is not currently in this workspace")
                                                }
                                            }
                                        }
                                    },
                                    onShowMessage = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                )

                                AppDestination.COUNT_HISTORY -> CountHistoryScreen(
                                    uiState = countHistoryState,
                                    onSearchChange = viewModel::updateHistorySearchQuery,
                                    onVarianceFilterSelect = viewModel::selectHistoryVarianceFilter,
                                    onApplyAdvancedFilters = viewModel::applyHistoryAdvancedFilters,
                                    onClearAllFilters = viewModel::clearHistoryFilters,
                                    onExportHistoryCsv = { triggerExportHistoryCsv(true) },
                                    isRefreshing = isRefreshing,
                                    onRefresh = viewModel::refreshActiveWorkspace,
                                    onLoadMore = viewModel::loadMoreHistory,
                                )

                                AppDestination.WAREHOUSES -> WarehousesScreen(
                                    uiState = warehousesState,
                                    isSaving = isMutating,
                                    onSaveWarehouse = viewModel::saveWarehouse,
                                    onDeleteWarehouse = viewModel::deleteWarehouse,
                                    onViewWarehouseInventory = { warehouse ->
                                        if (isDestAllowed(AppDestination.INVENTORY)) {
                                            viewModel.openInventoryWithWarehouse(warehouse.id)
                                            currentDestination = AppDestination.INVENTORY
                                        } else {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Inventory Master is restricted by Admin")
                                            }
                                        }
                                    },
                                    showAddDialogExternal = showAddWarehouseExternal,
                                    onDismissAddDialogExternal = { showAddWarehouseExternal = false },
                                    onRefresh = viewModel::refreshActiveWorkspace,
                                    onLoadMore = viewModel::loadMoreWorkspaceItems,
                                )

                                AppDestination.BATCHES -> BatchesScreen(
                                    uiState = batchesState,
                                    warehouses = availableWarehouses,
                                    isSaving = isMutating,
                                    onSearchChange = viewModel::updateBatchSearchQuery,
                                    onFilterSelect = viewModel::selectBatchFilter,
                                    onSaveBatch = { editingBatch, item, batchNo, rcvdDate, mfgDate, expDate, qty, uom, pkgSummary, notes, whId, whName, done ->
                                        viewModel.saveBatch(
                                            editingBatch = editingBatch,
                                            item = item,
                                            batchNumber = batchNo,
                                            receivedDate = rcvdDate,
                                            manufactureDate = mfgDate,
                                            expiryDate = expDate,
                                            quantity = qty,
                                            uom = uom,
                                            packageSummary = pkgSummary,
                                            notes = notes,
                                            warehouseId = whId,
                                            warehouseName = whName,
                                            syncItemPhysicalCount = false,
                                            onComplete = done,
                                        )
                                    },
                                    onDeleteBatch = { batch ->
                                        viewModel.deleteBatch(batch = batch, syncItemPhysicalCount = false)
                                    },
                                    showAddDialogExternal = showAddBatchExternal,
                                    onDismissAddDialogExternal = { showAddBatchExternal = false },
                                    isRefreshing = isRefreshing,
                                    onRefresh = viewModel::refreshActiveWorkspace,
                                    onLoadMore = viewModel::loadMoreBatches,
                                    onResolveItemById = viewModel::resolveItemForDeepLink,
                                )

                                AppDestination.ACTIVITY -> ActivityFeedScreen(
                                    uiState = activityState,
                                    isRefreshing = isRefreshing,
                                    onRefresh = viewModel::refreshActiveWorkspace,
                                    onLoadMore = viewModel::loadMoreActivity,
                                )

                                AppDestination.TEAM -> TeamWorkspaceScreen(
                                    activeWorkspace = activeWorkspace,
                                    workspaces = workspaces,
                                    currentUserId = currentUserId,
                                    userDisplayName = displayName,
                                    userEmail = email,
                                    isOnline = isOnline,
                                    isMutating = isMutating,
                                    onSwitchWorkspace = { ws ->
                                        inspectingItemId = null
                                        pendingCountItemId = null
                                        viewModel.switchWorkspace(ws)
                                    },
                                    onCreateWorkspace = viewModel::createTeamWorkspace,
                                    onJoinWorkspace = viewModel::joinTeamWorkspace,
                                    onRenameWorkspace = viewModel::renameActiveWorkspace,
                                    onToggleMemberBlocked = viewModel::toggleMemberBlocked,
                                    onSetAllMembersBlocked = viewModel::setAllTeamMembersBlocked,
                                    onRemoveMember = viewModel::removeWorkspaceMember,
                                    onUpdateTeamAllowedModules = viewModel::updateTeamAllowedModules,
                                    onLeaveWorkspace = viewModel::leaveActiveWorkspace,
                                    onCodeCopied = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                    onSignOut = attemptSignOut,
                                )

                                AppDestination.SETTINGS -> SettingsScreen(
                                    activeWorkspace = activeWorkspace,
                                    warehouseCount = availableWarehouses.size,
                                    batchCount = availableBatchesCount,
                                    totalSkus = availableItems.size,
                                    countedSkus = countSummary?.countedSkus ?: 0,
                                    varianceSkus = (countSummary?.shortageSkus ?: 0) + (countSummary?.overageSkus ?: 0),
                                    totalAudits = totalAuditsCount,
                                    warehouses = availableWarehouses,
                                    categories = inventoryModel?.categories.orEmpty(),
                                    allItems = availableItems,
                                    batchesByItemId = countSummary?.batchesByItemId
                                        ?: inventoryModel?.batchesByItemId.orEmpty(),
                                    countSessions = countSummary?.countSessions.orEmpty(),
                                    sessionCountedSkus = countSummary?.sessionCountedSkus ?: (countSummary?.countedSkus ?: 0),
                                    sessionTotalSkus = countSummary?.sessionTotalSkus ?: availableItems.size,
                                    userDisplayName = displayName,
                                    userEmail = email,
                                    isOnline = isOnline,
                                    isWorkspaceOwner = isWorkspaceOwner,
                                    isSupervisorOrOwner = isSupervisorOrOwner,
                                    canOpenCountHistory = isDestAllowed(AppDestination.COUNT_HISTORY),
                                    canOpenWarehouses = isDestAllowed(AppDestination.WAREHOUSES),
                                    canOpenBatches = isDestAllowed(AppDestination.BATCHES),
                                    isMutating = isMutating,
                                    onToggleBlindCountMode = viewModel::toggleBlindCountMode,
                                    onUpdateVarianceTolerance = { tol ->
                                        viewModel.updateVarianceTolerancePct(tol)
                                    },
                                    onToggleMemberSupervisorRole = viewModel::toggleMemberSupervisorRole,
                                    onBulkConfirmZero = viewModel::bulkConfirmPendingZero,
                                    onStartNewSession = viewModel::startNewCountSession,
                                    onToggleSessionLock = viewModel::toggleCountSessionLock,
                                    displayDensity = displayDensity,
                                    onDisplayDensityChange = { selected ->
                                        displayDensity = selected
                                        DisplayDensityPreferences.save(context, selected)
                                    },
                                    highContrastMode = highContrastMode,
                                    onHighContrastModeChange = { enabled ->
                                        highContrastMode = enabled
                                        HighContrastPreferences.save(context, enabled)
                                    },
                                    onExportPhysicalCountCsv = triggerExportCsv,
                                    onExportCountHistoryCsv = { triggerExportHistoryCsv(false) },
                                    onGenerateAuditPdf = triggerGenerateAuditPdf,
                                    onOpenWarehouseAbcSetup = { currentDestination = AppDestination.ITEM_SETUP },
                                    onOpenCountHistory = { currentDestination = AppDestination.COUNT_HISTORY },
                                    onOpenWarehouses = { currentDestination = AppDestination.WAREHOUSES },
                                    onOpenBatches = { currentDestination = AppDestination.BATCHES },
                                    onOpenTeamWorkspaces = { currentDestination = AppDestination.TEAM },
                                    onOpenUserGuide = { currentDestination = AppDestination.USER_GUIDE },
                                    auditReport = countSummary?.auditReadinessReport,
                                    onOpenPendingStockCount = {
                                        viewModel.clearStockCountFilters()
                                        viewModel.selectCountQuickStatusFilter(QuickCountStatusFilter.PENDING)
                                        currentDestination = AppDestination.STOCK_COUNT
                                    },
                                    onOpenCountItem = { targetId ->
                                        if (availableItems.any { it.id == targetId }) {
                                            pendingCountItemId = targetId
                                            currentDestination = AppDestination.STOCK_COUNT
                                        } else {
                                            scope.launch {
                                                val resolved = viewModel.resolveItemForDeepLink(targetId)
                                                if (resolved != null) {
                                                    pendingCountItemId = resolved.id
                                                    currentDestination = AppDestination.STOCK_COUNT
                                                } else {
                                                    snackbarHostState.showSnackbar("SKU is not currently in this workspace")
                                                }
                                            }
                                        }
                                    },
                                    onShowMessage = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                    isRefreshing = isRefreshing,
                                    lastSyncWallTimeMs = lastSyncWallTimeMs,
                                    lastDeltaSummary = lastDeltaSummary,
                                    onSyncDeltaNow = viewModel::refreshActiveWorkspace,
                                    onForceFullResync = viewModel::forceFullResync,
                                    onSignOut = attemptSignOut,
                                )

                                AppDestination.USER_GUIDE -> UserGuideScreen(
                                    onOpenStockCount = { currentDestination = AppDestination.STOCK_COUNT },
                                    onOpenTeamChat = { currentDestination = AppDestination.TEAM_CHAT },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showContextHelpDialog) {
            ContextualHelpDialog(
                destination = currentDestination,
                onDismiss = { showContextHelpDialog = false },
                onOpenFullGuide = { currentDestination = AppDestination.USER_GUIDE },
            )
        }

        if (showSignOutPendingWarning) {
            AlertDialog(
                onDismissRequest = { showSignOutPendingWarning = false },
                shape = ErpTokens.DialogShape,
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        "Unsynced Counts Waiting to Upload",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Text(
                        "You have offline stock counts or edits saved locally on this phone that haven't finished uploading to the cloud yet. Signing out now could discard pending local changes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                confirmButton = {
                    ErpDangerButton(
                        onClick = {
                            showSignOutPendingWarning = false
                            signOut(credentialManager = credentialManager, scope = scope)
                        },
                        modifier = Modifier.testTag("confirm_signout_pending_button"),
                    ) {
                        Text("Sign Out Anyway")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showSignOutPendingWarning = false },
                        shape = ErpTokens.ButtonShape,
                        modifier = Modifier.testTag("stay_and_sync_button"),
                    ) {
                        Text("Stay & Sync")
                    }
                },
                modifier = Modifier.testTag("pending_writes_signout_dialog"),
            )
        }

        if (permanentSidebar) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.width(280.dp),
                    ) {
                        sidebarBody {}
                    }
                },
            ) {
                mainScaffold()
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.width(296.dp),
                    ) {
                        sidebarBody { scope.launch { drawerState.close() } }
                    }
                },
            ) {
                mainScaffold()
            }
        }
                }
            }
        }
    }
}

@Composable
private fun BlockedWorkspaceAccessScreen(
    workspace: Workspace,
    workspaces: List<Workspace>,
    isMutating: Boolean,
    onSwitchWorkspace: (Workspace) -> Unit,
    onLeaveWorkspace: () -> Unit,
    onSignOut: () -> Unit,
) {
    val semantic = LocalErpSemanticColors.current
    val otherWorkspaces = remember(workspaces, workspace.id) {
        workspaces.filter { it.id != workspace.id }
    }
    var showSwitchMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ErpCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("blocked_member_screen"),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = semantic.overageBg,
                    shape = ErpTokens.CardShape,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = "Access blocked by Admin",
                        tint = semantic.overageFg,
                        modifier = Modifier
                            .padding(14.dp)
                            .size(32.dp),
                    )
                }
                Text(
                    text = "Mobile Access Blocked by Admin",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "The Admin for \"${workspace.name}\" has temporarily paused mobile access for your account. Contact your warehouse supervisor to restore access, or switch/leave this workspace.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (otherWorkspaces.isNotEmpty()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ErpPrimaryButton(
                            onClick = { showSwitchMenu = true },
                            enabled = !isMutating,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("blocked_switch_workspace_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(ErpTokens.IconInline),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Switch Workspace (${otherWorkspaces.size})")
                        }
                        DropdownMenu(
                            expanded = showSwitchMenu,
                            onDismissRequest = { showSwitchMenu = false },
                        ) {
                            otherWorkspaces.forEach { ws ->
                                DropdownMenuItem(
                                    text = { Text("${ws.name} (${ws.joinCode})") },
                                    onClick = {
                                        showSwitchMenu = false
                                        onSwitchWorkspace(ws)
                                    },
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ErpSecondaryButton(
                        onClick = onLeaveWorkspace,
                        enabled = !isMutating,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("blocked_leave_workspace_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                            contentDescription = null,
                            modifier = Modifier.size(ErpTokens.IconInline),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Leave", maxLines = 1)
                    }
                    ErpSecondaryButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("blocked_signout_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(ErpTokens.IconInline),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sign Out", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkhorSidebarContent(
    activeWorkspace: Workspace?,
    currentDestination: AppDestination,
    isBlockedMember: Boolean,
    isSupervisorOrOwner: Boolean,
    allowedDestinations: Set<AppDestination>,
    skuCount: Int,
    countedSkus: Int,
    totalAudits: Int,
    teamChatCount: Int,
    warehouseCount: Int,
    batchCount: Int,
    userDisplayName: String,
    userEmail: String,
    onSelectDestination: (AppDestination) -> Unit,
    onSignOut: () -> Unit,
) {
    val drawerItemColors = NavigationDrawerItemDefaults.colors(
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        selectedBadgeColor = MaterialTheme.colorScheme.primary,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurface,
        unselectedBadgeColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Brand Header
        ErpCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.markhor_logo),
                    contentDescription = "Markhor ERP",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(ErpTokens.ButtonShape),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Markhor ERP",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = activeWorkspace?.let { "${it.name} · ${it.joinCode}" } ?: "Audit Suite",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (isBlockedMember) {
            SidebarSectionLabel("ACCESS STATUS")
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = ErpTokens.ButtonShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "Mobile access paused by Admin for this workspace.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        } else {
            if (AppDestination.DASHBOARD in allowedDestinations) {
                SidebarSectionLabel("OVERVIEW")
                NavigationDrawerItem(
                    selected = currentDestination == AppDestination.DASHBOARD,
                    onClick = { onSelectDestination(AppDestination.DASHBOARD) },
                    colors = drawerItemColors,
                    shape = ErpTokens.ButtonShape,
                    icon = { Icon(Icons.Rounded.Dashboard, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                    label = { Text("Dashboard") },
                    modifier = Modifier.testTag("sidebar_dashboard"),
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            val hasAuditItems = listOf(
                AppDestination.INVENTORY,
                AppDestination.STOCK_COUNT,
                AppDestination.ITEM_SETUP,
                AppDestination.COUNT_HISTORY,
                AppDestination.BATCHES,
                AppDestination.WAREHOUSES,
            ).any { it in allowedDestinations }

            if (hasAuditItems) {
                SidebarSectionLabel("INVENTORY & COUNT AUDIT")

                if (AppDestination.INVENTORY in allowedDestinations) {
                    NavigationDrawerItem(
                        selected = currentDestination == AppDestination.INVENTORY,
                        onClick = { onSelectDestination(AppDestination.INVENTORY) },
                        colors = drawerItemColors,
                        shape = ErpTokens.ButtonShape,
                        icon = { Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                        label = { Text("Inventory Master") },
                        badge = { Text(skuCount.toString()) },
                        modifier = Modifier.testTag("sidebar_inventory"),
                    )
                }
                if (AppDestination.STOCK_COUNT in allowedDestinations) {
                    NavigationDrawerItem(
                        selected = currentDestination == AppDestination.STOCK_COUNT,
                        onClick = { onSelectDestination(AppDestination.STOCK_COUNT) },
                        colors = drawerItemColors,
                        shape = ErpTokens.ButtonShape,
                        icon = { Icon(Icons.AutoMirrored.Rounded.FactCheck, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                        label = { Text("Physical Stock Count") },
                        badge = { Text("$countedSkus/$skuCount") },
                        modifier = Modifier.testTag("sidebar_stock_count"),
                    )
                }
                if (AppDestination.ITEM_SETUP in allowedDestinations) {
                    NavigationDrawerItem(
                        selected = currentDestination == AppDestination.ITEM_SETUP,
                        onClick = { onSelectDestination(AppDestination.ITEM_SETUP) },
                        colors = drawerItemColors,
                        shape = ErpTokens.ButtonShape,
                        icon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                        label = { Text("Warehouse & ABC Setup") },
                        modifier = Modifier.testTag("sidebar_item_setup"),
                    )
                }
                if (AppDestination.COUNT_HISTORY in allowedDestinations) {
                    NavigationDrawerItem(
                        selected = currentDestination == AppDestination.COUNT_HISTORY,
                        onClick = { onSelectDestination(AppDestination.COUNT_HISTORY) },
                        colors = drawerItemColors,
                        shape = ErpTokens.ButtonShape,
                        icon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                        label = { Text("Count History") },
                        badge = { Text(totalAudits.toString()) },
                        modifier = Modifier.testTag("sidebar_count_history"),
                    )
                }
                if (AppDestination.BATCHES in allowedDestinations) {
                    NavigationDrawerItem(
                        selected = currentDestination == AppDestination.BATCHES,
                        onClick = { onSelectDestination(AppDestination.BATCHES) },
                        colors = drawerItemColors,
                        shape = ErpTokens.ButtonShape,
                        icon = { Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                        label = { Text("Batches & Expiry") },
                        badge = { Text(batchCount.toString()) },
                        modifier = Modifier.testTag("sidebar_batches"),
                    )
                }
                if (AppDestination.WAREHOUSES in allowedDestinations) {
                    NavigationDrawerItem(
                        selected = currentDestination == AppDestination.WAREHOUSES,
                        onClick = { onSelectDestination(AppDestination.WAREHOUSES) },
                        colors = drawerItemColors,
                        shape = ErpTokens.ButtonShape,
                        icon = { Icon(Icons.Rounded.Warehouse, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                        label = { Text("Warehouses (Depot)") },
                        badge = { Text(warehouseCount.toString()) },
                        modifier = Modifier.testTag("sidebar_warehouses"),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }

            SidebarSectionLabel("WORKSPACE & REPORTS")

            if (AppDestination.TEAM_CHAT in allowedDestinations) {
                NavigationDrawerItem(
                    selected = currentDestination == AppDestination.TEAM_CHAT,
                    onClick = { onSelectDestination(AppDestination.TEAM_CHAT) },
                    colors = drawerItemColors,
                    shape = ErpTokens.ButtonShape,
                    icon = { Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                    label = { Text("Team Chat") },
                    badge = if (teamChatCount > 0) {
                        { Text(teamChatCount.toString()) }
                    } else {
                        null
                    },
                    modifier = Modifier.testTag("sidebar_team_chat"),
                )
            }
            if (AppDestination.ACTIVITY in allowedDestinations) {
                NavigationDrawerItem(
                    selected = currentDestination == AppDestination.ACTIVITY,
                    onClick = { onSelectDestination(AppDestination.ACTIVITY) },
                    colors = drawerItemColors,
                    shape = ErpTokens.ButtonShape,
                    icon = { Icon(Icons.Rounded.Timeline, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                    label = { Text("Activity Feed") },
                    modifier = Modifier.testTag("sidebar_activity"),
                )
            }
            if (AppDestination.TEAM in allowedDestinations) {
                NavigationDrawerItem(
                    selected = currentDestination == AppDestination.TEAM,
                    onClick = { onSelectDestination(AppDestination.TEAM) },
                    colors = drawerItemColors,
                    shape = ErpTokens.ButtonShape,
                    icon = { Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                    label = { Text("Team & Workspaces") },
                    modifier = Modifier.testTag("sidebar_team"),
                )
            }
            if (AppDestination.SETTINGS in allowedDestinations) {
                NavigationDrawerItem(
                    selected = currentDestination == AppDestination.SETTINGS,
                    onClick = { onSelectDestination(AppDestination.SETTINGS) },
                    colors = drawerItemColors,
                    shape = ErpTokens.ButtonShape,
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                    label = { Text(if (isSupervisorOrOwner) "Settings & Reports" else "Settings & Density") },
                    modifier = Modifier.testTag("sidebar_settings"),
                )
            }
            if (AppDestination.USER_GUIDE in allowedDestinations) {
                NavigationDrawerItem(
                    selected = currentDestination == AppDestination.USER_GUIDE,
                    onClick = { onSelectDestination(AppDestination.USER_GUIDE) },
                    colors = drawerItemColors,
                    shape = ErpTokens.ButtonShape,
                    icon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(ErpTokens.IconStandard)) },
                    label = { Text("User Guide / How to Use") },
                    modifier = Modifier.testTag("sidebar_user_guide"),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(8.dp))

        ErpCard(
            containerColor = MaterialTheme.colorScheme.background,
            elevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column {
                    Text(
                        text = userDisplayName.ifBlank { "Signed-In Member" },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (userEmail.isNotBlank()) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ErpSecondaryButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(ErpTokens.IconInline),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sign Out")
                }
            }
        }
    }
}

@Composable
private fun SidebarSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

private fun tabToDestination(tab: HomeTab): AppDestination = when (tab) {
    HomeTab.DASHBOARD -> AppDestination.DASHBOARD
    HomeTab.INVENTORY -> AppDestination.INVENTORY
    HomeTab.STOCK_COUNT -> AppDestination.STOCK_COUNT
    HomeTab.TEAM_CHAT -> AppDestination.TEAM_CHAT
    HomeTab.COUNT_HISTORY -> AppDestination.COUNT_HISTORY
}

private fun tabIcon(tab: HomeTab, selected: Boolean) = when (tab) {
    HomeTab.DASHBOARD -> if (selected) Icons.Rounded.Dashboard else Icons.Outlined.Dashboard
    HomeTab.INVENTORY -> if (selected) Icons.Rounded.Inventory2 else Icons.Outlined.Inventory2
    HomeTab.STOCK_COUNT -> if (selected) Icons.AutoMirrored.Rounded.FactCheck else Icons.AutoMirrored.Outlined.FactCheck
    HomeTab.TEAM_CHAT -> if (selected) Icons.Rounded.Forum else Icons.Outlined.Forum
    HomeTab.COUNT_HISTORY -> if (selected) Icons.Rounded.History else Icons.Outlined.History
}
