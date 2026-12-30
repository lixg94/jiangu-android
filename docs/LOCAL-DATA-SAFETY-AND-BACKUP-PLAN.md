# Local Data Safety and Backup/Restore Acceptance Plan

**Status: required before local persistence is accepted**
**Applies to:** the local watchlist database and any future locally stored user research data.
**Decision source:** `docs/LOCAL-FIRST-DELIVERY-DECISION.md` on the local-first roadmap PR. This document turns the local-data safety gate into implementation and testable acceptance criteria.

## Current verified baseline

- `WatchlistDatabase` uses Android `SQLiteOpenHelper`, schema version 4, and enables foreign keys and WAL.
- Instrumentation tests cover basic local mutations, outbox atomicity, database reopen, and v1/v2/v3-to-v4 migration with one representative record.
- The Settings page currently displays “备份与恢复” as a static list item; there is no user-accessible export/import flow.
- The helper does not register a custom `DatabaseErrorHandler`. Corruption handling and preservation of the original database/WAL/SHM files are therefore not an app-controlled, tested recovery workflow.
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
- Do not silently import the backup's sync metadata. When cloud sync remains present in the implementation, importing into a bound workspace must either be explicitly blocked with a clear explanation or use a separately designed, tested reconciliation operation. Do not manufacture outbox operations until account ownership and conflict semantics are defined.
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
- Unique-index conflicts are exercised.
- An injected migration failure rolls back; the original database remains readable and retains its prior schema/data.
- Migration tests do not rely only on a single-row happy path.

### Corruption and restart
- A deterministic corruption test verifies that original database bytes and existing WAL/SHM sidecars are preserved before any reset.
- Preservation failure prevents automatic empty-database creation.
- No-network process restart keeps all local entries and notes.
- Recovery from a logical backup restores the expected snapshot and does not restore credentials or sync metadata.

## Delivery sequence

1. Resolve the local-vs-cloud schema boundary; do not extend the sync protocol as part of this gate.
2. Implement and test a versioned logical export format.
3. Implement previewed, transactional import with explicit replace/merge choice.
4. Implement and test corruption preservation and a user-visible recovery state.
5. Expand migration rollback and multi-record tests.
6. Update the Settings screen only when the end-to-end flows are real and tested.

## Acceptance status

Until all required tests pass on CI and the UI exposes working user-controlled flows:
- local watchlist persistence is **partially implemented**;
- export/import is **not implemented**;
- corruption recovery is **not accepted**;
- local data safety is **not complete**;
- this PR must remain Draft and must not be merged.


## Implementation progress (2026-12-30)

- Implemented a versioned logical JSON export for active watchlist entries (`jiangu-watchlist-backup`, format version 1).
- Export is generated from a single SQLite read transaction and includes user fields only: entry ID, exchange-qualified security ID, symbol, name, board, note, sort order, and timestamps.
- Export deliberately excludes remote revision, deletion tombstones, account binding, credentials, outbox, pull cursors, and conflict records.
- Added a Settings action using Android's system document picker (`CreateDocument`) so the user chooses the destination.
- The UI warns that the JSON file is not encrypted. Users should store it in a trusted location.
- Added an instrumentation test verifying the format and that cloud-sync metadata is absent.
- Concrete database access is wired through the single `AppContainer` composition root; the UI receives a narrow export function and does not import the data implementation.
- Current code commits: database export `a35aad2` / consistent snapshot fix `5a36bff`; Settings UI and composition-root wiring are on the current PR head.
- **Not yet accepted:** the latest Android/Database CI must pass; import, preview, replace/merge, round-trip restoration, corruption preservation, and migration rollback coverage remain unimplemented.
- This is a one-way export milestone only. Do not describe the overall backup/restore feature as complete.
