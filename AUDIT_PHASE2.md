# Audit Fix Phase 2 Checklist (Medium Priority: #9 - #21)

Pre-Phase 2 Prerequisite:
- [x] Phase 1 verified on disk (blockedMemberUids join check, Owner/Supervisor delete rules, `!isWorkspaceSessionLocked` on `/batches`, `fetchWorkspaceCountHistoryDelta` pagination, manual Good/Damaged inputs when `autoSumBatches` is false)
- [x] Bulk `deleteItems`: query Firestore for ALL batches of selected items (not only in-memory `linkedBatches`) + test in `InventoryRepositoryRuleTest.kt`, separate commit.

## Batch 1 (`deleteItems` + `#9`, `#10`, `#11`, `#13`)
- [x] **#9** `InventoryViewModel` / `InventoryListScreen` / `StockCountScreen`: Inventory Master and Stock Count share `_globalTableSearchQuery` and `_hasMoreServerItems`. Clearing filters in Stock Count wipes Inventory Master search. Fix: separate search query and pagination state per tab.
- [x] **#10** `WarehouseAbcSetupScreen` / `SettingsScreen`: "Clear Filters" clears `filterWarehouseId` locally but does not call `onWarehouseFilterChange(null)`. Also `NewCountSessionDialog` (`SettingsScreen ~L1330`) ignores legacy `warehouseName` and batch warehouses in its SKU count preview. Fix: call `onWarehouseFilterChange(null)` and reuse `WarehouseMatchUtils`.
- [x] **#11** `InventoryComponents.kt` (`MetricsSummaryStrip` used in `InventoryListScreen`) & other unmasked screens: shows `ERP CLOSING` / `inStockQty` even when `blindCountMode` is on. Fix: pass `blindCountMode` and mask `ERP CLOSING` for uncounted items when blind mode is active, and verify/mask other screens showing `ERP CLOSING` / `inStockQty` unmasked.
- [x] **#12** DONE in Phase 1 (warehouse-filtered pagination for legacy items). Verify only.
- [x] **#13** `InventoryViewModel`: batch/warehouse `UiState.Error` is silently turned into empty lists (0 warehouses, 0 expiring lots). Fix: surface an error banner/indicator instead of masking as zero data.

## Batch 2 (`#14` - `#17`)
- [x] **#14** `PrivateScanRepository (~L71-107)`: `upsertDocument` and `upsertAttachedItems` are not in one Room transaction. Fix: wrap in `database.withTransaction`, and handle JPEG file cleanup safely around the commit.
- [x] **#15** `DocumentScanImageProcessor` / `ScanEditorDialog` / `ScanDetailScreen`: intermediate bitmaps are not recycled in `scaleDownIfNeeded`; `previewBitmap` may be recycled while Compose still draws it; `!!` on nullable bitmaps. Fix: recycle superseded intermediates, avoid premature recycling of active bitmaps, replace `!!` with safe checks.
- [x] **#16** `NetworkMonitor`: only checks `NET_CAPABILITY_INTERNET` and sets `online=true` in `onAvailable`. Fix: also require `NET_CAPABILITY_VALIDATED` and evaluate real connectivity in `onAvailable`. IMPORTANT: do not break offline mode; confirm queued offline writes still work and sync when network returns.
- [x] **#17** `GoogleAuthHelper` (`attemptAutoSignIn`, `onGoogleSignInClicked`): `CancellationException` is swallowed by generic catch. Fix: catch and rethrow `CancellationException` first.

## Batch 3 (`#18` - `#21`)
- [x] **#18** `InventoryModels.kt` `StockBatch.computeDaysUntilExpiry`: dividing millis by `86_400_000` is off by one across DST. Fix: normalize to date-only (UTC or add 12h before dividing).
- [x] **#19** `BatchesScreen`: editing a batch whose SKU is not in the first 20 loaded items creates a dummy `InventoryItem` with `qtyOfPkg = 1.0`; `BatchFormDialog` keys `PackageMultiplierCalculator` on `editingBatch?.id` so it does not reset on duplicate merge. Fix: key on `activeEditingBatch?.id` and resolve the real parent item from cache/Firestore.
- [x] **#20** `StockCountScreen` / `BatchesScreen`: `LaunchedEffect(item.physicalCountQty...)` overwrites `goodText`/`damagedText` from remote sync even if user is typing; typing in manual fields increments `calcClearSignal` and silently wipes calculator rows. Fix: add `isDirty` flag before overwriting from remote; do not silently wipe calculator lines.
- [x] **#21** `WeeklyStockReminderManager` / `SettingsScreen`: `setSmallIcon(R.mipmap.ic_launcher)` shows a solid square — create monochrome vector `ic_notification_stock.xml`. Also `SettingsScreen` reads `SharedPreferences` on UI thread (`isReminderEnabled`) — load it asynchronously.

