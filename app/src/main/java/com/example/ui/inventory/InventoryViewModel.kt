package com.example.ui.inventory

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AbcPriorityClass
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.data.model.CountSession
import com.example.data.model.CountSessionStatus
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.MessageTagPriority
import com.example.data.model.StockActivity
import com.example.data.model.StockBatch
import com.example.data.model.SyncSnapshot
import com.example.data.model.TeamMessage
import com.example.data.model.UserProfile
import com.example.data.model.Warehouse
import com.example.data.model.Workspace
import com.example.data.repository.InventoryRepository
import com.example.util.DailyAuditTrendPoint
import com.example.util.DashboardAnalyticsUtils
import com.example.util.DashboardCategorySummary
import com.example.util.InventorySearchUtils.searchAndSort
import com.example.util.VarianceTornadoEntry
import com.example.util.NetworkMonitor
import com.example.util.PhysicalCountCsvExporter
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.naturalSkuComparator
import com.example.util.QuantityAndSortUtils.roundQty3
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class StockFilter(val label: String) {
    ALL("All"),
    IN_STOCK("In Stock"),
    OUT_OF_STOCK("Out of Stock"),
    UNCOUNTED("Uncounted"),
    VARIANCE("Variance"),
}

enum class QuickCountStatusFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    SHORT("Short"),
    EXTRA("Extra"),
    MATCHED("Matched"),
}

enum class CountHistoryVarianceFilter(val label: String) {
    ALL("All"),
    SHORT("Short (-)"),
    EXTRA("Extra (+)"),
    MATCH("Match (0)"),
}

enum class CountHistoryDateFilter(val label: String, val daysBack: Long?) {
    ALL("All Dates", null),
    TODAY("Today", 0L),
    LAST_7D("Last 7 Days", 7L),
    LAST_30D("Last 30 Days", 30L),
    CUSTOM("Custom Date", null),
}

/**
 * Bottom Navigation Bar destinations (5 primary tabs; Warehouses/Depot, Batches, Activity & Settings live in Sidebar / TopBar).
 */
enum class HomeTab(val label: String) {
    DASHBOARD("Dashboard"),
    INVENTORY("Inventory"),
    STOCK_COUNT("Count"),
    TEAM_CHAT("Chat"),
    COUNT_HISTORY("History"),
}

/**
 * All ERP screen destinations accessible via Bottom Bar and Sidebar.
 */
enum class AppDestination(val title: String) {
    DASHBOARD("Dashboard"),
    INVENTORY("Inventory Master"),
    STOCK_COUNT("Physical Stock Count"),
    ITEM_SETUP("Warehouse & ABC Setup"),
    TEAM_CHAT("Team Chat & SKU Notes"),
    COUNT_HISTORY("Count History"),
    WAREHOUSES("Warehouses (Depot)"),
    BATCHES("Batches & Expiry"),
    ACTIVITY("Activity Audit Log"),
    TEAM("Team & Workspaces"),
    SETTINGS("Settings & Reports"),
    USER_GUIDE("User Guide & Help"),
}

enum class BatchFilter(val label: String) {
    ALL("All Lots"),
    EXPIRING_SOON("Expiring ≤30d"),
    EXPIRED("Expired"),
    VALID("Valid"),
    NO_EXPIRY("No Expiry"),
}

data class DashboardWarehouseSummary(
    val warehouseId: String,
    val warehouseName: String,
    val skuCount: Int,
    val closingUnits: Double,
    val countedUnits: Double,
    val lotCount: Int,
)

data class DashboardUiModel(
    val totalSkus: Int = 0,
    val totalInStockUnits: Double = 0.0,
    val outOfStockCount: Int = 0,
    val countedSkus: Int = 0,
    val uncountedSkus: Int = 0,
    val matchedSkus: Int = 0,
    val shortageSkus: Int = 0,
    val overageSkus: Int = 0,
    val totalCountedUnits: Double = 0.0,
    val netCountVariance: Double = 0.0,
    val inventoryAccuracy: com.example.util.InventoryAccuracySummary = com.example.util.InventoryAccuracySummary(),
    val warehouseSummaries: List<DashboardWarehouseSummary> = emptyList(),
    val categorySummaries: List<DashboardCategorySummary> = emptyList(),
    val dailyAuditTrend: List<DailyAuditTrendPoint> = emptyList(),
    val topVarianceTornado: List<VarianceTornadoEntry> = emptyList(),
    val totalAuditsRecorded: Int = 0,
    val recentAudits: List<CountHistory> = emptyList(),
    val validBatchesCount: Int = 0,
    val expiredBatchesCount: Int = 0,
    val expiringSoonBatchesCount: Int = 0,
    val noExpiryBatchesCount: Int = 0,
    val urgentBatches: List<StockBatch> = emptyList(),
    val warehouseCount: Int = 0,
    val activeSessionId: String = "",
    val activeSessionTitle: String = "Continuous Stocktake",
    val activeSessionStatus: String = CountSessionStatus.ACTIVE.label,
    val isSessionLocked: Boolean = false,
    val activeSessionScopeLabel: String = "",
    val sessionCountedSkus: Int = countedSkus,
    val sessionTotalSkus: Int = totalSkus,
    val blindCountMode: Boolean = false,
    val isWorkspaceOwner: Boolean = false,
    val warehouses: List<Warehouse> = emptyList(),
    val categories: List<String> = emptyList(),
    val countSessions: List<CountSession> = emptyList(),
)

data class StockCountUiModel(
    val allItems: List<InventoryItem> = emptyList(),
    val filteredItems: List<InventoryItem> = emptyList(),
    val batchesByItemId: Map<String, List<StockBatch>> = emptyMap(),
    val warehouses: List<Warehouse> = emptyList(),
    val categories: List<String> = emptyList(),
    val subCategoriesByCategory: Map<String, List<String>> = emptyMap(),
    val subCategories: List<String> = emptyList(),
    val locations: List<String> = emptyList(),
    val searchQuery: String = "",
    val selectedWarehouseId: String? = null,
    val selectedCategory: String? = null,
    val selectedSubCategory: String? = null,
    val selectedLocation: String? = null,
    val selectedAbcClass: AbcPriorityClass? = null,
    val quickStatusFilter: QuickCountStatusFilter = QuickCountStatusFilter.ALL,
    val totalSkus: Int = 0,
    val countedSkus: Int = 0,
    val uncountedSkus: Int = 0,
    val matchedSkus: Int = 0,
    val shortageSkus: Int = 0,
    val overageSkus: Int = 0,
    val totalSystemUnits: Double = 0.0,
    val totalCountedUnits: Double = 0.0,
    val netVariance: Double = 0.0,
    val activeSessionId: String = "",
    val activeSessionTitle: String = "Continuous Stocktake",
    val activeSessionStatus: String = CountSessionStatus.ACTIVE.label,
    val isSessionLocked: Boolean = false,
    val activeSessionScopeLabel: String = "",
    val sessionCountedSkus: Int = countedSkus,
    val sessionTotalSkus: Int = totalSkus,
    val blindCountMode: Boolean = false,
    val isWorkspaceOwner: Boolean = false,
    val countSessions: List<CountSession> = emptyList(),
) {
    val activeAdvancedFilterCount: Int
        get() = listOfNotNull(
            selectedWarehouseId,
            selectedCategory,
            selectedSubCategory,
            selectedLocation,
            selectedAbcClass,
        ).size
}

data class CountHistoryUiModel(
    val allRecords: List<CountHistory> = emptyList(),
    val filteredRecords: List<CountHistory> = emptyList(),
    val historyByItemId: Map<String, List<CountHistory>> = emptyMap(),
    val items: List<InventoryItem> = emptyList(),
    val warehouses: List<Warehouse> = emptyList(),
    val warehouseNames: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val staffNames: List<String> = emptyList(),
    val searchQuery: String = "",
    val selectedVarianceFilter: CountHistoryVarianceFilter = CountHistoryVarianceFilter.ALL,
    val selectedDateFilter: CountHistoryDateFilter = CountHistoryDateFilter.ALL,
    val customDate: String = "",
    val selectedWarehouseName: String? = null,
    val selectedCategory: String? = null,
    val selectedStaffName: String? = null,
    val selectedItemId: String? = null,
    val totalAudits: Int = 0,
    val shortCount: Int = 0,
    val extraCount: Int = 0,
    val matchCount: Int = 0,
) {
    val activeAdvancedFilterCount: Int
        get() = listOfNotNull(
            selectedWarehouseName,
            selectedCategory,
            selectedStaffName,
            selectedItemId,
        ).size + if (selectedDateFilter != CountHistoryDateFilter.ALL) 1 else 0
}

data class TeamChatUiModel(
    val messages: List<TeamMessage> = emptyList(),
    val items: List<InventoryItem> = emptyList(),
    val currentUserId: String = "",
)

sealed interface SyncBannerStatus {
    data object Synced : SyncBannerStatus
    data class Syncing(val pendingCount: Int) : SyncBannerStatus
    data class OfflineQueued(val pendingCount: Int) : SyncBannerStatus
    data object OfflineCached : SyncBannerStatus
}

data class InventoryMetrics(
    val totalSkus: Int = 0,
    val totalInStockQty: Double = 0.0,
    val countedSkus: Int = 0,
    val varianceSkus: Int = 0,
    val outOfStockCount: Int = 0,
    val pendingSyncCount: Int = 0,
)

data class InventoryUiModel(
    val items: List<InventoryItem> = emptyList(),
    val filteredItems: List<InventoryItem> = emptyList(),
    val warehouses: List<Warehouse> = emptyList(),
    val batchesByItemId: Map<String, List<StockBatch>> = emptyMap(),
    val historyByItemId: Map<String, List<CountHistory>> = emptyMap(),
    val categories: List<String> = emptyList(),
    val subCategoriesByCategory: Map<String, List<String>> = emptyMap(),
    val subCategories: List<String> = emptyList(),
    val locations: List<String> = emptyList(),
    val metrics: InventoryMetrics = InventoryMetrics(),
    val syncStatus: SyncBannerStatus = SyncBannerStatus.Synced,
    val searchQuery: String = "",
    val selectedWarehouseId: String? = null,
    val selectedCategory: String? = null,
    val selectedSubCategory: String? = null,
    val selectedLocation: String? = null,
    val selectedAbcClass: AbcPriorityClass? = null,
    val stockFilter: StockFilter = StockFilter.ALL,
    val quickStatusFilter: QuickCountStatusFilter = QuickCountStatusFilter.ALL,
    val blindCountMode: Boolean = false,
    val isSessionLocked: Boolean = false,
    val isWorkspaceOwner: Boolean = false,
    val activeSessionTitle: String = "Continuous Stocktake",
) {
    val activeAdvancedFilterCount: Int
        get() = listOfNotNull(
            selectedWarehouseId,
            selectedCategory,
            selectedSubCategory,
            selectedLocation,
            selectedAbcClass,
        ).size + if (stockFilter != StockFilter.ALL) 1 else 0
}

