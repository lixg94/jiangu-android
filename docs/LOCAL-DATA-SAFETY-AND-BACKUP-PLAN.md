# Local Data Safety and Backup/Restore Acceptance Plan

**Status: required before local persistence is accepted**
**Applies to:** the local watchlist database and any future locally stored user research data.
**Decision source:** `docs/LOCAL-FIRST-DELIVERY-DECISION.md` on the local-first roadmap PR. This document turns the local-data safety gate into implementation and testable acceptance criteria.

## Current verified baseline

- `WatchlistDatabase` uses Android `SQLiteOpenHelper`, schema version 4, and enables foreign keys and WAL.
- Android 15 instrumentation covers basic local mutations, outbox atomicity, database reopen, and v1/v2/v3-to-v4 migration with multiple entries and outbox operations. The v4 migration creates and verifies the partial unique index for active securities; a duplicate-active-security legacy fixture verifies migration rollback.
- The Settings page exposes logical JSON export and import with a validation preview, explicit merge choice, and a second confirmation before replace. Database instrumentation for export, import, rollback, and close/reopen round-trip passed on Android 15 CI; physical-device verification of the full UI flow remains outstanding.
- `WatchlistDatabase` now registers a custom `DatabaseErrorHandler` and persists a private incident marker before attempting to preserve the database and existing WAL/SHM/journal sidecars. Android 15 CI has passed deterministic callback-level preservation/quarantine, real damaged-header callback, and operation-time corruption tests. Real-corruption WAL/SHM preservation, full recovery, and user-visible handling are not yet accepted.
- The current schema still mixes user watchlist data with cloud-sync outbox, account binding, cursor, and conflict metadata. A raw database file is not a portable interchange format.

## Non-negotiable safety rules

1. Never silently replace unreadable or unrecognized user data with an empty database.
2. Never delete, reset, or recreate a damaged database until a byte-preserving diagnostic copy of the database and any relevant WAL/SHM sidecars has been attempted and verified.
3. If preservation fails, stop recovery and expose an actionable error. Do not continue by creating an empty database.
4. Never import data automatically on app launch, sign-in, or device registration.
5. Never overwrite a non-empty local workspace without a preview and a separate explicit confirmation.
6. Never import cloud credentials, auth sessions, account bindings, remote cursors, or sync conflict state from a portable backup.
7. Keep Android OS backup policy separate from the app's explicit export/restore feature. The current `allowBackup=false` setting must not be changed merely to claim that user-controlled backup exists.

## Portable backup format

Use a versioned logical JSON document, not a copied SQLite database file.

Required top-level fields:
- `format`: stable identifier, e.g. `jiangu-watchlist-backup`.
- `formatVersion`: positive integer; reject unknown future versions without modifying local data.
- `createdAt`: ISO-8601 timestamp.
- `entries`: ordered list of validated watchlist records.

Each entry must preserve:
- stable entry UUID;
- exchange-qualified security ID, symbol, display name, exchange and optional board;
- note;
- sort order;
- created/updated timestamps;
- deletion state only if the product explicitly chooses to preserve deleted entries in the backup contract.

Do not export account credentials, session tokens, Supabase state, outbox internals, remote revisions, pull cursors, or conflict payloads. Treat notes as user data: do not log backup contents or include them in analytics/diagnostics.

## Import contract

- Parse and validate the entire file before opening a write transaction.
- Enforce format/version, field types, UUID/timestamp validity, supported exchange identifiers, note length, and duplicate entry/security rules.
- Show a preview with valid entries, rejected entries, duplicate securities, and the exact effect on the current local list.
- Support explicit replace and merge semantics only after preview. Never infer the user's choice.
- Apply the accepted import atomically. Any validation or write failure must leave the pre-import local state unchanged.
- Do not silently import the backup's sync metadata. The current implementation blocks preview/import while the workspace is bound to a cloud account. It does not manufacture outbox operations for imported rows. Replace clears unclaimed local outbox rows before replacing entries; merge preserves existing local rows and their queued mutations while adding only new securities.
- Re-open the database after import and verify the resulting logical snapshot before reporting success.

## Corruption preservation and recovery

- Add an app-controlled corruption path only after verifying the Android `SQLiteOpenHelper` / `DatabaseErrorHandler` callback behavior for the supported API range.
- Before any destructive recovery, preserve the original database file and any existing `-wal` / `-shm` sidecars in app-private diagnostic storage. Use a unique incident identifier, write to temporary files, flush, and atomically finalize the preserved set where supported.
- Record only non-sensitive metadata (incident ID, file sizes, timestamps, SQLite error category, preservation outcome). Do not log notes or database row contents.
- If the original files cannot be preserved, do not delete/recreate them automatically.
- Recovery must be a user-visible decision: retry opening, restore a known-good logical backup, export diagnostic originals, or explicitly reset after warning that data may be lost.
- Do not claim that a copied raw database is necessarily recoverable; it is a forensic preservation artifact. A logical JSON backup is the portable restore source.

## Required automated tests

### Export/import
- Empty and populated export.
- Round-trip preserves IDs, exchange-qualified securities, names, notes, order, and timestamps.
- Malformed JSON, missing fields, invalid UUID/timestamp, unsupported future format, and duplicate securities are rejected before writes.
- Preview counts match the final operation.
- Replace and merge each require explicit selection.
- A failed import transaction leaves every pre-import record unchanged.
- Import while cloud account-bound follows the explicit block/reconciliation rule; it must not create cross-account outbox work.

### Migration
- v1/v2/v3 migration preserves multiple entries and all supported fields.
- A v3 fixture with duplicate active securities verifies that v4 unique-index creation fails atomically and rolls back the migration.
- An injected migration failure rolls back; the original database remains readable and retains its prior schema/data.
- Migration tests do not rely only on a single-row happy path.

### Corruption and restart
- A deterministic corruption test verifies that original database bytes and existing WAL/SHM sidecars are preserved before any reset.
- Preservation failure prevents automatic empty-database creation.
- No-network process restart keeps all local entries and notes.
- Recovery from a logical backup restores the expected snapshot and does not restore credentials or sync metadata.

## Delivery sequence

1. Keep the local-vs-cloud schema boundary visible as a separate architectural follow-up; do not extend the sync protocol as part of this gate.
2. Implement and test a versioned logical export format.
3. Implement previewed, transactional import with explicit replace/merge choice.
4. Expand and verify multi-record migration success and rollback, including unique-index conflicts.
5. Implement and test corruption preservation and a user-visible recovery state.
6. Complete physical-device verification of the Settings import/export flows.

## Acceptance status

Current gate status (2026-12-30):
- Local watchlist persistence is **partially implemented**.
- Logical JSON export/import is implemented. Android 15 instrumentation covers export filtering, preview/replace, merge deduplication, malformed and unsupported input rejection, cloud-bound workspace rejection, fractional numeric rejection, rollback after injected insert failure, and export/import/reopen round-trip.
- Commit `36c042578228341f59e0469ee26e643b497fd90b` passed Android Push, Android PR, and Supabase Database CI on 2026-12-30. The Android Push run `52690672999` uploaded instrumentation artifact `18215253301`; its XML reports 50 tests, 0 failures, 0 errors, and 0 skipped. The new `duplicateActiveSecuritiesAbortVersionThreeMigrationAndPreserveLegacyData` test is present and passed (0.102 seconds).
- The same instrumentation report includes v1/v2/v3 multi-record migration tests and the injected v3 migration rollback test. The successful migration path asserts that `index_watchlist_active_security` exists and is unique.
- Corruption handling is **partially implemented; not accepted**. Callback-level preservation/quarantine, real damaged-header callback, and open-handle operation-time corruption tests pass. Real-corruption WAL/SHM preservation, user-visible recovery, and physical-device verification remain outstanding.
- Local data safety remains **incomplete**. PR #4 must remain Draft/Open and must not be merged.


## Implementation progress (2026-12-30)

### Logical export
- Implemented a versioned logical JSON export for active watchlist entries (`jiangu-watchlist-backup`, format version 1).
- Export is generated from a single SQLite read transaction and includes user fields only: entry ID, exchange-qualified security ID, symbol, name, board, note, sort order, and timestamps.
- Export deliberately excludes remote revision, deletion tombstones, account binding, credentials, outbox, pull cursors, and conflict records.
- Added a Settings action using Android's system document picker (`CreateDocument`) so the user chooses the destination.
- The UI warns that the JSON file is not encrypted. Users should store it in a trusted location.
- Added an instrumentation test verifying the format and that cloud-sync metadata is absent.

### Logical import (implementation and Android instrumentation accepted; physical-device UI verification pending)
- Added full-file parsing before any write transaction. The parser validates format/version, required field types, canonical UUIDs, timestamps, exchange-qualified security IDs, duplicate IDs/securities, and the existing domain entry validator.
- Added a preview operation reporting backup count, current local count, new securities, and duplicates without changing data.
- Added explicit merge and replace modes. Merge preserves local rows and skips duplicate securities; replace clears the existing entries and their unclaimed outbox rows before inserting the backup snapshot.
- Import is one SQLite transaction. Any parse/validation/insert failure rolls back the transaction.
- To avoid cross-account side effects, preview/import is blocked when the workspace is cloud-account-bound. Imported rows do not create outbox operations or import remote metadata.
- Settings now uses Android's `OpenDocument` picker, shows a preview, provides a merge action, and requires a second confirmation before replace. Input files are capped at 10 MiB.
- Added instrumentation coverage for preview + replace, merge deduplication, malformed JSON rejection without data changes, and rejection of import in a cloud-bound workspace.
- Commit `36c0425` passed Android Push and PR verification, including connected instrumentation. Physical-device verification of the complete import/export UI flow remains outstanding.

### Remaining gaps
- The automated export → import → close/reopen logical snapshot round-trip test passed in Android instrumentation for commit `36c0425`.
- Additional negative coverage remains desirable for invalid timestamps and duplicate IDs/securities.
- Database corruption preservation/recovery is not implemented. Do not claim that raw database corruption can yet be recovered.
- Migration tests now cover multiple rows for v1/v2/v3 success paths, duplicate-active-security unique-index conflict rollback, and an injected v3 migration failure rollback; all passed in the Android 15 instrumentation run for commit `36c0425`.
- Concrete database access remains wired through the single `AppContainer` composition root; UI does not import the data implementation.
- PR #4 remains Draft/Open. Do not merge or modify `main`.

### Additional verification work (2026-12-30)
- Moved complete JSON parsing and domain validation outside the SQLite write transaction; the write transaction now begins only after the input document is fully validated.
- Added round-trip instrumentation coverage that exports, imports into a clean database, closes/reopens SQLite, and compares the resulting logical records.
- Added negative tests for unknown future backup versions and malformed UUIDs.
- Follow-up review identified lossy numeric parsing risks. The next patch enforces integer-only JSON values for `formatVersion` and `sortOrder`, with fractional-value rejection tests.
- A UI review identified overlapping preview/replace dialogs; the replace confirmation now suppresses the preview dialog while active.
- Added an injected SQLite trigger failure during replace to verify rollback restores the original watchlist rows and outbox mutations.
- Android CI for commit `f9cf08d` passed on both push and PR events, including connected instrumentation and process-restoration checks.

### Corruption-handler platform finding
- Android's `DatabaseErrorHandler` callback is available from API 11 and is supplied through the `SQLiteOpenHelper` constructor overload.
- AOSP's default handler closes the corrupt database and deletes its database file(s); therefore the default behavior is incompatible with the requirement to preserve original data before recovery.
- A custom handler must preserve the main database and any existing WAL/SHM sidecars before any destructive action. It must not delegate to the default handler after a failed preservation attempt.
- A custom handler alone is not sufficient: AOSP `SQLiteDatabase.open()` invokes `onCorruption()` and then retries `openInner()`. `SQLiteOpenHelper` also sets `CREATE_IF_NECESSARY`, caches an opened database, and its readable path may fall back to a read-only open. The app must therefore persist an incident marker during the callback and gate both `getWritableDatabase()` and `getReadableDatabase()` before and after the superclass call; the post-open check must close any database returned after the callback marked the file corrupt.
- The custom handler must never delegate to `DefaultDatabaseErrorHandler`: AOSP's default handler closes and deletes the database file(s). Preserve first, set a durable marker, close the corrupt handle without deleting files, and fail closed if preservation or marker persistence fails.
- Deterministic emulator tests must cover corruption reported before a handle opens and during an operation on an open handle, verify main DB plus existing WAL/SHM copies byte-for-byte, verify the marker blocks both writable and readable access (including helper recreation/process restart), and verify a preservation failure cannot result in a new empty database.
- Implementation has now started: the custom handler, durable marker, byte-verified preservation, and cached-helper/read-only-open quarantine gates are in place, with callback-level Android 15 tests passing. The real damaged-header callback test and operation-time corruption test now pass on Android 15 CI; real-corruption WAL/SHM preservation and user-visible recovery remain outstanding. Do not treat this partial implementation as an accepted corruption-recovery feature.


