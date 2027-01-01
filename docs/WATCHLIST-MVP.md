# Watchlist MVP — Personal Research List

**Status: implementation specification**
**Product mode: single-user, local-first personal A-share research workspace with cloud sync.**

## Product decision

The first usable vertical is a durable personal securities watchlist. It is not a trading list and must not place orders. The feature works without a market-data provider, without login, and without network access. When the user signs in, the same personal watchlist synchronizes across devices according to docs/CLOUD-SYNC.md.

## MVP user outcomes

1. Add a security by exchange-qualified code and display name.
2. View the user's securities in a stable, predictable list.
3. Open a security detail page from a watchlist row.
4. Remove a security with an undo opportunity.
5. Add and edit a short research note per security.
6. Retain the list and notes after app restart and process death.
7. Use the list offline and sync it across authenticated devices.
8. Clearly distinguish locally entered/static security identity from unavailable market quotes.

## Scope

### Included
- A-share security identity: normalized code, exchange, display name.
- Watchlist membership and deterministic ordering.
- Optional user note and created/updated timestamps.
- Add, edit note, remove, and restore after accidental removal.
- Empty, loading, normal, storage-error, and sync-status states.
- Local persistence, schema version, corruption handling, and user-controlled export/import.
- Durable outbox and provider-neutral sync contracts.
- Accessibility semantics for actions and list rows.

### Excluded from this vertical
- Live or delayed market quotes and automatic security-master downloads.
- Brokerage accounts, order placement, or trading.
- Collaboration and multi-user shared lists.
- AI-generated buy/sell decisions.
- Complex groups, tags, alerts, screening rules, and charting.

## Data model

Use platform-independent Kotlin domain types.
- SecurityId: canonical exchange-qualified identifier, never code-only.
- Security: SecurityId, display name, exchange, and optional market segment.
- WatchlistEntry: stable UUID, Security, note, created-at, updated-at, and deterministic sort key.
- WatchlistSnapshot: schema version and ordered entries.
- SyncMutation: stable operation UUID, record UUID, operation type, base revision, payload reference, and creation time.
- SyncMetadata: remote revision/cursor and last acknowledged mutation metadata; no credentials.

Normalize identifiers at the boundary. Reject blank names, malformed codes, unsupported exchanges, and duplicate active SecurityId values. Do not silently merge two different exchange-qualified securities. The first version supports Shanghai, Shenzhen, and Beijing A-share identifiers. Do not infer exchange from an ambiguous code when the user has not supplied enough information; ask for the exchange or provide an explicit selection.

## Local persistence

Use a versioned local data store as the immediate source of truth for UI reads and writes. It must persist both the watchlist and durable sync outbox. The implementation may begin with the existing Kotlin serialization JSON support, but it must support atomic snapshot replacement and transactional consistency between a user edit and its outbox mutation. If a single-file JSON design cannot guarantee that consistency, introduce a small local database with formal schema migrations rather than shipping a lossy outbox.

Requirements:
- Store in app-private internal storage; protect sensitive local session material separately using platform secure storage.
- Include explicit schema versions and migration tests.
- Write complete snapshots to temporary storage and atomically replace prior snapshots where supported.
- Keep the last known-good snapshot until replacement is complete.
- On read, validate schema version, identifiers, duplicate IDs, and required fields.
- Never silently overwrite corrupt data with an empty list.
- If parsing or validation fails, preserve damaged data, surface a recoverable error, and offer export/restore or reset with explicit confirmation.
- Unknown future schema versions must not be rewritten by an older app version.
- Export/import is user-initiated, validated, and independent of cloud sync. Import previews counts/conflicts before replacing or merging current data.
- Do not log notes or exported contents.

## Architecture

- core/domain: identifiers, entities, validation rules, provider-neutral repository/sync contracts, conflict rules, and pure unit tests.
- app/data: local persistence, durable outbox, Supabase adapter, authentication/session integration, sync worker, and composition root.
- app/ui: state holders and Compose screens; UI must not read/write files or call Supabase directly.
- core/designsystem: reusable list row, empty state, inline validation, destructive confirmation, sync status, and conflict components.
- Local writes are committed immediately. Sync is asynchronous and never blocks the user from editing.
- Serialize local mutations through one repository owner to prevent lost updates.

## Interaction behavior

