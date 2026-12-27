# Architecture Baseline

JIANGU is a modular monolith with strict dependency direction. The first extraction is complete: `:core:domain` is a pure Kotlin/JVM module and has no Android framework or data-source SDK dependency.

## Current modules

- `:app`: Android application, Compose UI and composition root.
- `:core:domain`: security/quote domain models, repository contracts, quote integrity rules and their unit tests.

## Dependency direction

- UI / feature presentation → domain contracts.
- Data implementations → domain contracts.
- Domain → Kotlin/JDK only; no Android framework, Compose, network client or persistence SDK.
- App composition root wires feature and data implementations.

## Planned modules

- `:core:database`: persistence, schema migration and backup/restore.
- `:core:network`: transport primitives and source adapters.
- `:core:designsystem`: tokens and reusable Compose components.
- `:feature:market`, `:feature:screening`, `:feature:security`, `:feature:strategy`, `:feature:watchlist`, `:feature:settings`, `:feature:research-assistant`.

Feature extraction follows a stable domain and design-system boundary; do not create empty modules just to increase module count.

## Persistence gate

Persistence is not enabled yet. Before its introduction, schema versioning, migration tests, integrity checks, export/restore and corruption recovery must ship together.