### Migration unique-index acceptance (2026-12-30)
- Fixed the v1/v2/v3-to-v4 migration to create the same partial unique index used by fresh databases: active (non-deleted) watchlist rows must have unique `security_id` values.
- Added post-migration schema verification using `PRAGMA index_list('watchlist_entries')` and an explicit assertion that the named index is unique.
- Added a v3 legacy database containing two active rows with the same `security_id`. The test verifies that index creation fails and SQLiteOpenHelper rolls the complete migration back: `user_version` remains 3, both legacy entries and both outbox operations remain, and the newly added `account_id` column is absent.
- Commit `36c042578228341f59e0469ee26e643b497fd90b` passed Android Push run `52690672999` and Android PR run `52690675057`; Supabase Database run `52690674988` also passed. The downloaded Android instrumentation XML reports 50 tests, 0 failures, 0 errors, 0 skipped, and includes the new duplicate-security rollback test as a passing case.
- This acceptance closes the multi-row and unique-index migration test gap. It does not close the separate corruption-preservation/recovery gate.


### Corruption guard implementation progress (2026-12-30)
- Added `WatchlistDatabaseCorruptionGuard` as the custom `DatabaseErrorHandler`. It writes a durable incident marker before copying the original main database and any existing WAL/SHM/journal sidecars into app-private no-backup storage; copies are flushed and checked by length and SHA-256, then the incident directory is atomically finalized.
- The handler never delegates to Android's destructive default handler and never deletes/recreates the original database. It closes the corrupt handle after the preservation attempt. If preservation fails, the marker remains and future access stays quarantined (fail closed).
- `WatchlistDatabase` checks the guard before and after both writable and readable opens and from SQLiteOpenHelper lifecycle callbacks, preventing the platform open retry or read-only fallback from silently returning a recreated/usable database after a corruption callback.
- Android Push run `52696247790` passed on commit `7535fe93004d973377b91cecfddd43aa448ddc50`. Its instrumentation XML reports **52 tests, 0 failures, 0 errors, 0 skipped**. Both callback-level tests passed: `corruptionCallbackPreservesDatabaseAndWalSidecarsAndBlocksBothOpenPaths` and `failedCorruptionPreservationStillLeavesDatabaseQuarantined`. Android PR run `52696253473` and Supabase Database run `52696253491` also passed.
- Added `realCorruptDatabaseHeaderTriggersHandlerAndPreservesOriginalFile` in commit `5c98c8951dfa51e3ffedae8c72a13e06a108dd07`; its initial CI run exposed an exception-type expectation mismatch. The test was corrected and its passing evidence is recorded in the later section below.
- Remaining gaps: a deterministic test of corruption discovered during an operation on an already-open handle; verification of the full WAL/SHM preservation path under a real corruption callback; a user-visible quarantine/recovery screen and explicit safe recovery/reset workflow; physical-device verification. Do not mark the corruption gate complete until these are closed.

### Real SQLite corruption callback verification (2026-12-30)
- The first real damaged-header run on commit `03a353fac6618089779619e997ed9dbbaf84a290` exposed a test expectation error: Android surfaced `SQLiteDatabaseCorruptException` directly from `SQLiteOpenHelper.getWritableDatabase()`, rather than the wrapper's `IllegalStateException`. The test failed before reaching its marker and preserved-byte assertions; this was not evidence that preservation had failed.
- Corrected only the expected exception type in commit `8c541917049693dd01395726ec8fdbecf6316970` (`fix(test): expect SQLiteDatabaseCorruptException on real corrupt header`).
- On that commit, Android Push run `52699452064` and Android PR run `52699456785` passed, and Supabase Database CI run `52699456807` passed.
- Downloaded Android instrumentation XML reports **53 tests, 0 failures, 0 errors, 0 skipped**. It explicitly includes passing cases `realCorruptDatabaseHeaderTriggersHandlerAndPreservesOriginalFile`, `corruptionCallbackPreservesDatabaseAndWalSidecarsAndBlocksBothOpenPaths`, and `failedCorruptionPreservationStillLeavesDatabaseQuarantined`.
- This establishes that a real invalid SQLite header triggers the callback, persists the incident marker, and preserves the damaged main database bytes as asserted by the test. It does **not** yet establish operation-time corruption behavior or real-corruption WAL/SHM preservation; the existing WAL/SHM byte-preservation evidence is still callback-level. User-visible quarantine/recovery UI and physical-device verification remain open. Corruption handling therefore remains **partially implemented; not accepted as a complete recovery feature**.


### Open-handle operation-time corruption verification (2026-12-30)
- Added `corruptionDiscoveredDuringOpenHandleOperationQuarantinesDatabase` in commit `eb15ecb8ebefaa7bb6b139c4323159a5380a4a66`.
- The instrumentation test keeps a SQLite handle open, creates and populates a probe table, checkpoints WAL into the main database, corrupts the table root page on disk, then issues a query through the already-open handle. It asserts that SQLite reports corruption, the incident marker is persisted, the damaged main database bytes are preserved, and a newly constructed helper remains quarantined.
- Android Push run `52706568870` and Android PR run `52706573640` passed; Supabase Database CI run `52706573605` also passed. All Android verification job steps completed successfully.
- Downloaded instrumentation artifact `18222367456` for commit `eb15ecb8`. Its XML reports **54 tests, 0 failures, 0 errors, 0 skipped**. The new operation-time test is present and passed (0.522 seconds).
- This closes the deterministic operation-time corruption test gap for the tested Android 15 emulator path. It does not prove that WAL/SHM sidecars are preserved during a real operation-time corruption callback, nor does it complete user-visible quarantine/recovery or physical-device verification. Corruption handling remains **partially implemented; not accepted as a complete recovery feature**.


### User-visible corruption quarantine status (2026-12-30)
- Added a marker-only status reader that inspects the durable corruption incident marker without opening SQLite. If the marker exists but cannot be parsed, the reader reports an explicit `marker_unreadable` status rather than treating the database as healthy.
- Exposed the status through the `WatchlistDatabase` facade and `AppContainer`, preserving the architecture boundary: the app composition root does not depend directly on the low-level corruption guard.
- Added a global navigation-level quarantine notice. It distinguishes preserved, preservation-failed, preserving, recovery-in-progress, and unknown/unreadable marker states; it warns against automatic reset/recreation and displays the incident timestamp when available.
- Commit `95bf833f991afde6a6b960f63ecc712a5a5c3510` passed Android Push run `52713963640`, Android PR run `52713973810`, and Supabase Database run `52713973876`. The module architecture-boundary validation step passed in both Android runs.
- Downloaded instrumentation artifact `18225038336`. Its Android 15 XML reports **56 tests, 0 failures, 0 errors, 0 skipped**. Both `corruptionIncidentStatusReadsMarkerWithoutOpeningDatabase` and `unreadableCorruptionMarkerProducesVisibleFailClosedStatus` are present and passed.
- Scope limitation: the notice is populated from a startup-time marker read; it is not yet a live observer that refreshes when corruption is discovered while the app is already running. There is no verified incident-manifest/SHA-256 verification screen or safe restore workflow yet. Real operation-time WAL/SHM preservation and physical-device verification remain outstanding. Corruption handling is still **partially implemented; not accepted as a complete recovery feature**.


### Preserved incident-copy integrity verifier (2026-12-30)
- Added `verifyIncidentCopy()` to validate a preserved incident copy using only the durable marker, incident directory, manifest, file lengths, and SHA-256 digests. It does not open or mutate SQLite.
- The verifier rejects missing/non-preserved markers, invalid incident IDs or paths, manifest path escape, mismatched incident metadata, empty or duplicate file lists, unexpected/unsafe filenames, missing files, length mismatches, malformed digests, checksum mismatches, and a manifest without the main database file.
- Added five instrumentation tests: `incidentCopyVerificationAcceptsMatchingManifestAndChecksums`, `incidentCopyVerificationRejectsTamperedFile`, `incidentCopyVerificationRejectsSameLengthChecksumTampering`, `incidentCopyVerificationRejectsMissingMainDatabase`, and `incidentCopyVerificationRejectsManifestPathTraversal`.
- Commit `031d6ccd2930fda6ac6a6f6d3013ded3bb302f48` exposed a source-generation defect: literal escaped newline characters were written into the Kotlin data-class declaration. This was corrected in commit `cdd300f431b0b638b8b031a9c509870d2cd5e987` by restoring actual source newlines; no validation rules were weakened.
- On `cdd300f`, Android PR run `52731155677` and Supabase Database run `52731155659` passed. The downloaded instrumentation artifact `18233257490` reports **61 tests, 0 failures, 0 errors, 0 skipped**; all five verifier tests are present and passed.
- Android Push run `52731146996` compiled and passed the build/instrumentation stages but its navigation/process-restoration step failed to reach the Watchlist screen after four accessibility-verified attempts. The matching PR run passed. The failed push job was re-run separately; its result is pending follow-up.
- This verifies the verifier logic on the Android 15 emulator test suite only. It does not provide a user-facing verification action, restore flow, real-corruption WAL/SHM preservation evidence, or physical-device verification. Corruption handling remains **partially implemented; not accepted as a complete recovery feature**.

### User-visible incident-copy verification action (2026-12-30)
- Added a “验证事故副本” action to the global quarantine notice, shown only when the incident marker status is `preserved`.
- The UI runs `verifyWatchlistCorruptionIncident()` on `Dispatchers.IO`; it does not open SQLite or alter the incident copy. A successful result reports the verified file count and confirms length plus SHA-256 checks; a failed result displays the failure reason and explicitly keeps the database quarantined.
- Added two isolated Compose instrumentation tests in `IncidentVerificationTest`: `preservedIncidentCanBeVerifiedFromTheQuarantineNotice` verifies the success path and `failedIncidentVerificationKeepsDatabaseQuarantineVisible` verifies the failure path and continued quarantine.
- Initial commit `a4e22524a0690380f1ccd49cfa4f30cf825369db` placed these tests in the existing `MainNavigationTest` class, whose `createAndroidComposeRule<MainActivity>()` launches an Activity that already owns its Compose content. Both new tests then called `setContent` again and failed with `IllegalStateException: ... has already set content`. Instrumentation artifacts `18236393999` and `18235773598` each reported 63 tests, 2 failures, 0 errors, 0 skipped; the other 61 tests passed.
- Muse corrected the test isolation in commit `d303f335adba3797bd01c7813025fcee757bf78c`: the two tests now live in a separate `IncidentVerificationTest` class using `createComposeRule()`, avoiding the already-populated MainActivity. No production behavior or assertion was weakened.
- On the fix commit, Android Push run `52740683883` and Android PR run `52740688468` both passed every step, including architecture validation, strict dependency verification, connected instrumentation, navigation and OS process-restoration checks, and artifact upload. Supabase Database run `52740688349` also passed.
- Downloaded instrumentation artifacts `18237721332` (Push) and `18237775477` (PR) each report **63 tests, 0 failures, 0 errors, 0 skipped**. Both new incident-verification tests are present and passed in both artifacts.
- This accepts the automated emulator coverage for the verification action. It does not implement lifecycle foreground refresh, safe database recovery/restore, prove real operation-time WAL/SHM preservation, or provide physical-device verification. Corruption handling remains **partially implemented; not accepted as a complete recovery feature**.

### Foreground lifecycle quarantine refresh (2026-12-30)
- Updated `MainActivity` to re-read the durable corruption incident marker from `onResume()` and publish the marker-only status to Compose state. The refresh does not open SQLite and therefore remains safe while the database is quarantined.
- Added `quarantineMarkerIsRefreshedWhenActivityReturnsToForeground` to simulate the app moving to the background while a preserved incident marker is written, then returning to the foreground. The test verifies that the quarantine notice and “验证事故副本” action become visible without recreating the Activity.
- The first test commit `9a6e66958a722d948ee4279356b1959462d07bc3` failed Android test compilation because the test treated the `ActivityScenario` variable as a `File`. Commit `14dc0a680b06bc086f98855291e63816fc80f068` corrected the test to perform marker file creation and cleanup inside `scenario.onActivity {}`; production behavior was unchanged.
- On the fix commit, Android Push run `52750977644`, Android PR run `52750983093`, and Supabase Database run `52750983136` all passed. Both Android runs passed architecture validation, strict dependency verification, connected instrumentation, navigation/process-restoration checks, and artifact upload.
- Downloaded Android instrumentation artifact `18240423475` reports **64 tests, 0 failures, 0 errors, 0 skipped**. The new foreground-refresh test is present and passed (2.135 seconds).
- This accepts the foreground marker refresh behavior on the Android 15 emulator CI path. It does not close the separate safe database recovery/restore workflow, real operation-time WAL/SHM preservation evidence, or physical-device verification. Corruption handling remains **partially implemented; not accepted as a complete recovery feature**.

### Foreground lifecycle refresh independent re-verification (2026-12-30)
- Re-verified the foreground-refresh test on the current PR head `dcb71cffc04b3e0d2f6f971d263ae3ff4687b397` after the test-source correction.
- Android Push run `52752842253`, Android PR run `52752847084`, and Supabase Database run `52752846957` all completed successfully. Both Android verification jobs passed architecture validation, strict dependency verification, connected instrumentation, navigation/process-restoration checks, and artifact upload.
- Downloaded instrumentation artifact `18242907479`; its XML reports **64 tests, 0 failures, 0 errors, 0 skipped**. `quarantineMarkerIsRefreshedWhenActivityReturnsToForeground` is present and passed (5.301 seconds).
- This is a second successful CI confirmation of the lifecycle refresh behavior. It remains emulator-CI evidence, not physical-device acceptance. Safe database recovery/restore, real operation-time WAL/SHM preservation evidence, and Doubao physical-device verification remain outstanding. Corruption handling remains **partially implemented; not accepted as a complete recovery feature**.

