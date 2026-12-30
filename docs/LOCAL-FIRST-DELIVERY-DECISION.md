# Local-First Delivery Decision

**Decision date:** 2026-12-30  
**Status:** Accepted product/architecture direction  
**Scope:** Personal-use Android app; local capabilities are delivered before cloud services.

## Decision

JIANGU will deliver a useful, reliable local-first application before implementing hosted services. Cloud hosting, cloud screening jobs, cloud accounts and automatic multi-device sync are deferred. They must not block local product delivery.

The Android app must remain useful without a network connection, cloud account or remote backend. Local storage is the operational source of truth for the first delivery phase.

## Delivery phases

### Phase 1 — Local foundations and core workflows

1. Stabilize the five primary destinations: Market, Screening, Strategy, Watchlist and Settings.
2. Establish the local database contract: schema versioning, forward migrations, transactions, indexes, integrity checks and corruption recovery.
3. Complete local security-master storage and import/update workflow.
4. Complete watchlist CRUD, groups/order/notes and deterministic persistence behavior.
5. Build a deterministic local screening engine with explainable rules, stable sorting and reproducible results.
6. Add strategy configuration and local evaluation foundations.
7. Implement user-controlled local export/import and backup/restore.
8. Add automated tests and device-level acceptance for data lifecycle, navigation, process recreation and accessibility.

### Phase 2 — Market-data capability

1. Verify a practical A-share market-data source and the user's actual endpoint access.
2. Implement provider-neutral adapters only after source fields, freshness, error semantics and access scope are confirmed.
3. Support Shanghai, Shenzhen and Beijing listed securities through a maintained security universe.
4. Store daily bars locally and calculate indicators deterministically.
5. Deliver end-of-day full-market screening before considering intraday full-market scans.
6. Never display fabricated or stale data as current; preserve source, observation time and quality metadata.

### Phase 3 — Optional cloud services

Only after local workflows are stable, evaluate and implement:
- personal multi-device data synchronization;
- optional cloud backup;
- optional cloud screening jobs and result access.

Cloud sync must be opt-in, resumable, idempotent and conflict-aware. It must not be required for app startup or local operations. Keep local export/restore available independently.

## Current repository observations (main, 2026-12-30)

- The repository contains the five-tab Compose shell and domain/design-system modules.
- A SQLite-backed watchlist store currently exists under `app/src/main/.../data/watchlist`.
- That store currently includes a transactional sync outbox and remote-revision fields. These are dormant synchronization foundations, not evidence that a cloud service or automatic sync is deployed.
- The current database implementation is app-local and uses `SQLiteOpenHelper`; the planned `:core:database` module is not yet present.
- The current data-source evaluation does not approve a production market-data provider.
- The screening and strategy destinations are not yet complete end-to-end local workflows.

These observations must be refreshed against the target branch before implementation; do not infer completion from module names, placeholders or CI compilation alone.

## Architecture constraints

- Local SQLite remains the first-phase persistence layer; do not introduce a cloud SDK merely to prepare for future sync.
- Keep domain rules independent of Android, database, network and cloud SDKs.
- Keep data access behind repository contracts and wire implementations at the app composition root.
- Preserve stable entity identifiers, explicit timestamps, source/freshness metadata and schema versions.
- Database migrations must be tested from every supported prior schema.
- Export/restore must be verified, including interrupted operations and malformed backup files.
- Keep cloud transport and account concerns outside the local screening engine.
- Do not silently overwrite local changes with remote state when cloud sync is eventually introduced.
- Do not add a hosted database, cloud function, scheduler or account flow in Phase 1.

## Acceptance gates

Phase 1 is not complete until:
- core local workflows function with network disabled;
- watchlist and user data survive app restart and process death;
- database migration, integrity and recovery tests pass;
- export and restore round-trip representative user data;
- screening results are deterministic for the same input snapshot and rule version;
- empty, missing and stale-data states are explicit;
- device screenshots, accessibility and navigation behavior are independently reviewed.

Phase 2 requires a verified data source and tests for missing, stale, delayed, out-of-order and malformed market data.

Phase 3 requires a separate design decision covering identity, encryption, conflict resolution, deletion, retry behavior, quotas and a safe opt-in rollout.

## Execution order

1. Finish review and acceptance of the existing foundations PR without merging it prematurely.
2. Reconcile architecture/next-step documentation with the actual SQLite watchlist implementation.
3. Complete local persistence and backup/restore contracts.
4. Deliver watchlist and security-master workflows.
5. Deliver the local screening engine and rule builder.
6. Verify a market-data source and implement the local data pipeline.
7. Deliver daily full-market screening.
8. Revisit cloud services only after the above gates pass.

## Governance

This decision is a product/architecture baseline, not authorization to merge any open PR. Keep PR #4 Draft/Open until its own acceptance gates are met. Do not modify `main` directly. Any implementation must use a feature branch and a reviewable PR.
