# Immediate Engineering Queue

## P0 — reproducible build baseline
- [x] Commit Gradle wrapper scripts, JAR and properties.
- [x] Pin Gradle distribution checksum and validate wrapper in CI.
- [x] Run unit tests, Android lint and Debug build on CI for the starter baseline.
- [ ] Confirm latest modular build and tests are green.
- [ ] Add dependency locking and dependency verification.
- [ ] Add release build and emulator/instrumentation smoke test.

## P1 — shared foundations
- [x] Extract :core:domain as a pure Kotlin module.
- [x] Extract :core:designsystem with theme, tokens and shared components.
- [ ] Add Compose screenshot/previews and accessibility tests.
- [ ] Introduce typed navigation routes and saved-state restoration.
- [ ] Add architecture tests preventing UI-to-data-source coupling.

## P2 — data foundation
- [x] Define quote integrity contract and deterministic structural checks.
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