### Safe recovery design gate (decision, 2026-12-30; implementation not yet accepted)
The recovery workflow must be a separate, explicit operation. A verified forensic incident copy is evidence of preservation, not authorization or proof that the database can be reopened.

#### State machine
- `healthy`: no incident marker; ordinary database operations are permitted.
- `preserving`: corruption callback has durably written the initial marker; all database access is blocked.
- `preserved`: the incident directory and manifest were finalized; every listed file passed length and SHA-256 verification. Database access remains blocked.
- `preservation_failed`: preservation could not be completed or verified. Automatic recovery/reset is prohibited; the original database and any partial incident artifacts must remain untouched.
- `recovery_in_progress`: user explicitly selected a valid logical JSON backup and confirmed replacement. The marker and forensic incident directory remain durable throughout recovery.
- `recovery_failed`: restore did not reach every postcondition. Keep the marker and incident directory; database access remains blocked. A retry must start from a known clean recovery staging state, never by trusting a partially imported database.
- `recovered`: only a transient committed state after all verification postconditions pass. The marker may then be atomically retired; preserve the incident directory.

Any unrecognized, malformed, or unreadable marker is fail-closed. There is no automatic transition from a corruption state to `healthy`.

#### Required user flow
1. User chooses a JSON backup through the document picker. Parse and validate the complete file, including format/version, all fields, UUIDs, timestamps, security identifiers, duplicate constraints, and domain rules, without opening SQLite or changing any files.
2. Show a recovery-specific preview: backup timestamp, entry count, validation result, and a clear statement that current local data will be replaced. Do not offer MERGE for corruption recovery; restore is a clean REPLACE into a newly created database.
3. Require a separate explicit confirmation. Reject recovery unless marker status is exactly `preserved` and the incident-copy verifier succeeds. Reject `preserving`, `preservation_failed`, `recovery_in_progress`, `recovery_failed`, `marker_unreadable`, missing marker, or any unknown state.
4. Persist `recovery_in_progress` atomically before touching the live database. The update must retain incident ID, original incident directory, and original incident manifest reference.
5. Close all helper handles. Ensure no repository/UI code retains a live SQLite handle. Move any existing live DB, WAL, SHM, and journal files into a separate recovery rollback directory (do not overwrite or delete the forensic incident copy). Verify the moved bytes and record their manifest before creating a replacement.
6. Create the replacement database only through a narrowly scoped recovery factory/permit that is unavailable to ordinary app code. The normal helper constructor and all normal open paths remain quarantined while the marker exists. Do not add a general-purpose `allowRecovery` boolean to normal database APIs.
7. Import the already validated backup using a recovery-only transactional REPLACE operation. It must not create outbox mutations, restore account bindings, credentials, sync cursors, remote revisions, or conflicts. Any failure rolls back the import transaction.
8. Close the recovery helper, reopen through the recovery verifier (not the normal app path), run SQLite integrity checks, verify required schema/indexes/foreign keys, and compare the resulting logical watchlist snapshot with the validated backup. Verify the expected entry count and all user fields.
9. Persist a recovery-complete record durably before atomically retiring the quarantine marker. Only after marker retirement may the ordinary helper be made available. Keep the forensic incident directory and recovery rollback copy until a later, separate user-directed cleanup policy exists.
10. On any exception, process death, failed fsync/rename, failed integrity check, or snapshot mismatch, leave a durable `recovery_failed` marker (or retain `recovery_in_progress` if marker update itself fails), preserve both original forensic and rollback copies, and keep ordinary DB access blocked. A retry must revalidate the backup and repeat from an isolated staging database; never accept a partial restore.

#### Implementation boundaries and test gates
- Introduce a recovery coordinator with an explicit, single-use recovery capability. Only the coordinator may obtain the recovery database factory; UI receives narrow preview/execute operations through `AppContainer`.
- Separate backup parsing/validation from SQLite writes so validation can complete while the corrupt database remains quarantined. Reuse the logical backup contract, but do not call ordinary `previewBackupImport` if it opens the quarantined helper.
- Prefer building and verifying a new database in a separate staging path, then atomically promote it only when closed and fully verified. If Android SQLite file naming/WAL behavior prevents safe atomic promotion, use a documented rollback protocol with the same no-data-loss guarantees; do not improvise by deleting the original first.
- A marker must never be removed merely because import returned successfully. Marker retirement is the final commit point after integrity, schema, and logical snapshot checks.
- Tests must inject failure after every durable boundary: initial marker update, rollback copy, staging DB creation, import midway, helper close, integrity check, snapshot comparison, promotion, completion record, and marker retirement. Include simulated process death/restart at each state and prove normal helpers remain blocked.
- Test `preservation_failed` rejection, invalid/future-version backup rejection, duplicate/malformed backup rejection, user cancellation, backup changed between preview and confirmation, and retry after interrupted recovery.
- Assert throughout that the forensic incident copy remains byte-identical and that no credentials, account binding, outbox, sync cursor, conflict, or remote metadata enters the restored workspace.
- Android emulator CI is necessary but not sufficient; Doubao must verify the full recovery interaction on a physical device before the corruption-recovery gate can be accepted.

Decision: implement the coordinator and state-machine tests before adding recovery UI. Until those tests pass, keep the current quarantine UI as a protective notice only. Corruption handling remains **partially implemented; not accepted**.


### Recovery implementation source audit (2026-12-30; implementation boundary confirmed)

A source audit of the current integration/foundations-ci head confirms the existing portable-backup path cannot be reused directly for corruption recovery:

- WatchlistDatabase.parseBackupEntries() is currently a private instance method. Although it parses before opening a write transaction, it is coupled to the ordinary database class and calls its private domain-validation helper.
- previewBackupImport() opens readableDatabase and checks the workspace binding. It therefore cannot be used while the corruption marker correctly blocks ordinary helper access.
- importBackup(REPLACE) also enters the ordinary helper transaction and checks the workspace binding. It is suitable for a healthy unbound workspace, not for a quarantined database.
- The ordinary helper onCreate() creates schema version 4, including watchlist_entries, the partial unique active-security index, outbox, sync state, remote conflicts, and an unbound workspace_state. The normal helper onCreate() is guarded and must remain blocked whenever an incident marker exists.
- The current quarantine guard reads and verifies the incident marker/copy without opening SQLite. That boundary must remain intact.

**Implementation decision:** extract the portable JSON parser/domain validation into a pure WatchlistBackupCodec that returns an immutable validated backup snapshot and can run without constructing WatchlistDatabase. Extract schema installation into a shared, deterministic schema installer used by both the ordinary helper and a dedicated recovery-only helper. The recovery helper must use a distinct staging database filename and disable WAL so that, after close and integrity/snapshot verification, promotion can operate on one closed database file. It must never be instantiated by normal repositories or receive a generic bypass flag.

The coordinator will own the single-use recovery capability and all file transitions. It will retain the incident copy, move any live DB sidecars into a separately manifested rollback directory, build/import/verify the staging database, close it, verify no staging sidecars remain, and only then promote it. The quarantine marker remains authoritative until the promoted database passes a final recovery-only verification and a durable completion record is written. On interruption, normal helper access stays blocked and the next launch resumes only through explicit recovery handling.

No production recovery code is accepted by this audit. This entry records the concrete source-level constraints and implementation seam; the corruption-recovery gate remains **not accepted** pending implementation, fault-injection tests, CI, and Doubao physical-device verification.


### Recovery staging database implementation and CI verification (2026-12-30; coordinator not yet implemented)

- Added the pure `WatchlistBackupCodec` and its instrumentation coverage, plus the shared deterministic `WatchlistDatabaseSchema` installer. The ordinary `WatchlistDatabase.onCreate()` now uses that installer but remains protected by the corruption guard.
- Added `WatchlistRecoveryDatabase`, a dedicated staging-only helper that accepts only a validated backup snapshot and a constrained `.recovery-staging.db` filename. It creates a separate database, reuses the current schema installer, enables foreign keys, requests DELETE journal mode, inserts only logical watchlist fields, and does not open or modify the quarantined live database.
- After close, staging checks require the database file to exist with no WAL/SHM/journal sidecars. The staging verifier checks SQLite `integrity_check`, foreign-key violations, schema version, expected entry count, empty outbox/sync-state/conflict tables, and an unbound workspace. A SHA-256 digest is returned for the closed staging file.
- Added three instrumentation tests: verified non-empty staging with no sync metadata, empty-backup staging with unbound workspace, and refusal to overwrite an existing staging file while preserving its bytes.
- The first CI attempt at commit `16756330bea7bc65f6977fb48e589303902f740e` failed during Android instrumentation-test Kotlin compilation because the test called the Kotlin `String.length` property as a function. This was a test-source typo, not a production-code failure. Commit `15671f26c5873fc5afd4adb1c3e44ef638de7d1b` corrected only `staged.sha256.length()` to `staged.sha256.length`; no assertions or production behavior were weakened.
- On corrected commit `15671f26c5873fc5afd4adb1c3e44ef638de7d1b`, Android Push run `52778029816`, Android PR run `52778041979`, and Supabase Database run `52778041881` all completed successfully. Both Android `verify` jobs and the Supabase `database` job passed.
- Downloaded Android instrumentation artifact `18252831232`; XML reports **73 tests, 0 failures, 0 errors, 0 skipped**. All three `WatchlistRecoveryDatabaseTest` cases passed on the Android emulator.
- **Acceptance boundary:** this accepts only the isolated staging-database factory and its current emulator tests. It does not implement or accept the recovery coordinator, incident-state transition, live DB/sidecar rollback movement, staging promotion, final marker retirement, process-death recovery, fault injection across durable boundaries, or recovery UI. It is not yet safe to restore a quarantined database. Corruption handling remains **partially implemented; recovery not accepted**. Doubao physical-device verification is still required before the full corruption-recovery gate can be accepted.


### Closed staging database independent verification (2026-12-30)

- Extended `WatchlistRecoveryDatabase.stage()` so a newly built staging database is closed before independent verification. The closed-file verifier accepts only the constrained recovery-staging filename and checks file existence/length, absence of WAL/SHM/journal sidecars, and SHA-256 stability before and after read-only inspection.
- The verifier reopens the closed staging file with `OPEN_READONLY` and checks SQLite `integrity_check`, foreign-key integrity, current schema version, required tables, and the active-security partial unique index (`unique=1`, `partial=1`). It also verifies the expected entry count and compares every persisted user field against the validated backup snapshot.
- It explicitly verifies that outbox, sync state, remote conflicts remain empty and that workspace account binding remains null. It does not open the quarantined live database or expose a SQLite handle to UI/repository code.
- Added `closedStagingVerifierRejectsChangedDatabaseBytes`: after staging, the test modifies the closed database and verifies that the verifier rejects the changed bytes rather than accepting a stale digest.
- Commit `0b5d0c125233d7d0f904680bb330480140cee7b3` passed Android Push run `52784434652`, Android PR run `52784440815`, and Supabase Database run `52784440720`.
- Downloaded instrumentation artifact `18254864887`; its XML reports **74 tests, 0 failures, 0 errors, 0 skipped**. The four `WatchlistRecoveryDatabaseTest` cases, including the tamper-rejection test, passed.
- **Acceptance boundary:** this accepts closed staging-file verification and tamper rejection on Android 15 emulator CI only. It does not implement the recovery coordinator, backup preview/confirmation binding, live database/sidecar rollback, atomic promotion, durable completion record, marker retirement, process-death recovery, or fault injection at every durable boundary. No recovery UI is accepted. Corruption handling remains **partially implemented; recovery not accepted**; Doubao physical-device verification remains mandatory.


### Guarded recovery-marker state transitions (2026-12-30)

- Added `WatchlistDatabaseCorruptionGuard.transitionRecoveryStatus()` as a narrowly scoped compare-and-set transition API. It verifies the incident ID and expected current status before writing; stale callers are rejected without mutating the marker.
- The only permitted edges are `preserved -> recovery_in_progress`, `recovery_failed -> recovery_in_progress`, and `recovery_in_progress -> recovery_failed / recovered`. No direct transition from `preserved` to `recovered` is permitted.
- Marker updates retain the existing incident identity and forensic-directory/manifest fields, update the timestamp, and persist through a synced temporary file followed by atomic replacement. The marker is not removed by this API; ordinary database access remains quarantined throughout these transitions.
- Added three Android instrumentation tests: `recoveryMarkerTransitionsUseCompareAndSetAndPreserveIncidentIdentity`, `recoveryMarkerTransitionRejectsStaleExpectedStatusWithoutMutation`, and `recoveryMarkerTransitionRejectsUnapprovedStateEdges`.
- On commit `0a278cdd2b431a8aedb1797cecfb3ed064537322`, Android Push run `52795695345`, Android PR run `52795704637`, and Supabase Database run `52795704863` all completed successfully. Both Android `verify` jobs and the Supabase `database` job passed.
- Downloaded Android Push instrumentation artifact `18261085069`; its XML reports **77 tests, 0 failures, 0 errors, 0 skipped**. All three new guarded-transition tests are present and passed.
- **Acceptance boundary:** this accepts only the marker transition API and its compare-and-set/state-edge tests on Android 15 emulator CI. It does not implement the recovery coordinator, preview/confirmation binding, live database and sidecar rollback, staging promotion, durable completion record, marker retirement, process-death recovery, or full fault injection. Corruption handling remains **partially implemented; recovery not accepted**. Doubao physical-device verification remains mandatory.


