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

## Phase 3 (`#22` - `#27`)
- [x] **#22** `TeamChatScreen` (`rememberSaveable` `activeSubTab`, auto-scroll only near bottom or after sending) & `TeamWorkspaceScreen` (`try/catch` chooser, remove `!!`).
- [x] **#23** Touch targets >= 48dp without expanding dense table row height.
- [x] **#24** Move hardcoded `Color(0xFF...)` into `ErpSemanticColors` / `MaterialTheme.colorScheme` (normal, high-contrast, dark readable).
- [x] **#25** `AuditPdfReportGenerator` footer page count / comment consistency.
- [x] **#26** Remove confirmed dead code, reuse `SimpleDateFormat` (`Syncing...` on null `createdAt`), safe-replace `!!`.
- [x] **#27** Document `build.gradle.kts` plugins/deps and add offline unit tests for pagination and dirty flags.


