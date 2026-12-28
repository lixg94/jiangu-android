# Watchlist MVP — Personal Research List

**Status: implementation specification**
**Product mode: single-user, local-first personal A-share research workspace.**

## Product decision

The first usable vertical is a durable personal securities watchlist. It is not a trading list and must not place orders.
The feature must work without a market-data provider. A user can maintain securities and research context even while quote data is unavailable.

## MVP user outcomes

1. Add a security by exchange-qualified code and display name.
2. View the user's securities in a stable, predictable list.
3. Open a security detail page from a watchlist row.
4. Remove a security with an undo opportunity.
5. Add and edit a short research note per security.
6. Retain the list and notes after app restart and process death.
7. Clearly distinguish locally entered/static security identity from unavailable market quotes.

## Scope

### Included
- A-share security identity: normalized code, exchange, display name.
- Watchlist membership and deterministic ordering.
- Optional user note and created/updated timestamps.
- Add, edit note, remove, and restore after accidental removal.
- Empty, loading, normal, and storage-error states.
- Local persistence, schema version, corruption handling, and user-controlled export/import.
- Accessibility semantics for actions and list rows.

### Excluded from MVP
- Live or delayed market quotes.
- Automatic security-master downloads.
- Brokerage accounts, order placement, or trading.
- Cloud accounts, login, synchronization, collaboration, or multi-user support.
- AI-generated buy/sell decisions.
- Complex groups, tags, alerts, screening rules, and charting.

## Data model

Use platform-independent Kotlin domain types.
- SecurityId: canonical exchange-qualified identifier, never code-only.
- Security: SecurityId, display name, exchange, and optional market segment.
- WatchlistEntry: stable entry ID, Security, note, created-at, updated-at, and sort position.
- WatchlistSnapshot: schema version and ordered entries.

Normalize identifiers at the boundary. Reject blank names, malformed codes, unsupported exchanges, and duplicate SecurityId values. Do not silently merge two different exchange-qualified securities.
The first version supports Shanghai, Shenzhen, and Beijing A-share identifiers. Do not infer exchange from an ambiguous code when the user has not supplied enough information; ask for the exchange or provide an explicit selection.

## Persistence decision

Use a small versioned JSON document in app-private storage for the first local-only implementation. The project already includes Kotlin serialization. Do not introduce Room or a network stack for this feature.

Requirements:
- Store only in app-private internal storage.
- Include an explicit schema version.
- Serialize a complete snapshot and write to a temporary file.
- Flush and atomically replace the prior snapshot where the platform filesystem supports it.
- Keep the last known-good snapshot until the replacement is complete.
- On read, validate schema version, identifiers, duplicate IDs, and required fields.
- Never silently overwrite corrupt data with an empty list.
- If parsing or validation fails, preserve the damaged file, surface a recoverable storage error, and offer export/restore or reset with explicit user confirmation.
- Unknown future schema versions must not be rewritten by an older app version.
- Provide a user-initiated JSON export and validated import. Import must preview counts and conflicts before replacing current data.
- Do not log notes or exported contents.

This is intentionally a single-file local store, not a general database abstraction. If the feature later needs large datasets, relational queries, or concurrent writes, revisit Room with formal migrations and backup/restore design.

## Architecture

- core/domain: identifiers, entities, validation rules, repository contract, and pure unit tests.
- app: repository implementation, file serialization, lifecycle/state holder, and Compose UI.
- core/designsystem: reusable list row, empty state, inline validation, destructive confirmation, and feedback components.
- UI must not read or write files directly.
- All writes must be serialized through one repository/store owner to avoid lost updates.
- UI state must be derived from repository state; do not treat Compose memory as durable storage.

## Interaction behavior

- Add flow requires exchange, code, and display name in MVP; no fake search results.
- Duplicate addition focuses or navigates to the existing entry and explains that it is already in the list.
- Remove flow offers Undo. If undo cannot be implemented reliably, require confirmation before deletion.
- Note editing has explicit save/cancel behavior and does not discard edits on navigation without warning.
- Empty state offers a direct add action.
- Every actionable icon has a meaningful content description and adequate touch target.
- TalkBack labels must include security name and exchange-qualified code.

## Tests and acceptance

### Domain unit tests
- Valid Shanghai, Shenzhen, and Beijing identifiers normalize consistently.
- Invalid or ambiguous identifiers are rejected.
- Duplicate SecurityId is rejected.
- Notes and timestamps survive serialization round-trip.
- Ordering is deterministic.
- Invalid snapshot versions and malformed entries are rejected.

### Storage tests
- First launch returns a valid empty snapshot.
- Write/read round-trip preserves all fields and ordering.
- Interrupted write leaves the previous valid snapshot readable.
- Corrupt JSON does not silently become an empty list.
- Unknown future schema version is preserved and reported.
- Import rejects invalid data and duplicate identities without partially replacing the current snapshot.

### Compose / instrumentation tests
- Empty state and add action are visible.
- Valid add creates a row.
- Duplicate add is prevented.
- Note edit survives navigation and Activity recreation.
- Remove and Undo behave correctly.
- Row opens the correct security detail route.
- TalkBack semantics expose useful labels and action descriptions.

### Definition of done
- The watchlist is usable with no network connection.
- All list changes survive app restart.
- No fabricated quote or price appears.
- CI runs domain, storage, lint, build, and emulator UI tests.
- Screenshots cover empty, populated, validation-error, and note-edit states.
- The feature is not considered complete based only on compilation or navigation tests.