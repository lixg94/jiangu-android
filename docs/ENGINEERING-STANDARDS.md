# Engineering Standards

## Required before merge
- Debug build and release compile.
- Unit tests for domain rules.
- Android Lint with no new errors.
- No secrets, signing material, local.properties, user data or API credentials in Git.
- New dependencies require purpose, license, maintenance and size review.
- UI must not call network/database SDKs directly.
- Market data fields require source, as-of timestamp and quality state.

## Data correctness
- Money: integer fen in domain contracts; convert only at presentation boundaries.
- Price/volume/amount units must be explicit.
- Missing is not zero; stale is not current.
- Every adapter must preserve source identity and event time.
- Out-of-order updates must not overwrite newer valid observations without an explicit policy.
- Test malformed, delayed, stale, missing and out-of-order fixtures.

## Strategy correctness
- Deterministic calculation independent of AI.
- Account for corporate actions, fees, slippage, survivorship bias and out-of-sample validation.
- Never imply historical results guarantee future returns.

## Architecture
- Compose UI -> ViewModel/use case -> repository interface -> data implementation.
- Domain has no Android or vendor SDK dependency.
- Data source adapters are replaceable and contract-tested.
- Persistence is blocked until schema versioning, migration, integrity, backup and restore are designed together.

## Delivery evidence
Every completed task reports commit SHA, changed files, commands run, test results, known limitations and screenshots for visual changes.