### Recovery backup preview byte binding (2026-12-31; coordinator not yet implemented)

- Added `WatchlistRecoveryBackupPreviewer` as a pure pre-recovery boundary. `create(json)` validates the complete logical backup through `WatchlistBackupCodec`, records the backup timestamp and entry count, and binds the preview to the SHA-256 digest of the exact original UTF-8 bytes. It does not construct or open SQLite.
- `validateUnchanged(preview, confirmedJson)` recomputes the exact-byte digest at confirmation, compares it in constant-time, reparses the confirmed document, and rechecks the preview metadata. Any byte-level change after preview is rejected, including whitespace-only changes whose logical data would otherwise be equivalent.
- Added three instrumentation tests: `previewParsesBackupWithoutDatabaseAccessAndBindsExactBytes`, `confirmationRejectsValidBackupChangedAfterPreview`, and `confirmationRejectsByteChangedBackupEvenWhenLogicalDataIsEquivalent`.
- Production change: commit `01367cada42140bb665e643adceb1419e6965bcb`; tests: `ba77da26291e5fb41f258da4be486914496c2936`; AndroidJUnit4 runner annotation correction: `19cc9c2c34bf82f438e51e8c97881ef7acd65958`. The initial test commit was cancelled by the follow-up runner correction; no assertion was weakened.
- On HEAD `19cc9c2c34bf82f438e51e8c97881ef7acd65958`, Android CI run `52862702298` completed successfully (verify passed; QA signing job was skipped as expected for this push). Downloaded instrumentation artifact `18289249182`; XML reports **80 tests, 0 failures, 0 errors, 0 skipped**. All three new preview-binding tests are present and passed.
- **Acceptance boundary:** this accepts only pure backup preview validation and exact-byte binding on Android 15 emulator CI. It does not implement the recovery coordinator, live DB/sidecar rollback, staging promotion, durable completion record, marker retirement, process-death recovery, or fault injection across recovery boundaries. No recovery UI is accepted. Corruption handling remains **partially implemented; recovery not accepted**. Doubao physical-device verification remains mandatory.


### Durable recovery completion record and quarantine-marker retirement primitive (2026-12-31; coordinator not yet implemented)

- Added `WatchlistRecoveryCompletion` and `WatchlistDatabaseCorruptionGuard.finalizeRecoveredIncident()`. The method validates the incident identity, database name, SHA-256 fields, entry count, schema version, and completion timestamp. It refuses to retire a marker unless the marker belongs to the same incident and its state is exactly `recovered`.
- The completion JSON is written to a deterministic app-private no-backup filename derived from the incident ID's SHA-256. The file is flushed, atomically renamed into place, and its parent directory is synchronized before marker deletion is attempted. Marker deletion is followed by parent-directory synchronization; if retirement fails, the operation throws and the quarantine marker remains authoritative whenever it still exists.
- The operation is idempotent for the process-death window after marker deletion but before caller acknowledgement: when the marker is absent, it succeeds only if the on-disk completion record exactly matches the supplied completion value. A missing or mismatched record is rejected.
- Added two instrumentation tests: `recoveredMarkerIsRetiredOnlyAfterDurableCompletionRecordAndIsIdempotent` and `recoveredMarkerCannotBeRetiredWithoutRecoveredState`. The tests verify durable record contents, marker retirement, idempotent replay, and refusal to retire a marker in the `preserved` state.
- Initial Android CI for commit `1704acc7dbf50f5d1459e0f4d435828277243caa` exposed two Kotlin compile errors: the completion `JSONObject` needed explicit `toString()` before UTF-8 conversion, and `OsConstants.O_DIRECTORY` is not exposed by the project's compile SDK. Commit `65310e9fed0a6ea72140d1a1aa527665796d8e4f` corrected those API/source issues while retaining directory `fsync` via a read-only directory descriptor; no safety assertion was removed.
- On corrected HEAD `65310e9fed0a6ea72140d1a1aa527665796d8e4f`, Android Push run `52882460433`, Android PR run `52882466168`, and Supabase Database run `52882466185` all completed successfully. The Android verify jobs and Supabase database job passed.
- Downloaded Android Push instrumentation artifact `18296810159`; XML reports **82 tests, 0 failures, 0 errors, 0 skipped**. Both new completion/retirement tests are present and passed.
- **Acceptance boundary:** this accepts only the durable completion-record and marker-retirement primitive, including emulator instrumentation. It does not implement or accept a recovery coordinator, live DB/WAL/SHM/journal rollback copy, official-database promotion, full transaction process-death recovery, durable-boundary fault injection, or recovery UI. The primitive must only be called by a future coordinator after independent verification of the promoted database. Corruption handling remains **partially implemented; recovery not accepted**. Doubao physical-device verification remains mandatory.


### Live database rollback-copy store and verification (2026-12-31; coordinator not yet implemented)

- Added `WatchlistRecoveryRollbackStore.capture(context, databaseName, incidentId)` and `verify(context, databaseName, rollback)`. Capture is permitted only when the durable corruption marker matches the incident ID and is exactly `recovery_in_progress`.
- The store validates the database filename and canonical UUID incident ID, locates the live main database plus any present `-wal`, `-shm`, and `-journal` files, and requires the main database to exist. It checks source paths remain inside the database directory.
- Capture copies rather than moves or deletes the live files. For each file it records source length, SHA-256, and last-modified time before copying; flushes the destination; and verifies source stability plus destination length/hash after copying. The live source remains untouched on both success and failure.
- A versioned `jiangu-database-rollback` manifest records incident ID, database name, capture time, and per-file name/length/SHA-256. The manifest and copied files are synced; a staging directory is finalized by same-filesystem atomic rename and directory synchronization.
- The independent verifier does not open SQLite. It validates the rollback directory's canonical location, manifest digest and identity, timestamp, allowed unique filenames, required main database, each file's canonical path/length/SHA-256, and rejects unexpected extra files.
- Added five instrumentation tests: `captureCopiesMainDatabaseAndAllPresentSidecarsWithoutChangingSources`, `verifierRejectsTamperedRollbackFileAndKeepsLiveSourceUntouched`, `captureRequiresMainDatabaseAndRefusesToOverwriteExistingRollback`, `captureRejectsIncidentThatIsNotInRecoveryProgress`, and `captureRejectsDatabasePathTraversal`.
- The implementation and tests are on HEAD `71d590a45cf6ee271112072d66494c1382811807`. Android Push run `52886322628`, Android PR run `52886330124`, and Supabase Database run `52886330122` all completed successfully.
- Downloaded Android instrumentation artifact `18297667130`; XML reports **87 tests, 0 failures, 0 errors, 0 skipped**. All five `WatchlistRecoveryRollbackStoreTest` cases are present and passed on the Android emulator.
- **Acceptance boundary:** this accepts only the rollback-copy store and independent verifier primitive on Android 15 emulator CI. The caller must ensure all ordinary SQLite helpers are closed before capture; the store cannot independently enumerate or prove that no SQLite handle remains open. The rollback directory/manifest digest is not yet durably bound into the corruption marker, so process-death reload and trust-anchor verification are not implemented. There is no recovery coordinator, official database promotion/rollback protocol, complete durable-boundary fault injection, recovery UI, or Doubao physical-device verification. Corruption handling remains **partially implemented; full recovery not accepted**.



### Durable rollback-copy binding and process-restart verification (2026-12-31)

- Extended the corruption marker with a durable rollback binding: incident ID, database name, canonical rollback directory, file count, and rollback-manifest SHA-256. Binding is allowed only for the matching incident in `recovery_in_progress`; partial or duplicate bindings are rejected.
- Before persisting the binding, `bindRollbackCopy()` independently re-verifies the rollback manifest and every copied file. It checks the exact expected app-private rollback path, incident identity, file count, and lowercase SHA-256 format. The marker update uses the existing synced temporary-file, atomic replacement, and parent-directory synchronization path.
- Added `WatchlistRecoveryRollbackStore.loadAndVerifyBound()`. It reconstructs the rollback reference from the durable marker rather than trusting caller-supplied in-memory digests, then re-runs the full rollback-store verifier. This supports process-restart rehydration and detects tampering after restart.
- Added three instrumentation tests: `rollbackBindingSurvivesGuardRecreationAndVerifiesFromMarkerDigest`, `markerBoundRollbackDigestRejectsTamperingAfterProcessRecreation`, and `rollbackBindingRejectsWrongIncidentAndCannotBeOverwritten`.
- Production commits: `9b7df7191d49d36a8eab0d4de0a98346928e730c`, `e0b589c23abbba26e325b5181e52aca925fcf1e5`, and final hardening `60cc16319888ec7a21b3cd9d354ec1e2e74882de`; tests: `be30acedad2db22d19943c566bca32bab7b7342a`. Follow-up fixes ensure incident identity is checked before path validation and that the marker-reloaded incident ID is canonical UUID; the binding path verifies the rollback manifest before committing the marker trust anchor.
- On HEAD `60cc16319888ec7a21b3cd9d354ec1e2e74882de`, Android CI run `52889766047` completed successfully; Android `verify` passed and the QA-signing job was skipped as expected. Downloaded instrumentation artifact `18299665411`; XML reports **90 tests, 0 failures, 0 errors, 0 skipped**. All eight `WatchlistRecoveryRollbackStoreTest` cases passed, including all three new durable-binding/restart/tamper tests.
- **Acceptance boundary:** this accepts durable marker binding and restart-time rollback-copy verification on Android 15 emulator CI. It does not implement the recovery coordinator, live database promotion or rollback, process-death recovery across the complete transaction, durable-boundary fault injection, recovery UI, or Doubao physical-device verification. The ordinary SQLite helper remains quarantined until a future coordinator completes and verifies the full recovery protocol. Corruption handling remains **partially implemented; full recovery not accepted**.


### Durable staging-database binding and process-restart adoption (2026-12-31; coordinator not yet implemented)

- Extended the corruption marker with a durable staging binding: staging filename, entry count, staging database SHA-256, and exact backup-content SHA-256. Binding is restricted to the matching incident in `recovery_in_progress`; partial or duplicate binding fields are rejected.
- Before writing the marker, `bindStagingDatabase()` validates the constrained `.recovery-staging.db` filename, canonical location inside the database directory, file existence and non-empty length, absence of WAL/SHM/journal sidecars, and the actual file SHA-256 against the proposed digest. The marker update uses the existing synced temporary-file, atomic replacement, and directory synchronization path.
- Added restart-time adoption for the process-death window after a staging file is atomically published but before its marker binding is persisted. `loadAndVerifyUnbound()` locates the constrained staging file, recomputes its digest, and invokes the closed-staging verifier to compare schema/integrity, indexes, empty sync metadata, unbound workspace, entry count, and every logical field against the already validated backup before it can be bound.
- Added `loadAndVerifyBound()` to reconstruct staging metadata from the durable marker and re-run the closed-file verifier after process restart. It checks the confirmed backup digest and entry count against the binding; it does not trust an in-memory staging digest.
- Added three instrumentation tests: `unboundPublishedStagingDatabaseIsAdoptedAfterProcessRecreationAndBound`, `unboundStagingAdoptionRejectsDatabaseChangedAfterProcessDeath`, and `stagingBindingSurvivesGuardRecreationAndRejectsDifferentBackupDigest`.
- Production commits: `bd9a2e81a5d79d4a5495c91cf56072685f292bbd`, `6c5f3ab0338d8c9a17ddc8230e91f5c04d59cc8c`, `202555621f9e9ccfa2840ccce5566c8dd791ba07`, and final pre-bind file-integrity hardening `602771f23c46dcc8d74f3e5087126731681e38cf`; tests: `d612b022f3f9203fcd71665e10bb49dc14594378`.
- On HEAD `602771f23c46dcc8d74f3e5087126731681e38cf`, Android Push run `52903331647`, Android PR run `52903338305`, and Supabase Database PR run `52903338340` all completed successfully. Both Android verify jobs, including host navigation/process-restoration checks, and the Supabase database job passed; QA signing was skipped as expected.
- Downloaded Android PR instrumentation artifact `18305445127`; XML reports **95 tests, 0 failures, 0 errors, 0 skipped**. All three new staging-binding/adoption tests are present and passed.
- **Acceptance boundary:** this accepts only durable staging-file binding, safe unbound adoption, and restart-time bound re-verification on Android emulator CI. It does not implement the recovery coordinator, official database promotion, live database/sidecar replacement protocol, full process-death recovery, fault injection across every durable boundary, recovery UI, or Doubao physical-device verification. The normal helper remains quarantined. Corruption handling remains **partially implemented; full recovery not accepted**.


