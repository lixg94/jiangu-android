# Immediate Engineering Queue

## P0 — make the shell reproducible
- Generate and commit Gradle wrapper scripts/JAR using the selected Gradle distribution.
- Run clean debug and release builds on CI; record toolchain and dependency resolution.
- Resolve any AGP 9 built-in Kotlin / Compose compiler integration issues.
- Add detekt or equivalent Kotlin static analysis and Android lint as blocking checks.
- Add dependency locking and dependency verification.

## P1 — establish module boundaries
- Extract domain and design system modules.
- Introduce app navigation with saved state and deep-link-ready route model.
- Add architecture tests preventing UI-to-data-source coupling.

## P2 — data foundation
- Security master schema and import/update pipeline.
- Quote source interface, adapters and deterministic quality scoring.
- Room database only after schema/version/backup/integrity design is approved.
- Fixture-based tests for stale, missing, delayed, out-of-order and malformed quotes.

## P3 — product verticals
- Market overview and sector breadth.
- Screening rule builder with explanation.
- Security overview and chart contracts.
- Strategy DSL and deterministic backtest engine.
- Watchlist groups, notes and research timeline.
