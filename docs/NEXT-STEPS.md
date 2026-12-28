# Immediate Engineering Queue

## P0 — reproducible build baseline
- [x] Commit Gradle wrapper scripts, JAR and properties.
- [x] Pin Gradle distribution checksum and validate wrapper in CI.
- [x] Run unit tests, Android lint and Debug build on CI for the starter baseline.
- [x] Confirm modular build and tests are green (GitHub Actions run #109).
- [x] Enable Gradle dependency locking and CI generation of SHA-256 verification metadata; generate and structurally review the CI artifact (latest validation CI run #112).
- [ ] Commit the complete reviewed lockfiles and checksum metadata, then remove generation flags and enable strict verification.
- [ ] Add release build and emulator/instrumentation smoke test.

## P1 — shared foundations
- [x] Extract :core:domain as a pure Kotlin module.
- [x] Extract :core:designsystem with theme, tokens and shared components.
- [x] Add typed Navigation Compose routes for the five primary tabs and security detail.
- [x] Preserve tab back stacks with save/restore state and single-top navigation.
- [ ] Add Compose screenshot/previews and accessibility tests; preview exists but visual acceptance requires screenshot-based review.
- [x] Add CI architecture boundary validation for domain, design-system and app source imports; keep data/network adapters out of presentation modules.
- [ ] Review navigation behavior on device, including process recreation and Android back behavior.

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
1. Materialize the complete reviewed lock/checksum artifact from successful CI run #112 in the branch, then enable strict dependency verification and rerun CI.
2. Expand architecture checks as data/network modules are introduced; current CI guard protects existing source-import boundaries.
3. Complete design-system visual QA and accessibility checks using actual device screenshots.
4. Verify navigation on a real/KVM-capable device, including back behavior and process restoration.
5. Close provider authorization and account-permission questions; do not assume free real-time access.
6. Begin the first market-data vertical only with a verified source and contract.
