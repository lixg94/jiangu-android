# Quote Data Contract

## Domain invariants

- Monetary values are integer fen; floating-point money is prohibited.
- Every non-missing quote must carry a nonblank source ID and an observation timestamp.
- A non-missing last price and previous close must be positive.
- Volume and amount must never be negative.
- Percentage/basis-point change requires a positive previous close.
- A quote marked MISSING cannot carry a last price.
- INVALID quality is never treated as usable market data.
- An older observation must not overwrite a newer observation for the same security/source stream.

## Validation boundary

`QuoteIntegrityChecker` performs deterministic, provider-neutral structural checks. It does not infer realtime/delayed status or decide freshness thresholds. Those rules belong to each source adapter because providers have different publication delays and trading-session semantics.

The adapter must:
1. Parse provider payloads without silently coercing malformed values.
2. attach source ID and provider observation time (not client fetch time).
3. apply provider-specific freshness and session rules.
4. reject out-of-order updates before persistence or publication.
5. retain quality and rejection reasons for diagnostics.

## Required fixture coverage

- valid delayed quote
- missing source / timestamp
- zero or negative prices
- negative volume / amount
- change without previous close
- stale observation
- out-of-order observation
- missing quote carrying a price
- malformed provider payload

Stale-window tests belong with source adapters, not the provider-neutral domain checker.