## STATUS
- Batch 1 (`deleteItems`, `#9`, `#10`, `#11`, `#12`, `#13`): DONE
- Batch 2 (`#14`, `#15`, `#16`, `#17`): DONE
- Batch 3 (`#18`, `#19`, `#20`, `#21`): DONE
- Phase 3 Done: `#22`, `#23`, `#24`, `#25`, `#26`, `#27` | TODO: None
- Phase 1 `#5` Gap 2 (`deleteWarehouse` full Firestore item/batch reassignment): DONE | Gap 1 (`createWorkspaceInternal` default warehouse retry + zero-warehouse safety): DONE | Locked-session `deleteWarehouse` guard (Option A): DONE
- Document Scanner Upgrade: Replaced capture+crop with Google ML Kit Document Scanner (`play-services-mlkit-document-scanner:16.0.0`, `SCANNER_MODE_FULL`, `RESULT_FORMAT_JPEG`, page limit 10, gallery import enabled), copying result URIs immediately into private storage for the existing Room/OCR pipeline while keeping `ScanEditorDialog` + `DocumentScanImageProcessor` as fallback and editor.
- Team Chat Shared Scans: Step 1 DONE (`SharedScanItemRef` / `SharedScanPage` / `TeamMessage` models, backward-compatible deserialization, `firestore.rules` for `messages` + `scanPages`, and emulator rule tests); Step 2 DONE (`SharedScanUtils` + `DocumentScanImageProcessor` 1280px/<700KB compression, max-5 page picker, `"Share this scan with the whole team?"` confirmation, offline guard, atomic `WriteBatch` send with 30-day `expireAt`, blind-count balance protection, and `SharedScanUtilsTest`); Step 3 DONE (`ChatScanCacheManager` 50 MB LRU disk cache in `cacheDir/chat_scan_cache` with clear-on-block/remove/leave, lazy page-1 `720px` bubble preview in fixed `240dp` container + `"1/N"` badge + attached items card with bold SKU deep links & `blindCountMode` balance masking + retry error state, fullscreen pinch-zoom `1280px` `HorizontalPager` loading pages 2..N on demand, `MaterialTheme.colorScheme` only, `>=14sp` text, and `ChatScanCacheManagerTest`); Step 4 DONE (sender-only atomic `WriteBatch` `deleteTeamMessage` deleting `/messages/{messageId}` + `scanPages/0..(N-1)` + local cache files with `"Delete this scan message for everyone?"` dialog, silent once-per-session max-10 expired-scan batch cleanup for Owners/Supervisors, feed-disappearance cache pruning, TTL setup docs for DB `ai-studio-android-stocksyn-1ffa6225-6af2-445c-9f08-b6c3444afed9`, and expiry-selection unit tests).

## Phase 3 (`#22` - `#27`)
- [x] **#22** `TeamChatScreen` (`rememberSaveable` `activeSubTab`, auto-scroll only near bottom or after sending) & `TeamWorkspaceScreen` (`try/catch` chooser, remove `!!`).
- [x] **#23** Touch targets >= 48dp without expanding dense table row height.
- [x] **#24** Move hardcoded `Color(0xFF...)` into `ErpSemanticColors` / `MaterialTheme.colorScheme` (normal, high-contrast, dark readable).
- [x] **#25** `AuditPdfReportGenerator` footer page count / comment consistency.
- [x] **#26** Remove confirmed dead code, reuse `SimpleDateFormat` (`Syncing...` on null `createdAt`), safe-replace `!!`.
- [x] **#27** Document `build.gradle.kts` plugins/deps and add offline unit tests for pagination and dirty flags.

