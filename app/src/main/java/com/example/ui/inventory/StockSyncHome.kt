package com.example.ui.inventory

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
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.data.model.Workspace
import com.example.data.repository.InventoryRepository
import com.example.ui.auth.signOut
import com.example.ui.theme.CompactStockSyncTypography
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.DisplayDensityPreferences
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.StockSyncTypography
import com.example.util.NetworkMonitor
import com.example.util.PhysicalCountCsvExporter
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockSyncHome(
    currentUserId: String,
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
                )
            }
        },
    )

    val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val inventoryState by viewModel.inventoryState.collectAsStateWithLifecycle()
    val stockCountState by viewModel.stockCountState.collectAsStateWithLifecycle()
    val countHistoryState by viewModel.countHistoryState.collectAsStateWithLifecycle()
    val teamChatState by viewModel.teamChatState.collectAsStateWithLifecycle()
    val warehousesState by viewModel.warehousesState.collectAsStateWithLifecycle()
    val batchesState by viewModel.batchesState.collectAsStateWithLifecycle()
    val activityState by viewModel.activityState.collectAsStateWithLifecycle()
    val activeWorkspace by viewModel.activeWorkspace.collectAsStateWithLifecycle()
    val workspaces by viewModel.workspaces.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
    val globalSyncStatus by viewModel.globalSyncStatus.collectAsStateWithLifecycle()
    val hasPendingWrites by viewModel.hasPendingWrites.collectAsStateWithLifecycle()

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

    var currentDestination by remember { mutableStateOf(AppDestination.DASHBOARD) }
    var inspectingItemId by remember { mutableStateOf<String?>(null) }
    var pendingCountItemId by remember { mutableStateOf<String?>(null) }
    var showAddWarehouseExternal by remember { mutableStateOf(false) }
    var showAddBatchExternal by remember { mutableStateOf(false) }
    var showWorkspaceDropdown by remember { mutableStateOf(false) }
    var showContextHelpDialog by remember { mutableStateOf(false) }
    var showSignOutPendingWarning by remember { mutableStateOf(false) }
    var displayDensity by remember(context) { mutableStateOf(DisplayDensityPreferences.load(context)) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val attemptSignOut: () -> Unit = {
        if (hasPendingWrites) {
            showSignOutPendingWarning = true
        } else {
            signOut(credentialManager = credentialManager, scope = scope)
        }
    }

    LaunchedEffect(currentDestination, inspectingItemId) {
        viewModel.setLazyListenersActive(
            historyActive = inspectingItemId != null ||
                currentDestination == AppDestination.COUNT_HISTORY ||
                currentDestination == AppDestination.SETTINGS,
            chatActive = currentDestination == AppDestination.TEAM_CHAT,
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

    val sidebarBody: @Composable (closeDrawer: () -> Unit) -> Unit = { closeDrawer ->
        MarkhorSidebarContent(
            activeWorkspace = activeWorkspace,
            currentDestination = currentDestination,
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

        CompositionLocalProvider(
            LocalDisplayDensity provides effectiveDensity,
            LocalDensity provides clampedDensity,
        ) {
            MaterialTheme(
                colorScheme = MaterialTheme.colorScheme,
                shapes = MaterialTheme.shapes,
                typography = activeTypography,
            ) {
                if (inspectedItem != null) {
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
                    if (currentDestination != AppDestination.DASHBOARD) {
                        BackHandler {
                            currentDestination = AppDestination.DASHBOARD
                        }
                    }

                    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

                    if (!permanentSidebar && drawerState.isOpen) {
                        BackHandler {
                            scope.launch { drawerState.close() }
                        }
                    }

                    val mainScaffold: @Composable () -> Unit = {
                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                            topBar = {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.background,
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
                                                )
                                            }
                                        }
                                    },
                                    title = {
                                        Surface(
                                            onClick = { if (workspaces.size > 1) showWorkspaceDropdown = true },
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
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
                                            .size(24.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                    )
                                    Column(modifier = Modifier.weight(1f, fill = false)) {
                                        Text(
                                            text = activeWorkspace?.name ?: "Markhor ERP",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = currentDestination.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (workspaces.size > 1) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Switch workspace",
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
                            if (currentDestination in setOf(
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
                                    )
                                }
                            }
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
                                )
                            }
                        },
                    )
                },
                floatingActionButton = {
                    if (activeWorkspace != null) {
                        when (currentDestination) {
                            AppDestination.WAREHOUSES -> ExtendedFloatingActionButton(
                                onClick = { showAddWarehouseExternal = true },
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                                icon = {
                                    Icon(Icons.Rounded.Add, contentDescription = "Add warehouse")
                                },
                                text = { Text("Add Warehouse") },
                                modifier = Modifier.testTag("add_warehouse_fab"),
                            )

                            AppDestination.BATCHES -> if (availableItems.isNotEmpty()) {
                                ExtendedFloatingActionButton(
                                    onClick = { showAddBatchExternal = true },
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                    icon = {
                                        Icon(Icons.Rounded.Add, contentDescription = "Add batch lot")
                                    },
                                    text = { Text("Add Batch") },
                                    modifier = Modifier.testTag("add_batch_fab"),
                                )
                            }

                            else -> Unit
                        }
                    }
                },
                bottomBar = {
                    if (!permanentSidebar && !isImeVisible) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            HomeTab.entries.forEach { tab ->
                                val selected = when (tab) {
                                    HomeTab.DASHBOARD -> currentDestination == AppDestination.DASHBOARD
                                    HomeTab.INVENTORY -> currentDestination == AppDestination.INVENTORY
                                    HomeTab.STOCK_COUNT -> currentDestination == AppDestination.STOCK_COUNT
                                    HomeTab.TEAM_CHAT -> currentDestination == AppDestination.TEAM_CHAT
                                    HomeTab.COUNT_HISTORY -> currentDestination == AppDestination.COUNT_HISTORY
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        currentDestination = when (tab) {
                                            HomeTab.DASHBOARD -> AppDestination.DASHBOARD
                                            HomeTab.INVENTORY -> AppDestination.INVENTORY
                                            HomeTab.STOCK_COUNT -> AppDestination.STOCK_COUNT
                                            HomeTab.TEAM_CHAT -> AppDestination.TEAM_CHAT
                                            HomeTab.COUNT_HISTORY -> AppDestination.COUNT_HISTORY
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = tabIcon(tab, selected),
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                )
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
                                onOpenBatches = { currentDestination = AppDestination.BATCHES },
                                onOpenBatchesWithFilter = { batchFilter ->
                                    viewModel.updateBatchSearchQuery("")
                                    viewModel.selectBatchFilter(batchFilter)
                                    currentDestination = AppDestination.BATCHES
                                },
                                onExportCsv = triggerExportCsv,
                            )

                        AppDestination.INVENTORY -> InventoryListScreen(
                            uiState = inventoryState,
                            onSearchChange = viewModel::updateSearchQuery,
                            onQuickStatusSelect = viewModel::selectQuickStatusFilter,
                            onApplyFilters = viewModel::applyInventoryFilters,
                            onClearFilters = viewModel::clearInventoryFilters,
                            onInspectItem = { item -> inspectingItemId = item.id },
                        )

                        AppDestination.STOCK_COUNT -> StockCountScreen(
                            uiState = stockCountState,
                            isMutating = isMutating,
                            preselectedItemId = pendingCountItemId,
                            onPreselectedItemConsumed = { pendingCountItemId = null },
                            onSearchChange = viewModel::updateCountSearchQuery,
                            onQuickStatusSelect = viewModel::selectCountQuickStatusFilter,
                            onApplyFilters = viewModel::applyStockCountFilters,
                            onClearFilters = viewModel::clearStockCountFilters,
                            onSavePhysicalCount = viewModel::savePhysicalCount,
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
                        )

                        AppDestination.ITEM_SETUP -> WarehouseAbcSetupScreen(
                            uiState = inventoryState,
                            isMutating = isMutating,
                            onAssignWarehouseToItems = viewModel::assignWarehouseToItems,
                            onAssignAbcClassToItems = viewModel::assignAbcClassToItems,
                        )

                        AppDestination.TEAM_CHAT -> TeamChatScreen(
                            uiState = teamChatState,
                            isMutating = isMutating,
                            onSendMessage = viewModel::sendTeamMessage,
                            onTaggedItemClick = { itemId ->
                                if (availableItems.any { it.id == itemId }) {
                                    inspectingItemId = itemId
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Tagged item is not currently in this workspace")
                                    }
                                }
                            },
                        )

                        AppDestination.COUNT_HISTORY -> CountHistoryScreen(
                            uiState = countHistoryState,
                            onSearchChange = viewModel::updateHistorySearchQuery,
                            onVarianceFilterSelect = viewModel::selectHistoryVarianceFilter,
                            onApplyAdvancedFilters = viewModel::applyHistoryAdvancedFilters,
                            onClearAllFilters = viewModel::clearHistoryFilters,
                            onExportHistoryCsv = { triggerExportHistoryCsv(true) },
                        )

                        AppDestination.WAREHOUSES -> WarehousesScreen(
                            uiState = warehousesState,
                            isSaving = isMutating,
                            onSaveWarehouse = viewModel::saveWarehouse,
                            onDeleteWarehouse = viewModel::deleteWarehouse,
                            onViewWarehouseInventory = { warehouse ->
                                viewModel.selectWarehouseFilter(warehouse.id)
                                currentDestination = AppDestination.INVENTORY
                            },
                            showAddDialogExternal = showAddWarehouseExternal,
                            onDismissAddDialogExternal = { showAddWarehouseExternal = false },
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
                        )

                        AppDestination.ACTIVITY -> ActivityFeedScreen(uiState = activityState)

                        AppDestination.TEAM -> TeamWorkspaceScreen(
                            activeWorkspace = activeWorkspace,
                            workspaces = workspaces,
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
                            countSessions = countSummary?.countSessions.orEmpty(),
                            sessionCountedSkus = countSummary?.sessionCountedSkus ?: (countSummary?.countedSkus ?: 0),
                            sessionTotalSkus = countSummary?.sessionTotalSkus ?: availableItems.size,
                            userDisplayName = displayName,
                            userEmail = email,
                            isOnline = isOnline,
                            isWorkspaceOwner = activeWorkspace?.ownerId == currentUserId,
                            isMutating = isMutating,
                            onToggleBlindCountMode = viewModel::toggleBlindCountMode,
                            onStartNewSession = viewModel::startNewCountSession,
                            onToggleSessionLock = viewModel::toggleCountSessionLock,
                            displayDensity = displayDensity,
                            onDisplayDensityChange = { selected ->
                                displayDensity = selected
                                DisplayDensityPreferences.save(context, selected)
                            },
                            onExportPhysicalCountCsv = triggerExportCsv,
                            onExportCountHistoryCsv = { triggerExportHistoryCsv(false) },
                            onOpenWarehouseAbcSetup = { currentDestination = AppDestination.ITEM_SETUP },
                            onOpenCountHistory = { currentDestination = AppDestination.COUNT_HISTORY },
                            onOpenWarehouses = { currentDestination = AppDestination.WAREHOUSES },
                            onOpenBatches = { currentDestination = AppDestination.BATCHES },
                            onOpenTeamWorkspaces = { currentDestination = AppDestination.TEAM },
                            onOpenUserGuide = { currentDestination = AppDestination.USER_GUIDE },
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
                title = { Text("Unsynced Counts Waiting to Upload") },
                text = {
                    Text(
                        "You have offline stock counts or edits saved locally on this phone that haven't finished uploading to the cloud yet. Signing out now could discard pending local changes."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showSignOutPendingWarning = false
                            signOut(credentialManager = credentialManager, scope = scope)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                        modifier = Modifier.testTag("confirm_signout_pending_button"),
                    ) {
                        Text("Sign Out Anyway")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showSignOutPendingWarning = false },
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
private fun MarkhorSidebarContent(
    activeWorkspace: Workspace?,
    currentDestination: AppDestination,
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // Brand Header
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.markhor_logo),
                    contentDescription = "Markhor ERP",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Markhor ERP",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = activeWorkspace?.let { "${it.name} · ${it.joinCode}" } ?: "Audit Suite",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        SidebarSectionLabel("OVERVIEW")

        NavigationDrawerItem(
            selected = currentDestination == AppDestination.DASHBOARD,
            onClick = { onSelectDestination(AppDestination.DASHBOARD) },
            icon = { Icon(Icons.Rounded.Dashboard, contentDescription = null) },
            label = { Text("Dashboard") },
            modifier = Modifier.testTag("sidebar_dashboard"),
        )

        Spacer(modifier = Modifier.height(4.dp))
        SidebarSectionLabel("INVENTORY & COUNT AUDIT")

        NavigationDrawerItem(
            selected = currentDestination == AppDestination.INVENTORY,
            onClick = { onSelectDestination(AppDestination.INVENTORY) },
            icon = { Icon(Icons.Rounded.Inventory2, contentDescription = null) },
            label = { Text("Inventory Master") },
            badge = { Text(skuCount.toString()) },
            modifier = Modifier.testTag("sidebar_inventory"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.STOCK_COUNT,
            onClick = { onSelectDestination(AppDestination.STOCK_COUNT) },
            icon = { Icon(Icons.AutoMirrored.Rounded.FactCheck, contentDescription = null) },
            label = { Text("Physical Stock Count") },
            badge = { Text("$countedSkus/$skuCount") },
            modifier = Modifier.testTag("sidebar_stock_count"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.ITEM_SETUP,
            onClick = { onSelectDestination(AppDestination.ITEM_SETUP) },
            icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
            label = { Text("Warehouse & ABC Setup") },
            modifier = Modifier.testTag("sidebar_item_setup"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.COUNT_HISTORY,
            onClick = { onSelectDestination(AppDestination.COUNT_HISTORY) },
            icon = { Icon(Icons.Rounded.History, contentDescription = null) },
            label = { Text("Count History") },
            badge = { Text(totalAudits.toString()) },
            modifier = Modifier.testTag("sidebar_count_history"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.BATCHES,
            onClick = { onSelectDestination(AppDestination.BATCHES) },
            icon = { Icon(Icons.Rounded.Science, contentDescription = null) },
            label = { Text("Batches & Expiry") },
            badge = { Text(batchCount.toString()) },
            modifier = Modifier.testTag("sidebar_batches"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.WAREHOUSES,
            onClick = { onSelectDestination(AppDestination.WAREHOUSES) },
            icon = { Icon(Icons.Rounded.Warehouse, contentDescription = null) },
            label = { Text("Warehouses (Depot)") },
            badge = { Text(warehouseCount.toString()) },
            modifier = Modifier.testTag("sidebar_warehouses"),
        )

        Spacer(modifier = Modifier.height(4.dp))
        SidebarSectionLabel("WORKSPACE & REPORTS")

        NavigationDrawerItem(
            selected = currentDestination == AppDestination.TEAM_CHAT,
            onClick = { onSelectDestination(AppDestination.TEAM_CHAT) },
            icon = { Icon(Icons.Rounded.Forum, contentDescription = null) },
            label = { Text("Team Chat") },
            badge = if (teamChatCount > 0) {
                { Text(teamChatCount.toString()) }
            } else {
                null
            },
            modifier = Modifier.testTag("sidebar_team_chat"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.ACTIVITY,
            onClick = { onSelectDestination(AppDestination.ACTIVITY) },
            icon = { Icon(Icons.Rounded.Timeline, contentDescription = null) },
            label = { Text("Activity Feed") },
            modifier = Modifier.testTag("sidebar_activity"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.TEAM,
            onClick = { onSelectDestination(AppDestination.TEAM) },
            icon = { Icon(Icons.Rounded.Group, contentDescription = null) },
            label = { Text("Team & Workspaces") },
            modifier = Modifier.testTag("sidebar_team"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.SETTINGS,
            onClick = { onSelectDestination(AppDestination.SETTINGS) },
            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
            label = { Text("Settings & Reports") },
            modifier = Modifier.testTag("sidebar_settings"),
        )
        NavigationDrawerItem(
            selected = currentDestination == AppDestination.USER_GUIDE,
            onClick = { onSelectDestination(AppDestination.USER_GUIDE) },
            icon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null) },
            label = { Text("User Guide / How to Use") },
            modifier = Modifier.testTag("sidebar_user_guide"),
        )

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) {
            Text(
                text = userDisplayName.ifBlank { "Signed-In Member" },
                style = MaterialTheme.typography.titleSmall,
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
            TextButton(
                onClick = onSignOut,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Sign Out")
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

private fun tabIcon(tab: HomeTab, selected: Boolean) = when (tab) {
    HomeTab.DASHBOARD -> if (selected) Icons.Rounded.Dashboard else Icons.Outlined.Dashboard
    HomeTab.INVENTORY -> if (selected) Icons.Rounded.Inventory2 else Icons.Outlined.Inventory2
    HomeTab.STOCK_COUNT -> if (selected) Icons.AutoMirrored.Rounded.FactCheck else Icons.AutoMirrored.Outlined.FactCheck
    HomeTab.TEAM_CHAT -> if (selected) Icons.Rounded.Forum else Icons.Outlined.Forum
    HomeTab.COUNT_HISTORY -> if (selected) Icons.Rounded.History else Icons.Outlined.History
}
