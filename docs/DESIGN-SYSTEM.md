# 见股 Design System 0.1

## Design intent
Professional, calm, information-dense but not crowded. The interface should feel like a research terminal, not a trading-game dashboard.

## Information hierarchy
1. Page title and current context
2. Market/data state (source, freshness, quality)
3. Primary research task
4. Secondary shortcuts and explanatory detail

## Color semantics
- Background: cool near-white, low visual noise.
- Surface: white cards with subtle separation.
- Primary: deep ink/navy for structure and high-confidence actions.
- Accent: restrained teal for selected navigation and neutral positive emphasis.
- Positive/negative market movement must use explicit semantic colors and never rely on color alone; always pair with signed values/icons.
- Missing/stale/invalid data uses neutral/warning states, never green success styling.

## Layout
- 8dp base spacing scale.
- 20dp horizontal page gutter on phones.
- Cards use 16dp radius; input controls use 12dp radius.
- Avoid nested cards and excessive dividers.
- One dominant action per screen.

## Typography
- Page title: headlineSmall / headlineMedium.
- Section title: titleMedium.
- Numeric quote: titleLarge with tabular numerals when available.
- Supporting text: bodySmall / bodyMedium.
- Labels should be concise and consistent.

## Navigation
Five stable primary destinations: 行情 / 选股 / 策略 / 自选 / 我的.
Individual security analysis is a contextual destination opened from lists/search, not a sixth primary tab.

## Accessibility
- Minimum touch target 48dp.
- Support font scaling.
- Contrast must meet WCAG AA for normal text where practical.
- Never communicate quote quality or movement by color alone.
- Provide content descriptions for icon-only controls.

## Screen rules
- Market: overview, breadth, sectors, source freshness.
- Screening: saved screens, filters, explainable result counts.
- Strategy: strategy lifecycle, backtest evidence, risk metrics; no order placement.
- Watchlist: groups, change tracking, research notes.
- Mine: data sources, backup/restore, privacy, diagnostics.
