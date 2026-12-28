# Cloud Sync Architecture — Personal Jiangu Workspace

**Status: approved architecture direction**
**Scope: single-user, multi-device personal research data.**

## Product decision

JIANGU is local-first with cloud synchronization. The app remains fully usable offline. Cloud sync carries the same personal research workspace across the user's devices; it is not a prerequisite for opening the app or editing data.

Use Supabase as the initial managed backend:
- Supabase Auth for personal account sign-in.
- Supabase Postgres for user-owned research records.
- PostgreSQL Row Level Security (RLS) on every user-data table.
- Supabase HTTPS APIs from Android; no service-role key or database password in the client.

Do not introduce a custom backend server in the first release. Keep domain contracts independent of Supabase so the provider can be replaced later.

## What syncs

Initial sync scope:
- Watchlist securities and ordering.
- User-authored notes and research metadata.
- User-defined strategy definitions and screening presets when implemented.
- User preferences that should follow the account across devices.

Do not sync market quotes, cached third-party market data, API credentials, device-only diagnostics, or transient UI state as personal research records. Market data must continue to carry its own source, timestamp, and quality metadata.

## User experience

- First use: app can be explored locally; sign-in enables cross-device sync.
- Signed out: all local features remain available and show a clear 仅本机 state.
- Signed in: sync runs automatically when network is available, with last-success time and pending/error state.
- Offline: local edits commit immediately and enter a durable outbox; uploaded later.
- New device: after sign-in, choose to download cloud data or keep/merge existing local data. Never silently replace non-empty local data.
- Sign out: keep local data by default; cloud sync pauses. Offer explicit removal of local account data from this device.
- Account deletion: provide export-before-delete and delete cloud rows through an authenticated database cascade flow.

## Data ownership and schema

Every synced row is owned by the authenticated Supabase user (user_id = auth.uid()), enforced by RLS, not by UI filtering.

Initial tables:
- watchlist_entries: stable UUID, user_id, exchange-qualified security_id, symbol, display_name, note, sort_order, created_at, updated_at, deleted_at (tombstone), revision.
- research_notes (when implemented): stable UUID, user_id, security_id, content, created_at, updated_at, deleted_at, revision.
- user_sync_state only if required for server-managed sync metadata; do not expose secrets.

Constraints:
- Unique (user_id, security_id) for active watchlist membership, with deliberate tombstone/re-add policy.
- Stable UUIDs generated on device so offline-created records retain identity.
- Server timestamps/revisions are authoritative for accepted remote mutations. `watchlist_change_log` is private; clients can read it only through the authenticated cursor RPC.
- Keep schema migrations in version-controlled SQL under supabase/migrations/.
- RLS enabled and tested for every user-data table. Direct table reads/inserts/updates are scoped to `auth.uid()`; watchlist deletes are performed only through the authenticated tombstone RPC, and direct physical DELETE is revoked.
- Never ship service-role key, database password, or privileged token in APK, Gradle files, source control, logs, or CI artifacts. Public anon/publishable key is not a secret; RLS is the security boundary.
- No public bucket or public storage object for private notes.

## Offline-first sync engine

Separate local persistence from remote transport:
- Domain repository remains provider-neutral.
- Local store is the immediate source of truth for UI reads and writes.
- Durable outbox records pending create/update/delete operations in the same local transaction as each local change.
- A sync worker processes the outbox when authenticated and online; use Android WorkManager with network constraints and unique work.
- Pull remote changes through `pull_watchlist_changes(after_change_id, limit)` using the per-user monotonic `change_id` cursor; do not rely solely on device wall-clock timestamps. The cursor must advance only after the corresponding page has been applied locally. The eventual page-apply operation and cursor advancement must share one SQLite transaction; advancing first is forbidden.
- Push operations use `apply_watchlist_mutation(operation_id, operation, entry, base_revision)`; operation receipts make retries idempotent, and compare-and-set revisions reject stale writes.
- Every accepted watchlist insert/update (including tombstones) is captured in a private per-user change log. A BEFORE-row trigger takes a transaction-scoped per-user advisory lock before the AFTER trigger allocates the change ID, preventing a later transaction from committing a lower cursor value.
- Retry transient network/server failures with bounded exponential backoff and jitter. Do not retry permanent validation/auth failures indefinitely.
- Do not mark an operation synced until the remote server confirms it.
- Preserve tombstones so deletes propagate; do not resurrect deleted records during merge.
- Sync status is observable and never blocks local editing.

### Authentication domain boundary (implemented; provider adapter pending)

