package com.example.ui.inventory

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ChatScanCacheManager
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
import com.example.util.AbcClassAnalytics
import com.example.util.AuditAndMergeUtils
import com.example.util.AuditReadinessReport
import com.example.util.ConditionSplitSummary
import com.example.util.DailyAuditTrendPoint
import com.example.util.DashboardAnalyticsUtils
import com.example.util.DashboardCategorySummary
import com.example.util.DeltaSyncMergeUtils
import com.example.util.DocumentScanImageProcessor
import com.example.util.InMemorySyncCursorStore
import com.example.util.InventorySearchUtils.searchAndSort
import com.example.util.LocationStockSummary
import com.example.util.OfflinePaginationUtils
import com.example.util.OperatorAuditSummary
import com.example.util.ReorderAndExpiryAlertsSummary
import com.example.util.SharedScanPageInput
import com.example.util.SharedScanUtils
import com.example.util.SyncCollectionCursor
import com.example.util.SyncCursorStore
import com.example.util.TeamPerformanceRow
import com.example.util.VarianceTornadoEntry
import com.example.util.WarehouseMatchUtils
import com.example.util.NetworkMonitor
import com.example.util.PhysicalCountCsvExporter
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.naturalSkuComparator
import com.example.util.QuantityAndSortUtils.roundQty3
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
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
    val abcClassSummaries: List<AbcClassAnalytics> = emptyList(),
    val topLocations: List<LocationStockSummary> = emptyList(),
    val operatorSummaries: List<OperatorAuditSummary> = emptyList(),
    val conditionSplit: ConditionSplitSummary = ConditionSplitSummary(),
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
    val isSupervisorOrOwner: Boolean = false,
    val reorderAndExpiryAlerts: ReorderAndExpiryAlertsSummary = ReorderAndExpiryAlertsSummary(),
    val teamPerformanceRows: List<TeamPerformanceRow> = emptyList(),
    val warehouses: List<Warehouse> = emptyList(),
    val categories: List<String> = emptyList(),
    val countSessions: List<CountSession> = emptyList(),
    val warehousesError: String? = null,
    val batchesError: String? = null,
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
    val varianceTolerancePct: Double = Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT,
    val isWorkspaceOwner: Boolean = false,
    val isSupervisorOrOwner: Boolean = false,
    val currentUserId: String = "",
    val countSessions: List<CountSession> = emptyList(),
    val auditReadinessReport: AuditReadinessReport = AuditReadinessReport(),
    val totalFilteredCount: Int = filteredItems.size,
    val hasMoreItems: Boolean = false,
    val hasMoreLocal: Boolean = false,
    val isOfflineCacheEnd: Boolean = false,
    val isLoadingMore: Boolean = false,
    val warehousesError: String? = null,
    val batchesError: String? = null,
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
    val totalFilteredCount: Int = filteredRecords.size,
    val hasMoreItems: Boolean = false,
    val hasMoreLocal: Boolean = false,
    val isOfflineCacheEnd: Boolean = false,
    val isLoadingMore: Boolean = false,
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
    val blindCountMode: Boolean = false,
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
    val isSupervisorOrOwner: Boolean = false,
    val activeSessionTitle: String = "Continuous Stocktake",
    val totalFilteredCount: Int = filteredItems.size,
    val hasMoreItems: Boolean = false,
    val hasMoreLocal: Boolean = false,
    val isOfflineCacheEnd: Boolean = false,
    val isLoadingMore: Boolean = false,
    val warehousesError: String? = null,
    val batchesError: String? = null,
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
    val loadedSkusCount: Int = 0,
    val isSupervisorOrOwner: Boolean = false,
    val isSessionLocked: Boolean = false,
    val hasMoreItems: Boolean = false,
    val isOfflineCacheEnd: Boolean = false,
    val isLoadingMore: Boolean = false,
    val syncErrorMessage: String? = null,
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
    val primaryFefoBatchIds: Set<String> = emptySet(),
    val dateGroups: List<ExpiryDateGroupSummary> = emptyList(),
    val items: List<InventoryItem> = emptyList(),
    val searchQuery: String = "",
    val selectedFilter: BatchFilter = BatchFilter.ALL,
    val expiredCount: Int = 0,
    val expiringSoonCount: Int = 0,
    val validCount: Int = 0,
    val noExpiryCount: Int = 0,
    val isSupervisorOrOwner: Boolean = false,
    val totalFilteredCount: Int = tableBatches.size,
    val hasMoreItems: Boolean = false,
    val hasMoreLocal: Boolean = false,
    val isOfflineCacheEnd: Boolean = false,
    val isLoadingMore: Boolean = false,
    val syncErrorMessage: String? = null,
)

