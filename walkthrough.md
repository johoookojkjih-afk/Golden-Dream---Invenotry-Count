# Security Summary

This document summarizes the security vulnerabilities identified and resolved in the Markhor ERP Android codebase, along with concrete proof-of-concept verification checks confirming each fix without disrupting warehouse workflows, MS Access sync compatibility, or offline operations.

## Summary of Fixes

1. **Separated Internal Reminder Alarm Receiver from Exported Boot Receiver**
   - `AndroidManifest.xml` previously declared `com.example.ACTION_WEEKLY_STOCK_REMINDER` on an exported broadcast receiver (`WeeklyStockReminderReceiver`). Any external app could forge a broadcast to trigger stock reminder notifications repeatedly.
   - Separated the internal alarm delivery into a dedicated non-exported receiver (`WeeklyReminderAlarmReceiver`, `android:exported="false"`), scoped `PendingIntent` delivery explicitly with `setPackage(context.packageName)`, and restricted `WeeklyStockReminderReceiver` strictly to Android system boot, package-replace, and clock-change broadcasts.

2. **Neutralized CSV Spreadsheet Formula Injection in Exports**
   - `PhysicalCountCsvExporter.escapeCsvCell` previously wrote unescaped strings beginning with `=`, `+`, `-`, `@`, tab, or carriage return directly into `.csv` output, allowing user-controlled SKU names, notes, or breakdown text to execute formulas when opened in desktop spreadsheet software.
   - Added `sanitizeCsvFormula` to prefix potentially executable formula cells with `'` while preserving valid signed decimal variance quantities (`-10`, `+5`, `-2.625`, `+5.55`).

3. **Redacted User Email & Tenant PII from Firestore Error Logs**
   - `FirestoreErrorHandler.kt` serialized raw user `email`, provider emails, and `tenantId` values into Android `Log.e` logcat output on Firestore errors.
   - Masked user `email` and `tenantId` fields to `"[REDACTED]"` (and converted provider email presence to a boolean `hasEmail` flag) before constructing or logging error JSON.

4. **Validated Notification Deep-Link Destination & Removed Internal CI Secret Disclosure**
   - `MainActivity.consumeDeepLinkIntent` now checks extracted destination strings against an explicit allowlist (`ALLOWED_DEEP_LINK_DESTINATIONS`) instead of trusting arbitrary intent extras.
   - Replaced the fallback configuration error message that named internal repository secret keys with safe user-facing administrator guidance.

5. **Disabled Cleartext Backup / Device Transfer of Cached Operational Data**
   - `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml` previously left auto-backup rules unconfigured with placeholder comments.
   - Explicitly excluded `sharedpref`, `database`, and `file` domains from cloud backups and device transfers so offline Firestore caches, sync cursors, and session state remain confined to encrypted device storage.

6. **Bounded Cache Storage Growth & Hardened Corrupted Cache Handling**
   - `AuditPdfReportGenerator` now prunes stale report PDFs under `cacheDir/reports` (retaining only the newest generated reports) to avoid unbounded local storage growth.
   - `InventoryRepository` cache readers and document mappers now catch malformed document payloads, reject blank document IDs, deduplicate record IDs, and clamp invalid/NaN/negative quantities to safe finite values.

## PoC Verification

- **Reminder Spoof Resistance**: Dispatching an implicit broadcast targeting `com.example.ACTION_WEEKLY_STOCK_REMINDER` from outside the application process can no longer reach `WeeklyReminderAlarmReceiver` because `android:exported="false"` blocks cross-app delivery at the Android OS binder boundary, and `WeeklyStockReminderReceiver` ignores non-system actions.
- **CSV Formula Neutralization**: Verified via automated JUnit4 test `PhysicalCountCsvExporterTest.escapeCsvCell_neutralizesFormulasWhilePreservingSignedNumbers`:
  - Inputs `"=SUM(A1:A10)"`, `"+cmd|'/C calc'!A0"`, `"-1+1"`, `"@SUM(1+1)"`, `"\t=1+1"`, and `"  =1+1"` are escaped with a leading `'` so spreadsheet applications treat them strictly as text literals.
  - Legitimate numerical variance cells (`"-10"`, `"+5"`, `"-2.625"`, `"+5.55"`) remain untouched and continue to pass all reconciliation and UTF-8 BOM tests.
- **PII Redaction**: Inspected `FirestoreErrorHandler.handleFirestoreError` JSON construction to confirm `email`, provider `email`, and `tenantId` strings are never written in cleartext to logcat output.
- **Deep-Link Allowlisting & Backup Exclusions**: Verified invalid destination extras passed to `MainActivity` are ignored, internal CI secret identifiers are absent from UI strings, and both Android backup rule XMLs contain explicit exclusions for `sharedpref`, `database`, and `file` domains without placeholder comments.
