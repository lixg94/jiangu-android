# Immediate Engineering Queue

## P0 — reproducible build and dependency baseline

- [x] Commit Gradle Wrapper scripts, JAR and properties.
- [x] Pin the Gradle distribution SHA-256 and validate the Wrapper in CI.
- [x] Run domain unit tests, Android lint and Debug assembly on CI.
- [ ] Complete independent review and merge dependency locking / strict verification PR #2.
- [x] Validate Debug and Release assembly on the PR #2 implementation head; latest docs-only head also has a successful CI run.
- [ ] Review the full dependency graph and checksum baseline; checksum verification is not publisher signature verification.

## P1 — shared foundations and UI acceptance

- [x] Extract `:core:domain` as a pure Kotlin/JVM module.
- [x] Extract `:core:designsystem` with theme, spacing tokens and shared components.
- [x] Add typed Navigation Compose routes for five primary tabs and contextual security detail.
- [x] Preserve tab back stacks with save/restore state and single-top navigation.
- [x] Add phone-sized Compose previews for the six current screens in Draft PR #3; CI passed on its current head.
- [ ] Render and inspect all previews; preview source compiling is not visual acceptance.
- [ ] Capture and review real-device screenshots, including large font scale, narrow width and landscape.
- [ ] Complete accessibility checks for contrast, touch targets, semantics and navigation state.
- [ ] Add a user-visible path from a market/list/search result into security detail.
- [ ] Clarify or implement all apparent interactive affordances; static Settings rows must not imply working navigation.
- [ ] Add device-level tests for Android Back, tab back-stack restoration and process recreation; current instrumentation tests are not device-executed.
- [ ] Add architecture checks for UI-to-data-source coupling and broader dependency boundaries.

## P2 — data foundation

- [x] Define quote integrity contract and deterministic structural checks.
- [x] Evaluate candidate market-data providers and document access/usage constraints in [DATA-SOURCE-EVALUATION.md](DATA-SOURCE-EVALUATION.md).
- [ ] Confirm the user's authorized provider account, exact endpoint permissions, usage scope and current terms before selecting a production source.
- [ ] Define the security master schema and import/update pipeline.
- [ ] Define a provider-neutral quote source contract only after source rights and field semantics are verified.
- [ ] Build a provider adapter only after authorization, availability, data-contract, quality and security gates pass.
- [ ] Add fixture-based tests for stale, missing, delayed, out-of-order and malformed quotes.
- [ ] Introduce Room only after schema/versioning, migrations, integrity, backup/restore and corruption-recovery design is approved.

## P3 — product verticals

- [ ] Market overview with explicit source, freshness and quality state; no fabricated quotes.
- [ ] Screening rule builder with explainable results.
- [ ] Security overview and chart contracts.
- [ ] Strategy DSL and deterministic backtest engine.
- [ ] Watchlist groups, notes and research timeline.

## Current execution order

1. Complete PR #3 preview rendering and source-level visual QA; do not claim visual acceptance without screenshot evidence.
2. Finish device navigation and accessibility validation; keep PR #1 Draft until device evidence exists.
3. Independently review the dependency baseline and architecture guard before PR #2 can be approved.
4. Confirm provider authorization and endpoint permissions; do not assume free real-time access.
5. Begin the first market-data vertical only after the source, rights, quality and security gates pass.

See [UI-VISUAL-QA.md](UI-VISUAL-QA.md) for the current screen audit and acceptance checklist.