### Recovery coordinator: official-file promotion protocol decision (2026-12-31; design gate, not implementation acceptance)

The coordinator must preserve the ordinary helper's fail-closed quarantine throughout recovery. A generic helper bypass or a direct staging-to-live rename that consumes the only verified stage is prohibited.

#### Chosen promotion protocol

1. Serialize all app database operations and recovery through one application-scoped lock. Existing repository access is funneled through AppContainer.withDatabase() and closes its helper in finally; coordinator integration must use the same lock and must not expose a SQLiteDatabase handle. Do not begin promotion until the active operation has returned and its helper has closed.
2. Require the incident marker to be recovery_in_progress, and reload/verify both durable bindings after every process restart: the rollback copy via loadAndVerifyBound() and staging DB via loadAndVerifyBound(). If either binding is absent, use only its already-reviewed unbound-adoption path and persist the binding immediately after successful verification.
3. Keep the bound staging DB as an immutable recovery source. Do not rename it away. Create a sibling promotion temporary file by copying the bound stage, flush the file descriptor, and verify its exact SHA-256 equals the marker-bound staging digest. The temporary file must be on the same filesystem/directory as the official database.
4. Before replacing the official main DB, remove any live -wal, -shm, and -journal files, syncing the database directory after the sidecar cleanup. This prevents stale sidecars from being attached to the replacement database. The rollback copy has already been independently verified and durably bound; the original live files are never the sole recovery copy.
5. Atomically move the verified promotion temporary file over the official main DB with ATOMIC_MOVE + REPLACE_EXISTING, then fsync the database directory. The bound staging source remains intact for retry and post-promotion verification. Never fall back to a non-atomic move; if atomic replacement is unsupported, fail closed and retain the marker, staging source, and rollback copy.
6. Make promotion idempotent by content, not by an in-memory phase flag: after restart, if the official main DB SHA-256 equals the marker-bound staging SHA-256 and there are no SQLite sidecars, treat the atomic replacement as potentially complete and independently open the official DB read-only for the same integrity/schema/index/foreign-key/unbound-workspace/empty-sync-metadata and exact logical-snapshot verification. If it does not match, rebuild the promotion temporary file from the still-bound stage and retry the atomic replacement. Never open the official DB through the ordinary helper while the marker exists.
7. Only after independent official-file verification succeeds may the coordinator CAS the marker to recovered, write the existing durable completion record using the verified official-file digest plus bound backup digest/count/schema, and retire the marker. For a crash after completion-record write or marker deletion, retain the existing exact-record idempotency checks.
8. Preserve both the forensic incident copy and the bound rollback copy after success. Do not automatically delete either as cleanup.

#### Failure and restart semantics

- Crash before promotion-temp publication: the bound stage and rollback copy remain; retry starts from the stage.
- Crash after promotion-temp publication but before atomic replacement: official DB remains old (possibly corrupt), temporary file is disposable only after its digest is checked; retry recopies from the bound stage.
- Crash during atomic replacement: filesystem atomicity means the official path must resolve to the old file or the complete new file; after restart, compare its digest with the bound stage and verify accordingly.
- Crash after atomic replacement but before directory fsync/marker update: marker still blocks normal access; restart rechecks official digest and sidecars, then independently verifies before advancing.
- Crash after sidecar removal but before replacement: marker still blocks normal access; rollback copy remains byte-preserving, stage remains available, retry promotes.
- Any digest mismatch, unexpected sidecar, failed fsync, unsupported atomic move, integrity/schema/snapshot mismatch, or rollback-copy verification failure leaves the marker in a fail-closed recovery state. Never auto-clear quarantine or silently recreate the database.
- A failure after official replacement must not restore files by an unverified multi-file copy. The bound staging source remains the preferred retry source; the rollback copy is retained as forensic fallback and must itself be verified before any future rollback operation.

#### Required fault-injection and restart tests before production acceptance

Inject process-death/failure at: after CAS; after rollback publication before binding; after rollback binding; after stage publication before binding; after stage binding; during promotion-temp copy; after promotion-temp fsync; after temp digest verification; after each sidecar deletion and directory fsync; immediately before atomic replacement; immediately after atomic replacement; after official-file verification; after transition to recovered; after completion-record fsync; after marker deletion and directory fsync. For every boundary, recreate the coordinator/guard and prove: normal helper remains blocked until final retirement; no old WAL/SHM attaches to the new main file; the stage and rollback trust anchors remain verifiable; retry is idempotent; final official logical snapshot exactly matches the confirmed backup; and no account/outbox/sync/conflict metadata is restored.

Implementation gate: this protocol is a design decision only. No official-file promotion code is accepted yet. The coordinator, serialization lock integration, promotion implementation, fault-injection/restart tests, recovery UI, and Doubao physical-device recovery validation remain outstanding. Corruption handling remains partially implemented; full recovery not accepted.


### Official promoted-database verifier (2026-12-31; independently accepted)

- Added `WatchlistRecoveryDatabase.verifyPromotedDatabase()` to verify the database at a constrained official database path without opening the ordinary quarantined helper or mutating the incident marker. The caller must hold the shared database-operation lock and ensure ordinary helpers are closed.
- The verifier checks a path-free database name, canonical database-directory containment, non-empty official file, absence of `-wal`, `-shm`, and `-journal`, exact expected SHA-256, SQLite integrity and foreign keys, required schema/tables/indexes, unbound workspace, empty sync metadata, and exact logical equality with the validated backup snapshot. It then confirms the file digest and sidecar state remain unchanged after read-only verification.
- Added instrumentation tests `promotedDatabaseVerifierChecksOfficialPathAgainstExactBackup` and `promotedDatabaseVerifierRejectsDigestMismatchAndSidecars`.
- Production implementation commit: `bc204159f6789a5d80bd18675a2e5dc57d24799d`; test commit: `eb99c73ffdffd06937a9df536f8a67509769eee8`.
- Android CI run `52914264436` and Supabase Database CI run `52914264432` completed successfully. Android verify included architecture-boundary validation, navigation/process-restoration checks, instrumentation, and artifact upload; QA signing was skipped as expected.
- Downloaded instrumentation artifact `18308499935`; its XML reports **99 tests, 0 failures, 0 errors, 0 skipped**. Both promoted-database verifier tests are present in the XML and passed.
- **Acceptance boundary:** this accepts only independent verification of an already-promoted official database file. It does not perform promotion, sidecar removal, atomic replacement, recovery completion, or marker retirement as a coordinated operation. The promotion coordinator and fault-injection/restart suite remain outstanding; full corruption recovery remains partially implemented and is not accepted. Doubao physical-device validation is still required.


### Atomic recovery promotion coordinator (2026-12-31; CI/instrumentation accepted)

- Implemented `WatchlistRecoveryPromotionCoordinator.promotePreparedRecovery()` as the application-level orchestration for promoting a previously validated, durably bound recovery staging database.
- The coordinator executes inside the shared, fair, reentrant database-operation lock used by ordinary database access and recovery. It revalidates the exact confirmed backup bytes, incident identity/status, bound rollback copy, and bound staging database before touching the official database path.
- For a normal promotion it copies the immutable staging DB to a same-directory temporary file, flushes and SHA-256 verifies the temporary file against the durable staging binding, removes stale official DB sidecars, syncs the database directory, and uses strict `ATOMIC_MOVE + REPLACE_EXISTING`. There is no non-atomic fallback. It then independently verifies the official database against the exact validated backup snapshot.
- Only after official-file verification does it transition the marker to `recovered`, persist/validate the durable completion record, and retire the marker. For restart/idempotency it can reload durable completion after marker retirement, and can resume from `recovery_failed` or `recovered` using durable staging/rollback bindings and content verification rather than in-memory phase flags.
- On failure while recovery is in progress, it attempts to retain quarantine by transitioning to `recovery_failed`; the original live database and rollback copy are not silently rebuilt or discarded. The bound staging source remains the retry anchor.
- Added instrumentation tests:
  - `coordinatorAtomicallyPromotesVerifiedStageAndRetiresMarker`
  - `coordinatorIsIdempotentAfterMarkerRetirement`
  - `changedStageFailsClosedAndKeepsLiveDatabaseAndRollbackCopy`
- Coordinator implementation and tests are included at HEAD `b8aa698479a4dd80b9f1c2cd589b7aa9b4536783`. Android CI run `52917742929` and Supabase Database CI run `52917742917` both completed successfully.
- Downloaded Android instrumentation artifact `18310672883`; XML reports **102 tests, 0 failures, 0 errors, 0 skipped**. All three coordinator tests above are present and passed.
- The earlier promotion design gate is superseded for the coordinator/atomic promotion path by this implementation and evidence. **Acceptance remains bounded:** this does not accept the full corruption-recovery feature end-to-end. The user-facing backup selection/preview/explicit confirmation flow still needs integration with this coordinator; comprehensive process-death/fault-injection coverage at every durable boundary and Doubao physical-device recovery validation remain required. PR #4 remains Draft/Open and is not merged.



### Recovery UI entry-gating and current CI evidence (2026-12-31)

- Connected the corruption-recovery UI to the application database facade. The backup picker reads the selected JSON on an IO dispatcher and enforces a 10 MiB limit while streaming; it stops as soon as the limit is exceeded rather than reading an oversized file fully into memory.
- Selecting a backup performs a parse/validation-only preview before opening SQLite. The preview displays the backup timestamp, entry count, and SHA-256. Recovery requires a separate explicit confirmation that replacement will overwrite the current local database.
- The confirmation is bound to the exact original JSON bytes via SHA-256; the recovery path rechecks those bytes before proceeding. The UI refreshes quarantine status after the operation and reports the verified official database digest on success. Failures retain the quarantine/retry state.
- For an incident still in `preserved`, the restore action remains hidden until the current incident's forensic copy has passed independent verification. The successful verification state is bound to the incident ID; a different incident cannot inherit the previous verification. Failed verification leaves the database quarantined and the restore action unavailable. Recovery-in-progress/failed states expose the retry path.
- Added/updated Compose instrumentation assertions in `IncidentVerificationTest` for both sides of the gate: restore is absent before verification and appears after successful verification; on failed verification it remains absent while the quarantine notice stays visible.
- The 10 MiB streaming-read hardening and the corrected Compose test assertion are included in the subsequent PR head. Latest PR #4 head at verification time: `977b07dd544853d7d872dacbbb544592070d4b42`.
- Android CI run `52935464621` and Supabase Database CI run `52935465012` both completed successfully for that exact head. Android verify steps passed, including architecture boundaries, dependency verification, navigation and OS process-restoration checks, Debug APK build/upload, and instrumentation artifact upload. The QA-signing job was skipped as expected for this verification run.
- Downloaded instrumentation artifact `18317352790`; its XML reports **102 tests, 0 failures, 0 errors, 0 skipped**. Both `IncidentVerificationTest` cases passed. The report also contains the previously accepted recovery codec, staging database, rollback store, promotion coordinator, and database-operation-lock suites.
- **Acceptance boundary:** this accepts the recovery UI's verification-gated entry visibility and the current emulator instrumentation baseline only. It does not prove the complete SAF picker → preview → confirmation → successful database replacement flow end-to-end, nor does it prove operation-time real-corruption WAL/SHM preservation. Comprehensive durable-boundary process-death/fault-injection tests and Doubao physical-device testing remain outstanding. Corruption recovery therefore remains **partially implemented; full recovery not accepted**. PR #4 remains Draft/Open and must not be merged.

## Recovery confirmation dialog instrumentation (2026-12-31)

- Extracted the destructive-recovery confirmation dialog into `CorruptionRecoveryConfirmationDialog`; the production navigation flow continues to supply the parsed preview, recovery-in-progress state, exact confirmed JSON, and the recovery callback. The dialog itself does not perform database work.
- Added `CorruptionRecoveryConfirmationDialogTest` with two emulator instrumentation cases:
  - The dialog displays backup timestamp, entry count, and SHA-256; no recovery callback is invoked before the user explicitly presses **确认恢复并替换**.
  - Pressing **取消** invokes only dismissal and never invokes recovery.
- The first Android run for implementation commit `261a747c0b15bc10bfe838551f4d4367b2459261` exposed a test assertion issue (104 tests, 1 failure); a subsequent test compile issue was fixed in `c4974ca672a18a94aee76c3a51176f1e6b90faa1`. These were test-only corrections; no production recovery behavior or acceptance gate was weakened.
- Final verified head: `c4974ca672a18a94aee76c3a51176f1e6b90faa1`.
- Android CI run `52941044951` and Supabase Database CI run `52941044955` both completed successfully. Android verify passed architecture validation, strict dependency verification, emulator navigation/process-restoration checks, Debug APK upload, and instrumentation result upload; QA signing was skipped as expected.
- Instrumentation artifact `18320396494` XML independently reports **104 tests, 0 failures, 0 errors, 0 skipped**. Both `CorruptionRecoveryConfirmationDialogTest` cases passed.
- **Acceptance boundary remains limited:** this validates the confirmation dialog behavior, not the actual Android SAF picker launch/URI read, complete picker → preview → confirmation → successful promotion journey, or the failure/retry journey through the real navigation host. Full SAF integration tests, comprehensive durable-boundary process-death/fault-injection tests, operation-time real-corruption WAL/SHM evidence, and Doubao physical-device verification remain open. Overall corruption recovery remains **partially implemented; full recovery not accepted**. PR #4 remains Draft/Open; no merge.


