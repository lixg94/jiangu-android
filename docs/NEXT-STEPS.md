# Immediate Engineering Queue

## P0 — reproducible build baseline
- [x] Commit Gradle wrapper scripts, JAR and properties.
- [x] Pin Gradle distribution checksum and validate wrapper in CI.
- [x] Run unit tests, Android lint and Debug build on CI for the starter baseline.
- [x] Confirm modular build and tests are green (GitHub Actions run #109).
- [x] Generate, structurally review, and commit the three module lockfiles and SHA-256 verification metadata on the dependency-governance branch.
- [x] Remove dependency metadata generation from normal CI and enable strict dependency verification and strict lock mode; confirmed by clean CI run #132 on commit d2909f6.
- [x] Add Release variant assembly to strict dependency-verification CI; GitHub Actions run #135 passed on commit bd190a7.
- [x] Add Compose instrumentation coverage for the five primary tabs; integrated CI run #142 passed and compiled the instrumentation APK under strict dependency locking and verification.
- [ ] Execute instrumentation tests on a real/KVM-capable device; capture and inspect actual screenshots. No device execution or screenshot acceptance has been completed.

## P1 — shared foundations
- [x] Extract :core:domain as a pure Kotlin module.
- [x] Extract :core:designsystem with theme, tokens and shared components.
- [x] Add typed Navigation Compose routes for the five primary tabs and security detail.
- [x] Preserve tab back stacks with save/restore state and single-top navigation.
- [ ] Add Compose screenshot/previews and accessibility tests; previews exist, but visual acceptance requires screenshot-based review.
- [x] Add CI architecture boundary validation for current source-import boundaries.
- [x] Extend architecture validation to enforce the exact direct Gradle project dependency allowlist; third-party transitive exposure remains outside this guard.
- [ ] Review navigation behavior on device, including process recreation and Android back behavior.

## P2 — data foundation
- [x] Define quote integrity contract and deterministic structural checks.
- [x] Evaluate candidate market-data providers and document access/usage constraints in DATA-SOURCE-EVALUATION.md.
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
1. Complete design-system visual QA and accessibility checks using actual device screenshots.
2. Verify navigation on a real/KVM-capable device, including back behavior and process restoration.
3. Close provider authorization and account-permission questions; do not assume free real-time access.
4. Begin the first market-data vertical only with a verified source and contract.
