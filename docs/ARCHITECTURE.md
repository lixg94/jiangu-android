# Architecture Baseline

JIANGU is a modular monolith with strict dependency direction.

## Current modules

- `:app`: Android application, typed navigation graph, feature screens and composition root.
- `:core:domain`: pure Kotlin/JVM security and quote models, repository contracts, quote integrity rules and unit tests.
- `:core:designsystem`: reusable Compose theme, design tokens and presentation components. It depends on Android/Compose UI APIs but never on domain or data implementations.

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
- Data implementations → domain contracts.
- Domain → Kotlin/JDK only; no Android framework, Compose, network client or persistence SDK.
- Design system → Compose UI only; no business/data access.
- App composition root wires feature and data implementations.

## Planned modules

- `:core:database`: persistence, schema migration and backup/restore.
- `:core:network`: transport primitives and source adapters.
- `:feature:market`, `:feature:screening`, `:feature:security`, `:feature:strategy`, `:feature:watchlist`, `:feature:settings`, `:feature:research-assistant`.

Feature extraction follows stable domain and design-system boundaries; do not create empty modules just to increase module count.

## Persistence gate

Persistence is not enabled yet. Before its introduction, schema versioning, migration tests, integrity checks, export/restore and corruption recovery must ship together.
