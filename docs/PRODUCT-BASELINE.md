# Jiangu Product Baseline 0.1

## Product promise
A local-first A-share research workbench for data-trustworthy screening, stock analysis, strategy validation, watchlist tracking and research notes. It is not an auto-trading app.

## Primary navigation
1. 行情
2. 选股
3. 策略
4. 自选
5. 我的

Individual security analysis is a contextual second-level destination, not a sixth tab.

## Research loop
行情 → 选股 → 个股透视 → 策略验证 → 自选跟踪 → 研究记录

## Non-negotiable data principles
- Every quote has source, as-of time and quality.
- Units are explicit; monetary values use integer fen in domain contracts.
- Missing/stale/invalid data must never be silently represented as fresh.
- Backtests must account for survivorship bias, corporate actions, fees, slippage and out-of-sample validation.
- AI can explain and assist; deterministic code owns prices, indicators, screening and backtest calculations.

## Initial exclusions
- No order placement or brokerage integration.
- No auto-sync or cloud account requirement.
- No fabricated market data.
