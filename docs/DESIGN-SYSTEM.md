# 见股 Design System 0.2

## Design intent
Professional, calm, information-dense but not crowded. The interface should feel like a research terminal, not a trading-game dashboard.

## Module ownership
Reusable Compose tokens and components live in `:core:designsystem`. Feature screens consume these components; they must not define competing global colors, shapes or spacing scales. Domain contracts remain in `:core:domain` and must not depend on this UI module.

## Tokens
- Base spacing: 4dp increments, with named 4 / 8 / 12 / 16 / 20 / 24 / 32dp values.
- Phone page gutter: 20dp.
- Shape scale: 6 / 10 / 14 / 18 / 24dp.
- Background: cool near-white; surfaces: white with restrained separation.
- Control boundaries: use the stronger outline token (#6F8492) for outlined interactive controls; reserve outlineVariant (#CBD5DC) for low-emphasis decorative separators. The stronger outline is at least 3:1 against the current light surface/container backgrounds.
- Primary: deep navy; secondary accent: restrained teal.
- Positive / negative: semantic green / red, always paired with signed text or another non-color cue.
- Delayed / stale: amber; missing / invalid: red-neutral warning. Never render missing data as zero or success.

## Shared components
- `JianguTheme`: global Material 3 color and shape scheme.
- `JianguSpacing`: named spacing tokens.
- `DataQualityBadge`: explicit realtime / delayed / stale / missing / invalid state.
- `MarketValueText`: signed market value presentation with explicit direction.
- `SectionHeader`: consistent section title and supporting text.
- `EmptyState`: consistent no-content explanation.

Components must remain data-neutral: they render values and states supplied by feature/domain presentation logic and never fetch or fabricate market data.

## Information hierarchy
1. Page title and current context
2. Market/data state (source, freshness, quality)
3. Primary research task
4. Secondary shortcuts and explanatory detail

## Typography
- Page title: headlineSmall / headlineMedium.
- Section title: titleMedium.
- Numeric quote: titleLarge; use tabular numerals when supported.
- Supporting text: bodySmall / bodyMedium.
- Labels concise and consistent.

## Navigation
Five stable primary destinations: 行情 / 选股 / 策略 / 自选 / 我的.
Individual security analysis is a contextual destination opened from lists/search, not a sixth primary tab.

## Accessibility
- Minimum touch target 48dp.
- Support font scaling.
- Contrast must meet WCAG AA for normal text where practical.
- Never communicate quote quality or movement by color alone.
- Provide content descriptions for icon-only controls and accessible state labels.

## Screen rules
- Market: overview, breadth, sectors, source freshness.
- Screening: saved screens, filters, explainable result counts.
- Strategy: strategy lifecycle, backtest evidence, risk metrics; no order placement.
- Watchlist: groups, change tracking, research notes.
- Mine: data sources, backup/restore, privacy, diagnostics.