- Provider-neutral account/session models expose only account UUID, email and access-token expiry metadata; access and refresh token values are excluded from domain/UI contracts.
- `EmailOtpAuthRepository` defines OTP request, code verification, persisted-session restoration and sign-out operations. The platform adapter is responsible for credential handling and secure persistence.
- `WorkspaceAuthGuard` checks the immutable local workspace account binding after OTP verification and session restoration. A mismatched account is signed out and rejected before a session can be returned to application/sync orchestration.
- A never-bound workspace remains unclaimed during sign-in; adoption must continue through the existing explicit confirmation flow.
- Pure Kotlin tests cover matching account, mismatch on OTP verification, mismatch on session restore, and unbound workspace behavior. These tests require CI validation.
- **Not implemented:** Supabase Auth network adapter, Android Keystore-backed session persistence, OTP callback/deep-link handling, real project configuration, and live authentication. No cloud sync is enabled by this foundation.

### Implemented local foundation (not yet end-to-end sync)

- Provider-neutral domain contracts define watchlist entries, account-scoped outbox operations, atomic remote-page application, and the immutable local workspace-account binding.
- SQLite schema version 4 adds the durable `sync_state`, `sync_remote_conflicts`, and singleton `workspace_state` tables, plus nullable `sync_outbox.account_id` for unclaimed offline mutations.
- A never-linked workspace can continue to be used offline. Linking a non-empty local workspace requires explicit adoption confirmation; the binding and assignment of all unclaimed outbox rows happen in one SQLite transaction.
- Once bound, the local database cannot be reassigned to a different account. Outbox reads, acknowledgements, retry updates, pull-cursor reads and remote-page application verify the bound account and scope mutations by `account_id`. Sign-out does not clear the binding; local edits continue to queue for that same account.
- Schema-v3-to-v4 migration preserves existing local entries and leaves old outbox rows unclaimed until the user explicitly adopts the workspace.
- Android CI run #195 passed the schema-v4/account-isolation instrumentation and process-restoration pipeline on code commit `c56e3dd`.
- Android CI run #196 passed the account-scoped conflict repository and its five conflict read/resolve instrumentation tests on code commit `fecb9a0`. This confirms the local conflict data-layer contract, not end-to-end cloud sync.
- Supabase CI run #19 passed 22 pgTAP assertions across the three migrations, including RLS isolation, idempotent mutation receipts, stale-revision conflicts, tombstones, and change-feed pagination/private-access controls.
- A reusable Compose conflict-review screen has now been added. It displays local and remote snapshots (security, note, order, timestamps, tombstone state and revision) and requires a second confirmation before invoking either KEEP_LOCAL or ACCEPT_REMOTE.
- Android CI run #197 compiled the new screen and tests but failed 2 of 27 instrumentation tests. The conflict UI assertion attempted to assert scrollable content without scrolling it into view; the pre-existing Android Back navigation test also encountered an Espresso window-focus timeout. The test now explicitly scrolls nodes into view and dispatches Back through the Activity's OnBackPressedDispatcher; a fresh CI run is required to validate these corrections.
- **Still not implemented:** Android Supabase authentication/transport, account/session lifecycle wiring, WorkManager scheduling, live two-device synchronization, and navigation/repository wiring for the conflict screen. The UI accepts account-scoped conflict data and reports an explicit decision through a callback; it does not fabricate an account or access a repository itself. Automatic cloud upload/download remains disabled. Passing local database tests is not proof of end-to-end sync.

## Device-local account binding and isolation

A per-account pull cursor alone does **not** isolate account data. The current MVP implements a single cloud-account binding per local database (rather than multiple simultaneous local workspaces):

