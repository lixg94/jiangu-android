# Immediate Engineering Queue

## P0 — reproducible build baseline
- [x] Commit Gradle wrapper scripts, JAR and properties.
- [x] Pin Gradle distribution checksum and validate wrapper in CI.
- [x] Run unit tests, Android lint and Debug build on CI for the starter baseline.
- [x] Confirm latest modular build and tests are green (GitHub Actions run #77).
- [ ] Add dependency locking and dependency verification.
- [ ] Add release build and emulator/instrumentation smoke test.

## P1 — shared foundations
- [x] Extract :core:domain as a pure Kotlin module.
- [x] Extract :core:designsystem with theme, tokens and shared components.
- [ ] Add Compose screenshot/previews and accessibility tests; preview exists but visual acceptance requires screenshot-based review.
- [ ] Introduce typed navigation routes and saved-state restoration.
- [ ] Add architecture tests preventing UI-to-data-source coupling.

## P2 — data foundation
- [x] Define quote integrity contract and deterministic structural checks.
- [x] Evaluate candidate market-data providers and document access/usage constraints in [DATA-SOURCE-EVALUATION.md](DATA-SOURCE-EVALUATION.md).
- [ ] Confirm the user's authorized provider account, exact endpoint permissions, usage scope and current terms before selecting a production source.
- [ ] Security master schema and import/update pipeline.
- [ ] Define provider-neutral quote source contract only after the source rights and field semantics are verified.
- [ ] Build provider adapter only after authorization, availability, data-contract, quality and security gates pass.
- [ ] Fixture-based tests for stale, missing, delayed, out-of-order and malformed quotes.
- [ ] Room database only after schema/version/backup/integrity design is approved.

## P3 — product verticals
- [ ] Market overview with explicit source/freshness/quality state; no fabricated quotes.
- [ ] Screening rule builder with explanation.
- [ ] Security overview and chart contracts.
- [ ] Strategy DSL and deterministic backtest engine.
- [ ] Watchlist groups, notes and research timeline.

## Current execution order
1. Close provider authorization and account-permission questions; do not assume free real-time access.
2. Complete design-system visual QA and accessibility checks using actual screenshots.
3. Establish typed navigation and presentation/domain boundaries.
4. Only then begin the first market-data vertical with a verified source and contract.