- Add flow requires exchange, code, and display name in MVP; no fake search results.
- Duplicate addition focuses or navigates to the existing entry and explains that it is already in the list.
- Remove flow offers Undo; deletion must become a sync tombstone so it propagates to other devices.
- Note editing has explicit save/cancel behavior and does not discard edits on navigation without warning.
- Empty state offers a direct add action.
- Signed-out state clearly says the list is stored only on this device; signing in enables sync.
- Sync status distinguishes synced, pending, offline, authentication-required, and recoverable-error states.
- Conflict resolution preserves both note versions and requires an explicit user choice.
- Every actionable icon has a meaningful content description and adequate touch target.
- TalkBack labels include security name and exchange-qualified code.

## Tests and acceptance

### Domain unit tests
- Valid Shanghai, Shenzhen, and Beijing identifiers normalize consistently.
- Invalid or ambiguous identifiers are rejected.
- Duplicate active SecurityId is rejected.
- Notes and timestamps survive serialization round-trip.
- Ordering is deterministic.
- Invalid snapshot versions and malformed entries are rejected.
- Mutations have stable IDs and are idempotent.
- Concurrent same-note edits produce a recoverable conflict rather than silent overwrite.

### Local storage tests
- First launch returns a valid empty snapshot.
- Write/read round-trip preserves all fields and ordering.
- Interrupted write leaves the previous valid snapshot readable.
- Corrupt JSON does not silently become an empty list.
- Unknown future schema version is preserved and reported.
- Local mutation and outbox insertion are atomic.
- Process death does not lose pending mutations.

### Sync tests
- First device uploads; second device downloads the same records.
- Offline edits upload after reconnection.
- Retry after timeout does not create duplicates.
- Partial failure leaves unacknowledged operations pending.
- Delete tombstones propagate and do not resurrect.
- Concurrent note edits preserve both versions.
- Sign-out pauses sync but keeps local data.
- New-device restore never silently overwrites non-empty local data.
- RLS prevents cross-user reads and writes.

### Compose / instrumentation tests
- Empty state and add action are visible.
- Valid add creates a row; duplicate add is prevented.
- Note edit survives navigation and Activity recreation.
- Remove and Undo behave correctly.
- Row opens the correct security detail route.
- Sync status and conflict resolution are accessible to TalkBack.

### Definition of done
- The watchlist is usable with no network connection and without signing in.
- All list changes survive app restart and process death.
- Two authenticated devices converge after sync without data loss.
- No fabricated quote or price appears.
- RLS isolation, local persistence, sync retries, conflict behavior, lint, builds, and emulator UI tests pass in CI.
- Screenshots cover empty, populated, validation-error, note-edit, pending-sync, and conflict states.
- The feature is not complete based only on compilation or navigation tests.

## 2027-01-01 local CRUD implementation
- Added a local add flow requiring a six-digit code, name, and explicit exchange selection (Shanghai, Shenzhen, or Beijing).
- Added research-note editing (maximum 2,000 characters).
- Added confirmed removal via a durable DELETE tombstone and an immediate undo action that restores the same record identity.
- All operations call the existing SQLite transaction + outbox mutation path. The UI does not access SQLite directly and cloud upload remains disabled.
- Added an instrumentation scenario covering add → edit note → remove → undo against the real local database.
- Pending: strict CI, device verification, duplicate/invalid input UX coverage, screenshots and accessibility review.


## 2027-01-01 本地自选 CRUD CI 复核

- 当前实现分支提交：`cf427c7a25dffd5c92dd68224fb995c1f9774792`。
- Android CI：`53062147517`，verify 成功；包含单元测试、lint、APK构建及 Android Emulator instrumentation/process-restoration 检查。
- Supabase Database CI：`53062147501`，成功。
- 前一轮 Android CI `53060984983` 因 `MainNavigationTest.kt` 缺少 `onAllNodesWithTag` 导入失败；`cf427c7` 已补齐导入，最新两条 CI 均通过。
- QA签名 job 在 PR CI 中按设计跳过；真机验收仍须在 `integration/foundations-ci` 上手动触发 Android CI 的 `workflow_dispatch`，并满足仓库变量 `QA_SIGNING_ENABLED=true` 与 `qa-signing` 环境审批要求。未生成本次提交的 QA 签名 APK，不能开始本轮 Doubao 真机复测。
- PR #4 继续保持 Draft/Open，不合并；生产包与生产数据不得用于QA。
