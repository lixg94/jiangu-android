# Architecture Baseline

JIANGU is a modular monolith with strict dependency direction.

## Current modules

- `:app`: Android application, navigation, feature screens and composition root.
- `:core:domain`: pure Kotlin/JVM security and quote models, repository contracts, quote integrity rules and unit tests.
- `:core:designsystem`: reusable Compose theme, design tokens and presentation components. It depends on Android/Compose UI APIs but never on domain or data implementations.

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