data class WarehousesUiModel(
    val warehouses: List<Warehouse> = emptyList(),
    val itemCountByWarehouse: Map<String, Int> = emptyMap(),
    val stockUnitsByWarehouse: Map<String, Double> = emptyMap(),
    val unassignedItemsCount: Int = 0,
)

data class ExpiryDateGroupSummary(
    val groupKey: String,
    val expiryDate: String,
    val receivedDateHint: String,
    val uomTotals: Map<String, Double>,
    val batches: List<StockBatch>,
    val status: BatchExpiryStatus,
)

data class BatchesUiModel(
    val allBatches: List<StockBatch> = emptyList(),
    val filteredBatches: List<StockBatch> = emptyList(),
    val tableBatches: List<StockBatch> = emptyList(),
    val dateGroups: List<ExpiryDateGroupSummary> = emptyList(),
    val items: List<InventoryItem> = emptyList(),
    val searchQuery: String = "",
    val selectedFilter: BatchFilter = BatchFilter.ALL,
    val expiredCount: Int = 0,
    val expiringSoonCount: Int = 0,
    val validCount: Int = 0,
    val noExpiryCount: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class InventoryViewModel(
    private val repository: InventoryRepository,
    private val currentUserId: String,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {

    private val _selectedWorkspaceId = MutableStateFlow<String?>(null)
    private val _globalTableSearchQuery = MutableStateFlow("")
    private val debouncedGlobalSearchQuery = _globalTableSearchQuery
        .debounce { query -> if (query.isEmpty()) 0L else 300L }
        .distinctUntilChanged()
    private val _selectedWarehouseFilterId = MutableStateFlow<String?>(null)
    private val _selectedCategory = MutableStateFlow<String?>(null)
    private val _selectedSubCategory = MutableStateFlow<String?>(null)
    private val _selectedLocation = MutableStateFlow<String?>(null)
    private val _selectedAbcClass = MutableStateFlow<AbcPriorityClass?>(null)
    private val _stockFilter = MutableStateFlow(StockFilter.ALL)
    private val _quickStatusFilter = MutableStateFlow(QuickCountStatusFilter.ALL)
    private val _batchSearchQuery = MutableStateFlow("")
    private val debouncedBatchSearchQuery = _batchSearchQuery
        .debounce { query -> if (query.isEmpty()) 0L else 300L }
        .distinctUntilChanged()
    private val _batchFilter = MutableStateFlow(BatchFilter.ALL)
    private val _countWarehouseFilterId = MutableStateFlow<String?>(null)
    private val _countCategory = MutableStateFlow<String?>(null)
    private val _countSubCategory = MutableStateFlow<String?>(null)
    private val _countLocation = MutableStateFlow<String?>(null)
    private val _countAbcClass = MutableStateFlow<AbcPriorityClass?>(null)
    private val _countQuickStatusFilter = MutableStateFlow(QuickCountStatusFilter.ALL)
    private val _historySearchQuery = MutableStateFlow("")
    private val debouncedHistorySearchQuery = _historySearchQuery
        .debounce { query -> if (query.isEmpty()) 0L else 300L }
        .distinctUntilChanged()
    private val _historyVarianceFilter = MutableStateFlow(CountHistoryVarianceFilter.ALL)
    private val _historyDateFilter = MutableStateFlow(CountHistoryDateFilter.ALL)
    private val _historyCustomDate = MutableStateFlow("")
    private val _historyWarehouseName = MutableStateFlow<String?>(null)
    private val _historyCategory = MutableStateFlow<String?>(null)
    private val _historyStaffName = MutableStateFlow<String?>(null)
    private val _historyItemId = MutableStateFlow<String?>(null)
    private val _historyListenerActive = MutableStateFlow(false)
    private val _chatListenerActive = MutableStateFlow(false)
    private val _activityListenerActive = MutableStateFlow(false)
    private val _historyPendingSummary = MutableStateFlow(0 to false)
    private val _messagesPendingSummary = MutableStateFlow(0 to false)
    private val _cachedRecentHistory = MutableStateFlow<List<CountHistory>>(emptyList())
    private val _isMutating = MutableStateFlow(false)
    val isMutating: StateFlow<Boolean> = _isMutating.asStateFlow()

    val currentUid: String
        get() = currentUserId

    fun setLazyListenersActive(
        historyActive: Boolean,
        chatActive: Boolean,
        activityActive: Boolean = false,
    ) {
        if (_historyListenerActive.value != historyActive) {
            _historyListenerActive.value = historyActive
        }
        if (_chatListenerActive.value != chatActive) {
            _chatListenerActive.value = chatActive
        }
        if (_activityListenerActive.value != activityActive) {
            _activityListenerActive.value = activityActive
        }
    }

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            unwrapFirestoreOrThrow(error)
            Log.w(TAG, "Error observing profile", error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null,
        )

    val workspaces: StateFlow<List<Workspace>> = repository.observeWorkspaces(currentUserId)
        .catch { error ->
            unwrapFirestoreOrThrow(error)
            Log.w(TAG, "Error observing workspaces", error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList(),
        )

    val activeWorkspace: StateFlow<Workspace?> = combine(
        workspaces,
        userProfile,
        _selectedWorkspaceId,
    ) { list, profile, localSelection ->
        val targetId = localSelection ?: profile?.activeWorkspaceId
        list.firstOrNull { it.id == targetId } ?: list.firstOrNull()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = null,
    )

    private val accessibleWorkspaceIdFlow: StateFlow<String?> = activeWorkspace
        .map { ws ->
            if (ws != null && !ws.isMemberBlocked(currentUserId)) ws.id else null
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    private val rawWarehousesState: StateFlow<UiState<SyncSnapshot<List<Warehouse>>>> =
        accessibleWorkspaceIdFlow
            .flatMapLatest { workspaceId ->
                if (workspaceId == null) {
                    flowOf(
                        UiState.Success(
                            SyncSnapshot(
                                data = emptyList(),
                                isFromCache = true,
                                hasPendingWrites = false,
                            )
                        )
                    )
                } else {
                    repository.observeWorkspaceWarehouses(workspaceId)
                        .map<SyncSnapshot<List<Warehouse>>, UiState<SyncSnapshot<List<Warehouse>>>> {
                            UiState.Success(it)
                        }
                        .catch { error ->
                            val root = unwrapFirestoreOrThrow(error)
                            Log.w(TAG, "Error observing warehouses", root)
                            emit(UiState.Error(root.message ?: "Unable to load warehouses"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    private val rawItemsState: StateFlow<UiState<SyncSnapshot<List<InventoryItem>>>> =
        accessibleWorkspaceIdFlow
            .flatMapLatest { workspaceId ->
                if (workspaceId == null) {
                    flowOf(
                        UiState.Success(
                            SyncSnapshot(
                                data = emptyList(),
                                isFromCache = true,
                                hasPendingWrites = false,
                            )
                        )
                    )
                } else {
                    repository.observeWorkspaceItems(workspaceId)
                        .map<SyncSnapshot<List<InventoryItem>>, UiState<SyncSnapshot<List<InventoryItem>>>> {
                            UiState.Success(it)
                        }
                        .catch { error ->
                            val root = unwrapFirestoreOrThrow(error)
                            Log.w(TAG, "Error observing workspace items", root)
                            emit(UiState.Error(root.message ?: "Unable to load inventory"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    private val rawBatchesState: StateFlow<UiState<SyncSnapshot<List<StockBatch>>>> =
        accessibleWorkspaceIdFlow
            .flatMapLatest { workspaceId ->
                if (workspaceId == null) {
                    flowOf(
                        UiState.Success(
                            SyncSnapshot(
                                data = emptyList(),
                                isFromCache = true,
                                hasPendingWrites = false,
                            )
                        )
                    )
                } else {
                    repository.observeWorkspaceBatches(workspaceId)
                        .map<SyncSnapshot<List<StockBatch>>, UiState<SyncSnapshot<List<StockBatch>>>> {
                            UiState.Success(it)
                        }
                        .catch { error ->
                            val root = unwrapFirestoreOrThrow(error)
                            Log.w(TAG, "Error observing workspace batches", root)
                            emit(UiState.Error(root.message ?: "Unable to load batches"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    private val rawCountHistoryState: StateFlow<UiState<SyncSnapshot<List<CountHistory>>>> =
        combine(accessibleWorkspaceIdFlow, _historyListenerActive) { workspaceId, active ->
            workspaceId to active
        }
            .distinctUntilChanged()
            .flatMapLatest { (workspaceId, active) ->
                if (!active || workspaceId == null) {
                    flowOf(
                        UiState.Success(
                            SyncSnapshot(
                                data = if (workspaceId == null) emptyList() else _cachedRecentHistory.value,
                                isFromCache = true,
                                hasPendingWrites = false,
                            )
                        )
                    )
                } else {
                    repository.observeWorkspaceCountHistory(workspaceId)
                        .onEach { snapshot ->
                            _cachedRecentHistory.value = snapshot.data
                            _historyPendingSummary.value =
                                snapshot.data.count { it.hasPendingWrites } to snapshot.hasPendingWrites
                        }
                        .map<SyncSnapshot<List<CountHistory>>, UiState<SyncSnapshot<List<CountHistory>>>> {
                            UiState.Success(it)
                        }
                        .catch { error ->
                            val root = unwrapFirestoreOrThrow(error)
                            Log.w(TAG, "Error observing count history", root)
                            emit(UiState.Error(root.message ?: "Unable to load count history"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    private val rawMessagesState: StateFlow<UiState<SyncSnapshot<List<TeamMessage>>>> =
        combine(accessibleWorkspaceIdFlow, _chatListenerActive) { workspaceId, active ->
            workspaceId to active
        }
            .distinctUntilChanged()
            .flatMapLatest { (workspaceId, active) ->
                if (!active || workspaceId == null) {
                    flowOf(
                        UiState.Success(
                            SyncSnapshot(
                                data = emptyList(),
                                isFromCache = true,
                                hasPendingWrites = false,
                            )
                        )
                    )
                } else {
                    repository.observeWorkspaceMessages(workspaceId)
                        .onEach { snapshot ->
                            _messagesPendingSummary.value =
                                snapshot.data.count { it.hasPendingWrites } to snapshot.hasPendingWrites
                        }
                        .map<SyncSnapshot<List<TeamMessage>>, UiState<SyncSnapshot<List<TeamMessage>>>> {
                            UiState.Success(it)
                        }
                        .catch { error ->
                            val root = unwrapFirestoreOrThrow(error)
                            Log.w(TAG, "Error observing team chat messages", root)
                            emit(UiState.Error(root.message ?: "Unable to load team chat"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    private val rawCountSessionsState: StateFlow<List<CountSession>> =
        accessibleWorkspaceIdFlow
            .flatMapLatest { workspaceId ->
                if (workspaceId == null) {
                    flowOf(emptyList())
                } else {
                    repository.observeWorkspaceCountSessions(workspaceId)
                        .map { it.data }
                        .catch { error ->
                            val root = unwrapFirestoreOrThrow(error)
                            Log.w(TAG, "Error observing count sessions", root)
                            emit(emptyList())
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList(),
            )

    private data class WorkspaceAuditContext(
        val workspace: Workspace?,
        val sessions: List<CountSession>,
    )

    private val auditContextFlow = combine(activeWorkspace, rawCountSessionsState) { ws, sessions ->
        WorkspaceAuditContext(workspace = ws, sessions = sessions)
    }

    val teamChatState: StateFlow<UiState<TeamChatUiModel>> = combine(
        rawMessagesState,
        rawItemsState,
    ) { rawMsgs, rawItems ->
        when (rawMsgs) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawMsgs.message)
            is UiState.Success -> {
                val sortedItems = (rawItems as? UiState.Success)?.data?.data.orEmpty()
                    .sortedWith(naturalSkuComparator({ it.sku }, { it.name }))
                UiState.Success(
                    TeamChatUiModel(
                        messages = rawMsgs.data.data,
                        items = sortedItems,
                        currentUserId = currentUserId,
                    )
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    private data class FilterCriteria(
        val query: String,
        val warehouseId: String?,
        val category: String?,
        val subCategory: String?,
        val location: String?,
        val abcClass: AbcPriorityClass?,
        val stockFilter: StockFilter,
        val quickStatusFilter: QuickCountStatusFilter,
        val online: Boolean,
    )

    private val categorySubLocationFilter = combine(
        _selectedCategory,
        _selectedSubCategory,
        _selectedLocation,
        _selectedAbcClass,
    ) { category, subCategory, location, abcClass ->
        listOf(category, subCategory, location, abcClass)
    }

    private val statusAndOnlineFilter = combine(
        _stockFilter,
        _quickStatusFilter,
        isOnline,
    ) { stockFilter, quickStatus, online ->
        Triple(stockFilter, quickStatus, online)
    }

    private val filterCriteria = combine(
        debouncedGlobalSearchQuery,
        _selectedWarehouseFilterId,
        categorySubLocationFilter,
        statusAndOnlineFilter,
    ) { query, warehouseId, catGroup, (stockFilter, quickStatus, online) ->
        FilterCriteria(
            query = query,
            warehouseId = warehouseId,
            category = catGroup[0] as String?,
            subCategory = catGroup[1] as String?,
            location = catGroup[2] as String?,
            abcClass = catGroup[3] as AbcPriorityClass?,
            stockFilter = stockFilter,
            quickStatusFilter = quickStatus,
            online = online,
        )
    }

    private data class StockCountDomainBundle(
        val warehouses: UiState<SyncSnapshot<List<Warehouse>>>,
        val batches: UiState<SyncSnapshot<List<StockBatch>>>,
        val audit: WorkspaceAuditContext,
    )

    private val stockCountDomainBundle = combine(
        rawWarehousesState,
        rawBatchesState,
        auditContextFlow,
    ) { rawWarehouses, rawBatches, audit ->
        StockCountDomainBundle(
            warehouses = rawWarehouses,
            batches = rawBatches,
            audit = audit,
        )
    }

    private data class PendingWritesSummary(
        val pendingCount: Int = 0,
        val hasPendingWrites: Boolean = false,
    )

    private val pendingWritesSummary: StateFlow<PendingWritesSummary> = combine(
        rawItemsState,
        stockCountDomainBundle,
        _historyPendingSummary,
        _messagesPendingSummary,
    ) { rawItems, bundle, historyPendingInfo, msgPendingInfo ->
        val itemsSnap = (rawItems as? UiState.Success)?.data
        val whSnap = (bundle.warehouses as? UiState.Success)?.data
        val batchSnap = (bundle.batches as? UiState.Success)?.data
        val activeWs = bundle.audit.workspace
        val sessions = bundle.audit.sessions

        val itemsPending = itemsSnap?.data?.count { it.hasPendingWrites } ?: 0
        val historyPending = historyPendingInfo.first
        val historyPendingFlag = historyPendingInfo.second
        val batchPending = batchSnap?.data?.count { it.hasPendingWrites } ?: 0
        val whPending = whSnap?.data?.count { it.hasPendingWrites } ?: 0
        val msgPending = msgPendingInfo.first
        val msgPendingFlag = msgPendingInfo.second
        val sessionPending = sessions.count { it.hasPendingWrites }
        val wsPending = if (activeWs?.hasPendingWrites == true) 1 else 0

        val entityPendingCount = maxOf(itemsPending, historyPending) +
            batchPending + whPending + msgPending + sessionPending + wsPending

        val anyPendingFlag = (itemsSnap?.hasPendingWrites == true) ||
            (whSnap?.hasPendingWrites == true) ||
            (batchSnap?.hasPendingWrites == true) ||
            historyPendingFlag ||
            msgPendingFlag ||
            (activeWs?.hasPendingWrites == true) ||
            entityPendingCount > 0

        PendingWritesSummary(
            pendingCount = if (entityPendingCount > 0) entityPendingCount else if (anyPendingFlag) 1 else 0,
            hasPendingWrites = anyPendingFlag,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = PendingWritesSummary(),
        )

    val hasPendingWrites: StateFlow<Boolean> = pendingWritesSummary
        .map { it.hasPendingWrites }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = false,
        )

    val globalSyncStatus: StateFlow<SyncBannerStatus> = combine(
        isOnline,
        pendingWritesSummary,
    ) { online, summary ->
        when {
            !online && summary.hasPendingWrites ->
                SyncBannerStatus.OfflineQueued(summary.pendingCount.coerceAtLeast(1))
            !online -> SyncBannerStatus.OfflineCached
            summary.hasPendingWrites ->
                SyncBannerStatus.Syncing(summary.pendingCount.coerceAtLeast(1))
            else -> SyncBannerStatus.Synced
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = if (isOnline.value) SyncBannerStatus.Synced else SyncBannerStatus.OfflineCached,
    )

    val inventoryState: StateFlow<UiState<InventoryUiModel>> = combine(
        rawItemsState,
        stockCountDomainBundle,
        filterCriteria,
    ) { rawItems, bundle, criteria ->
        val rawWarehouses = bundle.warehouses
        val rawBatches = bundle.batches
        val activeWs = bundle.audit.workspace
        when (rawItems) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawItems.message)
            is UiState.Success -> {
                val snapshot = rawItems.data
                val allItems = snapshot.data
                val warehouses = (rawWarehouses as? UiState.Success)?.data?.data.orEmpty()
                val warehouseLocationById = warehouses.associate { it.id to it.location }
                val allBatches = (rawBatches as? UiState.Success)?.data?.data.orEmpty()
                val batchesByItemId = allBatches.groupBy { it.itemId }
                val pendingCount = allItems.count { it.hasPendingWrites }
                val filtered = searchAndSort(
                    sortedBaseItems = allItems,
                    query = criteria.query,
                    skuSelector = { it.sku },
                    nameSelector = { it.name },
                ) { item ->
                    val matchesWarehouse = criteria.warehouseId == null ||
                        item.warehouseId == criteria.warehouseId ||
                        item.locationCounts.any { it.warehouseId == criteria.warehouseId && criteria.warehouseId.isNotBlank() } ||
                        (criteria.warehouseId.isNotBlank() &&
                            batchesByItemId[item.id].orEmpty().any { it.warehouseId == criteria.warehouseId })

                    val matchesCategory = criteria.category == null ||
                        item.category == criteria.category

                    val matchesSubCategory = criteria.subCategory == null ||
                        item.subCategory == criteria.subCategory

                    val matchesLocation = criteria.location == null ||
                        item.location.equals(criteria.location, ignoreCase = true) ||
                        item.locationCounts.any { it.locationName.equals(criteria.location, ignoreCase = true) } ||
                        warehouseLocationById[item.warehouseId]?.equals(criteria.location, ignoreCase = true) == true

                    val matchesStock = when (criteria.stockFilter) {
                        StockFilter.ALL -> true
                        StockFilter.IN_STOCK -> !item.isOutOfStock
                        StockFilter.UNCOUNTED -> !item.isCounted
                        StockFilter.VARIANCE -> item.countVariance != null && !isZeroQty(item.countVariance!!)
                        StockFilter.OUT_OF_STOCK -> item.isOutOfStock
                    }

                    val matchesQuickStatus = matchesQuickStatus(item, criteria.quickStatusFilter)

                    val matchesAbc = criteria.abcClass == null ||
                        item.resolvedAbcClass == criteria.abcClass

                    matchesWarehouse && matchesCategory && matchesSubCategory &&
                        matchesLocation && matchesAbc && matchesStock && matchesQuickStatus
                }

                val categories = allItems.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
                val subCategoriesByCategory = allItems
                    .filter { it.category.isNotBlank() && it.subCategory.isNotBlank() }
                    .groupBy { it.category }
                    .mapValues { (_, list) -> list.map { it.subCategory }.distinct().sorted() }
                val subCategories = allItems
                    .filter { criteria.category == null || it.category == criteria.category }
                    .map { it.subCategory }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
                val locations = com.example.util.QuantityAndSortUtils.mergeFacilityLocations(
                    allItems.map { it.location } +
                        allItems.flatMap { item -> item.locationCounts.map { it.locationName } } +
                        warehouses.map { it.location }
                )

                val metrics = InventoryMetrics(
                    totalSkus = allItems.size,
                    totalInStockQty = roundQty3(allItems.sumOf { it.inStockQty }),
                    countedSkus = allItems.count { it.isCounted },
                    varianceSkus = allItems.count {
                        it.countVariance != null && !isZeroQty(it.countVariance!!)
                    },
                    outOfStockCount = allItems.count { it.isOutOfStock },
                    pendingSyncCount = pendingCount,
                )

                val syncBanner = when {
                    !criteria.online && (pendingCount > 0 || snapshot.hasPendingWrites) ->
                        SyncBannerStatus.OfflineQueued(maxOf(pendingCount, 1))
                    !criteria.online -> SyncBannerStatus.OfflineCached
                    pendingCount > 0 || snapshot.hasPendingWrites ->
                        SyncBannerStatus.Syncing(maxOf(pendingCount, 1))
                    else -> SyncBannerStatus.Synced
                }

                UiState.Success(
                    InventoryUiModel(
                        items = allItems,
                        filteredItems = filtered,
                        warehouses = warehouses,
                        batchesByItemId = batchesByItemId,
                        categories = categories,
                        subCategoriesByCategory = subCategoriesByCategory,
                        subCategories = subCategories,
                        locations = locations,
                        metrics = metrics,
                        syncStatus = syncBanner,
                        searchQuery = criteria.query,
                        selectedWarehouseId = criteria.warehouseId,
                        selectedCategory = criteria.category,
                        selectedSubCategory = criteria.subCategory,
                        selectedLocation = criteria.location,
                        selectedAbcClass = criteria.abcClass,
                        stockFilter = criteria.stockFilter,
                        quickStatusFilter = criteria.quickStatusFilter,
                        blindCountMode = activeWs?.blindCountMode == true,
                        isSessionLocked = activeWs?.isSessionLocked == true,
                        isWorkspaceOwner = activeWs?.ownerId == currentUserId,
                        activeSessionTitle = activeWs?.resolvedSessionTitle ?: "Continuous Stocktake",
                    )
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    private data class CountFilterCriteria(
        val query: String,
        val warehouseId: String?,
        val category: String?,
        val subCategory: String?,
        val location: String?,
        val abcClass: AbcPriorityClass?,
        val quickStatusFilter: QuickCountStatusFilter,
    )

    private val countCategorySubLocation = combine(
        _countCategory,
        _countSubCategory,
        _countLocation,
        _countAbcClass,
    ) { cat, subCat, loc, abcClass ->
        listOf(cat, subCat, loc, abcClass)
    }

    private val countSearchAndWarehouse = combine(
        debouncedGlobalSearchQuery,
        _countWarehouseFilterId,
        _countQuickStatusFilter,
    ) { q, whId, status ->
        Triple(q, whId, status)
    }

    private val countFilterCriteria = combine(
        countSearchAndWarehouse,
        countCategorySubLocation,
    ) { (q, whId, status), catGroup ->
        CountFilterCriteria(
            query = q,
            warehouseId = whId,
            category = catGroup[0] as String?,
            subCategory = catGroup[1] as String?,
            location = catGroup[2] as String?,
            abcClass = catGroup[3] as AbcPriorityClass?,
            quickStatusFilter = status,
        )
    }

    val stockCountState: StateFlow<UiState<StockCountUiModel>> = combine(
        rawItemsState,
        stockCountDomainBundle,
        countFilterCriteria,
    ) { rawItems, bundle, criteria ->
        val rawBatches = bundle.batches
        val rawWarehouses = bundle.warehouses
        val activeWs = bundle.audit.workspace
        val sessions = bundle.audit.sessions
        when (rawItems) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawItems.message)
            is UiState.Success -> {
                val allItems = rawItems.data.data
                val allBatches = (rawBatches as? UiState.Success)?.data?.data.orEmpty()
                val batchesByItemId = allBatches.groupBy { it.itemId }
                val warehouses = (rawWarehouses as? UiState.Success)?.data?.data.orEmpty()
                val warehouseLocationById = warehouses.associate { it.id to it.location }

                val filtered = searchAndSort(
                    sortedBaseItems = allItems,
                    query = criteria.query,
                    skuSelector = { it.sku },
                    nameSelector = { it.name },
                ) { item ->
                    val itemBatches = batchesByItemId[item.id].orEmpty()
                    val matchesWarehouse = criteria.warehouseId == null ||
                        item.warehouseId == criteria.warehouseId ||
                        item.locationCounts.any { it.warehouseId == criteria.warehouseId && criteria.warehouseId.isNotBlank() } ||
                        (criteria.warehouseId.isNotBlank() &&
                            itemBatches.any { it.warehouseId == criteria.warehouseId })

                    val matchesCategory = criteria.category == null ||
                        item.category == criteria.category

                    val matchesSubCategory = criteria.subCategory == null ||
                        item.subCategory == criteria.subCategory

                    val matchesLocation = criteria.location == null ||
                        item.location.equals(criteria.location, ignoreCase = true) ||
                        item.locationCounts.any { it.locationName.equals(criteria.location, ignoreCase = true) } ||
                        warehouseLocationById[item.warehouseId]?.equals(criteria.location, ignoreCase = true) == true

                    val matchesQuickStatus = matchesQuickStatus(item, criteria.quickStatusFilter)

                    val matchesAbc = criteria.abcClass == null ||
                        item.resolvedAbcClass == criteria.abcClass

                    matchesWarehouse && matchesCategory && matchesSubCategory &&
                        matchesLocation && matchesAbc && matchesQuickStatus
                }

                val categories = allItems.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
                val subCategoriesByCategory = allItems
                    .filter { it.category.isNotBlank() && it.subCategory.isNotBlank() }
                    .groupBy { it.category }
                    .mapValues { (_, list) -> list.map { it.subCategory }.distinct().sorted() }
                val subCategories = allItems
                    .filter { criteria.category == null || it.category == criteria.category }
                    .map { it.subCategory }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
                val locations = com.example.util.QuantityAndSortUtils.mergeFacilityLocations(
                    allItems.map { it.location } +
                        allItems.flatMap { item -> item.locationCounts.map { it.locationName } } +
                        warehouses.map { it.location }
                )

                val countedItems = allItems.filter { it.isCounted }
                val netVar = roundQty3(countedItems.sumOf { it.countVariance ?: 0.0 })
                val scopeStats = computeSessionScopeStats(allItems, activeWs)

                UiState.Success(
                    StockCountUiModel(
                        allItems = allItems,
                        filteredItems = filtered,
                        batchesByItemId = batchesByItemId,
                        warehouses = warehouses,
                        categories = categories,
                        subCategoriesByCategory = subCategoriesByCategory,
                        subCategories = subCategories,
                        locations = locations,
                        searchQuery = criteria.query,
                        selectedWarehouseId = criteria.warehouseId,
                        selectedCategory = criteria.category,
                        selectedSubCategory = criteria.subCategory,
                        selectedLocation = criteria.location,
                        selectedAbcClass = criteria.abcClass,
                        quickStatusFilter = criteria.quickStatusFilter,
                        totalSkus = allItems.size,
                        countedSkus = countedItems.size,
                        uncountedSkus = allItems.size - countedItems.size,
                        matchedSkus = allItems.count { it.varianceStatus == CountVarianceStatus.MATCH },
                        shortageSkus = allItems.count { it.varianceStatus == CountVarianceStatus.SHORTAGE },
                        overageSkus = allItems.count { it.varianceStatus == CountVarianceStatus.OVERAGE },
                        totalSystemUnits = roundQty3(allItems.sumOf { it.inStockQty }),
                        totalCountedUnits = roundQty3(countedItems.sumOf { it.physicalCountQty ?: 0.0 }),
                        netVariance = netVar,
                        activeSessionId = activeWs?.activeSessionId.orEmpty(),
                        activeSessionTitle = activeWs?.resolvedSessionTitle ?: "Continuous Stocktake",
                        activeSessionStatus = activeWs?.activeSessionStatus ?: CountSessionStatus.ACTIVE.label,
                        isSessionLocked = activeWs?.isSessionLocked == true,
                        activeSessionScopeLabel = buildSessionScopeLabel(activeWs),
                        sessionCountedSkus = scopeStats.first,
                        sessionTotalSkus = scopeStats.second,
                        blindCountMode = activeWs?.blindCountMode == true,
                        isWorkspaceOwner = activeWs?.ownerId == currentUserId,
                        countSessions = sessions,
                    )
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    private data class HistoryFilterCriteria(
        val query: String,
        val varianceFilter: CountHistoryVarianceFilter,
        val dateFilter: CountHistoryDateFilter,
        val customDate: String,
        val warehouseName: String?,
        val category: String?,
        val staffName: String?,
        val itemId: String?,
    )

    private val historyBaseFilter = combine(
        debouncedHistorySearchQuery,
        _historyVarianceFilter,
        _historyDateFilter,
        _historyCustomDate,
    ) { q, vFilter, dFilter, customDate ->
        listOf(q, vFilter, dFilter, customDate)
    }

    private val historyFacetFilter = combine(
        _historyWarehouseName,
        _historyCategory,
        _historyStaffName,
        _historyItemId,
    ) { whName, cat, staff, itemId ->
        listOf(whName, cat, staff, itemId)
    }

    private val historyFilterCriteria = combine(
        historyBaseFilter,
        historyFacetFilter,
    ) { base, facets ->
        HistoryFilterCriteria(
            query = base[0] as String,
            varianceFilter = base[1] as CountHistoryVarianceFilter,
            dateFilter = base[2] as CountHistoryDateFilter,
            customDate = base[3] as String,
            warehouseName = facets[0],
            category = facets[1],
            staffName = facets[2],
            itemId = facets[3],
        )
    }

    val countHistoryState: StateFlow<UiState<CountHistoryUiModel>> = combine(
        rawCountHistoryState,
        rawItemsState,
        rawWarehousesState,
        historyFilterCriteria,
    ) { rawHistory, rawItems, rawWarehouses, criteria ->
        when (rawHistory) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawHistory.message)
            is UiState.Success -> {
                val allRecords = rawHistory.data.data
                val items = (rawItems as? UiState.Success)?.data?.data.orEmpty()
                val warehouses = (rawWarehouses as? UiState.Success)?.data?.data.orEmpty()
                val categoryByItemId = items.associate { it.id to it.category }
                val categoryBySku = items.associate { it.sku.uppercase() to it.category }
                val categories = items.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
                val staffNames = allRecords.map { it.countedByName.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
                val warehouseNames = (
                    warehouses.map { it.name.trim() } +
                        allRecords.flatMap { rec ->
                            rec.warehouseBreakdown.map { it.warehouseName.trim() } +
                                rec.batchBreakdown.map { it.warehouseName.trim() }
                        }
                    ).filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
                val q = criteria.query.trim().lowercase()
                val cutoffMs = computeCutoffMillis(criteria.dateFilter)
                val customDateTarget = criteria.customDate.trim()
                val dateFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)

                val filtered = allRecords.filter { entry ->
                    val matchesQuery = q.isEmpty() ||
                        entry.sku.lowercase().contains(q) ||
                        entry.itemName.lowercase().contains(q) ||
                        entry.countedByName.lowercase().contains(q) ||
                        entry.packageSummary.lowercase().contains(q) ||
                        entry.notes.lowercase().contains(q) ||
                        entry.warehouseBreakdown.any { it.warehouseName.lowercase().contains(q) } ||
                        entry.batchBreakdown.any { it.batchNumber.lowercase().contains(q) || it.packageSummary.lowercase().contains(q) }

                    val matchesVariance = when (criteria.varianceFilter) {
                        CountHistoryVarianceFilter.ALL -> true
                        CountHistoryVarianceFilter.SHORT -> entry.varianceStatus == CountVarianceStatus.SHORTAGE
                        CountHistoryVarianceFilter.EXTRA -> entry.varianceStatus == CountVarianceStatus.OVERAGE
                        CountHistoryVarianceFilter.MATCH -> entry.varianceStatus == CountVarianceStatus.MATCH
                    }

                    val matchesDate = when (criteria.dateFilter) {
                        CountHistoryDateFilter.ALL -> true
                        CountHistoryDateFilter.CUSTOM -> {
                            if (customDateTarget.isBlank()) {
                                true
                            } else {
                                entry.countedAt?.toDate()?.let { dateFormatter.format(it) } == customDateTarget
                            }
                        }
                        else -> cutoffMs == null ||
                            (entry.countedAt?.toDate()?.time ?: Long.MAX_VALUE) >= cutoffMs
                    }

                    val matchesWarehouse = criteria.warehouseName.isNullOrBlank() ||
                        entry.warehouseBreakdown.any {
                            it.warehouseName.equals(criteria.warehouseName, ignoreCase = true)
                        } ||
                        entry.batchBreakdown.any {
                            it.warehouseName.equals(criteria.warehouseName, ignoreCase = true)
                        }

                    val resolvedCategory = categoryByItemId[entry.itemId]
                        ?: categoryBySku[entry.sku.uppercase()]
                    val matchesCategory = criteria.category.isNullOrBlank() ||
                        resolvedCategory.equals(criteria.category, ignoreCase = true)

                    val matchesStaff = criteria.staffName.isNullOrBlank() ||
                        entry.countedByName.equals(criteria.staffName, ignoreCase = true)

                    val matchesItem = criteria.itemId.isNullOrBlank() || entry.itemId == criteria.itemId

                    matchesQuery && matchesVariance && matchesDate && matchesWarehouse &&
                        matchesCategory && matchesStaff && matchesItem
                }

                val historyByItemId = allRecords.groupBy { it.itemId }
                UiState.Success(
                    CountHistoryUiModel(
                        allRecords = allRecords,
                        filteredRecords = filtered,
                        historyByItemId = historyByItemId,
                        items = items,
                        warehouses = warehouses,
                        warehouseNames = warehouseNames,
                        categories = categories,
                        staffNames = staffNames,
                        searchQuery = criteria.query,
                        selectedVarianceFilter = criteria.varianceFilter,
                        selectedDateFilter = criteria.dateFilter,
                        customDate = criteria.customDate,
                        selectedWarehouseName = criteria.warehouseName,
                        selectedCategory = criteria.category,
                        selectedStaffName = criteria.staffName,
                        selectedItemId = criteria.itemId,
                        totalAudits = allRecords.size,
                        shortCount = allRecords.count { it.varianceStatus == CountVarianceStatus.SHORTAGE },
                        extraCount = allRecords.count { it.varianceStatus == CountVarianceStatus.OVERAGE },
                        matchCount = allRecords.count { it.varianceStatus == CountVarianceStatus.MATCH },
                    )
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val warehousesState: StateFlow<UiState<WarehousesUiModel>> = combine(
        rawWarehousesState,
        rawItemsState,
    ) { rawWh, rawItems ->
        when (rawWh) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawWh.message)
            is UiState.Success -> {
                val warehouses = rawWh.data.data.sortedWith(
                    compareByDescending<Warehouse> { it.isDefault }
                        .thenBy { it.name.lowercase() }
                )
                val items = (rawItems as? UiState.Success)?.data?.data.orEmpty()
                val counts = items.filter { it.warehouseId.isNotBlank() }
                    .groupingBy { it.warehouseId }
                    .eachCount()
                val stockByWh = mutableMapOf<String, Double>()
                items.filter { it.warehouseId.isNotBlank() }.forEach { item ->
                    stockByWh[item.warehouseId] = roundQty3((stockByWh[item.warehouseId] ?: 0.0) + item.inStockQty)
                }
                val whIds = warehouses.map { it.id }.toSet()
                val unassigned = items.count { it.warehouseId.isBlank() || it.warehouseId !in whIds }
                UiState.Success(
                    WarehousesUiModel(
                        warehouses = warehouses,
                        itemCountByWarehouse = counts,
                        stockUnitsByWarehouse = stockByWh,
                        unassignedItemsCount = unassigned,
                    )
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val activityState: StateFlow<UiState<List<StockActivity>>> =
        combine(accessibleWorkspaceIdFlow, _activityListenerActive) { workspaceId, active ->
            workspaceId to active
        }
            .distinctUntilChanged()
            .flatMapLatest { (workspaceId, active) ->
                if (!active || workspaceId == null) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    repository.observeWorkspaceActivity(workspaceId)
                        .map<SyncSnapshot<List<StockActivity>>, UiState<List<StockActivity>>> {
                            UiState.Success(it.data)
                        }
                        .catch { error ->
                            val root = unwrapFirestoreOrThrow(error)
                            Log.w(TAG, "Error observing workspace activity", root)
                            emit(UiState.Error(root.message ?: "Unable to load activity log"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading,
            )

    val batchesState: StateFlow<UiState<BatchesUiModel>> = combine(
        rawBatchesState,
        rawItemsState,
        debouncedBatchSearchQuery,
        _batchFilter,
    ) { rawBatches, rawItems, query, filter ->
        when (rawBatches) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawBatches.message)
            is UiState.Success -> {
                val allBatches = rawBatches.data.data
                val items = (rawItems as? UiState.Success)?.data?.data.orEmpty()
                val q = query.trim().lowercase()

                val filtered = allBatches.filter { lot ->
                    val matchesQuery = q.isEmpty() ||
                        lot.batchNumber.lowercase().contains(q) ||
                        lot.itemName.lowercase().contains(q) ||
                        lot.sku.lowercase().contains(q) ||
                        lot.warehouseName.lowercase().contains(q) ||
                        lot.receivedDate.lowercase().contains(q) ||
                        lot.expiryDate.lowercase().contains(q) ||
                        lot.manufactureDate.lowercase().contains(q) ||
                        lot.uom.lowercase().contains(q)

                    val matchesFilter = when (filter) {
                        BatchFilter.ALL -> true
                        BatchFilter.EXPIRED -> lot.expiryStatus == BatchExpiryStatus.EXPIRED
                        BatchFilter.EXPIRING_SOON -> lot.expiryStatus == BatchExpiryStatus.EXPIRING_SOON
                        BatchFilter.VALID -> lot.expiryStatus == BatchExpiryStatus.VALID
                        BatchFilter.NO_EXPIRY -> lot.expiryStatus == BatchExpiryStatus.NO_EXPIRY
                    }
                    matchesQuery && matchesFilter
                }

                val groups = filtered
                    .groupBy { lot ->
                        val exp = lot.expiryDate.trim()
                        if (exp.isNotBlank()) {
                            "EXP|$exp"
                        } else {
                            "RCV|${lot.receivedDate.trim().ifBlank { "UNSPECIFIED" }}"
                        }
                    }
                    .entries
                    .sortedBy { (key, _) ->
                        if (key.startsWith("EXP|")) "0_$key" else "1_$key"
                    }
                    .map { (groupKey, lots) ->
                        val uomTotals = linkedMapOf<String, Double>()
                        lots.forEach { lot ->
                            val unit = lot.uom.ifBlank { "pcs" }
                            uomTotals[unit] = roundQty3((uomTotals[unit] ?: 0.0) + lot.quantity)
                        }
                        val isNoExpiryGroup = groupKey.startsWith("RCV|")
                        val expDate = if (isNoExpiryGroup) "" else groupKey.removePrefix("EXP|")
                        val rcvHint = if (isNoExpiryGroup) {
                            groupKey.removePrefix("RCV|").takeIf { it != "UNSPECIFIED" }.orEmpty()
                        } else {
                            ""
                        }
                        val worstStatus = when {
                            isNoExpiryGroup -> BatchExpiryStatus.NO_EXPIRY
                            lots.any { it.expiryStatus == BatchExpiryStatus.EXPIRED } -> BatchExpiryStatus.EXPIRED
                            lots.any { it.expiryStatus == BatchExpiryStatus.EXPIRING_SOON } -> BatchExpiryStatus.EXPIRING_SOON
                            else -> BatchExpiryStatus.VALID
                        }
                        ExpiryDateGroupSummary(
                            groupKey = groupKey,
                            expiryDate = expDate,
                            receivedDateHint = rcvHint,
                            uomTotals = uomTotals,
                            batches = lots,
                            status = worstStatus,
                        )
                    }

                val skuBatchComparator = naturalSkuComparator<StockBatch>({ it.sku }, { it.itemName })
                val sortedTableBatches = filtered.sortedWith(
                    Comparator { a, b ->
                        val skuCmp = skuBatchComparator.compare(a, b)
                        if (skuCmp != 0) return@Comparator skuCmp
                        val expCmp = a.expiryDate.ifBlank { "9999-99-99" }
                            .compareTo(b.expiryDate.ifBlank { "9999-99-99" })
                        if (expCmp != 0) return@Comparator expCmp
                        a.batchNumber.compareTo(b.batchNumber, ignoreCase = true)
                    }
                )

                UiState.Success(
                    BatchesUiModel(
                        allBatches = allBatches,
                        filteredBatches = filtered,
                        tableBatches = sortedTableBatches,
                        dateGroups = groups,
                        items = items.sortedWith(naturalSkuComparator({ it.sku }, { it.name })),
                        searchQuery = query,
                        selectedFilter = filter,
                        expiredCount = allBatches.count { it.expiryStatus == BatchExpiryStatus.EXPIRED },
                        expiringSoonCount = allBatches.count { it.expiryStatus == BatchExpiryStatus.EXPIRING_SOON },
                        validCount = allBatches.count { it.expiryStatus == BatchExpiryStatus.VALID },
                        noExpiryCount = allBatches.count { it.expiryStatus == BatchExpiryStatus.NO_EXPIRY },
                    )
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    val dashboardState: StateFlow<UiState<DashboardUiModel>> = combine(
        rawItemsState,
        stockCountDomainBundle,
        rawCountHistoryState,
    ) { rawItems, bundle, rawHistory ->
        val rawBatches = bundle.batches
        val rawWarehouses = bundle.warehouses
        val activeWs = bundle.audit.workspace
        val sessions = bundle.audit.sessions
        val history = (rawHistory as? UiState.Success)?.data?.data ?: _cachedRecentHistory.value
        when {
            rawItems is UiState.Loading && rawBatches is UiState.Loading -> UiState.Loading
            rawItems is UiState.Error -> UiState.Error(rawItems.message)
            else -> {
                val items = (rawItems as? UiState.Success)?.data?.data.orEmpty()
                val batches = (rawBatches as? UiState.Success)?.data?.data.orEmpty()
                val warehouses = (rawWarehouses as? UiState.Success)?.data?.data.orEmpty()

                val batchesByItemId = batches.groupBy { it.itemId }
                val whSummaryMap = linkedMapOf<String, MutableWarehouseAgg>()

                warehouses.forEach { wh ->
                    whSummaryMap[wh.name] = MutableWarehouseAgg(warehouseId = wh.id, warehouseName = wh.name)
                }

                items.forEach { item ->
                    val primaryWh = item.warehouseName.ifBlank { "Unassigned Warehouse" }
                    val agg = whSummaryMap.getOrPut(primaryWh) {
                        MutableWarehouseAgg(warehouseId = item.warehouseId, warehouseName = primaryWh)
                    }
                    agg.skuIds.add(item.id)
                    agg.closingUnits = roundQty3(agg.closingUnits + item.inStockQty)

                    val itemLots = batchesByItemId[item.id].orEmpty()
                    if (itemLots.isNotEmpty()) {
                        itemLots.forEach { lot ->
                            val lotWh = lot.warehouseName.ifBlank { primaryWh }
                            val lotAgg = whSummaryMap.getOrPut(lotWh) {
                                MutableWarehouseAgg(warehouseId = lot.warehouseId, warehouseName = lotWh)
                            }
                            lotAgg.skuIds.add(item.id)
                            lotAgg.countedUnits = roundQty3(lotAgg.countedUnits + lot.quantity)
                            lotAgg.lotCount += 1
                        }
                    } else if (item.physicalCountQty != null) {
                        agg.countedUnits = roundQty3(agg.countedUnits + item.physicalCountQty)
                    }
                }

                val warehouseSummaries = whSummaryMap.values
                    .map {
                        DashboardWarehouseSummary(
                            warehouseId = it.warehouseId,
                            warehouseName = it.warehouseName,
                            skuCount = it.skuIds.size,
                            closingUnits = roundQty3(it.closingUnits),
                            countedUnits = roundQty3(it.countedUnits),
                            lotCount = it.lotCount,
                        )
                    }
                    .sortedWith(
                        compareByDescending<DashboardWarehouseSummary> { it.closingUnits }
                            .thenByDescending { it.countedUnits }
                            .thenBy { it.warehouseName.lowercase() }
                    )

                val batchHealth = DashboardAnalyticsUtils.computeBatchHealthCounts(batches)
                val categorySummaries = DashboardAnalyticsUtils.computeCategorySummaries(items)
                val inventoryAccuracy = DashboardAnalyticsUtils.computeInventoryAccuracy(items, warehouses)
                val dailyAuditTrend = DashboardAnalyticsUtils.computeDailyAuditTrend(history, days = 14)
                val topVarianceTornado = DashboardAnalyticsUtils.computeTopVarianceTornado(items, limit = 8)
                val categories = items.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
                val expiredBatches = batches.filter { it.expiryStatus == BatchExpiryStatus.EXPIRED }
                val expiringSoonBatches = batches.filter { it.expiryStatus == BatchExpiryStatus.EXPIRING_SOON }
                val countedItems = items.filter { it.isCounted }
                val scopeStats = computeSessionScopeStats(items, activeWs)

                UiState.Success(
                    DashboardUiModel(
                        totalSkus = items.size,
                        totalInStockUnits = roundQty3(items.sumOf { it.inStockQty }),
                        outOfStockCount = items.count { it.isOutOfStock },
                        countedSkus = countedItems.size,
                        uncountedSkus = items.size - countedItems.size,
                        matchedSkus = items.count { it.varianceStatus == CountVarianceStatus.MATCH },
                        shortageSkus = items.count { it.varianceStatus == CountVarianceStatus.SHORTAGE },
                        overageSkus = items.count { it.varianceStatus == CountVarianceStatus.OVERAGE },
                        totalCountedUnits = roundQty3(countedItems.sumOf { it.physicalCountQty ?: 0.0 }),
                        netCountVariance = roundQty3(countedItems.sumOf { it.countVariance ?: 0.0 }),
                        inventoryAccuracy = inventoryAccuracy,
                        warehouseSummaries = warehouseSummaries,
                        categorySummaries = categorySummaries,
                        dailyAuditTrend = dailyAuditTrend,
                        topVarianceTornado = topVarianceTornado,
                        totalAuditsRecorded = history.size,
                        recentAudits = history.take(5),
                        validBatchesCount = batchHealth.validCount,
                        expiredBatchesCount = batchHealth.expiredCount,
                        expiringSoonBatchesCount = batchHealth.expiringSoonCount,
                        noExpiryBatchesCount = batchHealth.noExpiryCount,
                        urgentBatches = (expiredBatches + expiringSoonBatches).take(5),
                        warehouseCount = warehouses.size,
                        activeSessionId = activeWs?.activeSessionId.orEmpty(),
                        activeSessionTitle = activeWs?.resolvedSessionTitle ?: "Continuous Stocktake",
                        activeSessionStatus = activeWs?.activeSessionStatus ?: CountSessionStatus.ACTIVE.label,
                        isSessionLocked = activeWs?.isSessionLocked == true,
                        activeSessionScopeLabel = buildSessionScopeLabel(activeWs),
                        sessionCountedSkus = scopeStats.first,
                        sessionTotalSkus = scopeStats.second,
                        blindCountMode = activeWs?.blindCountMode == true,
                        isWorkspaceOwner = activeWs?.ownerId == currentUserId,
                        warehouses = warehouses,
                        categories = categories,
                        countSessions = sessions,
                    )
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading,
        )

    private class MutableWarehouseAgg(
        val warehouseId: String,
        val warehouseName: String,
    ) {
        val skuIds = mutableSetOf<String>()
        var closingUnits: Double = 0.0
        var countedUnits: Double = 0.0
        var lotCount: Int = 0
    }

    init {
        viewModelScope.launch {
            val result = repository.ensureInitialWorkspace()
            result.onSuccess { wsId ->
                _selectedWorkspaceId.compareAndSet(null, wsId)
            }.onFailure { err ->
                Log.w(TAG, "Initial workspace check failed", err)
            }
        }
        viewModelScope.launch {
            var lastSyncedKey: Pair<String, String?>? = null
            activeWorkspace.collect { ws ->
                if (ws != null &&
                    currentUserId in ws.memberUids &&
                    !ws.isMemberBlocked(currentUserId)
                ) {
                    val key = ws.id to ws.memberNames[currentUserId]
                    if (key != lastSyncedKey) {
                        lastSyncedKey = key
                        repository.syncOwnMemberName(ws)
                    }
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _globalTableSearchQuery.value = query
    }

    fun selectWarehouseFilter(warehouseId: String?) {
        _selectedWarehouseFilterId.value = warehouseId
    }

    fun openInventoryWithWarehouse(warehouseId: String) {
        clearInventoryFilters()
        _selectedWarehouseFilterId.value = warehouseId
    }

    fun openInventoryWithCategory(category: String) {
        clearInventoryFilters()
        _selectedCategory.value = category
    }

    fun selectQuickStatusFilter(filter: QuickCountStatusFilter) {
        _quickStatusFilter.value = filter
    }

    fun applyInventoryFilters(
        warehouseId: String?,
        category: String?,
        subCategory: String?,
        location: String?,
        abcClass: AbcPriorityClass?,
        stockFilter: StockFilter,
    ) {
        _selectedWarehouseFilterId.value = warehouseId
        _selectedCategory.value = category
        _selectedSubCategory.value = subCategory
        _selectedLocation.value = location
        _selectedAbcClass.value = abcClass
        _stockFilter.value = stockFilter
    }

    fun clearInventoryFilters() {
        _globalTableSearchQuery.value = ""
        _selectedWarehouseFilterId.value = null
        _selectedCategory.value = null
        _selectedSubCategory.value = null
        _selectedLocation.value = null
        _selectedAbcClass.value = null
        _stockFilter.value = StockFilter.ALL
        _quickStatusFilter.value = QuickCountStatusFilter.ALL
    }

    fun updateBatchSearchQuery(query: String) {
        _batchSearchQuery.value = query
    }

    fun selectBatchFilter(filter: BatchFilter) {
        _batchFilter.value = filter
    }

    fun updateCountSearchQuery(query: String) {
        _globalTableSearchQuery.value = query
    }

    fun selectCountQuickStatusFilter(filter: QuickCountStatusFilter) {
        _countQuickStatusFilter.value = filter
    }

    fun applyStockCountFilters(
        warehouseId: String?,
        category: String?,
        subCategory: String?,
        location: String?,
        abcClass: AbcPriorityClass?,
    ) {
        _countWarehouseFilterId.value = warehouseId
        _countCategory.value = category
        _countSubCategory.value = subCategory
        _countLocation.value = location
        _countAbcClass.value = abcClass
    }

    fun clearStockCountFilters() {
        _globalTableSearchQuery.value = ""
        _countWarehouseFilterId.value = null
        _countCategory.value = null
        _countSubCategory.value = null
        _countLocation.value = null
        _countAbcClass.value = null
        _countQuickStatusFilter.value = QuickCountStatusFilter.ALL
    }

    fun updateHistorySearchQuery(query: String) {
        _historySearchQuery.value = query
    }

    fun selectHistoryVarianceFilter(filter: CountHistoryVarianceFilter) {
        _historyVarianceFilter.value = filter
    }

    fun selectHistoryDateFilter(filter: CountHistoryDateFilter) {
        _historyDateFilter.value = filter
    }

    fun selectHistoryWarehouse(warehouseName: String?) {
        _historyWarehouseName.value = if (_historyWarehouseName.value.equals(warehouseName, ignoreCase = true)) {
            null
        } else {
            warehouseName
        }
    }

    fun selectHistoryItem(itemId: String?) {
        _historyItemId.value = itemId
    }

    fun applyHistoryAdvancedFilters(
        dateFilter: CountHistoryDateFilter,
        customDate: String,
        warehouseName: String?,
        category: String?,
        staffName: String?,
    ) {
        _historyDateFilter.value = dateFilter
        _historyCustomDate.value = if (dateFilter == CountHistoryDateFilter.CUSTOM) customDate.trim() else ""
        _historyWarehouseName.value = warehouseName
        _historyCategory.value = category
        _historyStaffName.value = staffName
    }

    fun clearHistoryFilters() {
        _historySearchQuery.value = ""
        _historyVarianceFilter.value = CountHistoryVarianceFilter.ALL
        _historyDateFilter.value = CountHistoryDateFilter.ALL
        _historyCustomDate.value = ""
        _historyWarehouseName.value = null
        _historyCategory.value = null
        _historyStaffName.value = null
        _historyItemId.value = null
    }

    fun saveWarehouse(
        editingWarehouse: Warehouse?,
        code: String,
        name: String,
        location: String,
        managerName: String,
        isDefault: Boolean,
        notes: String,
        onComplete: () -> Unit,
    ) {
        val workspaceId = activeWorkspace.value?.id ?: return
        val currentWarehouses = (warehousesState.value as? UiState.Success)?.data?.warehouses.orEmpty()
        val currentItems = (inventoryState.value as? UiState.Success)?.data?.items.orEmpty()

        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            val job = launch {
                val res = if (editingWarehouse == null) {
                    repository.addWarehouse(
                        workspaceId = workspaceId,
                        code = code,
                        name = name,
                        location = location,
                        managerName = managerName,
                        isDefault = isDefault,
                        notes = notes,
                        existingWarehouses = currentWarehouses,
                    ).map { Unit }
                } else {
                    repository.updateWarehouse(
                        warehouse = editingWarehouse.copy(
                            code = code,
                            name = name,
                            location = location,
                            managerName = managerName,
                            isDefault = isDefault,
                            notes = notes,
                        ),
                        existingWarehouses = currentWarehouses,
                        linkedItems = currentItems,
                    )
                }
                res.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to save warehouse"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Warehouse saved offline — will sync automatically")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Warehouse saved — syncing to cloud")
                } else {
                    onComplete()
                    _snackbarMessages.tryEmit(
                        if (editingWarehouse == null) "Warehouse added" else "Warehouse updated",
                    )
                }
            }
        }
    }

    fun deleteWarehouse(warehouse: Warehouse, onComplete: () -> Unit = {}) {
        val workspaceId = activeWorkspace.value?.id ?: return
        val currentWarehouses = (warehousesState.value as? UiState.Success)?.data?.warehouses.orEmpty()
        val currentItems = (inventoryState.value as? UiState.Success)?.data?.items.orEmpty()
        val fallback = currentWarehouses.firstOrNull { it.id != warehouse.id && it.isDefault }
            ?: currentWarehouses.firstOrNull { it.id != warehouse.id }

        if (_selectedWarehouseFilterId.value == warehouse.id) {
            _selectedWarehouseFilterId.value = null
        }
        if (_countWarehouseFilterId.value == warehouse.id) {
            _countWarehouseFilterId.value = null
        }
        if (_historyWarehouseName.value.equals(warehouse.name, ignoreCase = true)) {
            _historyWarehouseName.value = null
        }

        viewModelScope.launch {
            val result = withTimeoutOrNull(OFFLINE_GRACE_MS) {
                repository.deleteWarehouse(
                    workspaceId = workspaceId,
                    warehouse = warehouse,
                    linkedItems = currentItems,
                    fallbackWarehouse = fallback,
                )
            }
            onComplete()
            if (result == null && !isOnline.value) {
                _snackbarMessages.tryEmit("Warehouse deletion queued offline")
            } else {
                result?.onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to delete warehouse")
                } ?: _snackbarMessages.tryEmit("Deleted warehouse ${warehouse.name}")
            }
        }
    }

    fun deleteItem(item: InventoryItem, onComplete: () -> Unit = {}) {
        val workspaceId = activeWorkspace.value?.id ?: return
        viewModelScope.launch {
            val result = withTimeoutOrNull(OFFLINE_GRACE_MS) {
                repository.deleteItem(workspaceId, item)
            }
            onComplete()
            if (result == null && !isOnline.value) {
                _snackbarMessages.tryEmit("Deletion queued offline")
            } else {
                result?.onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to delete item")
                } ?: _snackbarMessages.tryEmit("Removed ${item.name}")
            }
        }
    }

    fun deleteSelectedItems(items: List<InventoryItem>, onComplete: () -> Unit = {}) {
        val workspaceId = activeWorkspace.value?.id ?: return
        if (items.isEmpty()) {
            onComplete()
            return
        }
        val allBatches = (rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            var deletedCount = items.size
            val job = launch {
                repository.deleteItems(
                    workspaceId = workspaceId,
                    items = items,
                    linkedBatches = allBatches,
                ).onSuccess { count ->
                    deletedCount = count
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to delete selected items"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Deleted ${items.size} item(s) offline — will sync when online")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Deleting $deletedCount item(s) — syncing to cloud")
                } else {
                    onComplete()
                    _snackbarMessages.tryEmit("Deleted $deletedCount item(s)")
                }
            }
        }
    }

    fun assignWarehouseToItems(
        items: List<InventoryItem>,
        warehouse: Warehouse?,
        onComplete: () -> Unit = {},
    ) {
        val workspaceId = activeWorkspace.value?.id ?: return
        if (items.isEmpty()) {
            onComplete()
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            var updatedCount = items.size
            val job = launch {
                repository.assignItemsWarehouse(
                    workspaceId = workspaceId,
                    items = items,
                    warehouse = warehouse,
                ).onSuccess { count ->
                    updatedCount = count
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to assign warehouse"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Warehouse assignment saved offline — will sync automatically")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    val whLabel = warehouse?.name ?: "Unassigned Warehouse"
                    _snackbarMessages.tryEmit("Assigned $updatedCount item(s) to $whLabel — syncing")
                } else {
                    onComplete()
                    val whLabel = warehouse?.name ?: "Unassigned Warehouse"
                    _snackbarMessages.tryEmit("Assigned $updatedCount item(s) to $whLabel")
                }
            }
        }
    }

    fun assignAbcClassToItems(
        items: List<InventoryItem>,
        abcClass: AbcPriorityClass,
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (ws.ownerId != currentUserId) {
            _snackbarMessages.tryEmit("Only the workspace owner/supervisor can update ABC priority classes")
            return
        }
        if (items.isEmpty()) {
            onComplete()
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            var updatedCount = items.size
            val job = launch {
                repository.assignItemsAbcClass(
                    workspaceId = ws.id,
                    items = items,
                    abcClass = abcClass,
                ).onSuccess { count ->
                    updatedCount = count
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to assign ABC priority class"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Tagged $updatedCount SKU(s) as Class ${abcClass.code} offline — will sync")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Tagged $updatedCount SKU(s) as Class ${abcClass.code} — syncing")
                } else {
                    onComplete()
                    _snackbarMessages.tryEmit("Tagged $updatedCount SKU(s) as Class ${abcClass.code} (${abcClass.cadenceLabel})")
                }
            }
        }
    }

    fun toggleBlindCountMode(enabled: Boolean) {
        val ws = activeWorkspace.value ?: return
        if (ws.ownerId != currentUserId) {
            _snackbarMessages.tryEmit("Only the workspace owner can change Blind Count Mode")
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            val result = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) {
                repository.setBlindCountMode(ws.id, enabled)
            }
            _isMutating.value = false
            if (result == null && wasOffline) {
                _snackbarMessages.tryEmit(
                    if (enabled) "Blind Count Mode enabled offline — will sync"
                    else "Blind Count Mode disabled offline — will sync"
                )
            } else {
                result?.onSuccess {
                    _snackbarMessages.tryEmit(
                        if (enabled) "Blind Count Mode enabled for team"
                        else "Blind Count Mode turned off"
                    )
                }?.onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to update Blind Count Mode")
                }
            }
        }
    }

    fun startNewCountSession(
        title: String,
        scopeWarehouse: Warehouse?,
        scopeCategory: String?,
        scopeAbcClass: AbcPriorityClass? = null,
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (ws.ownerId != currentUserId) {
            _snackbarMessages.tryEmit("Only the workspace owner can start a new count session")
            return
        }
        val allItems = (rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            val job = launch {
                repository.startNewCountSession(
                    workspaceId = ws.id,
                    title = title,
                    scopeWarehouse = scopeWarehouse,
                    scopeCategory = scopeCategory,
                    scopeAbcClass = scopeAbcClass,
                    allItems = allItems,
                    previousSessionId = ws.activeSessionId,
                ).onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to start count session"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Started \"$title\" offline — will sync when online")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Started \"$title\" — resetting item statuses")
                } else {
                    onComplete()
                    _snackbarMessages.tryEmit("Started \"$title\" (past Count History preserved)")
                }
            }
        }
    }

    fun toggleCountSessionLock(locked: Boolean, onComplete: () -> Unit = {}) {
        val ws = activeWorkspace.value ?: return
        if (ws.ownerId != currentUserId) {
            _snackbarMessages.tryEmit("Only the workspace owner can lock or unlock count sessions")
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            val result = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) {
                repository.setCountSessionLocked(
                    workspaceId = ws.id,
                    sessionId = ws.activeSessionId,
                    locked = locked,
                )
            }
            _isMutating.value = false
            onComplete()
            if (result == null && wasOffline) {
                _snackbarMessages.tryEmit(
                    if (locked) "Session locked offline — counts frozen"
                    else "Session unlocked offline — counting resumed"
                )
            } else {
                result?.onSuccess {
                    _snackbarMessages.tryEmit(
                        if (locked) "Session finalized & locked — physical counts read-only"
                        else "Session unlocked — counting reopened"
                    )
                }?.onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to update session lock")
                }
            }
        }
    }

    fun savePhysicalCount(
        item: InventoryItem,
        countedQty: Double?,
        goodCountQty: Double? = null,
        damagedCountQty: Double? = null,
        locationCounts: List<LocationCountBreakdown> = item.locationCounts,
        packageSummary: String = "",
        notes: String = "",
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (ws.isSessionLocked) {
            _snackbarMessages.tryEmit("Current count session is locked — unlock or start a new session")
            return
        }
        val workspaceId = ws.id
        val itemBatches = (rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
            .filter { it.itemId == item.id }
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            val job = launch {
                repository.savePhysicalCount(
                    workspaceId = workspaceId,
                    item = item,
                    countedQty = countedQty,
                    goodCountQty = goodCountQty,
                    damagedCountQty = damagedCountQty,
                    sessionId = ws.activeSessionId,
                    sessionTitle = ws.resolvedSessionTitle,
                    batchesForItem = itemBatches,
                    locationCounts = locationCounts,
                    packageSummary = packageSummary,
                    notes = notes,
                ).onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to save physical count"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Physical count saved offline — will sync automatically")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Count queued — syncing ${item.sku} to cloud")
                } else {
                    onComplete()
                    val msg = if (countedQty == null) {
                        "Cleared physical count for ${item.sku}"
                    } else {
                        "Saved count ${formatQty(countedQty)} ${item.uom} for ${item.sku}"
                    }
                    _snackbarMessages.tryEmit(msg)
                }
            }
        }
    }

    fun sendTeamMessage(
        text: String,
        tag: MessageTagPriority,
        taggedItems: List<InventoryItem>,
        onComplete: () -> Unit = {},
    ) {
        val workspaceId = activeWorkspace.value?.id ?: return
        if (text.isBlank() && taggedItems.isEmpty()) return
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            val job = launch {
                repository.sendTeamMessage(
                    workspaceId = workspaceId,
                    text = text,
                    tag = tag,
                    taggedItems = taggedItems,
                ).onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to send team note"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Note queued offline — will sync when online")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Note queued — syncing to team chat")
                } else {
                    onComplete()
                }
            }
        }
    }

    fun deleteTeamMessage(
        message: TeamMessage,
        onComplete: () -> Unit = {},
    ) {
        val workspaceId = activeWorkspace.value?.id ?: return
        if (message.senderUid != currentUserId || message.id.isBlank()) {
            _snackbarMessages.tryEmit("You can only delete your own chat messages")
            onComplete()
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            val job = launch {
                repository.deleteTeamMessage(
                    workspaceId = workspaceId,
                    messageId = message.id,
                ).onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to delete message"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Message deletion queued offline")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Deleting message — syncing")
                } else {
                    onComplete()
                    _snackbarMessages.tryEmit("Message deleted")
                }
            }
        }
    }

    fun buildPhysicalCountCsvBytes(): ByteArray {
        val items = (rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
        val batchesByItem = (rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
            .groupBy { it.itemId }
        return PhysicalCountCsvExporter.exportBytesWithBom(items, batchesByItem)
    }

    suspend fun buildCountHistoryCsvBytes(filteredOnly: Boolean = false): ByteArray {
        val records = if (filteredOnly) {
            (countHistoryState.value as? UiState.Success)?.data?.filteredRecords
                ?: _cachedRecentHistory.value
        } else {
            val cached = _cachedRecentHistory.value
            if (cached.isNotEmpty()) {
                cached
            } else {
                val wsId = activeWorkspace.value?.id
                if (wsId.isNullOrBlank()) emptyList()
                else repository.fetchWorkspaceCountHistoryOnce(wsId).also {
                    if (it.isNotEmpty()) _cachedRecentHistory.value = it
                }
            }
        }
        return PhysicalCountCsvExporter.exportHistoryBytesWithBom(records)
    }

    fun saveBatch(
        editingBatch: StockBatch?,
        item: InventoryItem,
        batchNumber: String,
        receivedDate: String = StockBatch.todayIsoDate(),
        manufactureDate: String = "",
        expiryDate: String = "",
        quantity: Double,
        uom: String,
        packageSummary: String = "",
        notes: String,
        warehouseId: String = item.warehouseId,
        warehouseName: String = item.warehouseName,
        syncItemPhysicalCount: Boolean = false,
        onComplete: () -> Unit,
    ) {
        val ws = activeWorkspace.value ?: return
        if (syncItemPhysicalCount && ws.isSessionLocked) {
            _snackbarMessages.tryEmit("Current count session is locked — unlock or start a new session")
            return
        }
        val workspaceId = ws.id
        val existingBatchesForItem = (rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
            .filter { it.itemId == item.id }
        val resolvedWhId = warehouseId.ifBlank { item.warehouseId }
        val resolvedWhName = warehouseName.ifBlank { item.warehouseName }
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            val job = launch {
                val res = if (editingBatch == null) {
                    repository.addBatch(
                        workspaceId = workspaceId,
                        item = item,
                        batchNumber = batchNumber,
                        receivedDate = receivedDate,
                        manufactureDate = manufactureDate,
                        expiryDate = expiryDate,
                        quantity = quantity,
                        uom = uom,
                        packageSummary = packageSummary,
                        notes = notes,
                        warehouseId = resolvedWhId,
                        warehouseName = resolvedWhName,
                        existingBatchesForItem = existingBatchesForItem,
                        syncItemPhysicalCount = syncItemPhysicalCount,
                        sessionId = ws.activeSessionId,
                        sessionTitle = ws.resolvedSessionTitle,
                    ).map { Unit }
                } else {
                    repository.updateBatch(
                        batch = editingBatch.copy(
                            itemName = item.name,
                            sku = item.sku,
                            warehouseId = resolvedWhId,
                            warehouseName = resolvedWhName,
                            batchNumber = batchNumber,
                            receivedDate = receivedDate,
                            manufactureDate = manufactureDate,
                            expiryDate = expiryDate,
                            quantity = quantity,
                            uom = uom,
                            packageSummary = packageSummary,
                            notes = notes,
                        ),
                        existingBatchesForItem = existingBatchesForItem,
                        syncItemPhysicalCount = syncItemPhysicalCount,
                        item = item,
                        sessionId = ws.activeSessionId,
                        sessionTitle = ws.resolvedSessionTitle,
                    )
                }
                res.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to save batch"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Batch saved offline — will sync automatically")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                if (errorMsg != null) {
                    _snackbarMessages.tryEmit(errorMsg!!)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Batch queued — syncing to cloud")
                } else {
                    onComplete()
                    val msg = when {
                        syncItemPhysicalCount && editingBatch == null -> "Batch added & physical count updated"
                        syncItemPhysicalCount -> "Batch & physical count updated"
                        editingBatch == null -> "Batch lot added"
                        else -> "Batch lot updated"
                    }
                    _snackbarMessages.tryEmit(msg)
                }
            }
        }
    }

    fun deleteBatch(
        batch: StockBatch,
        syncItemPhysicalCount: Boolean = false,
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (syncItemPhysicalCount && ws.isSessionLocked) {
            _snackbarMessages.tryEmit("Current count session is locked — unlock or start a new session")
            return
        }
        val workspaceId = ws.id
        val existingBatchesForItem = (rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
            .filter { it.itemId == batch.itemId }
        val item = (rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
            .firstOrNull { it.id == batch.itemId }
        viewModelScope.launch {
            val result = withTimeoutOrNull(OFFLINE_GRACE_MS) {
                repository.deleteBatch(
                    workspaceId = workspaceId,
                    batch = batch,
                    existingBatchesForItem = existingBatchesForItem,
                    syncItemPhysicalCount = syncItemPhysicalCount,
                    item = item,
                    sessionId = ws.activeSessionId,
                    sessionTitle = ws.resolvedSessionTitle,
                )
            }
            onComplete()
            if (result == null && !isOnline.value) {
                _snackbarMessages.tryEmit("Batch deletion queued offline")
            } else {
                result?.onFailure { err ->
                    _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to delete batch")
                } ?: _snackbarMessages.tryEmit(
                    if (syncItemPhysicalCount) "Deleted batch ${batch.batchNumber} & updated count"
                    else "Deleted batch ${batch.batchNumber}",
                )
            }
        }
    }

    fun switchWorkspace(workspace: Workspace) {
        _selectedWorkspaceId.value = workspace.id
        _cachedRecentHistory.value = emptyList()
        _historyPendingSummary.value = 0 to false
        _messagesPendingSummary.value = 0 to false
        clearInventoryFilters()
        clearStockCountFilters()
        _batchSearchQuery.value = ""
        clearHistoryFilters()
        viewModelScope.launch {
            repository.switchActiveWorkspace(workspace.id)
        }
    }

    private fun matchesQuickStatus(
        item: InventoryItem,
        filter: QuickCountStatusFilter,
    ): Boolean = matchesQuickCountStatus(item, filter)

    fun createTeamWorkspace(name: String, onComplete: () -> Unit) {
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.createWorkspace(name)
            _isMutating.value = false
            result.onSuccess { ws ->
                _selectedWorkspaceId.value = ws.id
                onComplete()
                _snackbarMessages.tryEmit("Created \"${ws.name}\" · Code: ${ws.joinCode}")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Failed to create workspace")
            }
        }
    }

    fun joinTeamWorkspace(code: String, onComplete: () -> Unit) {
        if (!isOnline.value) {
            _snackbarMessages.tryEmit("Connect to internet once to join a new team workspace")
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.joinWorkspaceByCode(code)
            _isMutating.value = false
            result.onSuccess { ws ->
                _selectedWorkspaceId.value = ws.id
                onComplete()
                _snackbarMessages.tryEmit("Joined team workspace \"${ws.name}\"")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Could not join workspace")
            }
        }
    }

    fun renameActiveWorkspace(newName: String, onComplete: () -> Unit) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.renameWorkspace(ws.id, ws.joinCode, newName)
            _isMutating.value = false
            result.onSuccess {
                onComplete()
                _snackbarMessages.tryEmit("Workspace renamed")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Rename failed")
            }
        }
    }

    fun toggleMemberBlocked(targetUid: String, blocked: Boolean) {
        val ws = activeWorkspace.value ?: return
        val memberName = ws.memberDisplayName(targetUid)
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.setMemberBlocked(ws, targetUid, blocked)
            _isMutating.value = false
            result.onSuccess {
                _snackbarMessages.tryEmit(
                    if (blocked) "Blocked $memberName from accessing workspace"
                    else "Restored access for $memberName",
                )
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to update member access")
            }
        }
    }

    fun setAllTeamMembersBlocked(blocked: Boolean) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.setAllNonOwnerMembersBlocked(ws, blocked)
            _isMutating.value = false
            result.onSuccess {
                _snackbarMessages.tryEmit(
                    if (blocked) "Blocked all non-admin team members"
                    else "Unblocked all team members",
                )
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to update team access")
            }
        }
    }

    fun removeWorkspaceMember(targetUid: String, onComplete: () -> Unit = {}) {
        val ws = activeWorkspace.value ?: return
        val memberName = ws.memberDisplayName(targetUid)
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.removeMemberFromWorkspace(ws, targetUid)
            _isMutating.value = false
            result.onSuccess {
                onComplete()
                _snackbarMessages.tryEmit("Removed $memberName from ${ws.name}")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to remove team member")
            }
        }
    }

    fun updateTeamAllowedModules(modules: List<String>, onComplete: () -> Unit = {}) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.updateTeamAllowedModules(ws, modules)
            _isMutating.value = false
            result.onSuccess {
                onComplete()
                _snackbarMessages.tryEmit("Updated team member module access")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to save permissions")
            }
        }
    }

    fun leaveActiveWorkspace(onComplete: () -> Unit = {}) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.leaveWorkspace(ws)
            _isMutating.value = false
            result.onSuccess {
                _selectedWorkspaceId.value = null
                _cachedRecentHistory.value = emptyList()
                onComplete()
                _snackbarMessages.tryEmit("Left workspace \"${ws.name}\"")
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to leave workspace")
            }
        }
    }

    private fun buildSessionScopeLabel(workspace: Workspace?): String {
        if (workspace == null) return ""
        return buildList {
            if (workspace.activeSessionScopeWarehouseName.isNotBlank()) {
                add(workspace.activeSessionScopeWarehouseName)
            }
            if (workspace.activeSessionScopeCategory.isNotBlank()) {
                add(workspace.activeSessionScopeCategory)
            }
            if (workspace.activeSessionScopeAbcClass.isNotBlank()) {
                add("Class ${workspace.activeSessionScopeAbcClass}")
            }
        }.joinToString(" · ")
    }

    private fun computeSessionScopeStats(
        items: List<InventoryItem>,
        workspace: Workspace?,
    ): Pair<Int, Int> {
        val whId = workspace?.activeSessionScopeWarehouseId.orEmpty()
        val cat = workspace?.activeSessionScopeCategory.orEmpty()
        val abc = workspace?.activeSessionScopeAbcClass.orEmpty()
        val scoped = items.filter { item ->
            val matchesWh = whId.isBlank() ||
                item.warehouseId == whId ||
                item.locationCounts.any { it.warehouseId == whId }
            val matchesCat = cat.isBlank() ||
                item.category.equals(cat, ignoreCase = true)
            val matchesAbc = abc.isBlank() ||
                item.resolvedAbcClass.code.equals(abc, ignoreCase = true)
            matchesWh && matchesCat && matchesAbc
        }
        return scoped.count { it.isCounted } to scoped.size
    }

    private fun computeCutoffMillis(dateFilter: CountHistoryDateFilter): Long? {
        val daysBack = dateFilter.daysBack ?: return null
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (daysBack > 0L) {
                add(Calendar.DAY_OF_YEAR, -daysBack.toInt())
            }
        }
        return cal.timeInMillis
    }

    private fun unwrapFirestoreOrThrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    override fun onCleared() {
        super.onCleared()
        networkMonitor.unregister()
    }

    private companion object {
        const val TAG = "InventoryVM"
        const val STOP_TIMEOUT_MS = 5000L
        const val OFFLINE_GRACE_MS = 500L
        const val ONLINE_MUTATION_TIMEOUT_MS = 6000L
    }
}

internal fun matchesQuickCountStatus(
    item: InventoryItem,
    filter: QuickCountStatusFilter,
): Boolean = when (filter) {
    QuickCountStatusFilter.ALL -> true
    QuickCountStatusFilter.PENDING -> item.varianceStatus == CountVarianceStatus.UNCOUNTED
    QuickCountStatusFilter.SHORT -> item.varianceStatus == CountVarianceStatus.SHORTAGE
    QuickCountStatusFilter.EXTRA -> item.varianceStatus == CountVarianceStatus.OVERAGE
    QuickCountStatusFilter.MATCHED -> item.varianceStatus == CountVarianceStatus.MATCH
}

