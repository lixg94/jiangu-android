# Architecture Baseline

JIANGU is a modular monolith with strict dependency direction and a local-first, provider-neutral data architecture.

## Current modules

- :app: Android application, typed navigation graph, feature screens, local/cloud data implementations and composition root.
- :core:domain: pure Kotlin/JVM security and quote models, repository and sync contracts, quote integrity rules and unit tests.
- :core:designsystem: reusable Compose theme, design tokens and presentation components. It depends on Android/Compose UI APIs but never on domain or data implementations.

## Navigation contract

- Use Navigation Compose with serializable typed route objects/data classes; avoid stringly-typed route construction.
- The five primary destinations are Market, Screening, Strategy, Watchlist and Settings.
- Switching primary tabs uses single-top navigation and saves/restores each tab's back stack.
- Security detail is a typed cross-feature destination carrying a stable security identifier; it is not a sixth primary tab.
- Navigation state is owned by the app navigation host, not by individual screen composables.
- Feature screens receive callbacks or typed route events; they do not construct arbitrary route strings.

## Dependency direction

- UI / feature presentation → domain contracts.
- UI / feature presentation → design system.
- Local and remote data implementations → domain contracts.
- Domain → Kotlin/JDK only; no Android framework, Compose, network client, Supabase SDK or persistence SDK.
- Design system → Compose UI only; no business/data access.
- App composition root wires local store, authentication, sync worker and remote provider adapter.
- Supabase-specific code stays behind app/data adapters and must not leak into domain models.

## Data and sync architecture

- Local persistence is the immediate source of truth for reads and writes.
- A durable outbox records local mutations atomically with local data changes.
- Sync is asynchronous, authenticated and idempotent; offline work remains available.
- Supabase Auth + Postgres + RLS is the initial managed cloud provider.
- Every synced row is scoped to auth.uid() by database policies; client-side filtering is not a security boundary.
- Stable record/operation IDs, server revisions, tombstones and explicit conflict resolution are mandatory.
- Never embed service-role keys, database passwords or privileged credentials in the Android app.
- See docs/CLOUD-SYNC.md for the complete schema, security, conflict, recovery and test requirements.

## Planned modules

- :core:database: local persistence, schema migration and backup/restore, when justified by transactional outbox needs.
- :core:network: transport primitives and source adapters, when more than one feature requires them.
- :feature:market, :feature:screening, :feature:security, :feature:strategy, :feature:watchlist, :feature:settings, :feature:research-assistant.

Feature extraction follows stable domain and design-system boundaries; do not create empty modules just to increase module count.

## Persistence and sync gate

Local SQLite persistence is implemented for the watchlist and research notes, with schema versioning, instrumentation coverage, integrity checks, backup export/import, corruption isolation/recovery, and transactional durable outbox writes. The current implementation is local-only; the presence of an outbox does not mean cloud synchronization is active.
Before cloud sync ships: RLS isolation tests, offline/retry/idempotency tests, two-device convergence tests, conflict recovery, and secret scanning must pass.