## Final Summary (`#1` - `#27`)
- **#1 [DONE]**: `InventoryRepository` paginates history/activity deltas at page size 100 and omits limits on items/batches/warehouses/sessions; `InventoryViewModel` + `StockSyncHome` load full catalog for Dashboard, CSV/PDF exports, `@SKU` picker, and session resets, and resolve deep-linked SKUs via `fetchItemById`.
- **#2 [DONE]**: `firestore.rules` restricts `/items`, `/warehouses`, `/batches` deletes and `/warehouses` creates/updates to `isWorkspaceSupervisor`; UI hides warehouse add/edit/delete and batch delete for workers and exposes no item delete UI.
- **#3 [DONE]**: `firestore.rules` and `joinWorkspaceByCode` reject users in `blockedMemberUids`; `removeMemberFromWorkspace` appends to `blockedMemberUids`; `TeamWorkspaceScreen` gives the Owner Unblock buttons for both active and removed blocked members.
- **#4 [DONE]**: `firestore.rules` enforces `!isWorkspaceSessionLocked(workspaceId)` on `/batches` `create`, `update`, and `delete`.
- **#5 [DONE]**: `deleteItems` deletes linked batches before parent items with partial counts; `deleteWarehouse` refuses locked sessions with `"Unlock the count session before deleting a warehouse."`, queries Firestore for all linked items (`warehouseId`/code/`warehouseName` via `WarehouseMatchUtils`) and batches, and reassigns in chunks before deleting the warehouse; `createWorkspaceInternal` retries default `WH-01` creation once and preserves workspace creation with a warning if it still fails.
- **#6 [DONE]**: `StockCountScreen` renders `Good Usable Qty`, `Damaged / Hold`, `Audit Notes`, and `"Save & Log"` whenever `autoSumBatches` is `false`.
- **#7 [DONE]**: `StockCountScreen` renders an editable `Good Usable Qty` input in `LOCATION_WISE` mode when `locationRows` is empty.
- **#8 [DONE]**: `deleteWarehouse`, `deleteItem`, and `deleteBatch` use `launchMutation` (`ONLINE_MUTATION_TIMEOUT_MS = 6000L`, avoiding the `500L` grace timeout); `deleteItem` queries and deletes all linked batches via `fetchKnownBatchIdsForItem`.
- **#9 [DONE]**: Separated search queries and server pagination state between Inventory Master and Stock Count tabs in `InventoryViewModel`, `InventoryListScreen`, and `StockCountScreen`.
- **#10 [DONE]**: Wired `"Clear Filters"` in `WarehouseAbcSetupScreen` to `onWarehouseFilterChange(null)` and reused `WarehouseMatchUtils` in `SettingsScreen` session SKU preview.
- **#11 [DONE]**: Masked `ERP CLOSING` / `inStockQty` when `blindCountMode` is active for uncounted items in `MetricsSummaryStrip` and related views.
- **#12 [DONE]**: Verified warehouse-filtered pagination support for legacy items from Phase 1.
- **#13 [DONE]**: Surfaced auxiliary sync error banners for warehouse/batch `UiState.Error` instead of silently showing zero counts.
- **#14 [DONE]**: Wrapped `upsertDocument` and `upsertAttachedItems` in Room `withTransaction` with safe JPEG cleanup in `PrivateScanRepository`.
- **#15 [DONE]**: Recycled superseded intermediate bitmaps in `DocumentScanImageProcessor`, prevented premature recycling of active Compose bitmaps, and replaced `!!` checks safely.
- **#16 [DONE]**: Updated `NetworkMonitor` to require `NET_CAPABILITY_VALIDATED` with validation grace handling so offline queued writes and Wi-Fi transitions behave reliably.
- **#17 [DONE]**: Rethrew `CancellationException` before generic catches in `GoogleAuthHelper`.
- **#18 [DONE]**: Normalized `StockBatch.computeDaysUntilExpiry` to date-only calculations across DST boundaries and added unit tests.
- **#19 [DONE]**: Keyed `PackageMultiplierCalculator` on `activeEditingBatch?.id` and resolved missing parent `InventoryItem`s from cache/Firestore instead of using a `1.0` dummy item.
- **#20 [DONE]**: Added dirty-state reconciliation (`isGoodDirty`/`isDamagedDirty`/`isNotesDirty`) so remote syncs and manual edits do not wipe user input or calculator rows.
- **#21 [DONE]**: Added monochrome vector `ic_notification_stock.xml` for notifications and loaded `SharedPreferences` reminder state off the main thread.
- **#22 [DONE]**: Preserved `TeamChatScreen` `activeSubTab` with `rememberSaveable`, restricted auto-scroll to near-bottom or post-send, wrapped chooser `startActivity` in `try/catch`, and removed `!!` in `TeamWorkspaceScreen`.
- **#23 [PARTIAL]**: Expanded primary action touch targets toward 48dp without inflating dense table row heights (compact sheet batch/location icon pairs at `29.dp` width in `BatchesErpTable` / `StockCountScreen` flagged for follow-up).
- **#24 [DONE]**: Moved hardcoded hex colors into `ErpSemanticColors` / `MaterialTheme.colorScheme` across normal, high-contrast, and dark modes.
- **#25 [DONE]**: Aligned `AuditPdfReportGenerator` footer page count rendering and comments.
- **#26 [DONE]**: Removed confirmed dead code, reused `SimpleDateFormat` (`Syncing...` on null `createdAt`), and safely replaced `!!` usages.
- **#27 [DONE]**: Documented `build.gradle.kts` plugins/dependencies and added offline unit tests (`OfflinePaginationUtilsTest`, `StockCountDraftSyncTest`).