- A fresh, never-bound local workspace may be used offline. Its outbox rows are unclaimed and must not be uploaded merely because any account signs in.
- The first cloud-link action must explicitly ask the user whether to associate/adopt the existing local workspace with the authenticated account. Only after confirmation may one SQLite transaction bind the workspace and assign all existing unclaimed outbox mutations to that account.
- Persist the immutable bound account UUID locally. Every push, pull, acknowledgement, conflict lookup and cursor operation must verify that the active authenticated account equals this binding. A mismatch fails closed before reading or mutating sync data.
- Sign-out pauses sync but preserves the binding and all local data. Offline edits while signed out remain queued for the already-bound account; they must never be reassigned to another account.
- Signing into a different account on the same local database is blocked. Do not offer a silent account switch, automatic reassignment, or cross-account merge. A future multi-account feature requires explicit separate local workspaces and account-scoped watchlist entries, outbox, conflicts and cursors.
- Store account ownership on each outbox row as a defensive invariant (nullable only while the workspace is unbound); pending reads, acknowledgements and retry updates are account-scoped. Remote page application validates the persisted workspace binding and does not trust a caller-supplied UUID by itself.
- These local binding and account-scoping mechanisms are implemented in schema v4 and passed Android CI #195 on code commit `c56e3dd`.
- Conflict snapshots are stored per account. The provider-neutral conflict repository exposes the newest snapshot per dirty entry and supports explicit KEEP_LOCAL rebasing or ACCEPT_REMOTE replacement. Both operations enforce the bound account, reject stale local timestamps and reject resolution of an older snapshot when a newer remote revision exists; Android CI #196 passed the five instrumentation tests.
- The Compose conflict-review screen is implemented as a reusable UI component, but is not yet connected to account/session state or navigation. CI #201 executed all 27 instrumentation tests: 26 passed and the conflict UI test failed because `onNodeWithText` defaults to exact matching while the rendered note includes the `研究备注：` prefix. The test now opts into substring matching; a fresh CI run is required before this gate can be considered passed.

**Release gate:** Keep automatic cloud upload/download, auth-to-sync wiring and WorkManager scheduling disabled until the conflict UI test passes CI, the screen is wired to the authenticated account/session lifecycle, and every sync call rejects a mismatched account before any remote operation.

## Conflict policy

A naive whole-document last-write-wins policy is not acceptable.
- Distinct records merge independently.
- Non-overlapping field changes merge.
- Concurrent edits to the same user-authored note are detected using base revision/server revision. Preserve both versions and surface a conflict-resolution UI; never silently discard text.
- Ordering changes use an explicit deterministic order key and revision. Concurrent reorder must resolve deterministically and remain stable across devices.
- Delete-versus-edit conflicts must not silently resurrect data; show a recoverable conflict and default to preserving deletion while retaining edited content for recovery.
- Server revision wins for sync cursor progression, not for silently overwriting user content.

## Authentication and privacy

- Start with Supabase email OTP / magic-link authentication; no social login provider required for MVP.
- Persist sessions using the SDK's supported secure session storage; review Android backup behavior and avoid exporting auth tokens.
- Use TLS for all network requests.
- Apply least-privilege RLS policies and test cross-user isolation (user A cannot read or mutate user B's rows).
- Keep secrets out of logs and crash reports. Do not log notes, tokens, authorization headers, or full sync payloads.
- Provide explicit sync state, account identity, sign-out, export, and account deletion controls.
- Minimize synced personal data. Do not sync quote history or external data provider credentials.

## Reliability and recovery

- Local edits survive process death before sync.
- A process killed during upload safely retries without duplicate records.
- A network timeout after server commit is safe to retry idempotently.
- A corrupt local store is not replaced by an empty cloud snapshot automatically.
- Cloud restore is explicit when local and remote data both exist.
- Export/import remains available independent of cloud sync.
- Keep a last-known-good local snapshot and durable outbox until acknowledged.
- Sync failures never block app startup or local research.

## Test gates

### Domain and local storage
- Offline create/update/delete, durable outbox, restart and process-death recovery.
- Schema migrations, atomic writes, corruption handling, unknown future versions.
- Idempotent replay and tombstone retention.

### Sync engine
- First-device upload, second-device download, offline queue then reconnect.
- Duplicate retry after timeout, partial batch failure, expired auth, sign-out.
- Concurrent non-overlapping edits merge; same-note edits produce recoverable conflict.
- Delete/edit conflict does not silently resurrect content.
- Server cursor pagination has no gaps or duplicate effects.

### Backend security
- RLS enabled on all user data tables.
- Automated tests prove cross-user read/write isolation.
- Anonymous requests cannot read private records.
- No service-role key or database password appears in APK, repository, CI logs, or artifacts.

### Release acceptance
- Local-only use works without login and without network.
- Two authenticated devices converge after sync.
- User sees sync state and can recover conflicts.
- No user data is silently discarded or overwritten.
- CI covers local persistence, sync behavior, and RLS policies.

## Delivery sequence

1. Finalize provider-neutral domain records, local store, schema versioning and durable outbox.
2. Add Supabase project schema, migrations and RLS tests.
3. Add email OTP sign-in and secure session handling.
4. Implement idempotent push/pull sync worker and status UI.
5. Add two-device, offline, retry, conflict and account lifecycle tests.
6. Extend sync to research notes, strategy definitions and preferences only after their domain contracts are stable.