## Recovery SAF document-flow instrumentation (2026-12-31)

- Added `CorruptionRecoveryFileFlowTest` to exercise the production `JianguApp` recovery navigation path with a fake Android `ActivityResultRegistry` dispatching a selected document URI. The recovery callbacks are test doubles; these tests do not mutate a real application database.
- The three new emulator instrumentation cases verify:
  - A selected JSON document is read and passed unchanged to preview; the backup metadata confirmation appears; cancelling does not invoke recovery or completion.
  - Explicit confirmation passes the exact selected JSON and preview object to the recovery callback; a successful digest is displayed and the completion callback refreshes quarantine state.
  - A document larger than 10 MiB is rejected during the streaming read before the preview callback is invoked.
- The first test commit exposed a test-source import package error for `ActivityResultContract`; corrected in `ec820395f73dcd6bc7e051f59c558b22460416ec` without changing production behavior.
- Verified head: `ec820395f73dcd6bc7e051f59c558b22460416ec`.
- Android CI run `52944938261` and Supabase Database CI run `52944938079` both completed successfully. Android verify steps all passed, including architecture boundaries, strict dependency verification, emulator navigation/process-restoration, Debug APK upload, and instrumentation result upload. QA signing was skipped as expected.
- Downloaded instrumentation artifact `18322445681` and independently parsed its XML: **107 tests, 0 failures, 0 errors, 0 skipped**. All three `CorruptionRecoveryFileFlowTest` cases passed.
- Current Debug APK artifact: `18320734464` from Android CI run `52944938261`.
- **Acceptance boundary:** this verifies the application-level picker result/URI-read/preview/cancel/confirm callback flow using a fake result registry and a file-backed test URI. It is not a test of Android's real DocumentsUI picker, cloud document providers, persisted URI permissions, or a physical device. The recovery callback is a test double; actual database promotion through the UI remains covered by lower-level coordinator tests rather than this UI test. Failure/retry UI integration, exhaustive crash-boundary fault injection/process-death, operation-time real-corruption WAL/SHM evidence, and Doubao physical-device verification remain open. Overall corruption recovery remains **partially implemented; full recovery not accepted**. PR #4 remains Draft/Open; no merge.


## Doubao physical-device attempt — blocked by Debug signing identity (2026-12-31)

