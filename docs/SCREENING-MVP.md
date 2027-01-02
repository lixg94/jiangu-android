# Screening MVP — Rule Model and Acceptance Contract

Status: approved product/engineering baseline for the first screening iteration. This document defines the rule model and execution boundary; it does not claim that a market-data provider or runnable screening engine is already integrated.

## Product goal

Let one person compose, save, inspect and later run understandable A-share screening rules. A result must be reproducible from a named input-data snapshot and must explain which conditions passed, failed or could not be evaluated.

Screening is research support only. It never places orders or presents a match as an investment recommendation.

## V1 scope

### Rule groups
- A screening definition contains one root group.
- A group uses exactly one boolean operator: ALL (AND) or ANY (OR).
- A group contains 1–20 conditions. Nested groups are deferred until real use demonstrates the need.
- A definition has a user-editable name, enabled state, creation/update timestamps and a stable ID.
- Conditions retain their original order for predictable editing and explanation.

### Initial field families
The model may represent these families, but a field is selectable/runnable only when the active data source declares it available and supplies valid data:
1. Security identity/static metadata: exchange, board, symbol and name.
2. Fundamentals: valuation and financial statement ratios, only after source definitions, reporting periods and units are documented.
3. Price/technical: last price, percentage change and moving-average comparisons, only with valid price history.
4. Volume/amount: turnover, volume ratio and amount, only when the provider supplies compatible definitions and timestamps.

Do not add speculative factor names or provider-specific fields to the domain baseline.

## Typed condition contract

Each condition contains:
- stable condition ID;
- field ID from a versioned field catalogue;
- operator valid for that field's value type;
- typed threshold value (integer/decimal/enum/boolean as appropriate);
- explicit unit/scale where relevant;
- optional lookback period only for fields that define one.

Operators are type constrained:
- numeric: EQ, NE, GT, GTE, LT, LTE, BETWEEN;
- enum/string: EQ, NE, IN, NOT_IN;
- boolean: IS_TRUE, IS_FALSE.

BETWEEN requires two bounds with lower <= upper. IN/NOT_IN require a non-empty unique set. Reject NaN/infinity, malformed numbers, unsupported operators, unknown field IDs, unit mismatches and invalid periods at save/validation time.

Money in domain contracts is integer fen. Percentages use a documented fixed-point representation (basis points where the field is a percentage); never use binary floating-point for money. Every catalogue field defines its canonical unit, scale, source requirements, allowed operators and freshness policy.

## Evaluation semantics

- Evaluation is deterministic for the same rule version, catalogue version and immutable input snapshot.
- Each condition yields PASS, FAIL or UNKNOWN, plus a stable reason code and human-readable explanation.
- Missing, stale, invalid, out-of-session or unsupported input yields UNKNOWN, never a fabricated value and never an implicit PASS.
- ALL: FAIL if any child FAIL; PASS only if every child PASS; otherwise UNKNOWN.
- ANY: PASS if any child PASS; FAIL only if every child FAIL; otherwise UNKNOWN.
- A security is a confirmed match only when the root group evaluates PASS.
- UNKNOWN securities are reported separately as unevaluable, with reason counts; they are not silently mixed into matches.
- Results record rule ID/version, catalogue version, data-source ID, snapshot/as-of time, evaluation time and evaluator version.
- Stable sorting and pagination must be explicit. Do not imply a ranking unless a deterministic sort metric is selected.

## Data integrity and explainability

Every result row must allow the user to inspect:
- security identity;
- overall PASS/FAIL/UNKNOWN;
- each condition's observed value, canonical unit and as-of time;
- source and quality/freshness state;
- reason when a condition is UNKNOWN or fails validation.

A provider adapter must normalize source-specific field names, units, reporting periods, adjustment conventions and publication delays before the evaluator sees data. The evaluator must not contain provider-specific parsing or freshness guesses.

## UI flow

1. Screening tab lists saved screening definitions and an explicit empty state.
2. Create/edit definition: name, ALL/ANY selector, add/remove/reorder conditions.
3. Field picker shows only catalogue entries with definitions; unavailable fields are visibly disabled with a concise reason, not presented as runnable.
4. Condition editor adapts operators and input controls to the field's type and unit.
5. Validation is inline and prevents saving invalid conditions.
6. Run action remains unavailable until a supported data snapshot and evaluator are connected.
7. When execution becomes available, show separate matched and unevaluable counts and a condition-by-condition explanation.

Do not use placeholder sample results, hard-coded securities or fake market values to make the screen appear functional.

## Persistence and versioning

- Persist definitions locally first; cloud synchronization of definitions follows the authenticated sync gate.
- Use a versioned, provider-neutral serialized schema. Unknown future schema versions fail closed with a recoverable error.
- Editing a definition creates a new version; previous result snapshots remain attributable to the exact version used.
- No market quotes or provider credentials are copied into the user's screening-definition record.
- Deleting a definition must not silently delete independently saved research notes or watchlist entries.

## Explicitly deferred

- Nested groups and arbitrary formula/DSL editing.
- User-authored scripts, expression evaluation and dynamic code.
- Backtesting, portfolio simulation, optimization and auto-trading.
- AI-generated conditions that bypass typed validation.
- Cross-sectional percentile/rank factors until universe coverage and data completeness can be measured.
- Execution against fabricated, stale or partially undocumented data.

## Acceptance gates

### Domain
- Typed validation rejects incompatible operators, malformed thresholds, invalid ranges, unknown fields and unsupported schema versions.
- ALL/ANY truth tables cover PASS, FAIL and UNKNOWN combinations.
- Same input snapshot + same rule/catalogue/evaluator versions produces byte-for-byte equivalent normalized outcomes.
- Unit, scale, source and as-of metadata are preserved in explanations.
- No provider SDK, Android, Compose, database or network dependency enters :core:domain.

### UI
- Create, edit, reorder, remove and validate conditions without losing unsaved edits.
- Empty, loading, invalid and unavailable-field states are explicit.
- Run is disabled while there is no real supported data source/snapshot.
- No fake match list or fabricated quote is displayed.

### Data/source gate before enabling Run
- Select a lawful, authorized A-share data provider and verify its current terms, permissions, coverage, quotas and personal-use scope.
- Document field definitions, units, adjustment basis, publication/reporting timestamps, freshness and missing-data semantics.
- Add adapter contract tests and representative sanitized fixtures.
- Verify universe coverage and missingness; disclose limitations in results.
- Only then enable evaluation for the fields whose contracts are complete.

## First implementation sequence

1. Add pure Kotlin screening model and field/operator validation in :core:domain.
2. Add deterministic evaluator with three-valued logic and exhaustive unit tests.
3. Add local persistence only after the model and serialization format are stable.
4. Build the rule-editor UI against real domain objects; keep Run disabled until provider data passes the source gate.
5. Add provider adapter and enable only verified fields after source approval.
