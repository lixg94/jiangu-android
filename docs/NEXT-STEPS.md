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
- [x] Add Android emulator execution of `:app:connectedDebugAndroidTest` to CI.
- [x] Diagnose CI run #145: default AVD userdata required 7.3 GB while only 5.6 GB was available; cap emulator data partition at 2048M.
- [x] Diagnose CI run #147: disk constraint was resolved, but emulator 37.3.10 rejected `-accel off` without explicit TCG opt-in because the runner did not have accessible KVM.
- [x] Add a KVM permission setup step and an explicit `ANDROID_I_WANT_MY_TCG=yes` fallback when KVM is unavailable; increase boot timeout to 900 seconds.
- [x] Confirm CI run [#155](https://github.com/lixg94/jiangu-android/actions/runs/52235413386) boots the API 35 emulator, executes `:app:connectedDebugAndroidTest`, and uploads the instrumentation report. The report records 2 tests, 0 failures, 0 skipped.
- [x] Extend navigation instrumentation for Android Back, tab destination restoration, and Activity recreation. CI run [#157](https://github.com/lixg94/jiangu-android/actions/runs/52239825656) passed on the API 35 emulator; the XML report records 5 tests, 0 failures, 0 errors, 0 skipped.
- [x] Re-run the full verification pipeline after documenting the expanded test coverage. CI run [#158](https://github.com/lixg94/jiangu-android/actions/runs/52241347509) passed, including strict dependency verification, architecture validation, emulator boot, the 5-test instrumentation suite (0 failures/errors/skips), and report upload.
- [x] Expand `:core:domain` quote-integrity tests with four edge cases: non-positive prices/invalid change basis, INVALID quality, valid MISSING quote, and equal timestamps. CI [#168](https://github.com/lixg94/jiangu-android/actions/runs/52255784749) passed the domain test task and the complete verification pipeline on head `f0b891211ee3b01e92d9c5a1abebe9a35818570d`.
- [ ] Add pure app-layer unit tests when non-UI app business logic exists; current screens/navigation are Compose UI and navigation is covered by instrumentation, so `:app:testDebugUnitTest NO-SOURCE` is not by itself a defect. Domain unit tests live in `:core:domain`.
- [ ] Capture and inspect actual device screenshots across the primary screens; process-restoration screenshots alone do not constitute visual acceptance.

## P1 — shared foundations
- [x] Extract :core:domain as a pure Kotlin module.
- [x] Extract :core:designsystem with theme, tokens and shared components.
- [x] Add typed Navigation Compose routes for the five primary tabs and security detail.
- [x] Preserve tab back stacks with save/restore state and single-top navigation.
- [ ] Add Compose screenshot/previews and accessibility tests; previews exist, but visual acceptance requires screenshot-based review.
- [x] Add CI architecture boundary validation for current source-import boundaries.
- [x] Extend architecture validation to enforce the exact direct Gradle project dependency allowlist; third-party transitive exposure remains outside this guard.
- [x] Verify Android Back, tab destination restoration, and Activity recreation on an API 35 emulator (CI #157 and #158).
- [x] Verify true OS process-death/task restoration on the API 35 emulator. CI [#167](https://github.com/lixg94/jiangu-android/actions/runs/52253156514) passed on implementation commit `4d94cf2`; CI [#168](https://github.com/lixg94/jiangu-android/actions/runs/52255784749) reconfirmed it on current head, with PID changing 4249 → 4436 and the existing task restoring Watchlist content plus selected-tab state. The test uses HOME, `am kill` with a background-only SIGKILL fallback (never force-stop), then relaunches the existing task.

## P2 — data foundation
- [x] Define quote integrity contract and deterministic structural checks.
- [x] Evaluate candidate market-data providers and document access/usage constraints in DATA-SOURCE-EVALUATION.md.
- [ ] Decide whether/when a personal market-data source is useful; no provider integration is required for the offline-first watchlist MVP.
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
- [ ] Implement the local-first Watchlist MVP in [WATCHLIST-MVP.md](WATCHLIST-MVP.md): add/remove securities, notes, durable storage, export/import, and recovery.

## Current execution order
1. Implement the local-first Watchlist MVP defined in WATCHLIST-MVP.md, including versioned storage and recovery tests.
2. Capture screenshot-based visual QA for empty, populated, validation-error, and note-edit states; add accessibility semantics/tests.
3. Add securities detail and research-note integration using the watchlist domain model.
4. Independently review direct dependency provenance and the checksum-only verification limitation (`verify-signatures=false`).
5. Consider personal market-data integration only after the offline research workflow is usable; do not block local watchlist development on a provider.