- Doubao attempted the latest PR #4 Debug APK on a Xiaomi Mi 9 (Android 10 / API 29), implementation head `ec820395f73dcd6bc7e051f59c558b22460416ec`.
- Installation stopped at the package update boundary with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`: the installed `cn.jiangu.app` certificate SHA-256 was `8dae60775dcccb268a271cf9c75394436ef2a6d30f0b5b256cf586975b69f7bb`; the CI Debug APK certificate SHA-256 was `06b00836d2aaf7b62a508f185914d03a452e15d883ca5015d3e3de2fa9fc7fe2`. This is expected because the hosted runner's default Debug keystore is ephemeral.
- Doubao complied with the safety boundary: no uninstall, data clear, force-stop, re-signing, or rebuild. Before/after package dumps and app data directory listings were byte-for-byte unchanged. The existing app had no `databases/`, `files/`, or `shared_prefs/` content. The candidate APK was not installed.
- **Not tested on device:** quarantine banner, incident-copy verification gate, SAF DocumentsUI/provider selection, preview/cancel/confirmation, recovery success/failure/retry. No UI screenshots exist because installation did not proceed. Emulator evidence remains separate and must not be represented as device validation.
- Doubao's report and evidence package are recorded in PR #4 comment [8251384926](https://github.com/lixg94/jiangu-android/pull/4#issuecomment-8251384926). Evidence package SHA-256: `e2cd9c563eb3c64a9b070a4ff94dae20bf98193e55a6b6b0d83f762b0d0d864c`.
- Root cause confirmed from `app/build.gradle.kts` and `.github/workflows/android-ci.yml`: the `debug` variant uses the hosted runner's default per-run Debug signing key; the `qa` variant uses the protected stable QA key, has application ID `cn.jiangu.app.qa`, and is designed to coexist with `cn.jiangu.app`.
- **Approved remediation path:** run Android CI manually (`workflow_dispatch`) on `integration/foundations-ci`, with repository variable `QA_SIGNING_ENABLED=true`. After the normal `verify` job succeeds, the `qa-signing` job enters the protected `qa-signing` GitHub Environment and requires the configured reviewer approval. Only after that gate is approved will it build and publish `android-qa-apk-<sha>` using the stable QA signing identity. Verify the resulting package name, certificate fingerprint, and artifact commit before giving it to Doubao. Do not change the existing `cn.jiangu.app` signing identity or weaken the install/data safety rules.
- This is a build-distribution/test-environment correction, not a recovery-code defect. No production code or workflow changes were made for this blocked attempt.
- **Acceptance remains open:** physical-device UI/recovery validation has not started. Overall corruption recovery remains partially implemented and not fully accepted. PR #4 remains Draft/Open; no merge.


## Doubao physical-device verification — QA co-installable build (2026-12-31)

- The protected QA-signing deployment was explicitly approved by the repository maintainer. Android CI workflow-dispatch run [52948725661](https://github.com/lixg94/jiangu-android/actions/runs/52948725661) completed successfully for implementation head `67d2cb5f14ab6ff05894a722d38b34f2969e73b3`; both `verify` and `qa-signing` jobs succeeded.
- QA APK artifact: [android-qa-apk-67d2cb5f14ab6ff05894a722d38b34f2969e73b3](https://github.com/lixg94/jiangu-android/actions/runs/52948725661/artifacts/18323258899). APK SHA-256: `e349a45ea549bb487a32cedc75472e7e0c06bc90959b13516d96d0b6bf6de9ee`; package ID `cn.jiangu.app.qa`. Doubao verified the new APK certificate SHA-256 `168ee2b6fa85e4ff6cf612d0a1991f3939fb695d7b91cf52c8140bdab2374b6b` matched the previously installed QA package, allowing an in-place QA update without touching the separate `cn.jiangu.app` installation.
- Device: Xiaomi Mi 9 (`cepheus`), Android 10 / API 29, arm64-v8a. QA package update via `adb install -r` succeeded. The existing `cn.jiangu.app` remained installed and unchanged; no uninstall, app-data clear, or force-stop was performed.
- **Passed on the physical device (healthy-state scope):**
  - Cold launch and navigation across all five main tabs (行情、选股、策略、自选、我的); no quarantine/incident/recovery UI appeared in the healthy state.
  - Real Android DocumentsUI `CreateDocument` export to Downloads; the resulting JSON backup was present and readable.
  - Real Android DocumentsUI `OpenDocument` selection and import preview; preview metadata and merge/replace choices were displayed.
  - Cancel from preview performed no import. Choosing replace opened the separate destructive confirmation; returning from that confirmation and cancelling left the watchlist unchanged.
  - App process remained alive; logcat contained no `FATAL EXCEPTION`. Device package and app-data checks confirmed the original production-ID app was not altered.
- **Not tested on the physical device:** quarantine banner and incident-state variants; incident-copy verification success/failure; restore-entry visibility transition; the isolated recovery picker → recovery confirmation → actual database promotion path; recovery success/failure/retry; oversized/corrupt recovery-backup rejection. The QA installation had no incident marker or incident-copy fixture. Doubao correctly did not fabricate a corrupt/quarantined state or inject a marker to force these tests. The healthy-state import preview uses the same Android document picker family but is not equivalent to the corruption-recovery workflow.
- Doubao's full device report and screenshots/log/evidence package are in PR #4 comment [8252138815](https://github.com/lixg94/jiangu-android/pull/4#issuecomment-8252138815). Evidence ZIP SHA-256: `9b2004ecd92eea0e434b3ae32a663d2e49dc57530a36684e60357c91105cbae9`.
- **Acceptance decision:** accept the stable QA signing/co-installation path and the healthy-state physical-device SAF export/import-preview/cancel/replace-confirmation-return checks. Do not treat this as acceptance of corruption recovery end-to-end. Overall corruption recovery remains **partially implemented; full recovery not accepted** pending a safe, explicit recovery-state test fixture and the remaining process-death/fault-injection and operation-time WAL/SHM evidence. PR #4 remains Draft/Open; do not merge.


## Recovery physical-device fixture decision (2026-12-31)

### Verified implementation contract

- The production corruption path is WatchlistDatabaseCorruptionGuard.onCorruption(): it persists a marker in the app's private noBackupFilesDir before copying the database and any existing -wal, -shm, and -journal files.
- The marker filename is <databaseName>.corruption-incident.json; the incident-copy root is noBackupFilesDir/database-incidents/<databaseName>/<incidentId>/.
- The incident manifest contains incidentId, createdAt, and a files array. Each copied file entry contains name, length, and lowercase SHA-256 sha256. The marker must end in status preserved and contain the exact incidentDirectory path for the verification gate to pass.
- The verifier rejects an incident directory outside the exact private root, mismatched incident ID/timestamp, missing manifest/main DB, unexpected or duplicate file names, path traversal, length mismatch, or SHA-256 mismatch. A test fixture must generate the same structure and must not weaken these checks.
- The QA build uses application ID cn.jiangu.app.qa; the production application ID remains cn.jiangu.app. The QA package is the only permitted target for physical-device recovery fixtures.

### Approved fixture approach

1. Add an explicit QA-only fixture generator, compiled/available only in the QA variant or an instrumentation-test-only path. It must refuse to run unless the runtime application ID is exactly cn.jiangu.app.qa; production must not expose a fixture entry point.
2. Generate a real, valid SQLite watchlist database inside the QA app's own database directory. Close all helpers before copying it. Do not corrupt the production app or depend on a naturally occurring SQLite corruption callback.
3. Create a fixture incident UUID, copy the closed QA database into the exact incident directory, calculate the actual byte length and SHA-256, write the manifest using the production schema, and atomically persist a matching preserved marker. Do not hand-write guessed hashes or reuse a stale fixture.
4. Provide explicit fixture modes for: valid preserved incident; missing/tampered incident copy (to prove fail-closed verification); and reset of QA-only fixture files. Reset must verify the QA application ID and must never clear app data or database files for cn.jiangu.app.
5. Keep fixture creation separate from recovery execution. Doubao must then test the real production UI path on the QA package: quarantine banner → verify incident copy → restore entry gate → SAF backup selection → exact-byte preview → explicit confirmation → real promotion → success/marker retirement. Repeat with a tampered incident and a bad/oversized backup to confirm safe rejection and continued quarantine.
6. Capture package ID, signing certificate fingerprint, APK SHA-256, device/API, screenshots, logcat, and before/after QA database/marker status. Do not report emulator tests as physical-device tests.

### Remaining acceptance gates

- No fixture has yet been implemented or installed on a device. This section is a design decision, not evidence that recovery UI has passed.
- Add instrumentation coverage for fixture generation and reset isolation, including a negative test proving the fixture refuses the production application ID.
- Add process-death/fault-injection coverage around marker persistence, rollback capture/binding, stage binding, atomic move, completion persistence, and marker retirement. Verify that restart resumes safely or fails closed at each durable boundary.
- Add explicit operation-time evidence for WAL/SHM preservation and recovery behavior; do not assume a healthy-state device test proves these cases.
- Overall corruption recovery remains partially implemented; full recovery not accepted. PR #4 remains Draft/Open; do not merge.


## 2026-12-31 QA fixture implementation and CI checkpoint

- Implemented the synthetic recovery fixture in the QA-only instrumentation source set at `app/src/androidTestQa/java/cn/jiangu/app/data/watchlist/WatchlistQaRecoveryFixtureTest.kt`. The fixture exposes four test entry points: create a valid preserved incident, tamper with the preserved incident copy, reset only the synthetic marker and incident-copy directory, and reject the production application ID before mutation.
- The fixture checks that the runtime package is exactly `cn.jiangu.app.qa`. Reset deliberately does not delete, truncate, or replace the active QA SQLite database or any database sidecars. The fixture uses the production incident-copy verifier after creating the valid fixture and after tampering.
- Updated the protected `qa-signing` job to build both `:app:assembleQa` and `:app:assembleQaAndroidTest`, and to upload the QA instrumentation APK as `android-qa-instrumentation-apk-<commit-sha>`. The job remains restricted to manual `workflow_dispatch` on `integration/foundations-ci`, requires the protected `qa-signing` environment approval, and does not expose signing secrets to ordinary PR/push verification.
- Android CI run [52958057665](https://github.com/lixg94/jiangu-android/actions/runs/52958057665) for commit `d83a44952f0814779c5f315cbd1310468f20b0d9` completed successfully. Its instrumentation-results artifact `18327601396` was downloaded and inspected: 108 tests, 0 failures, 0 errors, 0 skipped. These are emulator results from the ordinary Debug instrumentation suite; the QA-only fixture source set is not included in that suite.
- In that push-triggered run, `qa-signing` was skipped by design because its condition requires `workflow_dispatch`. Therefore the QA fixture APK has not yet been built or physically exercised. The next required action is a manual workflow dispatch on `integration/foundations-ci` followed by approval of the `qa-signing` environment. After that, verify both QA APK artifacts and run the fixture controls on the isolated QA package before assigning the real-device recovery flow to Doubao.
- PR #4 remains Draft/Open and unmerged. Overall corruption recovery remains partially implemented and is not accepted as complete. Healthy-state device checks and the 108-test emulator suite do not substitute for the outstanding real-device recovery/promotion tests.


## 2026-12-31 protected QA workflow execution result

- User manually dispatched Android CI on `integration/foundations-ci` and approved the protected `qa-signing` environment. Run [52963608927](https://github.com/lixg94/jiangu-android/actions/runs/52963608927) completed successfully for commit `830933d20a177f4ea4d06528c2f884b515aa009d`; both `verify` and `qa-signing` jobs succeeded.
- The protected job produced and uploaded QA application artifact `android-qa-apk-830933d20a177f4ea4d06528c2f884b515aa009d` (artifact ID `18330325728`). Downloaded APK SHA-256 is `e349a45ea549bb487a32cedc75472e7e0c06bc90959b13516d96d0b6bf6de9ee`, matching the previously verified stable QA-signed build. The QA app artifact is available for isolated physical-device testing.
- Important limitation: no QA instrumentation APK was produced in this run. The earlier attempt to invoke `:app:assembleQaAndroidTest` failed because Gradle has no such task in the current Android variant configuration (run `52960776771`, job `qa-signing`; Gradle reported that only `assembleAndroidTest` was a candidate). Commit `830933d` removed that nonexistent task and the corresponding upload step, so the successful run validates the QA application APK only, not compilation or execution of `androidTestQa` fixture controls.
- Android CI run `52962404034` and Supabase Database CI run `52962404022` both passed for `830933d`. PR #4 remains Draft/Open and unmerged.
- Next gate: correct the Gradle variant/test architecture so QA-only fixture instrumentation is actually compiled into a test APK targeting `cn.jiangu.app.qa`; do not hand Doubao an assumed or production-targeted test APK. Then verify the APK manifest/runner and fixture methods, and only then proceed to physical-device recovery tests. Overall corruption recovery remains not accepted as complete.


## 2026-12-31 QA instrumentation APK generated and inspected

- User manually dispatched the protected Android workflow. Run [52973392280](https://github.com/lixg94/jiangu-android/actions/runs/52973392280), commit `6327de26b1cadd90c081e6bab45e0523ab7c9eb4`, completed successfully; both `verify` and `qa-signing` succeeded.
- The run produced both required artifacts: QA app artifact `18334675402` (`android-qa-apk-6327de26b1cadd90c081e6bab45e0523ab7c9eb4`) and QA instrumentation artifact `18332464670` (`android-qa-instrumentation-apk-6327de26b1cadd90c081e6bab45e0523ab7c9eb4`). Both are present and not expired at inspection time.
- Downloaded QA app APK `app-qa.apk`: 21,902,765 bytes; SHA-256 `01fc9c4b32421449efb96c76be9f8169df82efd7caa957d3e112649732d6ba72`. Its decoded binary manifest declares application package `cn.jiangu.app.qa` and version `0.1.0-qa`.
- Downloaded QA instrumentation APK `app-qa-androidTest.apk`: 1,148,014 bytes; SHA-256 `1d8f620bb919cca7edebfd031fa504f3108c72ce2f9bd87ea7c53aae3a55ad91`. Its decoded binary manifest declares test package `cn.jiangu.app.qa.test`, instrumentation targetPackage `cn.jiangu.app.qa`, and runner `androidx.test.runner.AndroidJUnitRunner`.
- Inspected DEX contents confirm the QA-only `WatchlistQaRecoveryFixtureTest` class and all four entry points are packaged: `createPreservedIncidentFixture`, `tamperWithPreservedIncidentFixture`, `resetQaFixtureOnly`, and `productionApplicationIdIsRejectedBeforeMutation`.
- This closes the missing-QA-test-APK build/packaging gate. It does **not** prove the fixture methods execute successfully or that real-device recovery/promotion works. Next: provide both exact APKs to Doubao for the isolated QA package on the Mi 9 (Android 10/API 29); install/update QA app and instrumentation APK only, inspect runner invocation from the manifest, execute fixture methods individually, and then test the real UI recovery flow. Preserve the production `cn.jiangu.app` installation and data. Reset may remove only synthetic marker/incident-copy fixture data, never the active database or sidecars.
- PR #4 remains Draft/Open and unmerged. Overall corruption recovery remains partially implemented and is not accepted as complete.


## 2026-12-31 Doubao QA recovery physical-device report and independent review

- Doubao's report is recorded in PR #4 comment [8256907439](https://github.com/lixg94/jiangu-android/pull/4#issuecomment-8256907439). Device: Xiaomi Mi 9 (cepheus), Android 10 / API 29. It used the previously inspected QA app and QA instrumentation APKs from workflow run [52973392280](https://github.com/lixg94/jiangu-android/actions/runs/52973392280), with hashes recorded above. Production package `cn.jiangu.app` was not uninstalled, cleared, or force-stopped.
- Fixture instrumentation results: production application ID rejection PASS; valid preserved-incident fixture creation PASS twice; incident-copy tamper PASS (copy length changed 65,536→65,537 bytes and digest mismatch was detected); reset PASS for the live DB hash invariant. The valid incident was accepted by the production incident verifier.
- Real-device valid recovery path: quarantine banner shown; restore entry hidden before incident-copy verification; production verifier passed and restore entry appeared; actual Android DocumentsUI selected the exported JSON; explicit recovery confirmation appeared and the live DB remained unchanged before confirmation; after confirmation the official DB passed SQLite `integrity_check=ok`, schema version 4, the incident marker was retired, a durable completion record was present, and the app relaunched healthy without the quarantine banner. The recovery completion record bound the official DB digest and backup digest. No QA process fatal exception was observed.
- Fail-closed path: a tampered incident copy produced `incident_copy_length_mismatch`; restore entry remained gated and the active DB digest was unchanged. Invalid JSON backup and a 10,485,836-byte backup were both rejected before confirmation; the live DB digest and preserved marker remained unchanged. Production-ID rejection test passed. Evidence archive: [Doubao device evidence](https://aka.doubaocdn.com/s/oewTGkVwyt), SHA-256 `424ea151d223e71d41041fc942521e0044b4a611cbf3092d8d2b15bcfc7f2334` (3,830,727 bytes).
- Scope limitation: the only exported backup contained `entries=[]`; therefore real-device restore validated an empty watchlist, DB integrity/schema and recovery state transitions, but did not prove restoration of non-empty securities or field values. The non-empty data restoration case remains outstanding.
- Independent source review confirmed a QA fixture cleanup defect in `WatchlistQaRecoveryFixtureTest.resetQaFixtureOnly()`: it calls `defaultIncidentRoot(...).deleteRecursively()`, deleting the entire database incident root rather than only the synthetic incident directory referenced by the fixture marker. On-device this also removed the earlier completed fixture's retained incident copy. Although it did not modify the active SQLite DB (the reported DB hash remained unchanged), this is broader deletion than the test contract permits and must be narrowed to a validated, marker-bound fixture directory before the fixture is reused.
- Independent UI review confirmed the reported success-message visibility defect in `Navigation.kt`: success assigns `recoveryMessage`, then immediately calls `onRecoveryFinished()`; the marker is retired and `corruptionStatus` becomes null, while the message is rendered only inside the `corruptionStatus != null` banner. The success digest message is therefore not visible to the user. Fix by presenting durable/visible completion feedback outside the quarantine-only banner (and test it), without reintroducing the retired marker.
- Acceptance decision: accept the physical-device evidence for the exercised empty-backup recovery path, quarantine/verification gate, tamper fail-closed behavior, invalid/oversized backup rejection, production-ID guard, and preservation of the production app. Do **not** accept the fixture cleanup implementation or the recovery success feedback UX as complete. Overall corruption recovery remains **partially accepted / not fully accepted** until both defects are fixed and verified, and a non-empty backup restoration is demonstrated. PR #4 remains Draft/Open and unmerged.


## 2026-12-31 independent review follow-up fixes

- Fixed `WatchlistQaRecoveryFixtureTest.resetQaFixtureOnly()` in commit `540990717a69b484e772cd0f5db3cfa9d69e2de0`. Cleanup now fails closed if the marker is missing/unreadable or its incident identity/path/manifest do not match. It deletes only the marker-bound incident directory and then the marker; it no longer recursively deletes the incident root. The fixture test creates an unrelated sibling-directory sentinel and checks it survives, and verifies the active QA database and SQLite sidecars retain their pre-reset digests/existence state.
- Fixed recovery completion feedback in commit `e07f087afd63dbaedff43f587c698c5345e7663f`. The recovery SHA-256 completion message is now presented through a Snackbar after the quarantine status becomes null, outside the quarantine-only banner. Added Compose UI coverage in commit `ba27e9ae01abc13039773796c0b3dd7d4b6a0a0c` asserting the digest message is displayed while the quarantine notice is absent.
- CI for the latest code commit `ba27e9ae01abc13039773796c0b3dd7d4b6a0a0c` was still running at documentation time: Android CI run [52984599566](https://github.com/lixg94/jiangu-android/actions/runs/52984599566) and Supabase Database CI run [52984599701](https://github.com/lixg94/jiangu-android/actions/runs/52984599701). No pass is claimed until the final documentation commit's checks complete.
- These are source-level fixes and automated UI/fixture-test additions; the QA fixture reset behavior has not yet been re-executed on a physical device. After CI passes, rebuild the protected QA app and instrumentation APKs, then have Doubao re-run the targeted reset preservation test and the missing non-empty watchlist recovery case. That case must export at least two distinct securities, recover them through the real SAF flow, and compare all exported fields after promotion. Preserve production package `cn.jiangu.app` and its data.
- Acceptance remains partial. The non-empty data restore scenario is still unverified. PR #4 remains Draft/Open and unmerged.


## 2027-01-01 follow-up CI repair and QA APK verification

- Android CI run [52984799344](https://github.com/lixg94/jiangu-android/actions/runs/52984799344) for commit `1b9ac67` exposed a test-source compile error: an invalid top-level import of `assertDoesNotExist`. Muse removed the import (the assertion remains a Compose test node method) in commit `0702940f7db50dbfbd4859316255a8a1a0d34032`.
- The repaired commit passed Android CI run [52987434503](https://github.com/lixg94/jiangu-android/actions/runs/52987434503) and Supabase Database CI run [52987434517](https://github.com/lixg94/jiangu-android/actions/runs/52987434517).
- Protected QA workflow run [52988743339](https://github.com/lixg94/jiangu-android/actions/runs/52988743339), dispatched for the same commit, completed successfully with both `verify` and `qa-signing` jobs successful. The QA artifacts are present and not expired at inspection time (expiry 2027-01-14):
  - QA application artifact ID `18339662798`, artifact name `android-qa-apk-0702940f7db50dbfbd4859316255a8a1a0d34032`, APK size 21,902,765 bytes. Independently downloaded and SHA-256 verified as `9dcb8d05b322af56451890ed2fc613c4ab933d8510a807346e39e399bb31cc2a`.
  - QA instrumentation artifact ID `18339098776`, artifact name `android-qa-instrumentation-apk-0702940f7db50dbfbd4859316255a8a1a0d34032`, APK size 1,153,142 bytes. Independently downloaded and SHA-256 verified as `789efd7ea30cab469294c9aae28b4cbaf0bcbaa376d23bb5d4584c07fb72c99c`.
  - Muse's build inspection reports the app package is `cn.jiangu.app.qa`; instrumentation package is `cn.jiangu.app.qa.test`, target package `cn.jiangu.app.qa`, runner `androidx.test.runner.AndroidJUnitRunner`. The two APK bytes and SHA-256 values were independently checked against the downloaded GitHub artifacts.
- PR #4 head is `0702940f7db50dbfbd4859316255a8a1a0d34032`, Draft/Open and unmerged. The source fixes and Compose/QA fixture tests have passed CI; this does not replace the required physical-device verification of the narrowed reset behavior or the missing non-empty watchlist restore scenario.
- Next device gate: Doubao must use only these exact QA artifacts on the Xiaomi Mi 9 / Android 10 (API 29), preserve production package `cn.jiangu.app` untouched, and:
  1. Verify reset with a marker-bound fixture plus an unrelated sibling incident directory; confirm reset removes only the bound fixture directory/marker, retains the sibling and any pre-existing incident copy, and leaves active DB plus `-wal`, `-shm`, and `-journal` unchanged.
  2. Populate QA watchlist with at least two distinct securities using a QA-only fixture (never the production package). Export via Android SAF and prove JSON `entries` is non-empty. Restore through the real SAF picker and explicit confirmation, then compare every persisted/exported field for each security before and after promotion; capture DB integrity, completion record/digests, marker retirement, healthy cold relaunch, and visible success Snackbar.
  3. Retest tamper fail-closed and production application-ID rejection if time permits, while preserving screenshots, raw instrumentation output, logcat, evidence archive URL and SHA-256.
- Overall corruption recovery remains partially accepted until the non-empty restore and physical-device reset checks pass. PR #4 remains Draft/Open; do not merge.


## 2027-01-01 QA non-empty data fixture preparation

- After independently downloading the artifacts from run [52988743339](https://github.com/lixg94/jiangu-android/actions/runs/52988743339) and verifying both APK SHA-256 digests, added a QA-only instrumentation entry point in commit `0075773994eb83fd9b22c722f3603a6426ef0b9e`: `createNonEmptyWatchlistFixture`.
- The fixture refuses to run outside `cn.jiangu.app.qa` and requires an empty QA watchlist. It inserts exactly two deterministic sample records through the production database write path (therefore also exercising the normal outbox transaction), then checks the in-database records and exported JSON contain both distinct securities, board, sort order, and distinct notes. Sample securities: SSE 600000 浦发银行 and SZSE 000001 平安银行. It does not open or mutate the production application.
- This source change invalidates the previously generated QA instrumentation APK for the new test method. Wait for CI on this commit, then dispatch the protected QA workflow and approve `qa-signing` to generate a fresh pair. Doubao must not attempt to invoke `createNonEmptyWatchlistFixture` from the older artifact.
- After fresh artifacts are verified, Doubao can execute the non-empty path deterministically: clean QA watchlist → invoke `createNonEmptyWatchlistFixture` → inspect DB/export preconditions → export through real SAF → create preserved incident fixture → verify incident copy → restore via real SAF and explicit confirmation → compare every exported field in the promoted DB/export → check digest/completion record/marker retirement/healthy relaunch/Snackbar visibility.
- The reset fixture now also removes its own sibling sentinel after asserting it survived, avoiding test-created directory residue.


## 2027-01-01 Doubao non-empty SAF recovery and precise-reset device acceptance

### Device, build and evidence identity

- Doubao executed the real-device suite on Xiaomi MI 9 / Android 10 (SDK 29), adb serial `d90497b8`.
- Source head and both QA APKs correspond to `6b0eeba2bcb88ac88d9f8271461655539c39a15e`.
- QA app artifact `18343658080`, package `cn.jiangu.app.qa`, APK SHA-256 `9dcb8d05b322af56451890ed2fc613c4ab933d8510a807346e39e399bb31cc2a`.
- QA instrumentation artifact `18342948259`, package `cn.jiangu.app.qa.test`, target `cn.jiangu.app.qa`, APK SHA-256 `7ba6a5a44625c12198cf820fc9f916bb98ed305578aeafa44450f407dd3ece67`. The DEX entry point `createNonEmptyWatchlistFixture` was verified in this APK before device execution.
- Evidence archive: [Doubao non-empty recovery device evidence](https://aka.doubaocdn.com/s/KzBM3eMXrV), 2,676,691 bytes, SHA-256 `ccf84373919f493dba8e4a7e26be10b97dc083d754ca3ae91e436094e8afe302`. It contains 44 evidence files (instrumentation output, exported JSON, SQLite copies, field comparison, state/completion snapshots, logcat and package state) and 29 screenshots/UI XML files.
- Completion report: [Doubao completion report](https://aka.doubaocdn.com/s/2MLyBEAiPE), 17,496 bytes, SHA-256 `f4fa611db47cb67af1039707eb66c8cb22246b4b30029dfe0c576da9aec1e7a2`.
- Doubao posted the detailed report in [PR #4 comment 8266877313](https://github.com/lixg94/jiangu-android/pull/4#issuecomment-8266877313).

### Device results

1. **Marker-bound precise reset: PASS.** The targeted fixture directory and marker were removed. An unrelated history sentinel, historical incident, historical rollback copies and completion records remained present with unchanged hashes. Active QA database digest remained unchanged; no SQLite `-wal`, `-shm` or `-journal` sidecars were present.
2. **Non-empty QA fixture: PASS.** The QA-only instrumentation method inserted exactly two deterministic records using the normal database write/outbox path: SSE 600000 浦发银行 and SZSE 000001 平安银行. Both rows had their expected notes, board, ordering and timestamps.
3. **Real SAF export: PASS.** Exported JSON was 861 bytes, SHA-256 `6e2234664c72a6f3f6bd807fc3d36529f8ca2306af41da3b66a1be2f1aafd535`, and contained two entries with all ten expected fields.
4. **Real SAF picker and explicit recovery confirmation: PASS.** The actual Android DocumentsUI picker selected the 861-byte backup. The confirmation preview showed two records and the expected backup digest; the active database was unchanged before confirmation.
5. **Promotion, digest and durable completion: PASS.** The promoted official database SHA-256 was `0348b34b4745f1643249260b2c79831e420ebae6499c3c08e217579ef8db0967`, matching the success Snackbar. Marker was retired; completion record bound the backup and database digests, recorded entryCount=2 and schemaVersion=4. Incident and rollback copies remained preserved.
6. **Field-level and SQLite verification: PASS.** Both records matched across `id`, `securityId`, `symbol`, `securityName`, `exchange`, `board`, `note`, `sortOrder`, `createdAt` and `updatedAt`; `ALL_FIELDS_MATCH=True`. `PRAGMA integrity_check=ok`, `user_version=4`, active row count=2.
7. **Cold launch and crash checks: PASS.** QA app cold-launched healthy without quarantine banner; marker remained absent and DB digest remained stable. Logcat reported zero fatal exceptions, AndroidRuntime errors, QA ANRs or fatal signals.
8. **Production-data safety: PASS (reported by Doubao).** Only QA package and test package were installed/operated. Production package `cn.jiangu.app` was not uninstalled, cleared or force-stopped; its version and install timestamps were unchanged.

### Independent source review: remaining user-facing gap

- The device report explicitly notes that after the two rows were created and again after recovery, the 自选 screen still displayed “还没有添加自选证券”, although the SQLite database and exported JSON both contained two rows.
- I inspected `app/src/main/java/cn/jiangu/app/ui/screens/MainScreens.kt` at this source head. `WatchlistScreen()` unconditionally renders the `EmptyState` component and does not read or observe the watchlist database. `AppContainer.kt` currently exposes backup export/import operations but no watchlist-list observation to this screen.
- Therefore this is not merely an unverified transient refresh: the current 自选 screen is a placeholder and cannot display restored rows. Data-layer recovery and persistence are verified, but user-visible end-to-end restoration into the 自选 UI is not complete.
- Follow-up implementation gate: connect the 自选 screen to the persisted watchlist query/state, render the two restored securities, and add automated UI coverage for non-empty and empty states. Then run CI and a focused QA device retest confirming both securities appear after restore and after cold launch.
- Do not weaken the recovery/data-layer PASS results, but do not describe the whole user-facing recovery feature as fully accepted until the watchlist UI gap is closed.

### Acceptance decision and governance

- **Accept:** precise QA fixture reset isolation; non-empty SAF export; real SAF selection and explicit recovery; two-row database promotion; all-field equality; SQLite integrity/schema; completion digest and marker retirement; healthy cold launch; preservation of production package/data (based on Doubao's device evidence).
- **Remain open:** user-visible 自选 list integration described above. Overall feature remains **partially accepted**, not fully accepted, until the 自选 UI reads and displays persisted records and passes focused UI/device verification.
- This device test report does not modify the app source. PR #4 remains Draft/Open and unmerged; do not merge as part of this acceptance update.


## 2027-01-01 自选列表 SQLite 读取与页面接入（ChatGPT 实施）

### 修复范围
- `AppContainer.readWatchlistEntries()` 通过现有 `WatchlistDatabase.getActiveEntries()` 读取活动记录，只将不可变 DTO 返回 UI，不泄漏 SQLite handle/cursor。
- `MainActivity` 在创建、恢复到前台、备份导入成功及事故恢复成功后刷新列表；先检查事故 marker，marker 存在时不打开隔离数据库。
- 「自选」页面区分加载中、加载失败、空列表和非空列表；非空状态显示证券代码、名称、交易所、板块（如有）和研究备注（如有）。
- 不修改数据库 schema、写入事务、outbox、备份格式、恢复/晋升/marker 清理流程。

### 自动化覆盖
- `MainNavigationTest.persistedDatabaseEntriesAppearAndRemainVisibleAfterActivityRecreation` 使用真实 `WatchlistDatabase` 写入两条记录，经 Activity 刷新后断言页面显示证券代码、名称和备注；再重建 Activity，断言重新从持久化数据库加载并继续显示；测试结束删除fixture和对应outbox记录。
- 该测试不使用内存假列表或静态组件替代真实数据读取。

### 验收状态
- 本次代码提交后等待 Android CI、Supabase CI；CI结果和后续 QA 真机 focused retest 将追加记录。
- 整体恢复功能仍须以 QA 真机恢复后列表可见、冷启动仍可见为最终用户可见验收条件。


## 2027-01-01 自选列表持久化修复 CI 验证（ChatGPT 复核）

- 对应提交：`ad93117bd896f1b6b4415afde901afd9d3201fe6`。
- Android CI：`53050947940`，`verify` job success；`qa-signing` job skipped（本次为 pull_request 触发，不是 workflow_dispatch）。
- Supabase Database CI：`53050948005`，success。
- Temporary Dependency Metadata Bootstrap：`53050943777`，success。
- Android CI 产物：debug APK artifact `18365237835`；instrumentation results artifact `18364294978`。这些不是 co-installable QA 签名包，不能替代 QA 真机验收包。
- 下一步必须在 `integration/foundations-ci` 分支手动运行现有 `Android CI` workflow，以触发受保护的 `qa-signing` job；其条件还要求仓库变量 `QA_SIGNING_ENABLED=true` 和 `qa-signing` Environment 授权通过。成功后应取得本提交对应的 `android-qa-apk-ad93117...` 与 `android-qa-instrumentation-apk-ad93117...`，再做自选恢复后显示及冷启动保持显示的定向真机复测。
- 当前工具连接没有提供 GitHub Actions `workflow_dispatch` 写入/触发操作，因此 ChatGPT 未伪称已启动 QA 构建；需要仓库维护者在 Actions 页面手动触发。PR #4 保持 Draft/Open，不合并。


## 2027-01-01 自选恢复可见性定向真机复测（Doubao 报告，ChatGPT 审阅）

### 测试构建与设备
- 对应代码 head：`46ff41bde0ee2a186f70ed05836f0408c0750b7b`。
- Android CI / 手动 QA run：[`53057257338`](https://github.com/lixg94/jiangu-android/actions/runs/53057257338)，`verify` 与 `qa-signing` 均 success。
- QA app artifact：`18368765884`，SHA-256 `eb34838b8df636f58a30bd5f9b3bc6d19ae3faa65acc7418c3ce599d647e46fd`。
- QA instrumentation artifact：`18367718222`，SHA-256 `5f028c095b92c25cbce9384f1c63fa259f4246feeab5d56c77dc1509435f241c`。
- 设备：Xiaomi MI 9，Android 10 / SDK 29。Doubao 报告称安装包回读哈希与 artifact 哈希一致。

### 用户可见验收结果（Doubao 报告）
1. **恢复后自选列表显示：PASS。** 使用真实 SAF picker 选择非空备份并显式确认恢复。自选页显示 `600000 浦发银行`（上交所 · 主板，备注 QA恢复校验-银行样例A）与 `000001 平安银行`（深交所 · 主板，备注 QA恢复校验-银行样例B）；显示共 2 只证券，无空列表提示。
2. **强制结束后冷启动保持显示：PASS。** QA 包 force-stop 后冷启动，再进入自选页，两条记录及其交易所/板块/备注仍显示；无空态。报告记录 SQLite `integrity_check=ok`、`user_version=4`、count=2，字段保持一致。
3. **稳定性与生产隔离：PASS（Doubao 报告）。** 报告记录无 fatal exception、AndroidRuntime error、QA ANR 或 fatal signal；正式包 `cn.jiangu.app` 未被卸载、清数据或强制停止，生产数据未触碰。

### 证据与独立性说明
- Doubao 完工报告：`https://aka.doubaocdn.com/s/UYSU8Zui5o`，SHA-256 `b229fff62a686ecd16a88b7a620cc3e183c72cbd262516491ca01215a9ec5175`。
- Evidence ZIP：`https://aka.doubaocdn.com/s/VvYTZmZVqf`，SHA-256 `c78adf18fb2e0cd096d3bcb27b99c719d3870a00ec5be49d2aaf57ef713fd5d4`；报告称包含 29 项 evidence 与 16 张 PNG/XML 截图文件。
- ChatGPT 已审阅 PR 中 Doubao 提交的完整文字报告、测试构建编号、哈希、断言结果和证据清单；本次未下载/逐项打开 ZIP 内部文件，因此不将 ZIP 内容描述为 ChatGPT 亲自复验。

### 验收决定
- **自选列表持久化 UI 定向验收：通过（依据 Doubao 真机报告）。** 两条真实恢复记录在恢复后可见，并在强制结束及冷启动后继续可见。
- **此前的数据恢复安全验收：保持既有分项结论**；本次定向测试未重复执行精准 reset 或损坏备份拒绝测试。
- 该修复可进入下一阶段开发/验收，不代表 PR 可直接合并。PR #4 继续保持 Draft/Open；不得修改 `main` 或合并，等待后续整体范围验收。