data class ActivityFeedUiModel(
    val events: List<StockActivity> = emptyList(),
    val totalLoadedCount: Int = events.size,
    val hasMoreItems: Boolean = false,
    val hasMoreLocal: Boolean = false,
    val isOfflineCacheEnd: Boolean = false,
    val isLoadingMore: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class InventoryViewModel(
    private val repository: InventoryRepository,
    private val currentUserId: String,
    private val networkMonitor: NetworkMonitor,
    private val syncCursorStore: SyncCursorStore = InMemorySyncCursorStore(),
    private val chatScanCacheManager: ChatScanCacheManager? = null,
) : ViewModel() {

    private val _selectedWorkspaceId = MutableStateFlow<String?>(null)
    private val _inventorySearchQuery = MutableStateFlow("")
    private val debouncedInventorySearchQuery = _inventorySearchQuery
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
    private val _stockCountSearchQuery = MutableStateFlow("")
    private val debouncedStockCountSearchQuery = _stockCountSearchQuery
        .debounce { query -> if (query.isEmpty()) 0L else 300L }
        .distinctUntilChanged()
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

    // --- Cache-First, 20-Item Pagination & Delta Sync State ---
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private val _lastSyncWallTimeMs = MutableStateFlow<Long?>(null)
    val lastSyncWallTimeMs: StateFlow<Long?> = _lastSyncWallTimeMs.asStateFlow()
    private val _lastDeltaSummary = MutableStateFlow("")
    val lastDeltaSummary: StateFlow<String> = _lastDeltaSummary.asStateFlow()

    private val _inventoryVisibleLimit = MutableStateFlow(PAGE_SIZE)
    private val _stockCountVisibleLimit = MutableStateFlow(PAGE_SIZE)
    private val _batchesVisibleLimit = MutableStateFlow(PAGE_SIZE)
    private val _historyVisibleLimit = MutableStateFlow(PAGE_SIZE)
    private val _activityVisibleLimit = MutableStateFlow(PAGE_SIZE)

    private val _hasMoreServerItems = MutableStateFlow(false)
    private val _hasMoreServerBatches = MutableStateFlow(false)
    private val _hasMoreServerHistory = MutableStateFlow(false)
    private val _hasMoreServerActivity = MutableStateFlow(false)

    private val _isLoadingMoreInventory = MutableStateFlow(false)
    private val _isLoadingMoreStockCount = MutableStateFlow(false)
    private val _isLoadingMoreBatches = MutableStateFlow(false)
    private val _isLoadingMoreHistory = MutableStateFlow(false)
    private val _isLoadingMoreActivity = MutableStateFlow(false)
    private val _isSharingScan = MutableStateFlow(false)
    val isSharingScan: StateFlow<Boolean> = _isSharingScan.asStateFlow()
    private val _warehouseFilterStateVersion = MutableStateFlow(0)

    private var loadedWorkspaceId: String? = null
    private var activeLoadJob: Job? = null
    private var itemsLastServerSnapshot: DocumentSnapshot? = null
    private var itemsLastDocId: String? = null
    private var batchesLastServerSnapshot: DocumentSnapshot? = null
    private var batchesLastDocId: String? = null
    private var historyLastServerSnapshot: DocumentSnapshot? = null
    private var activityLastServerSnapshot: DocumentSnapshot? = null
    private val queriedWarehouseFilters = mutableSetOf<String>()
    private val inFlightWarehouseFilters = mutableSetOf<String>()
    private val warehouseLastSnapshots = mutableMapOf<String, DocumentSnapshot?>()
    private val warehouseHasMoreMap = mutableMapOf<String, Boolean>()
    private val warehouseIdExhausted = mutableSetOf<String>()
    private val warehouseNameLastSnapshots = mutableMapOf<String, DocumentSnapshot?>()
    private val warehouseNameHasMoreMap = mutableMapOf<String, Boolean>()
    private val globalItemsPageFetchMutex = Mutex()
    private val fullHydrationMutex = Mutex()
    private val expiredScanCleanupAttemptedWorkspaces =
        java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var _dashboardListenerActive = false

    val currentUid: String
        get() = currentUserId

    fun setLazyListenersActive(
        historyActive: Boolean,
        chatActive: Boolean,
        activityActive: Boolean = false,
        dashboardActive: Boolean = false,
    ) {
        if (_historyListenerActive.value != historyActive) {
            _historyListenerActive.value = historyActive
            if (historyActive) {
                ensureHistoryPageLoadedFromCacheOrServer()
            }
        }
        if (_chatListenerActive.value != chatActive) {
            _chatListenerActive.value = chatActive
            if (chatActive) {
                viewModelScope.launch {
                    ensureFullCatalogLoaded(includeBatches = false, includeHistory = false)
                }
            }
        }
        if (_activityListenerActive.value != activityActive) {
            _activityListenerActive.value = activityActive
            if (activityActive) {
                ensureActivityPageLoadedFromCacheOrServer()
            }
        }
        if (_dashboardListenerActive != dashboardActive) {
            _dashboardListenerActive = dashboardActive
            if (dashboardActive) {
                viewModelScope.launch {
                    ensureFullCatalogLoaded(includeBatches = true, includeHistory = true)
                }
            }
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
        .onEach { list ->
            val manager = chatScanCacheManager
            if (manager != null) {
                val accessibleIds = list
                    .filter { ws -> currentUserId in ws.memberUids && !ws.isMemberBlocked(currentUserId) }
                    .map { it.id }
                    .toSet()
                withContext(Dispatchers.IO) {
                    manager.clearAllExcept(accessibleIds)
                }
            }
        }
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

    private val _rawWarehousesState =
        MutableStateFlow<UiState<SyncSnapshot<List<Warehouse>>>>(UiState.Loading)
    private val rawWarehousesState: StateFlow<UiState<SyncSnapshot<List<Warehouse>>>> =
        _rawWarehousesState.asStateFlow()
    private val _warehousesSyncError = MutableStateFlow<String?>(null)

    private val _rawItemsState =
        MutableStateFlow<UiState<SyncSnapshot<List<InventoryItem>>>>(UiState.Loading)
    private val rawItemsState: StateFlow<UiState<SyncSnapshot<List<InventoryItem>>>> =
        _rawItemsState.asStateFlow()

    private val _rawBatchesState =
        MutableStateFlow<UiState<SyncSnapshot<List<StockBatch>>>>(UiState.Loading)
    private val rawBatchesState: StateFlow<UiState<SyncSnapshot<List<StockBatch>>>> =
        _rawBatchesState.asStateFlow()
    private val _batchesSyncError = MutableStateFlow<String?>(null)

    private val _rawCountHistoryState =
        MutableStateFlow<UiState<SyncSnapshot<List<CountHistory>>>>(UiState.Loading)
    private val rawCountHistoryState: StateFlow<UiState<SyncSnapshot<List<CountHistory>>>> =
        _rawCountHistoryState.asStateFlow()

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
                            val manager = chatScanCacheManager
                            if (manager != null) {
                                val activeSharedIds = snapshot.data
                                    .filter { it.hasSharedScan && it.id.isNotBlank() }
                                    .map { it.id }
                                    .toSet()
                                withContext(Dispatchers.IO) {
                                    manager.pruneMissingMessages(workspaceId, activeSharedIds)
                                }
                            }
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

    private val _rawCountSessionsState = MutableStateFlow<List<CountSession>>(emptyList())
    private val rawCountSessionsState: StateFlow<List<CountSession>> =
        _rawCountSessionsState.asStateFlow()

    private val _rawActivityState = MutableStateFlow<UiState<List<StockActivity>>>(UiState.Loading)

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
        activeWorkspace,
    ) { rawMsgs, rawItems, activeWs ->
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
                        blindCountMode = activeWs?.blindCountMode == true,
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
        debouncedInventorySearchQuery,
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
        val warehousesSyncError: String? = null,
        val batchesSyncError: String? = null,
    )

    private val auxiliarySyncErrors = combine(
        _warehousesSyncError,
        _batchesSyncError,
        ::Pair,
    )

    private val stockCountDomainBundle = combine(
        rawWarehousesState,
        rawBatchesState,
        auditContextFlow,
        auxiliarySyncErrors,
    ) { rawWarehouses, rawBatches, audit, syncErrors ->
        StockCountDomainBundle(
            warehouses = rawWarehouses,
            batches = rawBatches,
            audit = audit,
            warehousesSyncError = syncErrors.first,
            batchesSyncError = syncErrors.second,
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

    private data class PageControlState(
        val visibleLimit: Int,
        val hasMoreServer: Boolean,
        val isLoadingMore: Boolean,
        val isOnline: Boolean,
    )

    private fun computeTabHasMoreServer(warehouseFilterId: String?, globalHasMore: Boolean): Boolean {
        val cleanWhId = warehouseFilterId?.trim().orEmpty()
        if (cleanWhId.isBlank()) return globalHasMore
        if (!globalHasMore) return false
        if (cleanWhId !in queriedWarehouseFilters) return true
        return warehouseHasMoreMap[cleanWhId] == true || warehouseNameHasMoreMap[cleanWhId] == true
    }

    private val inventoryHasMoreServerFlow = combine(
        _hasMoreServerItems,
        _selectedWarehouseFilterId,
        _warehouseFilterStateVersion,
    ) { globalHasMore, whId, _ ->
        computeTabHasMoreServer(whId, globalHasMore)
    }

    private val inventoryPageControl = combine(
        _inventoryVisibleLimit,
        inventoryHasMoreServerFlow,
        _isLoadingMoreInventory,
        isOnline,
    ) { limit, hasMoreServer, loading, online ->
        PageControlState(limit, hasMoreServer, loading, online)
    }

    val inventoryState: StateFlow<UiState<InventoryUiModel>> = combine(
        rawItemsState,
        stockCountDomainBundle,
        filterCriteria,
        inventoryPageControl,
    ) { rawItems, bundle, criteria, pageControl ->
        val rawWarehouses = bundle.warehouses
        val rawBatches = bundle.batches
        val activeWs = bundle.audit.workspace
        when (rawItems) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawItems.message)
            is UiState.Success -> {
                val snapshot = rawItems.data
                val warehouses = (rawWarehouses as? UiState.Success)?.data?.data.orEmpty()
                val allItems = WarehouseMatchUtils.enrichItemsWarehouseDisplayNames(snapshot.data, warehouses)
                val warehouseLocationById = warehouses.associate { it.id to it.location }
                val allBatches = (rawBatches as? UiState.Success)?.data?.data.orEmpty()
                val batchesByItemId = allBatches.groupBy { it.itemId }
                    .mapValues { (_, list) -> AuditAndMergeUtils.sortBatchesFefo(list) }
                val pendingCount = allItems.count { it.hasPendingWrites }
                val filtered = searchAndSort(
                    sortedBaseItems = allItems,
                    query = criteria.query,
                    skuSelector = { it.sku },
                    nameSelector = { it.name },
                ) { item ->
                    val matchesWarehouse = WarehouseMatchUtils.itemMatchesWarehouseFilter(
                        item = item,
                        targetWarehouseId = criteria.warehouseId,
                        warehouses = warehouses,
                        batchesForItem = batchesByItemId[item.id].orEmpty(),
                    )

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
                        StockFilter.VARIANCE -> item.countVariance?.let { !isZeroQty(it) } == true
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
                    varianceSkus = allItems.count { item ->
                        item.countVariance?.let { !isZeroQty(it) } == true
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

                val pageSlice = OfflinePaginationUtils.sliceLocalPage(
                    allFilteredItems = filtered,
                    visibleLimit = pageControl.visibleLimit,
                    hasMoreServer = pageControl.hasMoreServer,
                    isOnline = pageControl.isOnline,
                    pageSize = PAGE_SIZE,
                )
                UiState.Success(
                    InventoryUiModel(
                        items = allItems,
                        filteredItems = pageSlice.visibleItems,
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
                        isSupervisorOrOwner = activeWs?.isSupervisorOrOwner(currentUserId) == true,
                        activeSessionTitle = activeWs?.resolvedSessionTitle ?: "Continuous Stocktake",
                        totalFilteredCount = pageSlice.totalFilteredCount,
                        hasMoreItems = pageSlice.hasMoreItems,
                        hasMoreLocal = pageSlice.hasMoreLocal,
                        isOfflineCacheEnd = pageSlice.isOfflineCacheEnd,
                        isLoadingMore = pageControl.isLoadingMore,
                        warehousesError = (rawWarehouses as? UiState.Error)?.message ?: bundle.warehousesSyncError,
                        batchesError = (rawBatches as? UiState.Error)?.message ?: bundle.batchesSyncError,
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
        debouncedStockCountSearchQuery,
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

    private val stockCountHasMoreServerFlow = combine(
        _hasMoreServerItems,
        _countWarehouseFilterId,
        _warehouseFilterStateVersion,
    ) { globalHasMore, whId, _ ->
        computeTabHasMoreServer(whId, globalHasMore)
    }

    private val stockCountPageControl = combine(
        _stockCountVisibleLimit,
        stockCountHasMoreServerFlow,
        _isLoadingMoreStockCount,
        isOnline,
    ) { limit, hasMoreServer, loading, online ->
        PageControlState(limit, hasMoreServer, loading, online)
    }

    val stockCountState: StateFlow<UiState<StockCountUiModel>> = combine(
        rawItemsState,
        stockCountDomainBundle,
        countFilterCriteria,
        stockCountPageControl,
    ) { rawItems, bundle, criteria, pageControl ->
        val rawBatches = bundle.batches
        val rawWarehouses = bundle.warehouses
        val activeWs = bundle.audit.workspace
        val sessions = bundle.audit.sessions
        when (rawItems) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawItems.message)
            is UiState.Success -> {
                val allBatches = (rawBatches as? UiState.Success)?.data?.data.orEmpty()
                val batchesByItemId = allBatches.groupBy { it.itemId }
                    .mapValues { (_, list) -> AuditAndMergeUtils.sortBatchesFefo(list) }
                val warehouses = (rawWarehouses as? UiState.Success)?.data?.data.orEmpty()
                val allItems = WarehouseMatchUtils.enrichItemsWarehouseDisplayNames(rawItems.data.data, warehouses)
                val warehouseLocationById = warehouses.associate { it.id to it.location }

                val filtered = searchAndSort(
                    sortedBaseItems = allItems,
                    query = criteria.query,
                    skuSelector = { it.sku },
                    nameSelector = { it.name },
                ) { item ->
                    val itemBatches = batchesByItemId[item.id].orEmpty()
                    val matchesWarehouse = WarehouseMatchUtils.itemMatchesWarehouseFilter(
                        item = item,
                        targetWarehouseId = criteria.warehouseId,
                        warehouses = warehouses,
                        batchesForItem = itemBatches,
                    )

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
                val auditReport = AuditAndMergeUtils.buildAuditReadinessReport(
                    items = allItems,
                    batchesByItemId = batchesByItemId,
                    activeWorkspace = activeWs,
                )

                val pageSlice = OfflinePaginationUtils.sliceLocalPage(
                    allFilteredItems = filtered,
                    visibleLimit = pageControl.visibleLimit,
                    hasMoreServer = pageControl.hasMoreServer,
                    isOnline = pageControl.isOnline,
                    pageSize = PAGE_SIZE,
                )
                UiState.Success(
                    StockCountUiModel(
                        allItems = allItems,
                        filteredItems = pageSlice.visibleItems,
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
                        varianceTolerancePct = activeWs?.resolvedVarianceTolerancePct
                            ?: Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT,
                        isWorkspaceOwner = activeWs?.ownerId == currentUserId,
                        isSupervisorOrOwner = activeWs?.isSupervisorOrOwner(currentUserId) == true,
                        currentUserId = currentUserId,
                        countSessions = sessions,
                        auditReadinessReport = auditReport,
                        totalFilteredCount = pageSlice.totalFilteredCount,
                        hasMoreItems = pageSlice.hasMoreItems,
                        hasMoreLocal = pageSlice.hasMoreLocal,
                        isOfflineCacheEnd = pageSlice.isOfflineCacheEnd,
                        isLoadingMore = pageControl.isLoadingMore,
                        warehousesError = (rawWarehouses as? UiState.Error)?.message ?: bundle.warehousesSyncError,
                        batchesError = (rawBatches as? UiState.Error)?.message ?: bundle.batchesSyncError,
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

    private val historyPageControl = combine(
        _historyVisibleLimit,
        _hasMoreServerHistory,
        _isLoadingMoreHistory,
        isOnline,
    ) { limit, hasMoreServer, loading, online ->
        PageControlState(limit, hasMoreServer, loading, online)
    }

    val countHistoryState: StateFlow<UiState<CountHistoryUiModel>> = combine(
        rawCountHistoryState,
        rawItemsState,
        rawWarehousesState,
        historyFilterCriteria,
        historyPageControl,
    ) { rawHistory, rawItems, rawWarehouses, criteria, pageControl ->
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
                val dateFormatter = historyFilterDateFormat.get()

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
                                entry.countedAt?.toDate()?.let { dateFormatter?.format(it) } == customDateTarget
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
                val pageSlice = OfflinePaginationUtils.sliceLocalPage(
                    allFilteredItems = filtered,
                    visibleLimit = pageControl.visibleLimit,
                    hasMoreServer = pageControl.hasMoreServer,
                    isOnline = pageControl.isOnline,
                    pageSize = PAGE_SIZE,
                )
                UiState.Success(
                    CountHistoryUiModel(
                        allRecords = allRecords,
                        filteredRecords = pageSlice.visibleItems,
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
                        totalFilteredCount = pageSlice.totalFilteredCount,
                        hasMoreItems = pageSlice.hasMoreItems,
                        hasMoreLocal = pageSlice.hasMoreLocal,
                        isOfflineCacheEnd = pageSlice.isOfflineCacheEnd,
                        isLoadingMore = pageControl.isLoadingMore,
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
        inventoryPageControl,
        activeWorkspace,
        _warehousesSyncError,
    ) { rawWh, rawItems, pageControl, activeWs, whSyncError ->
        when (rawWh) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawWh.message)
            is UiState.Success -> {
                val warehouses = rawWh.data.data.sortedWith(
                    compareByDescending<Warehouse> { it.isDefault }
                        .thenBy { it.name.lowercase() }
                )
                val items = (rawItems as? UiState.Success)?.data?.data.orEmpty()
                val aggregates = WarehouseMatchUtils.computeWarehouseAggregates(items, warehouses)
                UiState.Success(
                    WarehousesUiModel(
                        warehouses = warehouses,
                        itemCountByWarehouse = aggregates.itemCountByWarehouse,
                        stockUnitsByWarehouse = aggregates.stockUnitsByWarehouse,
                        unassignedItemsCount = aggregates.unassignedItemsCount,
                        loadedSkusCount = items.size,
                        isSupervisorOrOwner = activeWs?.isSupervisorOrOwner(currentUserId) == true,
                        isSessionLocked = activeWs?.isSessionLocked == true,
                        hasMoreItems = pageControl.hasMoreServer && pageControl.isOnline,
                        isOfflineCacheEnd = pageControl.hasMoreServer && !pageControl.isOnline,
                        isLoadingMore = pageControl.isLoadingMore,
                        syncErrorMessage = whSyncError,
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

    private val activityPageControl = combine(
        _activityVisibleLimit,
        _hasMoreServerActivity,
        _isLoadingMoreActivity,
        isOnline,
    ) { limit, hasMoreServer, loading, online ->
        PageControlState(limit, hasMoreServer, loading, online)
    }

    val hasMoreActivity: StateFlow<Boolean> = combine(
        _rawActivityState,
        activityPageControl,
    ) { state, pageControl ->
        val list = (state as? UiState.Success)?.data ?: return@combine false
        OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = list,
            visibleLimit = pageControl.visibleLimit,
            hasMoreServer = pageControl.hasMoreServer,
            isOnline = pageControl.isOnline,
            pageSize = PAGE_SIZE,
        ).hasMoreItems
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = false,
    )

    val isLoadingMoreActivity: StateFlow<Boolean> = _isLoadingMoreActivity.asStateFlow()

    val activityState: StateFlow<UiState<ActivityFeedUiModel>> = combine(
        _rawActivityState,
        activityPageControl,
    ) { raw, pageControl ->
        when (raw) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(raw.message)
            is UiState.Success -> {
                val pageSlice = OfflinePaginationUtils.sliceLocalPage(
                    allFilteredItems = raw.data,
                    visibleLimit = pageControl.visibleLimit,
                    hasMoreServer = pageControl.hasMoreServer,
                    isOnline = pageControl.isOnline,
                    pageSize = PAGE_SIZE,
                )
                UiState.Success(
                    ActivityFeedUiModel(
                        events = pageSlice.visibleItems,
                        totalLoadedCount = pageSlice.totalFilteredCount,
                        hasMoreItems = pageSlice.hasMoreItems,
                        hasMoreLocal = pageSlice.hasMoreLocal,
                        isOfflineCacheEnd = pageSlice.isOfflineCacheEnd,
                        isLoadingMore = pageControl.isLoadingMore,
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

    private val batchesPageControl = combine(
        _batchesVisibleLimit,
        _hasMoreServerBatches,
        _isLoadingMoreBatches,
        isOnline,
    ) { limit, hasMoreServer, loading, online ->
        PageControlState(limit, hasMoreServer, loading, online)
    }

    val batchesState: StateFlow<UiState<BatchesUiModel>> = combine(
        rawBatchesState,
        rawItemsState,
        debouncedBatchSearchQuery,
        _batchFilter,
        combine(batchesPageControl, activeWorkspace, _batchesSyncError) { pc, ws, err -> Triple(pc, ws, err) },
    ) { rawBatches, rawItems, query, filter, (pageControl, activeWs, batchesSyncError) ->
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

                val primaryFefoBatchIds = AuditAndMergeUtils.findPrimaryFefoBatchIdsByItemId(allBatches)
                val skuBatchComparator = naturalSkuComparator<StockBatch>({ it.sku }, { it.itemName })
                val sortedTableBatches = filtered.sortedWith(
                    Comparator { a, b ->
                        val skuCmp = skuBatchComparator.compare(a, b)
                        if (skuCmp != 0) return@Comparator skuCmp
                        val aHasExp = a.expiryDate.isNotBlank()
                        val bHasExp = b.expiryDate.isNotBlank()
                        if (aHasExp != bHasExp) return@Comparator if (aHasExp) -1 else 1
                        val expCmp = a.expiryDate.ifBlank { "9999-99-99" }
                            .compareTo(b.expiryDate.ifBlank { "9999-99-99" })
                        if (expCmp != 0) return@Comparator expCmp
                        val recCmp = a.receivedDate.ifBlank { "9999-99-99" }
                            .compareTo(b.receivedDate.ifBlank { "9999-99-99" })
                        if (recCmp != 0) return@Comparator recCmp
                        a.batchNumber.compareTo(b.batchNumber, ignoreCase = true)
                    }
                )

                val pageSlice = OfflinePaginationUtils.sliceLocalPage(
                    allFilteredItems = sortedTableBatches,
                    visibleLimit = pageControl.visibleLimit,
                    hasMoreServer = pageControl.hasMoreServer,
                    isOnline = pageControl.isOnline,
                    pageSize = PAGE_SIZE,
                )
                UiState.Success(
                    BatchesUiModel(
                        allBatches = allBatches,
                        filteredBatches = filtered,
                        tableBatches = pageSlice.visibleItems,
                        primaryFefoBatchIds = primaryFefoBatchIds,
                        dateGroups = groups,
                        items = items.sortedWith(naturalSkuComparator({ it.sku }, { it.name })),
                        searchQuery = query,
                        selectedFilter = filter,
                        expiredCount = allBatches.count { it.expiryStatus == BatchExpiryStatus.EXPIRED },
                        expiringSoonCount = allBatches.count { it.expiryStatus == BatchExpiryStatus.EXPIRING_SOON },
                        validCount = allBatches.count { it.expiryStatus == BatchExpiryStatus.VALID },
                        noExpiryCount = allBatches.count { it.expiryStatus == BatchExpiryStatus.NO_EXPIRY },
                        isSupervisorOrOwner = activeWs?.isSupervisorOrOwner(currentUserId) == true,
                        totalFilteredCount = pageSlice.totalFilteredCount,
                        hasMoreItems = pageSlice.hasMoreItems,
                        hasMoreLocal = pageSlice.hasMoreLocal,
                        isOfflineCacheEnd = pageSlice.isOfflineCacheEnd,
                        isLoadingMore = pageControl.isLoadingMore,
                        syncErrorMessage = batchesSyncError,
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
                    whSummaryMap["id:${wh.id}"] = MutableWarehouseAgg(
                        warehouseId = wh.id,
                        warehouseName = wh.name.trim().ifBlank { "Warehouse ${wh.id}" },
                    )
                }

                items.forEach { item ->
                    val (bucketKey, bucketWhId, bucketWhName) = WarehouseMatchUtils.dashboardBucketKey(
                        warehouseId = item.warehouseId,
                        warehouseName = item.warehouseName,
                        warehouses = warehouses,
                    )
                    val agg = whSummaryMap.getOrPut(bucketKey) {
                        MutableWarehouseAgg(warehouseId = bucketWhId, warehouseName = bucketWhName)
                    }
                    agg.skuIds.add(item.id)
                    agg.closingUnits = roundQty3(agg.closingUnits + item.inStockQty)

                    val itemLots = batchesByItemId[item.id].orEmpty()
                    if (itemLots.isNotEmpty()) {
                        itemLots.forEach { lot ->
                            val hasLotWh = lot.warehouseId.isNotBlank() || lot.warehouseName.isNotBlank()
                            val (lotKey, lotWhId, lotWhName) = if (hasLotWh) {
                                WarehouseMatchUtils.dashboardBucketKey(
                                    warehouseId = lot.warehouseId,
                                    warehouseName = lot.warehouseName,
                                    warehouses = warehouses,
                                )
                            } else {
                                Triple(bucketKey, bucketWhId, bucketWhName)
                            }
                            val lotAgg = whSummaryMap.getOrPut(lotKey) {
                                MutableWarehouseAgg(warehouseId = lotWhId, warehouseName = lotWhName)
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
                val abcClassSummaries = DashboardAnalyticsUtils.computeAbcClassAnalytics(items)
                val topLocations = DashboardAnalyticsUtils.computeTopLocations(items, limit = 6)
                val operatorSummaries = DashboardAnalyticsUtils.computeOperatorAuditSummaries(history, limit = 5)
                val conditionSplit = DashboardAnalyticsUtils.computeConditionSplit(items)
                val categories = items.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
                val expiredBatches = batches.filter { it.expiryStatus == BatchExpiryStatus.EXPIRED }
                val expiringSoonBatches = batches.filter { it.expiryStatus == BatchExpiryStatus.EXPIRING_SOON }
                val countedItems = items.filter { it.isCounted }
                val scopeStats = computeSessionScopeStats(items, activeWs)
                val reorderAndExpiryAlerts = DashboardAnalyticsUtils.computeReorderAndExpiryAlerts(items, batches)
                val teamPerformanceRows = DashboardAnalyticsUtils.computeSessionTeamPerformance(items, history, activeWs)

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
                        abcClassSummaries = abcClassSummaries,
                        topLocations = topLocations,
                        operatorSummaries = operatorSummaries,
                        conditionSplit = conditionSplit,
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
                        isSupervisorOrOwner = activeWs?.isSupervisorOrOwner(currentUserId) == true,
                        reorderAndExpiryAlerts = reorderAndExpiryAlerts,
                        teamPerformanceRows = teamPerformanceRows,
                        warehouses = warehouses,
                        categories = categories,
                        countSessions = sessions,
                        warehousesError = (rawWarehouses as? UiState.Error)?.message ?: bundle.warehousesSyncError,
                        batchesError = (rawBatches as? UiState.Error)?.message ?: bundle.batchesSyncError,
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
            accessibleWorkspaceIdFlow.collect { workspaceId ->
                if (workspaceId == null) {
                    activeLoadJob?.cancel()
                    loadedWorkspaceId = null
                    resetPaginationCursors()
                    _rawWarehousesState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
                    _rawItemsState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
                    _rawBatchesState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
                    _rawCountHistoryState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
                    _rawActivityState.value = UiState.Success(emptyList())
                    _rawCountSessionsState.value = emptyList()
                    _lastSyncWallTimeMs.value = null
                    _lastDeltaSummary.value = ""
                } else if (loadedWorkspaceId != workspaceId) {
                    loadedWorkspaceId = workspaceId
                    resetPaginationCursors()
                    activeLoadJob?.cancel()
                    activeLoadJob = launch {
                        loadWorkspaceCacheFirst(workspaceId)
                    }
                }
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
        viewModelScope.launch {
            var wasOffline = !isOnline.value
            isOnline.collect { online ->
                if (online && wasOffline) {
                    if (accessibleWorkspaceIdFlow.value != null) {
                        refreshActiveWorkspaceInternal(silent = true)
                    }
                }
                wasOffline = !online
            }
        }
        viewModelScope.launch {
            combine(activeWorkspace, _chatListenerActive, isOnline) { ws, chatActive, online ->
                Triple(ws, chatActive, online)
            }.collect { (ws, chatActive, online) ->
                if (chatActive &&
                    online &&
                    ws != null &&
                    currentUserId in ws.memberUids &&
                    !ws.isMemberBlocked(currentUserId) &&
                    ws.isSupervisorOrOwner(currentUserId) &&
                    expiredScanCleanupAttemptedWorkspaces.add(ws.id)
                ) {
                    launch {
                        val deletedCount = repository.cleanupExpiredSharedScans(ws)
                        if (deletedCount > 0) {
                            val manager = chatScanCacheManager
                            val currentSharedIds = (rawMessagesState.value as? UiState.Success)
                                ?.data?.data
                                ?.filter { it.hasSharedScan && it.id.isNotBlank() }
                                ?.map { it.id }
                                ?.toSet()
                            if (manager != null && currentSharedIds != null) {
                                withContext(Dispatchers.IO) {
                                    manager.pruneMissingMessages(ws.id, currentSharedIds)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun resetPaginationCursors() {
        itemsLastServerSnapshot = null
        itemsLastDocId = null
        batchesLastServerSnapshot = null
        batchesLastDocId = null
        historyLastServerSnapshot = null
        activityLastServerSnapshot = null
        queriedWarehouseFilters.clear()
        inFlightWarehouseFilters.clear()
        warehouseLastSnapshots.clear()
        warehouseHasMoreMap.clear()
        warehouseIdExhausted.clear()
        warehouseNameLastSnapshots.clear()
        warehouseNameHasMoreMap.clear()
        _warehouseFilterStateVersion.value += 1
        _dashboardListenerActive = false
        _inventoryVisibleLimit.value = PAGE_SIZE
        _stockCountVisibleLimit.value = PAGE_SIZE
        _batchesVisibleLimit.value = PAGE_SIZE
        _historyVisibleLimit.value = PAGE_SIZE
        _activityVisibleLimit.value = PAGE_SIZE
        _hasMoreServerItems.value = false
        _hasMoreServerBatches.value = false
        _hasMoreServerHistory.value = false
        _hasMoreServerActivity.value = false
        _isLoadingMoreInventory.value = false
        _isLoadingMoreStockCount.value = false
        _isLoadingMoreBatches.value = false
        _isLoadingMoreHistory.value = false
        _isLoadingMoreActivity.value = false
        _warehousesSyncError.value = null
        _batchesSyncError.value = null
    }

    private suspend fun loadWorkspaceCacheFirst(workspaceId: String) {
        _lastSyncWallTimeMs.value = syncCursorStore.getLastSyncWallTimeMs(currentUserId, workspaceId)

        // Step 1: Read from local Firestore cache first (0 network reads)
        val itemsCache = runCatching { repository.fetchWorkspaceItemsFromCache(workspaceId) }.getOrNull()
        val batchesCache = runCatching { repository.fetchWorkspaceBatchesFromCache(workspaceId) }.getOrNull()
        val warehousesCache = runCatching { repository.fetchWorkspaceWarehousesFromCache(workspaceId) }.getOrNull()
        val historyCache = runCatching { repository.fetchWorkspaceCountHistoryFromCache(workspaceId) }.getOrNull()
        val activityCache = runCatching { repository.fetchWorkspaceActivityFromCache(workspaceId) }.getOrNull()
        val sessionsCache = runCatching { repository.fetchWorkspaceCountSessionsFromCache(workspaceId) }.getOrNull()

        var anyCacheData = false
        if (itemsCache != null && itemsCache.items.isNotEmpty()) {
            anyCacheData = true
            _rawItemsState.value = UiState.Success(
                SyncSnapshot(itemsCache.items, isFromCache = true, hasPendingWrites = itemsCache.hasPendingWrites)
            )
            itemsLastServerSnapshot = itemsCache.lastSnapshot
            itemsLastDocId = itemsCache.lastSnapshot?.id
            _hasMoreServerItems.value = !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS)
        }
        if (batchesCache != null && batchesCache.items.isNotEmpty()) {
            anyCacheData = true
            _batchesSyncError.value = null
            _rawBatchesState.value = UiState.Success(
                SyncSnapshot(batchesCache.items, isFromCache = true, hasPendingWrites = batchesCache.hasPendingWrites)
            )
            batchesLastServerSnapshot = batchesCache.lastSnapshot
            batchesLastDocId = batchesCache.lastSnapshot?.id
            _hasMoreServerBatches.value = !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.BATCHES)
        }
        if (warehousesCache != null && warehousesCache.items.isNotEmpty()) {
            anyCacheData = true
            _warehousesSyncError.value = null
            _rawWarehousesState.value = UiState.Success(
                SyncSnapshot(warehousesCache.items, isFromCache = true, hasPendingWrites = warehousesCache.hasPendingWrites)
            )
        }
        if (historyCache != null && historyCache.items.isNotEmpty()) {
            anyCacheData = true
            _cachedRecentHistory.value = historyCache.items
            _historyPendingSummary.value =
                historyCache.items.count { it.hasPendingWrites } to historyCache.hasPendingWrites
            _rawCountHistoryState.value = UiState.Success(
                SyncSnapshot(historyCache.items, isFromCache = true, hasPendingWrites = historyCache.hasPendingWrites)
            )
            historyLastServerSnapshot = historyCache.lastSnapshot
            _hasMoreServerHistory.value = !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY)
        }
        if (activityCache != null && activityCache.items.isNotEmpty()) {
            anyCacheData = true
            _rawActivityState.value = UiState.Success(activityCache.items)
            activityLastServerSnapshot = activityCache.lastSnapshot
            _hasMoreServerActivity.value = !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ACTIVITY)
        }
        if (sessionsCache != null && sessionsCache.items.isNotEmpty()) {
            anyCacheData = true
            _rawCountSessionsState.value = sessionsCache.items
        }

        // Step 2: Only hit network (limit 20 per collection) for collections missing from local cache AND only when online
        var fetchedFromServer = false
        val online = isOnline.value
        if (itemsCache == null || itemsCache.items.isEmpty()) {
            val incomplete = !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS)
            if (online && incomplete) {
                runCatching {
                    repository.fetchWorkspaceItemsPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                }.onSuccess { page ->
                    fetchedFromServer = true
                    val sorted = DeltaSyncMergeUtils.mergeItemsById(emptyList(), page.items)
                    _rawItemsState.value = UiState.Success(
                        SyncSnapshot(sorted, isFromCache = page.isFromCache, hasPendingWrites = page.hasPendingWrites)
                    )
                    itemsLastServerSnapshot = page.lastSnapshot
                    itemsLastDocId = page.lastSnapshot?.id
                    _hasMoreServerItems.value = page.hasMore
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS, !page.hasMore)
                    saveCollectionCursor(workspaceId, SyncCollectionCursor.ITEMS, page.maxTimestamp)
                }.onFailure { err ->
                    val root = unwrapFirestoreOrThrow(err)
                    Log.w(TAG, "Initial items page failed", root)
                    if (_rawItemsState.value is UiState.Loading) {
                        _rawItemsState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
                    }
                }
            } else {
                _hasMoreServerItems.value = incomplete
                _rawItemsState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
            }
        }

        if (batchesCache == null || batchesCache.items.isEmpty()) {
            val incomplete = !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.BATCHES)
            if (online && incomplete) {
                runCatching {
                    repository.fetchWorkspaceBatchesPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                }.onSuccess { page ->
                    fetchedFromServer = true
                    _batchesSyncError.value = null
                    val sorted = DeltaSyncMergeUtils.mergeBatchesById(emptyList(), page.items)
                    _rawBatchesState.value = UiState.Success(
                        SyncSnapshot(sorted, isFromCache = page.isFromCache, hasPendingWrites = page.hasPendingWrites)
                    )
                    batchesLastServerSnapshot = page.lastSnapshot
                    batchesLastDocId = page.lastSnapshot?.id
                    _hasMoreServerBatches.value = page.hasMore
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.BATCHES, !page.hasMore)
                    saveCollectionCursor(workspaceId, SyncCollectionCursor.BATCHES, page.maxTimestamp)
                }.onFailure { err ->
                    val root = unwrapFirestoreOrThrow(err)
                    Log.w(TAG, "Initial batches page failed", root)
                    val msg = root.localizedMessage ?: "Failed to load batches/expiry lots"
                    _batchesSyncError.value = msg
                    if (_rawBatchesState.value is UiState.Loading) {
                        _rawBatchesState.value = UiState.Error(msg)
                    }
                }
            } else {
                _batchesSyncError.value = null
                _hasMoreServerBatches.value = incomplete
                _rawBatchesState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
            }
        }

        if (warehousesCache == null || warehousesCache.items.isEmpty()) {
            if (online && !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.WAREHOUSES)) {
                runCatching {
                    repository.fetchWorkspaceWarehousesServer(workspaceId, pageSize = 100L)
                }.onSuccess { page ->
                    fetchedFromServer = true
                    _warehousesSyncError.value = null
                    _rawWarehousesState.value = UiState.Success(
                        SyncSnapshot(page.items, isFromCache = page.isFromCache, hasPendingWrites = page.hasPendingWrites)
                    )
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.WAREHOUSES, !page.hasMore)
                    saveCollectionCursor(workspaceId, SyncCollectionCursor.WAREHOUSES, page.maxTimestamp)
                }.onFailure { err ->
                    val root = unwrapFirestoreOrThrow(err)
                    Log.w(TAG, "Initial warehouses fetch failed", root)
                    val msg = root.localizedMessage ?: "Failed to load warehouses"
                    _warehousesSyncError.value = msg
                    if (_rawWarehousesState.value is UiState.Loading) {
                        _rawWarehousesState.value = UiState.Error(msg)
                    }
                }
            } else {
                _warehousesSyncError.value = null
                _rawWarehousesState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
            }
        }

        if (historyCache == null || historyCache.items.isEmpty()) {
            val incomplete = !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY)
            if (online && incomplete) {
                runCatching {
                    repository.fetchWorkspaceCountHistoryPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                }.onSuccess { page ->
                    fetchedFromServer = true
                    _cachedRecentHistory.value = page.items
                    _historyPendingSummary.value =
                        page.items.count { it.hasPendingWrites } to page.hasPendingWrites
                    _rawCountHistoryState.value = UiState.Success(
                        SyncSnapshot(page.items, isFromCache = page.isFromCache, hasPendingWrites = page.hasPendingWrites)
                    )
                    historyLastServerSnapshot = page.lastSnapshot
                    _hasMoreServerHistory.value = page.hasMore
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY, !page.hasMore)
                    saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_HISTORY, page.maxTimestamp)
                }.onFailure {
                    if (_rawCountHistoryState.value is UiState.Loading) {
                        _rawCountHistoryState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
                    }
                }
            } else {
                _hasMoreServerHistory.value = incomplete
                _rawCountHistoryState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = true, hasPendingWrites = false))
            }
        }

        if (sessionsCache == null || sessionsCache.items.isEmpty()) {
            if (online && !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_SESSIONS)) {
                runCatching {
                    repository.fetchWorkspaceCountSessionsServer(workspaceId, pageSize = PAGE_SIZE.toLong())
                }.onSuccess { page ->
                    fetchedFromServer = true
                    _rawCountSessionsState.value = page.items
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_SESSIONS, !page.hasMore)
                    saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_SESSIONS, page.maxTimestamp)
                }
            }
        }

        if (activityCache == null || activityCache.items.isEmpty()) {
            _hasMoreServerActivity.value =
                !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ACTIVITY)
            _rawActivityState.value = UiState.Success(emptyList())
        }

        if (fetchedFromServer) {
            val now = System.currentTimeMillis()
            syncCursorStore.saveLastSyncWallTimeMs(currentUserId, workspaceId, now)
            _lastSyncWallTimeMs.value = now
            _lastDeltaSummary.value = "Loaded initial page from cloud (cached locally)"
        } else if (anyCacheData && _lastDeltaSummary.value.isBlank()) {
            _lastDeltaSummary.value = "Loaded from local device cache (0 network reads)"
        } else if (!online && !anyCacheData && _lastDeltaSummary.value.isBlank()) {
            _lastDeltaSummary.value = "Offline · Local cache empty"
        }
    }

    private fun saveCollectionCursor(
        workspaceId: String,
        collection: SyncCollectionCursor,
        candidate: Timestamp?,
    ) {
        val fallback = candidate ?: Timestamp((System.currentTimeMillis() / 1000L - 30L).coerceAtLeast(0L), 0)
        syncCursorStore.saveCursorTimestamp(currentUserId, workspaceId, collection, fallback)
    }

    private fun ensureHistoryPageLoadedFromCacheOrServer() {
        val workspaceId = accessibleWorkspaceIdFlow.value ?: return
        val current = (_rawCountHistoryState.value as? UiState.Success)?.data?.data.orEmpty()
        if (current.isNotEmpty() || syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY)) {
            return
        }
        viewModelScope.launch {
            val cached = runCatching { repository.fetchWorkspaceCountHistoryFromCache(workspaceId) }.getOrNull()
            if (cached != null && cached.items.isNotEmpty()) {
                _cachedRecentHistory.value = cached.items
                _rawCountHistoryState.value = UiState.Success(SyncSnapshot(cached.items, true, cached.hasPendingWrites))
                historyLastServerSnapshot = cached.lastSnapshot
                return@launch
            }
            if (!isOnline.value) return@launch
            runCatching {
                repository.fetchWorkspaceCountHistoryPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
            }.onSuccess { page ->
                _cachedRecentHistory.value = page.items
                _historyPendingSummary.value = page.items.count { it.hasPendingWrites } to page.hasPendingWrites
                _rawCountHistoryState.value = UiState.Success(SyncSnapshot(page.items, page.isFromCache, page.hasPendingWrites))
                historyLastServerSnapshot = page.lastSnapshot
                _hasMoreServerHistory.value = page.hasMore
                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY, !page.hasMore)
                saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_HISTORY, page.maxTimestamp)
            }
        }
    }

    private fun ensureActivityPageLoadedFromCacheOrServer() {
        val workspaceId = accessibleWorkspaceIdFlow.value ?: return
        val current = (_rawActivityState.value as? UiState.Success)?.data.orEmpty()
        if (current.isNotEmpty() || syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ACTIVITY)) {
            return
        }
        viewModelScope.launch {
            val cached = runCatching { repository.fetchWorkspaceActivityFromCache(workspaceId) }.getOrNull()
            if (cached != null && cached.items.isNotEmpty()) {
                _rawActivityState.value = UiState.Success(cached.items)
                activityLastServerSnapshot = cached.lastSnapshot
                return@launch
            }
            if (!isOnline.value) return@launch
            runCatching {
                repository.fetchWorkspaceActivityPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
            }.onSuccess { page ->
                _rawActivityState.value = UiState.Success(page.items)
                activityLastServerSnapshot = page.lastSnapshot
                _hasMoreServerActivity.value = page.hasMore
                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ACTIVITY, !page.hasMore)
                saveCollectionCursor(workspaceId, SyncCollectionCursor.ACTIVITY, page.maxTimestamp)
            }
        }
    }

    private fun syncStateFromLocalCache(
        workspaceId: String,
        items: Boolean = false,
        batches: Boolean = false,
        warehouses: Boolean = false,
        history: Boolean = false,
        sessions: Boolean = false,
        activity: Boolean = false,
        delayMs: Long = 0L,
    ) {
        viewModelScope.launch {
            if (delayMs > 0L) delay(delayMs)
            if (accessibleWorkspaceIdFlow.value != workspaceId) return@launch
            if (items) {
                runCatching { repository.fetchWorkspaceItemsFromCache(workspaceId) }.onSuccess { res ->
                    _rawItemsState.value = UiState.Success(
                        SyncSnapshot(res.items, isFromCache = true, hasPendingWrites = res.hasPendingWrites)
                    )
                    if (res.lastSnapshot != null) {
                        itemsLastServerSnapshot = res.lastSnapshot
                        itemsLastDocId = res.lastSnapshot.id
                    }
                }
            }
            if (batches) {
                runCatching { repository.fetchWorkspaceBatchesFromCache(workspaceId) }.onSuccess { res ->
                    _rawBatchesState.value = UiState.Success(
                        SyncSnapshot(res.items, isFromCache = true, hasPendingWrites = res.hasPendingWrites)
                    )
                    if (res.lastSnapshot != null) {
                        batchesLastServerSnapshot = res.lastSnapshot
                        batchesLastDocId = res.lastSnapshot.id
                    }
                }
            }
            if (warehouses) {
                runCatching { repository.fetchWorkspaceWarehousesFromCache(workspaceId) }.onSuccess { res ->
                    _rawWarehousesState.value = UiState.Success(
                        SyncSnapshot(res.items, isFromCache = true, hasPendingWrites = res.hasPendingWrites)
                    )
                }
            }
            if (history) {
                runCatching { repository.fetchWorkspaceCountHistoryFromCache(workspaceId) }.onSuccess { res ->
                    _cachedRecentHistory.value = res.items
                    _historyPendingSummary.value = res.items.count { it.hasPendingWrites } to res.hasPendingWrites
                    _rawCountHistoryState.value = UiState.Success(
                        SyncSnapshot(res.items, isFromCache = true, hasPendingWrites = res.hasPendingWrites)
                    )
                    if (res.lastSnapshot != null) {
                        historyLastServerSnapshot = res.lastSnapshot
                    }
                }
            }
            if (sessions) {
                runCatching { repository.fetchWorkspaceCountSessionsFromCache(workspaceId) }.onSuccess { res ->
                    _rawCountSessionsState.value = res.items
                }
            }
            if (activity) {
                runCatching { repository.fetchWorkspaceActivityFromCache(workspaceId) }.onSuccess { res ->
                    _rawActivityState.value = UiState.Success(res.items)
                    if (res.lastSnapshot != null) {
                        activityLastServerSnapshot = res.lastSnapshot
                    }
                }
            }
        }
    }

    suspend fun ensureFullCatalogLoaded(
        includeBatches: Boolean = false,
        includeHistory: Boolean = false,
    ) {
        val workspaceId = accessibleWorkspaceIdFlow.value ?: return
        if (!isOnline.value) return
        fullHydrationMutex.withLock {
            if (accessibleWorkspaceIdFlow.value != workspaceId) return
            val needItems = _hasMoreServerItems.value ||
                !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS)
            val needBatches = includeBatches && (
                _hasMoreServerBatches.value ||
                    !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.BATCHES)
                )
            val needHistory = includeHistory && (
                _hasMoreServerHistory.value ||
                    !syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY)
                )
            if (!needItems && !needBatches && !needHistory) return

            try {
                if (needItems) {
                    val fullItems = repository.fetchAllWorkspaceItemsServer(workspaceId)
                    val pendingLocal = (_rawItemsState.value as? UiState.Success)?.data?.data
                        ?.filter { it.hasPendingWrites }.orEmpty()
                    val merged = DeltaSyncMergeUtils.mergeItemsById(pendingLocal, fullItems.items)
                    _rawItemsState.value = UiState.Success(
                        SyncSnapshot(
                            data = merged,
                            isFromCache = false,
                            hasPendingWrites = merged.any { it.hasPendingWrites } || fullItems.hasPendingWrites,
                        )
                    )
                    if (fullItems.lastSnapshot != null) {
                        itemsLastServerSnapshot = fullItems.lastSnapshot
                        itemsLastDocId = fullItems.lastSnapshot.id
                    }
                    _hasMoreServerItems.value = false
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS, true)
                    saveCollectionCursor(workspaceId, SyncCollectionCursor.ITEMS, fullItems.maxTimestamp)
                }
                if (needBatches) {
                    val fullBatches = repository.fetchAllWorkspaceBatchesServer(workspaceId)
                    val pendingLocal = (_rawBatchesState.value as? UiState.Success)?.data?.data
                        ?.filter { it.hasPendingWrites }.orEmpty()
                    val merged = DeltaSyncMergeUtils.mergeBatchesById(pendingLocal, fullBatches.items)
                    _batchesSyncError.value = null
                    _rawBatchesState.value = UiState.Success(
                        SyncSnapshot(
                            data = merged,
                            isFromCache = false,
                            hasPendingWrites = merged.any { it.hasPendingWrites } || fullBatches.hasPendingWrites,
                        )
                    )
                    if (fullBatches.lastSnapshot != null) {
                        batchesLastServerSnapshot = fullBatches.lastSnapshot
                        batchesLastDocId = fullBatches.lastSnapshot.id
                    }
                    _hasMoreServerBatches.value = false
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.BATCHES, true)
                    saveCollectionCursor(workspaceId, SyncCollectionCursor.BATCHES, fullBatches.maxTimestamp)
                }
                if (needHistory) {
                    val fullHistory = repository.fetchAllWorkspaceCountHistoryServer(workspaceId)
                    val pendingLocal = (_rawCountHistoryState.value as? UiState.Success)?.data?.data
                        ?.filter { it.hasPendingWrites }.orEmpty()
                    val merged = DeltaSyncMergeUtils.mergeHistoryById(pendingLocal, fullHistory.items)
                    _cachedRecentHistory.value = merged
                    _historyPendingSummary.value =
                        merged.count { it.hasPendingWrites } to (merged.any { it.hasPendingWrites } || fullHistory.hasPendingWrites)
                    _rawCountHistoryState.value = UiState.Success(
                        SyncSnapshot(
                            data = merged,
                            isFromCache = false,
                            hasPendingWrites = merged.any { it.hasPendingWrites } || fullHistory.hasPendingWrites,
                        )
                    )
                    if (fullHistory.lastSnapshot != null) {
                        historyLastServerSnapshot = fullHistory.lastSnapshot
                    }
                    _hasMoreServerHistory.value = false
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY, true)
                    saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_HISTORY, fullHistory.maxTimestamp)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Full workspace on-demand hydration failed", e)
            }
        }
    }

    suspend fun resolveItemForDeepLink(itemId: String): InventoryItem? {
        val cleanId = itemId.trim()
        if (cleanId.isBlank()) return null
        val loaded = (_rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
        loaded.firstOrNull { it.id == cleanId }?.let { return it }
        val workspaceId = accessibleWorkspaceIdFlow.value ?: return null
        val fetched = runCatching { repository.fetchItemById(workspaceId, cleanId) }.getOrNull()
        if (fetched != null) {
            val currentList = (_rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
            val merged = DeltaSyncMergeUtils.mergeItemsById(currentList, listOf(fetched))
            _rawItemsState.value = UiState.Success(
                SyncSnapshot(
                    data = merged,
                    isFromCache = false,
                    hasPendingWrites = merged.any { it.hasPendingWrites },
                )
            )
        }
        return fetched
    }

    suspend fun getAllItemsForExport(): List<InventoryItem> {
        ensureFullCatalogLoaded(includeBatches = true, includeHistory = false)
        return (_rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
    }

    private enum class ItemPaginationTab {
        INVENTORY,
        STOCK_COUNT,
    }

    private fun setTabLoadingMore(tab: ItemPaginationTab?, loading: Boolean) {
        when (tab) {
            ItemPaginationTab.INVENTORY -> _isLoadingMoreInventory.value = loading
            ItemPaginationTab.STOCK_COUNT -> _isLoadingMoreStockCount.value = loading
            null -> Unit
        }
    }

    fun loadMoreInventoryItems() {
        val currentUi = (inventoryState.value as? UiState.Success)?.data ?: return
        val activeWhId = _selectedWarehouseFilterId.value?.trim().orEmpty()
        val workspaceId = accessibleWorkspaceIdFlow.value
        val whHasMore = activeWhId.isNotBlank() &&
            (warehouseHasMoreMap[activeWhId] == true || warehouseNameHasMoreMap[activeWhId] == true)
        val plan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = _inventoryVisibleLimit.value,
            totalFilteredCount = currentUi.totalFilteredCount,
            hasMoreServer = computeTabHasMoreServer(activeWhId.ifBlank { null }, _hasMoreServerItems.value),
            isOnline = isOnline.value,
            isLoadingMore = _isLoadingMoreInventory.value,
            pageSize = PAGE_SIZE,
        )
        if (plan.updatedVisibleLimit != _inventoryVisibleLimit.value) {
            _inventoryVisibleLimit.value = plan.updatedVisibleLimit
        }
        if (plan.shouldFetchFromServer) {
            if (activeWhId.isNotBlank() && workspaceId != null &&
                (whHasMore || activeWhId !in queriedWarehouseFilters)
            ) {
                fetchWarehouseItemsPageInternal(workspaceId, activeWhId, ItemPaginationTab.INVENTORY)
            } else {
                fetchNextItemsServerPage(ItemPaginationTab.INVENTORY)
            }
        }
    }

    fun loadMoreStockCountItems() {
        val currentUi = (stockCountState.value as? UiState.Success)?.data ?: return
        val activeWhId = _countWarehouseFilterId.value?.trim().orEmpty()
        val workspaceId = accessibleWorkspaceIdFlow.value
        val whHasMore = activeWhId.isNotBlank() &&
            (warehouseHasMoreMap[activeWhId] == true || warehouseNameHasMoreMap[activeWhId] == true)
        val plan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = _stockCountVisibleLimit.value,
            totalFilteredCount = currentUi.totalFilteredCount,
            hasMoreServer = computeTabHasMoreServer(activeWhId.ifBlank { null }, _hasMoreServerItems.value),
            isOnline = isOnline.value,
            isLoadingMore = _isLoadingMoreStockCount.value,
            pageSize = PAGE_SIZE,
        )
        if (plan.updatedVisibleLimit != _stockCountVisibleLimit.value) {
            _stockCountVisibleLimit.value = plan.updatedVisibleLimit
        }
        if (plan.shouldFetchFromServer) {
            if (activeWhId.isNotBlank() && workspaceId != null &&
                (whHasMore || activeWhId !in queriedWarehouseFilters)
            ) {
                fetchWarehouseItemsPageInternal(workspaceId, activeWhId, ItemPaginationTab.STOCK_COUNT)
            } else {
                fetchNextItemsServerPage(ItemPaginationTab.STOCK_COUNT)
            }
        }
    }

    fun loadMoreWorkspaceItems() {
        if (!_hasMoreServerItems.value || !isOnline.value || _isLoadingMoreInventory.value) return
        _inventoryVisibleLimit.value += PAGE_SIZE
        fetchNextItemsServerPage(ItemPaginationTab.INVENTORY)
    }

    fun ensureWarehouseFilterItemsLoaded(warehouseId: String?) {
        ensureWarehouseFilterItemsLoadedForTab(warehouseId, tab = ItemPaginationTab.INVENTORY)
    }

    private fun ensureWarehouseFilterItemsLoadedForTab(
        warehouseId: String?,
        tab: ItemPaginationTab,
    ) {
        val cleanWhId = warehouseId?.trim().orEmpty()
        if (cleanWhId.isBlank()) return
        val workspaceId = accessibleWorkspaceIdFlow.value ?: return
        if (!isOnline.value) return
        val allLoaded = !_hasMoreServerItems.value &&
            syncCursorStore.isInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS)
        if (allLoaded || cleanWhId in queriedWarehouseFilters || cleanWhId in inFlightWarehouseFilters) return
        fetchWarehouseItemsPageInternal(workspaceId, cleanWhId, tab)
    }

    private fun fetchWarehouseItemsPageInternal(
        workspaceId: String,
        warehouseId: String,
        tab: ItemPaginationTab,
    ) {
        if (!isOnline.value || warehouseId in inFlightWarehouseFilters) return
        val warehouses = (_rawWarehousesState.value as? UiState.Success)?.data?.data.orEmpty()
        val matchedWh = warehouses.firstOrNull { it.id.trim() == warehouseId.trim() }
        val whName = matchedWh?.name.orEmpty()
        inFlightWarehouseFilters.add(warehouseId)
        viewModelScope.launch {
            setTabLoadingMore(tab, true)
            try {
                val prevSnap = warehouseLastSnapshots[warehouseId]
                val prevNameSnap = warehouseNameLastSnapshots[warehouseId]
                val idDone = warehouseId in warehouseIdExhausted
                val page = repository.fetchWorkspaceItemsByWarehousePage(
                    workspaceId = workspaceId,
                    warehouseId = warehouseId,
                    warehouseName = whName,
                    pageSize = PAGE_SIZE.toLong(),
                    startAfterSnapshot = prevSnap,
                    startAfterNameSnapshot = prevNameSnap,
                    warehouseIdDone = idDone,
                    source = Source.SERVER,
                )
                queriedWarehouseFilters.add(warehouseId)
                warehouseLastSnapshots[warehouseId] = page.lastSnapshot
                warehouseHasMoreMap[warehouseId] = page.hasMorePrimary
                if (!page.hasMorePrimary) {
                    warehouseIdExhausted.add(warehouseId)
                }
                warehouseNameLastSnapshots[warehouseId] = page.secondaryLastSnapshot
                warehouseNameHasMoreMap[warehouseId] = page.hasMoreSecondary
                _warehouseFilterStateVersion.value += 1
                if (page.items.isNotEmpty()) {
                    val existing = (_rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
                    val merged = DeltaSyncMergeUtils.mergeItemsById(existing, page.items)
                    _rawItemsState.value = UiState.Success(
                        SyncSnapshot(
                            data = merged,
                            isFromCache = page.isFromCache,
                            hasPendingWrites = merged.any { it.hasPendingWrites } || page.hasPendingWrites,
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Targeted warehouse fetch failed for $warehouseId", e)
            } finally {
                inFlightWarehouseFilters.remove(warehouseId)
                setTabLoadingMore(tab, false)
            }
        }
    }

    private fun fetchNextItemsServerPage(tab: ItemPaginationTab) {
        val workspaceId = accessibleWorkspaceIdFlow.value ?: return
        val tabLoading = when (tab) {
            ItemPaginationTab.INVENTORY -> _isLoadingMoreInventory.value
            ItemPaginationTab.STOCK_COUNT -> _isLoadingMoreStockCount.value
        }
        if (tabLoading || !_hasMoreServerItems.value || !isOnline.value) return
        viewModelScope.launch {
            setTabLoadingMore(tab, true)
            try {
                globalItemsPageFetchMutex.withLock {
                    if (!_hasMoreServerItems.value) return@withLock
                    val page = repository.fetchWorkspaceItemsPage(
                        workspaceId = workspaceId,
                        pageSize = PAGE_SIZE.toLong(),
                        startAfterSnapshot = itemsLastServerSnapshot,
                        startAfterId = itemsLastDocId,
                        source = Source.SERVER,
                    )
                    val existing = (_rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
                    val merged = DeltaSyncMergeUtils.mergeItemsById(existing, page.items)
                    _rawItemsState.value = UiState.Success(
                        SyncSnapshot(merged, isFromCache = page.isFromCache, hasPendingWrites = merged.any { it.hasPendingWrites } || page.hasPendingWrites)
                    )
                    if (page.lastSnapshot != null) {
                        itemsLastServerSnapshot = page.lastSnapshot
                        itemsLastDocId = page.lastSnapshot.id
                    }
                    _hasMoreServerItems.value = page.hasMore
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS, !page.hasMore)
                    if (page.maxTimestamp != null) {
                        syncCursorStore.saveCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.ITEMS, page.maxTimestamp)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed loading next 20 items", e)
            } finally {
                setTabLoadingMore(tab, false)
            }
        }
    }

    fun loadMoreBatches() {
        val currentUi = (batchesState.value as? UiState.Success)?.data ?: return
        val plan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = _batchesVisibleLimit.value,
            totalFilteredCount = currentUi.totalFilteredCount,
            hasMoreServer = _hasMoreServerBatches.value,
            isOnline = isOnline.value,
            isLoadingMore = _isLoadingMoreBatches.value,
            pageSize = PAGE_SIZE,
        )
        if (plan.updatedVisibleLimit != _batchesVisibleLimit.value) {
            _batchesVisibleLimit.value = plan.updatedVisibleLimit
        }
        if (plan.shouldFetchFromServer) {
            val workspaceId = accessibleWorkspaceIdFlow.value ?: return
            if (_isLoadingMoreBatches.value || !isOnline.value) return
            viewModelScope.launch {
                _isLoadingMoreBatches.value = true
                try {
                    val page = repository.fetchWorkspaceBatchesPage(
                        workspaceId = workspaceId,
                        pageSize = PAGE_SIZE.toLong(),
                        startAfterSnapshot = batchesLastServerSnapshot,
                        startAfterId = batchesLastDocId,
                        source = Source.SERVER,
                    )
                    val existing = (_rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
                    val merged = DeltaSyncMergeUtils.mergeBatchesById(existing, page.items)
                    _rawBatchesState.value = UiState.Success(
                        SyncSnapshot(merged, isFromCache = page.isFromCache, hasPendingWrites = merged.any { it.hasPendingWrites } || page.hasPendingWrites)
                    )
                    if (page.lastSnapshot != null) {
                        batchesLastServerSnapshot = page.lastSnapshot
                        batchesLastDocId = page.lastSnapshot.id
                    }
                    _hasMoreServerBatches.value = page.hasMore
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.BATCHES, !page.hasMore)
                    if (page.maxTimestamp != null) {
                        syncCursorStore.saveCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.BATCHES, page.maxTimestamp)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed loading next 20 batches", e)
                } finally {
                    _isLoadingMoreBatches.value = false
                }
            }
        }
    }

    fun loadMoreHistory() {
        val currentUi = (countHistoryState.value as? UiState.Success)?.data ?: return
        val plan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = _historyVisibleLimit.value,
            totalFilteredCount = currentUi.totalFilteredCount,
            hasMoreServer = _hasMoreServerHistory.value,
            isOnline = isOnline.value,
            isLoadingMore = _isLoadingMoreHistory.value,
            pageSize = PAGE_SIZE,
        )
        if (plan.updatedVisibleLimit != _historyVisibleLimit.value) {
            _historyVisibleLimit.value = plan.updatedVisibleLimit
        }
        if (plan.shouldFetchFromServer) {
            val workspaceId = accessibleWorkspaceIdFlow.value ?: return
            if (_isLoadingMoreHistory.value || !isOnline.value) return
            viewModelScope.launch {
                _isLoadingMoreHistory.value = true
                try {
                    val page = repository.fetchWorkspaceCountHistoryPage(
                        workspaceId = workspaceId,
                        pageSize = PAGE_SIZE.toLong(),
                        startAfterSnapshot = historyLastServerSnapshot,
                        source = Source.SERVER,
                    )
                    val existing = (_rawCountHistoryState.value as? UiState.Success)?.data?.data.orEmpty()
                    val merged = DeltaSyncMergeUtils.mergeHistoryById(existing, page.items)
                    _cachedRecentHistory.value = merged
                    _historyPendingSummary.value = merged.count { it.hasPendingWrites } to (merged.any { it.hasPendingWrites } || page.hasPendingWrites)
                    _rawCountHistoryState.value = UiState.Success(
                        SyncSnapshot(merged, isFromCache = page.isFromCache, hasPendingWrites = merged.any { it.hasPendingWrites } || page.hasPendingWrites)
                    )
                    if (page.lastSnapshot != null) {
                        historyLastServerSnapshot = page.lastSnapshot
                    }
                    _hasMoreServerHistory.value = page.hasMore
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY, !page.hasMore)
                    if (page.maxTimestamp != null) {
                        syncCursorStore.saveCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY, page.maxTimestamp)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed loading next 20 history records", e)
                } finally {
                    _isLoadingMoreHistory.value = false
                }
            }
        }
    }

    fun loadMoreActivity() {
        val loadedCount = (_rawActivityState.value as? UiState.Success)?.data?.size ?: return
        val plan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = _activityVisibleLimit.value,
            totalFilteredCount = loadedCount,
            hasMoreServer = _hasMoreServerActivity.value,
            isOnline = isOnline.value,
            isLoadingMore = _isLoadingMoreActivity.value,
            pageSize = PAGE_SIZE,
        )
        if (plan.updatedVisibleLimit != _activityVisibleLimit.value) {
            _activityVisibleLimit.value = plan.updatedVisibleLimit
        }
        if (plan.shouldFetchFromServer) {
            val workspaceId = accessibleWorkspaceIdFlow.value ?: return
            if (_isLoadingMoreActivity.value || !isOnline.value) return
            viewModelScope.launch {
                _isLoadingMoreActivity.value = true
                try {
                    val page = repository.fetchWorkspaceActivityPage(
                        workspaceId = workspaceId,
                        pageSize = PAGE_SIZE.toLong(),
                        startAfterSnapshot = activityLastServerSnapshot,
                        source = Source.SERVER,
                    )
                    val existing = (_rawActivityState.value as? UiState.Success)?.data.orEmpty()
                    val merged = DeltaSyncMergeUtils.mergeActivityById(existing, page.items)
                    _rawActivityState.value = UiState.Success(merged)
                    if (page.lastSnapshot != null) {
                        activityLastServerSnapshot = page.lastSnapshot
                    }
                    _hasMoreServerActivity.value = page.hasMore
                    syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ACTIVITY, !page.hasMore)
                    if (page.maxTimestamp != null) {
                        syncCursorStore.saveCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.ACTIVITY, page.maxTimestamp)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed loading next 20 activity events", e)
                } finally {
                    _isLoadingMoreActivity.value = false
                }
            }
        }
    }

    /**
     * Explicit Pull-to-Refresh or silent reconnect catch-up:
     * Queries Firestore ONLY for records changed after the phone's last successful sync timestamp.
     */
    fun refreshActiveWorkspace() = refreshActiveWorkspaceInternal(silent = false)

    private fun refreshActiveWorkspaceInternal(silent: Boolean) {
        val workspaceId = accessibleWorkspaceIdFlow.value ?: return
        if (!isOnline.value) {
            if (!silent) {
                _snackbarMessages.tryEmit("Offline — reading from local device cache")
            }
            return
        }
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val itemsCursor = syncCursorStore.getCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.ITEMS)
                val batchesCursor = syncCursorStore.getCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.BATCHES)
                val warehousesCursor = syncCursorStore.getCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.WAREHOUSES)
                val historyCursor = syncCursorStore.getCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY)
                val activityCursor = syncCursorStore.getCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.ACTIVITY)
                val sessionsCursor = syncCursorStore.getCursorTimestamp(currentUserId, workspaceId, SyncCollectionCursor.COUNT_SESSIONS)

                var changedItemsCount = 0
                var changedBatchesCount = 0
                var changedWarehousesCount = 0
                var changedHistoryCount = 0
                var changedSessionsCount = 0

                coroutineScope {
                    val itemsJob = async {
                        if (itemsCursor != null) {
                            val delta = repository.fetchWorkspaceItemsDelta(workspaceId, itemsCursor)
                            changedItemsCount = delta.changedItems.size
                            if (delta.changedItems.isNotEmpty()) {
                                val existing = (_rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
                                val merged = DeltaSyncMergeUtils.mergeItemsById(existing, delta.changedItems)
                                _rawItemsState.value = UiState.Success(SyncSnapshot(merged, isFromCache = false, hasPendingWrites = false))
                            }
                            saveCollectionCursor(workspaceId, SyncCollectionCursor.ITEMS, delta.maxTimestamp)
                        } else {
                            val page = repository.fetchWorkspaceItemsPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                            changedItemsCount = page.items.size
                            val existing = (_rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
                            val merged = DeltaSyncMergeUtils.mergeItemsById(existing, page.items)
                            _rawItemsState.value = UiState.Success(SyncSnapshot(merged, isFromCache = page.isFromCache, hasPendingWrites = page.hasPendingWrites))
                            if (page.lastSnapshot != null) {
                                itemsLastServerSnapshot = page.lastSnapshot
                                itemsLastDocId = page.lastSnapshot.id
                            }
                            _hasMoreServerItems.value = page.hasMore
                            syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS, !page.hasMore)
                            saveCollectionCursor(workspaceId, SyncCollectionCursor.ITEMS, page.maxTimestamp)
                        }
                    }

                    val batchesJob = async {
                        try {
                            if (batchesCursor != null) {
                                val delta = repository.fetchWorkspaceBatchesDelta(workspaceId, batchesCursor)
                                changedBatchesCount = delta.changedItems.size
                                _batchesSyncError.value = null
                                if (delta.changedItems.isNotEmpty()) {
                                    val existing = (_rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
                                    val merged = DeltaSyncMergeUtils.mergeBatchesById(existing, delta.changedItems)
                                    _rawBatchesState.value = UiState.Success(SyncSnapshot(merged, isFromCache = false, hasPendingWrites = false))
                                } else if (_rawBatchesState.value is UiState.Error) {
                                    _rawBatchesState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = false, hasPendingWrites = false))
                                }
                                saveCollectionCursor(workspaceId, SyncCollectionCursor.BATCHES, delta.maxTimestamp)
                            } else {
                                val page = repository.fetchWorkspaceBatchesPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                                changedBatchesCount = page.items.size
                                _batchesSyncError.value = null
                                val existing = (_rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
                                val merged = DeltaSyncMergeUtils.mergeBatchesById(existing, page.items)
                                _rawBatchesState.value = UiState.Success(SyncSnapshot(merged, isFromCache = page.isFromCache, hasPendingWrites = page.hasPendingWrites))
                                if (page.lastSnapshot != null) {
                                    batchesLastServerSnapshot = page.lastSnapshot
                                    batchesLastDocId = page.lastSnapshot.id
                                }
                                _hasMoreServerBatches.value = page.hasMore
                                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.BATCHES, !page.hasMore)
                                saveCollectionCursor(workspaceId, SyncCollectionCursor.BATCHES, page.maxTimestamp)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val root = unwrapFirestoreOrThrow(e)
                            Log.w(TAG, "Batches delta refresh failed", root)
                            val msg = root.localizedMessage ?: "Failed to sync batches/expiry lots"
                            _batchesSyncError.value = msg
                            val current = _rawBatchesState.value
                            if (current is UiState.Loading || (current as? UiState.Success)?.data?.data.isNullOrEmpty()) {
                                _rawBatchesState.value = UiState.Error(msg)
                            }
                        }
                    }

                    val warehousesJob = async {
                        try {
                            if (warehousesCursor != null) {
                                val delta = repository.fetchWorkspaceWarehousesDelta(workspaceId, warehousesCursor)
                                changedWarehousesCount = delta.changedItems.size
                                _warehousesSyncError.value = null
                                if (delta.changedItems.isNotEmpty()) {
                                    val existing = (_rawWarehousesState.value as? UiState.Success)?.data?.data.orEmpty()
                                    val merged = DeltaSyncMergeUtils.mergeWarehousesById(existing, delta.changedItems)
                                    _rawWarehousesState.value = UiState.Success(SyncSnapshot(merged, isFromCache = false, hasPendingWrites = false))
                                } else if (_rawWarehousesState.value is UiState.Error) {
                                    _rawWarehousesState.value = UiState.Success(SyncSnapshot(emptyList(), isFromCache = false, hasPendingWrites = false))
                                }
                                saveCollectionCursor(workspaceId, SyncCollectionCursor.WAREHOUSES, delta.maxTimestamp)
                            } else {
                                val page = repository.fetchWorkspaceWarehousesServer(workspaceId, pageSize = 100L)
                                changedWarehousesCount = page.items.size
                                _warehousesSyncError.value = null
                                _rawWarehousesState.value = UiState.Success(SyncSnapshot(page.items, isFromCache = page.isFromCache, hasPendingWrites = page.hasPendingWrites))
                                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.WAREHOUSES, !page.hasMore)
                                saveCollectionCursor(workspaceId, SyncCollectionCursor.WAREHOUSES, page.maxTimestamp)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val root = unwrapFirestoreOrThrow(e)
                            Log.w(TAG, "Warehouses delta refresh failed", root)
                            val msg = root.localizedMessage ?: "Failed to sync warehouses"
                            _warehousesSyncError.value = msg
                            val current = _rawWarehousesState.value
                            if (current is UiState.Loading || (current as? UiState.Success)?.data?.data.isNullOrEmpty()) {
                                _rawWarehousesState.value = UiState.Error(msg)
                            }
                        }
                    }

                    val historyJob = async {
                        if (historyCursor != null) {
                            val delta = repository.fetchWorkspaceCountHistoryDelta(workspaceId, historyCursor)
                            changedHistoryCount = delta.changedItems.size
                            if (delta.changedItems.isNotEmpty()) {
                                val existing = (_rawCountHistoryState.value as? UiState.Success)?.data?.data.orEmpty()
                                val merged = DeltaSyncMergeUtils.mergeHistoryById(existing, delta.changedItems)
                                _cachedRecentHistory.value = merged
                                _historyPendingSummary.value = merged.count { it.hasPendingWrites } to false
                                _rawCountHistoryState.value = UiState.Success(SyncSnapshot(merged, isFromCache = false, hasPendingWrites = false))
                            }
                            saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_HISTORY, delta.maxTimestamp)
                        } else if (_historyListenerActive.value) {
                            val page = repository.fetchWorkspaceCountHistoryPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                            changedHistoryCount = page.items.size
                            _cachedRecentHistory.value = page.items
                            _rawCountHistoryState.value = UiState.Success(SyncSnapshot(page.items, isFromCache = page.isFromCache, hasPendingWrites = page.hasPendingWrites))
                            historyLastServerSnapshot = page.lastSnapshot
                            _hasMoreServerHistory.value = page.hasMore
                            syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY, !page.hasMore)
                            saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_HISTORY, page.maxTimestamp)
                        }
                    }

                    val activityJob = async {
                        if (activityCursor != null) {
                            val delta = repository.fetchWorkspaceActivityDelta(workspaceId, activityCursor)
                            if (delta.changedItems.isNotEmpty()) {
                                val existing = (_rawActivityState.value as? UiState.Success)?.data.orEmpty()
                                val merged = DeltaSyncMergeUtils.mergeActivityById(existing, delta.changedItems)
                                _rawActivityState.value = UiState.Success(merged)
                            }
                            saveCollectionCursor(workspaceId, SyncCollectionCursor.ACTIVITY, delta.maxTimestamp)
                        } else if (_activityListenerActive.value) {
                            val page = repository.fetchWorkspaceActivityPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                            _rawActivityState.value = UiState.Success(page.items)
                            activityLastServerSnapshot = page.lastSnapshot
                            _hasMoreServerActivity.value = page.hasMore
                            syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ACTIVITY, !page.hasMore)
                            saveCollectionCursor(workspaceId, SyncCollectionCursor.ACTIVITY, page.maxTimestamp)
                        }
                    }

                    val sessionsJob = async {
                        if (sessionsCursor != null) {
                            val delta = repository.fetchWorkspaceCountSessionsDelta(workspaceId, sessionsCursor)
                            changedSessionsCount = delta.changedItems.size
                            if (delta.changedItems.isNotEmpty()) {
                                val merged = DeltaSyncMergeUtils.mergeSessionsById(_rawCountSessionsState.value, delta.changedItems)
                                _rawCountSessionsState.value = merged
                            }
                            saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_SESSIONS, delta.maxTimestamp)
                        } else {
                            val page = repository.fetchWorkspaceCountSessionsServer(workspaceId, pageSize = PAGE_SIZE.toLong())
                            changedSessionsCount = page.items.size
                            _rawCountSessionsState.value = page.items
                            syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_SESSIONS, !page.hasMore)
                            saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_SESSIONS, page.maxTimestamp)
                        }
                    }

                    itemsJob.await()
                    batchesJob.await()
                    warehousesJob.await()
                    historyJob.await()
                    activityJob.await()
                    sessionsJob.await()
                }

                val now = System.currentTimeMillis()
                syncCursorStore.saveLastSyncWallTimeMs(currentUserId, workspaceId, now)
                _lastSyncWallTimeMs.value = now

                val totalChanged = changedItemsCount + changedBatchesCount + changedWarehousesCount + changedHistoryCount + changedSessionsCount
                val summary = if (totalChanged == 0) {
                    "Up to date · 0 changed records pulled"
                } else {
                    buildString {
                        append("Delta sync: ")
                        val parts = buildList {
                            if (changedItemsCount > 0) add("$changedItemsCount SKU(s)")
                            if (changedBatchesCount > 0) add("$changedBatchesCount batch(es)")
                            if (changedHistoryCount > 0) add("$changedHistoryCount audit(s)")
                            if (changedWarehousesCount > 0) add("$changedWarehousesCount warehouse(s)")
                            if (changedSessionsCount > 0) add("$changedSessionsCount session(s)")
                        }
                        append(parts.joinToString(", "))
                        append(" updated")
                    }
                }
                _lastDeltaSummary.value = summary
                if (!silent || totalChanged > 0) {
                    _snackbarMessages.tryEmit(summary)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val root = unwrapFirestoreOrThrow(e)
                if (!silent) {
                    _snackbarMessages.tryEmit(root.localizedMessage ?: "Delta sync failed")
                } else {
                    Log.w(TAG, "Silent reconnect delta sync failed", root)
                }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun forceFullResync() {
        val workspaceId = accessibleWorkspaceIdFlow.value ?: return
        if (!isOnline.value) {
            _snackbarMessages.tryEmit("Connect to internet to re-sync workspace")
            return
        }
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                syncCursorStore.clearWorkspaceCursors(currentUserId, workspaceId)
                resetPaginationCursors()
                _rawItemsState.value = UiState.Loading
                _rawBatchesState.value = UiState.Loading
                _rawWarehousesState.value = UiState.Loading
                _rawCountHistoryState.value = UiState.Loading

                val itemsPage = repository.fetchWorkspaceItemsPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                val batchesPage = repository.fetchWorkspaceBatchesPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                val warehousesPage = repository.fetchWorkspaceWarehousesServer(workspaceId, pageSize = 100L)
                val historyPage = repository.fetchWorkspaceCountHistoryPage(workspaceId, pageSize = PAGE_SIZE.toLong(), source = Source.SERVER)
                val sessionsPage = repository.fetchWorkspaceCountSessionsServer(workspaceId, pageSize = PAGE_SIZE.toLong())

                _rawItemsState.value = UiState.Success(
                    SyncSnapshot(DeltaSyncMergeUtils.mergeItemsById(emptyList(), itemsPage.items), false, itemsPage.hasPendingWrites)
                )
                itemsLastServerSnapshot = itemsPage.lastSnapshot
                itemsLastDocId = itemsPage.lastSnapshot?.id
                _hasMoreServerItems.value = itemsPage.hasMore
                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.ITEMS, !itemsPage.hasMore)
                saveCollectionCursor(workspaceId, SyncCollectionCursor.ITEMS, itemsPage.maxTimestamp)

                _rawBatchesState.value = UiState.Success(
                    SyncSnapshot(DeltaSyncMergeUtils.mergeBatchesById(emptyList(), batchesPage.items), false, batchesPage.hasPendingWrites)
                )
                batchesLastServerSnapshot = batchesPage.lastSnapshot
                batchesLastDocId = batchesPage.lastSnapshot?.id
                _hasMoreServerBatches.value = batchesPage.hasMore
                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.BATCHES, !batchesPage.hasMore)
                saveCollectionCursor(workspaceId, SyncCollectionCursor.BATCHES, batchesPage.maxTimestamp)

                _rawWarehousesState.value = UiState.Success(SyncSnapshot(warehousesPage.items, false, warehousesPage.hasPendingWrites))
                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.WAREHOUSES, !warehousesPage.hasMore)
                saveCollectionCursor(workspaceId, SyncCollectionCursor.WAREHOUSES, warehousesPage.maxTimestamp)

                _cachedRecentHistory.value = historyPage.items
                _historyPendingSummary.value = historyPage.items.count { it.hasPendingWrites } to historyPage.hasPendingWrites
                _rawCountHistoryState.value = UiState.Success(SyncSnapshot(historyPage.items, false, historyPage.hasPendingWrites))
                historyLastServerSnapshot = historyPage.lastSnapshot
                _hasMoreServerHistory.value = historyPage.hasMore
                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_HISTORY, !historyPage.hasMore)
                saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_HISTORY, historyPage.maxTimestamp)

                _rawCountSessionsState.value = sessionsPage.items
                syncCursorStore.setInitialLoadComplete(currentUserId, workspaceId, SyncCollectionCursor.COUNT_SESSIONS, !sessionsPage.hasMore)
                saveCollectionCursor(workspaceId, SyncCollectionCursor.COUNT_SESSIONS, sessionsPage.maxTimestamp)

                val now = System.currentTimeMillis()
                syncCursorStore.saveLastSyncWallTimeMs(currentUserId, workspaceId, now)
                _lastSyncWallTimeMs.value = now
                _lastDeltaSummary.value = "Reloaded first 20 records per module (cached locally)"
                _snackbarMessages.tryEmit("Reloaded first 20 items from cloud")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val root = unwrapFirestoreOrThrow(e)
                val msg = root.localizedMessage ?: "Full resync failed"
                _batchesSyncError.value = msg
                _warehousesSyncError.value = msg
                if (_rawItemsState.value is UiState.Loading) {
                    _rawItemsState.value = UiState.Error(msg)
                }
                if (_rawBatchesState.value is UiState.Loading) {
                    _rawBatchesState.value = UiState.Error(msg)
                }
                if (_rawWarehousesState.value is UiState.Loading) {
                    _rawWarehousesState.value = UiState.Error(msg)
                }
                if (_rawCountHistoryState.value is UiState.Loading) {
                    _rawCountHistoryState.value = UiState.Error(msg)
                }
                _snackbarMessages.tryEmit(msg)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _inventorySearchQuery.value = query
        _inventoryVisibleLimit.value = PAGE_SIZE
    }

    fun selectWarehouseFilter(warehouseId: String?) {
        _selectedWarehouseFilterId.value = warehouseId
        _inventoryVisibleLimit.value = PAGE_SIZE
        ensureWarehouseFilterItemsLoadedForTab(warehouseId, ItemPaginationTab.INVENTORY)
    }

    fun openInventoryWithWarehouse(warehouseId: String) {
        clearInventoryFilters()
        _selectedWarehouseFilterId.value = warehouseId
        ensureWarehouseFilterItemsLoaded(warehouseId)
    }

    fun openInventoryWithCategory(category: String) {
        clearInventoryFilters()
        _selectedCategory.value = category
    }

    fun openInventoryWithAbcClass(abcClass: AbcPriorityClass) {
        clearInventoryFilters()
        _selectedAbcClass.value = abcClass
    }

    fun openInventoryWithLocation(location: String) {
        clearInventoryFilters()
        _selectedLocation.value = location
    }

    fun selectQuickStatusFilter(filter: QuickCountStatusFilter) {
        _quickStatusFilter.value = filter
        _inventoryVisibleLimit.value = PAGE_SIZE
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
        _inventoryVisibleLimit.value = PAGE_SIZE
        ensureWarehouseFilterItemsLoaded(warehouseId)
    }

    fun clearInventoryFilters() {
        _inventorySearchQuery.value = ""
        _selectedWarehouseFilterId.value = null
        _selectedCategory.value = null
        _selectedSubCategory.value = null
        _selectedLocation.value = null
        _selectedAbcClass.value = null
        _stockFilter.value = StockFilter.ALL
        _quickStatusFilter.value = QuickCountStatusFilter.ALL
        _inventoryVisibleLimit.value = PAGE_SIZE
    }

    fun updateBatchSearchQuery(query: String) {
        _batchSearchQuery.value = query
        _batchesVisibleLimit.value = PAGE_SIZE
    }

    fun selectBatchFilter(filter: BatchFilter) {
        _batchFilter.value = filter
        _batchesVisibleLimit.value = PAGE_SIZE
    }

    fun updateCountSearchQuery(query: String) {
        _stockCountSearchQuery.value = query
        _stockCountVisibleLimit.value = PAGE_SIZE
    }

    fun selectCountQuickStatusFilter(filter: QuickCountStatusFilter) {
        _countQuickStatusFilter.value = filter
        _stockCountVisibleLimit.value = PAGE_SIZE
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
        _stockCountVisibleLimit.value = PAGE_SIZE
        ensureWarehouseFilterItemsLoadedForTab(warehouseId, ItemPaginationTab.STOCK_COUNT)
    }

    fun clearStockCountFilters() {
        _stockCountSearchQuery.value = ""
        _countWarehouseFilterId.value = null
        _countCategory.value = null
        _countSubCategory.value = null
        _countLocation.value = null
        _countAbcClass.value = null
        _countQuickStatusFilter.value = QuickCountStatusFilter.ALL
        _stockCountVisibleLimit.value = PAGE_SIZE
    }

    fun updateHistorySearchQuery(query: String) {
        _historySearchQuery.value = query
        _historyVisibleLimit.value = PAGE_SIZE
    }

    fun selectHistoryVarianceFilter(filter: CountHistoryVarianceFilter) {
        _historyVarianceFilter.value = filter
        _historyVisibleLimit.value = PAGE_SIZE
    }

    fun selectHistoryDateFilter(filter: CountHistoryDateFilter) {
        _historyDateFilter.value = filter
        _historyVisibleLimit.value = PAGE_SIZE
    }

    fun selectHistoryWarehouse(warehouseName: String?) {
        _historyWarehouseName.value = if (_historyWarehouseName.value.equals(warehouseName, ignoreCase = true)) {
            null
        } else {
            warehouseName
        }
        _historyVisibleLimit.value = PAGE_SIZE
    }

    fun selectHistoryItem(itemId: String?) {
        _historyItemId.value = itemId
        _historyVisibleLimit.value = PAGE_SIZE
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
        _historyVisibleLimit.value = PAGE_SIZE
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
        _historyVisibleLimit.value = PAGE_SIZE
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
        val ws = activeWorkspace.value ?: return
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can manage warehouses")
            return
        }
        val workspaceId = ws.id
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
                res.onSuccess {
                    syncStateFromLocalCache(workspaceId, warehouses = true, items = editingWarehouse != null)
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to save warehouse"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                syncStateFromLocalCache(workspaceId, warehouses = true, items = editingWarehouse != null, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Warehouse saved offline — will sync automatically")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(workspaceId, warehouses = true, items = editingWarehouse != null, delayMs = 150L)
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

    private fun launchMutation(
        fallbackError: String,
        syncOnSuccess: () -> Unit = {},
        onOffline: () -> Unit,
        onTimeout: () -> Unit,
        onSuccess: () -> Unit,
        action: suspend () -> Result<Unit>,
    ) {
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var emitLateError = wasOffline
            val job = launch {
                action()
                    .onSuccess { syncOnSuccess() }
                    .onFailure { err ->
                        val msg = err.localizedMessage ?: fallbackError
                        errorMsg = msg
                        if (emitLateError) {
                            _snackbarMessages.tryEmit(msg)
                        }
                    }
            }
            if (wasOffline) {
                _isMutating.value = false
                onOffline()
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                if (!finished) emitLateError = true
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    onTimeout()
                } else {
                    onSuccess()
                }
            }
        }
    }

    fun deleteWarehouse(warehouse: Warehouse, onComplete: () -> Unit = {}) {
        val ws = activeWorkspace.value ?: return
        deleteWarehouseBlockReason(
            isSupervisorOrOwner = ws.isSupervisorOrOwner(currentUserId),
            isSessionLocked = ws.isSessionLocked,
        )?.let { message ->
            _snackbarMessages.tryEmit(message)
            return
        }
        val workspaceId = ws.id
        val currentWarehouses = (warehousesState.value as? UiState.Success)?.data?.warehouses.orEmpty()
        val pendingLocalItems = (_rawItemsState.value as? UiState.Success)?.data?.data
            ?.filter { it.hasPendingWrites }.orEmpty()
        val pendingLocalBatches = (_rawBatchesState.value as? UiState.Success)?.data?.data
            ?.filter { it.hasPendingWrites }.orEmpty()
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

        launchMutation(
            fallbackError = "Unable to delete warehouse",
            syncOnSuccess = { syncStateFromLocalCache(workspaceId, warehouses = true, items = true, batches = true) },
            onOffline = {
                syncStateFromLocalCache(workspaceId, warehouses = true, items = true, batches = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Warehouse deletion queued offline — will sync")
            },
            onTimeout = {
                syncStateFromLocalCache(workspaceId, warehouses = true, items = true, batches = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Deleting warehouse ${warehouse.name} — syncing to cloud")
            },
            onSuccess = {
                onComplete()
                _snackbarMessages.tryEmit("Deleted warehouse ${warehouse.name}")
            },
        ) {
            repository.deleteWarehouse(
                workspaceId = workspaceId,
                warehouse = warehouse,
                linkedItems = pendingLocalItems,
                fallbackWarehouse = fallback,
                linkedBatches = pendingLocalBatches,
            )
        }
    }

    fun deleteItem(item: InventoryItem, onComplete: () -> Unit = {}) {
        val ws = activeWorkspace.value ?: return
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can delete items")
            return
        }
        val workspaceId = ws.id
        val linkedBatches = (rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
            .filter { it.itemId == item.id }
        launchMutation(
            fallbackError = "Unable to delete item",
            syncOnSuccess = { syncStateFromLocalCache(workspaceId, items = true, batches = true) },
            onOffline = {
                syncStateFromLocalCache(workspaceId, items = true, batches = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Deletion queued offline — will sync")
            },
            onTimeout = {
                syncStateFromLocalCache(workspaceId, items = true, batches = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Removing ${item.name} — syncing to cloud")
            },
            onSuccess = {
                onComplete()
                _snackbarMessages.tryEmit("Removed ${item.name}")
            },
        ) {
            repository.deleteItem(workspaceId, item, linkedBatches)
        }
    }

    fun deleteSelectedItems(items: List<InventoryItem>, onComplete: () -> Unit = {}) {
        val ws = activeWorkspace.value ?: return
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can delete items")
            return
        }
        val workspaceId = ws.id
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
                    syncStateFromLocalCache(workspaceId, items = true, batches = true)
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
                syncStateFromLocalCache(workspaceId, items = true, batches = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Deleted ${items.size} item(s) offline — will sync when online")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(workspaceId, items = true, batches = true, delayMs = 150L)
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
                    syncStateFromLocalCache(workspaceId, items = true)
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
                syncStateFromLocalCache(workspaceId, items = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Warehouse assignment saved offline — will sync automatically")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(workspaceId, items = true, delayMs = 150L)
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
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can update ABC priority classes")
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
                    syncStateFromLocalCache(ws.id, items = true)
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
                syncStateFromLocalCache(ws.id, items = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Tagged $updatedCount SKU(s) as Class ${abcClass.code} offline — will sync")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(ws.id, items = true, delayMs = 150L)
                    onComplete()
                    _snackbarMessages.tryEmit("Tagged $updatedCount SKU(s) as Class ${abcClass.code} — syncing")
                } else {
                    onComplete()
                    _snackbarMessages.tryEmit("Tagged $updatedCount SKU(s) as Class ${abcClass.code} (${abcClass.cadenceLabel})")
                }
            }
        }
    }

    fun assignMinOrderQtyToItems(
        items: List<InventoryItem>,
        minOrderQty: Double,
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can set Reorder Levels")
            return
        }
        if (items.isEmpty()) {
            onComplete()
            return
        }
        val safeQty = roundQty3(minOrderQty.coerceIn(0.0, 100_000_000.0))
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            var updatedCount = items.size
            val job = launch {
                repository.assignItemsMinOrderQty(
                    workspaceId = ws.id,
                    items = items,
                    minOrderQty = safeQty,
                ).onSuccess { count ->
                    updatedCount = count
                    syncStateFromLocalCache(ws.id, items = true)
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to update Reorder Level"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            val label = formatQty(safeQty)
            if (wasOffline) {
                _isMutating.value = false
                syncStateFromLocalCache(ws.id, items = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Updated Reorder Level ($label) on $updatedCount SKU(s) offline")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(ws.id, items = true, delayMs = 150L)
                    onComplete()
                    _snackbarMessages.tryEmit("Updated Reorder Level ($label) on $updatedCount SKU(s) — syncing")
                } else {
                    onComplete()
                    _snackbarMessages.tryEmit("Set Reorder Level ($label) on $updatedCount SKU(s)")
                }
            }
        }
    }

    fun toggleBlindCountMode(enabled: Boolean) {
        val ws = activeWorkspace.value ?: return
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can change Blind Count Mode")
            return
        }
        launchMutation(
            fallbackError = "Unable to update Blind Count Mode",
            onOffline = {
                _snackbarMessages.tryEmit(
                    if (enabled) "Blind Count Mode enabled offline — will sync"
                    else "Blind Count Mode disabled offline — will sync"
                )
            },
            onTimeout = {
                _snackbarMessages.tryEmit(
                    if (enabled) "Enabling Blind Count Mode — syncing to cloud"
                    else "Disabling Blind Count Mode — syncing to cloud"
                )
            },
            onSuccess = {
                _snackbarMessages.tryEmit(
                    if (enabled) "Blind Count Mode enabled for team"
                    else "Blind Count Mode turned off"
                )
            },
        ) {
            repository.setBlindCountMode(ws.id, enabled)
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
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can start a new count session")
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            ensureFullCatalogLoaded(includeBatches = false, includeHistory = false)
            val allItems = (rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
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
                ).onSuccess {
                    syncStateFromLocalCache(ws.id, items = true, sessions = true, activity = true)
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to start count session"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                syncStateFromLocalCache(ws.id, items = true, sessions = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Started \"$title\" offline — will sync when online")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(ws.id, items = true, sessions = true, delayMs = 150L)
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
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can lock or unlock count sessions")
            return
        }
        launchMutation(
            fallbackError = "Unable to update session lock",
            syncOnSuccess = { syncStateFromLocalCache(ws.id, sessions = true, activity = true) },
            onOffline = {
                syncStateFromLocalCache(ws.id, sessions = true, activity = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit(
                    if (locked) "Session locked offline — counts frozen"
                    else "Session unlocked offline — counting resumed"
                )
            },
            onTimeout = {
                syncStateFromLocalCache(ws.id, sessions = true, activity = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit(
                    if (locked) "Locking session — syncing to cloud"
                    else "Unlocking session — syncing to cloud"
                )
            },
            onSuccess = {
                onComplete()
                _snackbarMessages.tryEmit(
                    if (locked) "Session finalized & locked — physical counts read-only"
                    else "Session unlocked — counting reopened"
                )
            },
        ) {
            repository.setCountSessionLocked(
                workspaceId = ws.id,
                sessionId = ws.activeSessionId,
                locked = locked,
            )
        }
    }

    fun updateVarianceTolerancePct(
        tolerancePct: Double,
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can change Variance Tolerance %")
            return
        }
        val clamped = tolerancePct.coerceIn(
            Workspace.MIN_VARIANCE_TOLERANCE_PCT,
            Workspace.MAX_VARIANCE_TOLERANCE_PCT,
        )
        val label = formatQty(clamped)
        launchMutation(
            fallbackError = "Unable to update variance tolerance",
            onOffline = {
                onComplete()
                _snackbarMessages.tryEmit("Tolerance set to $label% offline — will sync")
            },
            onTimeout = {
                onComplete()
                _snackbarMessages.tryEmit("Updating tolerance to $label% — syncing to cloud")
            },
            onSuccess = {
                onComplete()
                _snackbarMessages.tryEmit("Variance tolerance set to $label% (maker-checker active)")
            },
        ) {
            repository.updateWorkspaceVarianceTolerance(ws, clamped)
        }
    }

    fun updateItemVarianceReason(
        item: InventoryItem,
        reason: String,
    ) {
        val ws = activeWorkspace.value ?: return
        if (ws.isSessionLocked) {
            _snackbarMessages.tryEmit("Current count session is locked — unlock or start a new session")
            return
        }
        launchMutation(
            fallbackError = "Unable to update variance reason",
            syncOnSuccess = { syncStateFromLocalCache(ws.id, items = true) },
            onOffline = {
                syncStateFromLocalCache(ws.id, items = true, delayMs = 150L)
                _snackbarMessages.tryEmit("Variance reason saved offline — will sync")
            },
            onTimeout = {
                syncStateFromLocalCache(ws.id, items = true, delayMs = 150L)
                _snackbarMessages.tryEmit("Saving variance reason — syncing to cloud")
            },
            onSuccess = {
                _snackbarMessages.tryEmit(
                    if (reason.isBlank()) "Cleared variance reason for ${item.sku}"
                    else "Variance reason updated for ${item.sku}",
                )
            },
        ) {
            repository.updateItemVarianceReason(
                workspaceId = ws.id,
                item = item,
                varianceReason = reason,
            )
        }
    }

    fun verifyAndApproveRecount(
        item: InventoryItem,
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (ws.isSessionLocked) {
            _snackbarMessages.tryEmit("Current count session is locked — unlock or start a new session")
            return
        }
        val canSupervise = ws.isSupervisorOrOwner(currentUserId)
        if (!canSupervise && item.countedByUid.isNotBlank() && item.countedByUid == currentUserId) {
            _snackbarMessages.tryEmit("Maker-checker requires a supervisor or second team member to verify this recount")
            return
        }
        launchMutation(
            fallbackError = "Unable to verify recount",
            syncOnSuccess = { syncStateFromLocalCache(ws.id, items = true) },
            onOffline = {
                syncStateFromLocalCache(ws.id, items = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Recount approval saved offline — will sync")
            },
            onTimeout = {
                syncStateFromLocalCache(ws.id, items = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Verifying recount for ${item.sku} — syncing to cloud")
            },
            onSuccess = {
                onComplete()
                _snackbarMessages.tryEmit("Recount verified & approved for ${item.sku}")
            },
        ) {
            repository.verifyItemRecount(ws.id, item)
        }
    }

    fun bulkConfirmPendingZero(
        items: List<InventoryItem>,
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can bulk-confirm zero counts")
            return
        }
        if (ws.isSessionLocked) {
            _snackbarMessages.tryEmit("Current count session is locked — unlock or start a new session")
            return
        }
        val validItems = items.filter { it.id.isNotBlank() }
        if (validItems.isEmpty()) {
            onComplete()
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            val wasOffline = !isOnline.value
            var errorMsg: String? = null
            var timedOut = false
            var confirmedCount = validItems.size
            val job = launch {
                repository.bulkConfirmItemsZeroCount(
                    workspaceId = ws.id,
                    sessionId = ws.activeSessionId,
                    sessionTitle = ws.resolvedSessionTitle,
                    items = validItems,
                ).onSuccess { count ->
                    confirmedCount = count
                    syncStateFromLocalCache(ws.id, items = true, history = true)
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to confirm zero counts"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                syncStateFromLocalCache(ws.id, items = true, history = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Confirmed $confirmedCount SKU(s) as zero (0) offline — will sync")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(ws.id, items = true, history = true, delayMs = 150L)
                    onComplete()
                    _snackbarMessages.tryEmit("Confirming $confirmedCount SKU(s) as zero (0) — syncing")
                } else {
                    onComplete()
                    _snackbarMessages.tryEmit("Confirmed $confirmedCount pending SKU(s) as zero (0)")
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
        initialLocationCounts: List<LocationCountBreakdown> = item.locationCounts,
        initialDamagedCountQty: Double? = item.effectiveDamagedCountQty,
        packageSummary: String = "",
        varianceReason: String = "",
        notes: String = "",
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        if (ws.isSessionLocked) {
            _snackbarMessages.tryEmit("Current count session is locked — unlock or start a new session")
            return
        }
        val workspaceId = ws.id
        val tolerancePct = ws.resolvedVarianceTolerancePct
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
                    initialLocationCounts = initialLocationCounts,
                    initialDamagedCountQty = initialDamagedCountQty,
                    packageSummary = packageSummary,
                    varianceReason = varianceReason,
                    tolerancePct = tolerancePct,
                    notes = notes,
                ).onSuccess {
                    syncStateFromLocalCache(workspaceId, items = true, history = true, activity = true)
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to save physical count"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                syncStateFromLocalCache(workspaceId, items = true, history = true, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Physical count saved offline — will sync automatically")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(workspaceId, items = true, history = true, delayMs = 150L)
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
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    onComplete()
                    _snackbarMessages.tryEmit("Note queued — syncing to team chat")
                } else {
                    onComplete()
                }
            }
        }
    }

    fun shareScanPagesToTeamChat(
        pages: List<SharedScanPageInput>,
        onResult: (Result<String>) -> Unit = {},
    ) {
        if (_isSharingScan.value) return
        val workspace = activeWorkspace.value
        if (workspace == null) {
            val msg = "Join or select a workspace before sharing in Team Chat."
            _snackbarMessages.tryEmit(msg)
            onResult(Result.failure(IllegalStateException(msg)))
            return
        }
        if (!isOnline.value) {
            val msg = "Connect to the internet to share scan images in Team Chat"
            _snackbarMessages.tryEmit(msg)
            onResult(Result.failure(IllegalStateException(msg)))
            return
        }
        if (pages.isEmpty() || pages.size > SharedScanUtils.MAX_SHARED_SCAN_PAGES) {
            val msg = if (pages.isEmpty()) {
                "Select at least one scan page to share."
            } else {
                "Select up to ${SharedScanUtils.MAX_SHARED_SCAN_PAGES} scan pages to share."
            }
            _snackbarMessages.tryEmit(msg)
            onResult(Result.failure(IllegalArgumentException(msg)))
            return
        }

        viewModelScope.launch {
            _isSharingScan.value = true
            try {
                if (!isOnline.value) {
                    val msg = "Connect to the internet to share scan images in Team Chat"
                    _snackbarMessages.tryEmit(msg)
                    onResult(Result.failure(IllegalStateException(msg)))
                    return@launch
                }

                val compressedPages = withContext(Dispatchers.IO) {
                    pages.map { pageInput ->
                        DocumentScanImageProcessor.compressImageFileForChatShare(
                            imageFile = pageInput.imageFile,
                            maxLongEdgePx = SharedScanUtils.SHARED_SCAN_LONG_EDGE_PX,
                            maxBytes = SharedScanUtils.MAX_SHARED_SCAN_PAGE_BYTES,
                        ).getOrThrow()
                    }
                }

                if (!isOnline.value) {
                    val msg = "Connect to the internet to share scan images in Team Chat"
                    _snackbarMessages.tryEmit(msg)
                    onResult(Result.failure(IllegalStateException(msg)))
                    return@launch
                }

                val currentItems = (rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
                val currentBatches = (rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
                val attachedRefs = SharedScanUtils.buildAttachedScanItemRefs(
                    attachedItems = pages.flatMap { it.attachedItems },
                    inventoryItems = currentItems,
                    batches = currentBatches,
                    blindCountMode = workspace.blindCountMode,
                )
                val scanTitle = SharedScanUtils.deriveSharedScanTitleFromInputs(pages)

                val sendResult = withTimeoutOrNull(30_000L) {
                    repository.shareScanMessage(
                        workspaceId = workspace.id,
                        scanTitle = scanTitle,
                        pages = compressedPages,
                        attachedScanItems = attachedRefs,
                        blindCountMode = workspace.blindCountMode,
                    )
                }

                if (sendResult == null) {
                    val timeoutMsg = "Sharing timed out. Check your internet connection and try again."
                    _snackbarMessages.tryEmit(timeoutMsg)
                    onResult(Result.failure(IllegalStateException(timeoutMsg)))
                } else {
                    sendResult
                        .onSuccess {
                            val pageLabel = if (compressedPages.size == 1) "1 page" else "${compressedPages.size} pages"
                            val successMsg = "Shared \"$scanTitle\" ($pageLabel) to Team Chat"
                            _snackbarMessages.tryEmit(successMsg)
                            onResult(Result.success(successMsg))
                        }
                        .onFailure { err ->
                            val errMsg = err.localizedMessage ?: "Unable to share scan in Team Chat."
                            _snackbarMessages.tryEmit(errMsg)
                            onResult(Result.failure(err))
                        }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errMsg = e.localizedMessage ?: "Unable to prepare scan images for Team Chat."
                _snackbarMessages.tryEmit(errMsg)
                onResult(Result.failure(e))
            } finally {
                _isSharingScan.value = false
            }
        }
    }

    suspend fun loadChatScanPageFile(
        workspaceId: String,
        messageId: String,
        pageIndex: Int,
    ): Result<File> {
        if (workspaceId.isBlank() || messageId.isBlank() || pageIndex < 0) {
            return Result.failure(IllegalArgumentException("Invalid scan page reference."))
        }
        val ws = activeWorkspace.value
        if (ws == null || ws.id != workspaceId || currentUserId !in ws.memberUids || ws.isMemberBlocked(currentUserId)) {
            val manager = chatScanCacheManager
            if (manager != null) {
                withContext(Dispatchers.IO) {
                    manager.clearWorkspace(workspaceId)
                }
            }
            return Result.failure(IllegalAccessException("Workspace access is unavailable."))
        }

        val manager = chatScanCacheManager
        val cachedFile = if (manager != null) {
            withContext(Dispatchers.IO) {
                manager.getCachedPageFile(workspaceId, messageId, pageIndex)
            }
        } else {
            null
        }
        if (cachedFile != null) {
            return Result.success(cachedFile)
        }

        val fetched = repository.fetchSharedScanPage(workspaceId, messageId, pageIndex)
        return fetched.mapCatching { page ->
            val bytes = page.bytes?.toBytes()
                ?: throw IllegalStateException("Scan page image data is missing.")
            withContext(Dispatchers.IO) {
                if (manager != null) {
                    manager.writeCachedPage(workspaceId, messageId, pageIndex, bytes)
                } else {
                    File.createTempFile("chat_scan_${pageIndex}_", ".jpg").apply {
                        writeBytes(bytes)
                        deleteOnExit()
                    }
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
                    scanPageCount = message.scanPageCount,
                ).onSuccess {
                    val manager = chatScanCacheManager
                    if (manager != null) {
                        withContext(Dispatchers.IO) {
                            manager.clearMessage(workspaceId, message.id)
                        }
                    }
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to delete message"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                val manager = chatScanCacheManager
                if (manager != null) {
                    withContext(Dispatchers.IO) {
                        manager.clearMessage(workspaceId, message.id)
                    }
                }
                _isMutating.value = false
                onComplete()
                _snackbarMessages.tryEmit("Message deletion queued offline")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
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

    suspend fun buildPhysicalCountCsvBytes(): ByteArray {
        ensureFullCatalogLoaded(includeBatches = true, includeHistory = false)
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
            ensureFullCatalogLoaded(includeBatches = false, includeHistory = true)
            val loaded = (_rawCountHistoryState.value as? UiState.Success)?.data?.data
                ?.takeIf { it.isNotEmpty() }
                ?: _cachedRecentHistory.value
            if (loaded.isNotEmpty()) {
                loaded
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
        if (ws.isSessionLocked) {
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
                        tolerancePct = ws.resolvedVarianceTolerancePct,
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
                        tolerancePct = ws.resolvedVarianceTolerancePct,
                    )
                }
                res.onSuccess {
                    syncStateFromLocalCache(
                        workspaceId,
                        batches = true,
                        items = syncItemPhysicalCount,
                        history = syncItemPhysicalCount,
                        activity = true,
                    )
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Unable to save batch"
                    errorMsg = msg
                    if (timedOut) {
                        _snackbarMessages.tryEmit(msg)
                    }
                }
            }
            if (wasOffline) {
                _isMutating.value = false
                syncStateFromLocalCache(workspaceId, batches = true, items = syncItemPhysicalCount, history = syncItemPhysicalCount, delayMs = 150L)
                onComplete()
                _snackbarMessages.tryEmit("Batch saved offline — will sync automatically")
            } else {
                val finished = withTimeoutOrNull(ONLINE_MUTATION_TIMEOUT_MS) { job.join() } != null
                timedOut = !finished
                _isMutating.value = false
                val emittedError = errorMsg
                if (emittedError != null) {
                    _snackbarMessages.tryEmit(emittedError)
                } else if (!finished) {
                    syncStateFromLocalCache(workspaceId, batches = true, items = syncItemPhysicalCount, history = syncItemPhysicalCount, delayMs = 150L)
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
        if (!ws.isSupervisorOrOwner(currentUserId)) {
            _snackbarMessages.tryEmit("Only Supervisors or Owners can delete batches")
            return
        }
        if (ws.isSessionLocked) {
            _snackbarMessages.tryEmit("Current count session is locked — unlock or start a new session")
            return
        }
        val workspaceId = ws.id
        val existingBatchesForItem = (rawBatchesState.value as? UiState.Success)?.data?.data.orEmpty()
            .filter { it.itemId == batch.itemId }
        val item = (rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
            .firstOrNull { it.id == batch.itemId }
        launchMutation(
            fallbackError = "Unable to delete batch",
            syncOnSuccess = {
                syncStateFromLocalCache(
                    workspaceId,
                    batches = true,
                    items = syncItemPhysicalCount,
                    history = syncItemPhysicalCount,
                    activity = true,
                )
            },
            onOffline = {
                syncStateFromLocalCache(
                    workspaceId,
                    batches = true,
                    items = syncItemPhysicalCount,
                    history = syncItemPhysicalCount,
                    delayMs = 150L,
                )
                onComplete()
                _snackbarMessages.tryEmit("Batch deletion queued offline — will sync")
            },
            onTimeout = {
                syncStateFromLocalCache(
                    workspaceId,
                    batches = true,
                    items = syncItemPhysicalCount,
                    history = syncItemPhysicalCount,
                    delayMs = 150L,
                )
                onComplete()
                _snackbarMessages.tryEmit("Deleting batch ${batch.batchNumber} — syncing to cloud")
            },
            onSuccess = {
                onComplete()
                _snackbarMessages.tryEmit(
                    if (syncItemPhysicalCount) "Deleted batch ${batch.batchNumber} & updated count"
                    else "Deleted batch ${batch.batchNumber}",
                )
            },
        ) {
            repository.deleteBatch(
                workspaceId = workspaceId,
                batch = batch,
                existingBatchesForItem = existingBatchesForItem,
                syncItemPhysicalCount = syncItemPhysicalCount,
                item = item,
                sessionId = ws.activeSessionId,
                sessionTitle = ws.resolvedSessionTitle,
                tolerancePct = ws.resolvedVarianceTolerancePct,
            )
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
                val msg = if (ws.defaultWarehouseCreated) {
                    "Created \"${ws.name}\" · Code: ${ws.joinCode}"
                } else {
                    "Workspace created, but the default warehouse could not be created. Add one in Warehouses."
                }
                _snackbarMessages.tryEmit(msg)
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

    fun toggleMemberSupervisorRole(targetUid: String, isSupervisor: Boolean) {
        val ws = activeWorkspace.value ?: return
        val memberName = ws.memberDisplayName(targetUid)
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.updateMemberSupervisorRole(ws, targetUid, isSupervisor)
            _isMutating.value = false
            result.onSuccess {
                _snackbarMessages.tryEmit(
                    if (isSupervisor) "Promoted $memberName to Supervisor"
                    else "Changed $memberName back to Warehouse Worker",
                )
            }.onFailure { err ->
                _snackbarMessages.tryEmit(err.localizedMessage ?: "Unable to update member role")
            }
        }
    }

    fun shareReorderListToTeamChat(
        summary: ReorderAndExpiryAlertsSummary,
        onComplete: () -> Unit = {},
    ) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            ensureFullCatalogLoaded(includeBatches = false, includeHistory = false)
            val allItems = (rawItemsState.value as? UiState.Success)?.data?.data.orEmpty()
            val taggedIds = summary.lowStockItems.map { it.itemId }.toSet()
            val taggedItems = allItems.filter { it.id in taggedIds }.take(20)
            val messageText = DashboardAnalyticsUtils.formatReorderShareText(ws.name, summary, maxEntriesPerSection = 12)
            val priority = if (summary.expiryAlertBatches.any { it.status == BatchExpiryStatus.EXPIRED }) {
                MessageTagPriority.URGENT
            } else if (summary.lowStockItems.isNotEmpty()) {
                MessageTagPriority.SHORTAGE_ALERT
            } else {
                MessageTagPriority.EXPIRY_WARNING
            }
            sendTeamMessage(
                text = messageText,
                tag = priority,
                taggedItems = taggedItems,
                onComplete = {
                    onComplete()
                    _snackbarMessages.tryEmit("Posted Reorder & Expiry Alerts to Team Chat")
                },
            )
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
                val manager = chatScanCacheManager
                if (manager != null) {
                    withContext(Dispatchers.IO) {
                        manager.clearWorkspace(ws.id)
                    }
                }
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
        val whId = workspace?.activeSessionScopeWarehouseId?.trim().orEmpty()
        val whName = workspace?.activeSessionScopeWarehouseName?.trim().orEmpty()
        val cat = workspace?.activeSessionScopeCategory.orEmpty()
        val abc = workspace?.activeSessionScopeAbcClass.orEmpty()
        val scoped = items.filter { item ->
            val matchesWh = whId.isBlank() ||
                item.warehouseId.trim() == whId ||
                (whName.isNotBlank() && item.warehouseName.trim().equals(whName, ignoreCase = true)) ||
                item.locationCounts.any {
                    it.warehouseId.trim() == whId ||
                        (whName.isNotBlank() && it.warehouseName.trim().equals(whName, ignoreCase = true))
                }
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
        const val PAGE_SIZE = 20
        const val STOP_TIMEOUT_MS = 5000L
        const val OFFLINE_GRACE_MS = 500L
        const val ONLINE_MUTATION_TIMEOUT_MS = 6000L
        val historyFilterDateFormat: ThreadLocal<SimpleDateFormat> =
            ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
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

internal const val LOCKED_SESSION_DELETE_WAREHOUSE_MESSAGE =
    "Unlock the count session before deleting a warehouse."

internal fun deleteWarehouseBlockReason(
    isSupervisorOrOwner: Boolean,
    isSessionLocked: Boolean,
): String? = when {
    !isSupervisorOrOwner -> "Only Supervisors or Owners can delete warehouses"
    isSessionLocked -> LOCKED_SESSION_DELETE_WAREHOUSE_MESSAGE
    else -> null
}

