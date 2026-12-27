# Immediate Engineering Queue

## P0 — reproducible build baseline
- [x] Commit Gradle wrapper scripts, JAR and properties.
- [x] Run unit tests, Android lint and Debug build on CI.
- [ ] Add dependency locking and dependency verification.
- [ ] Add release build and emulator/instrumentation smoke test.
- [ ] Add Kotlin static analysis as a blocking CI check.

## P1 — domain and design system boundaries
- [ ] Extract :core:domain as a pure Kotlin module.
- [ ] Extract :core:designsystem for tokens and reusable Compose components.
- [ ] Introduce typed navigation routes and saved-state restoration.
- [ ] Add architecture tests preventing UI-to-data-source coupling.

## P2 — data foundation
- [x] Define initial quote integrity contract and deterministic structural checks.
- [ ] Security master schema and import/update pipeline.
- [ ] Quote source interface, adapters and deterministic quality scoring.
- [ ] Room database only after schema/version/backup/integrity design is approved.
- [ ] Fixture-based tests for stale, missing, delayed, out-of-order and malformed quotes.

## P3 — product verticals
- [ ] Market overview with explicit source/freshness state.
- [ ] Screening rule builder with explanation.
- [ ] Security overview and chart contracts.
- [ ] Strategy DSL and deterministic backtest engine.
- [ ] Watchlist groups, notes and research timeline.
