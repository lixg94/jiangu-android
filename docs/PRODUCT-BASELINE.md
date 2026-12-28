# Jiangu Product Baseline 0.2

## Product promise
A local-first, cloud-synchronized personal A-share research workbench for data-trustworthy screening, stock analysis, strategy validation, watchlist tracking and research notes. It is not an auto-trading app.

## Primary navigation
1. 行情
2. 选股
3. 策略
4. 自选
5. 我的

Individual security analysis is a contextual second-level destination, not a sixth tab.

## Research loop
行情 → 选股 → 个股透视 → 策略验证 → 自选跟踪 → 研究记录

## Local-first and cloud sync
- The app remains fully usable offline and without signing in.
- Supabase provides account sign-in and cloud storage for the user's own research data.
- Authenticated devices synchronize watchlists, notes, strategy definitions and user preferences.
- Local changes are durable immediately and synchronize asynchronously.
- Sync must detect conflicts and must never silently discard user-authored content.
- Private data is protected by database Row Level Security; privileged server credentials never ship in the app.

## Non-negotiable data principles
- Every quote has source, as-of time and quality.
- Units are explicit; monetary values use integer fen in domain contracts.
- Missing/stale/invalid data must never be silently represented as fresh.
- Backtests must account for survivorship bias, corporate actions, fees, slippage and out-of-sample validation.
- AI can explain and assist; deterministic code owns prices, indicators, screening and backtest calculations.

## Initial exclusions
- No order placement or brokerage integration.
- No fabricated market data.
- No synchronization of third-party market quotes, provider credentials, or device-only diagnostics as personal records.