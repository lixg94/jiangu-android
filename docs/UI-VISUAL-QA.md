# UI Visual QA — baseline audit

## Scope

This review is based on the current `main` branch source and the phone-sized Compose previews proposed in PR #3. It is a source-level audit, not a rendered screenshot review. No visual pass is claimed until the previews or app are actually rendered and inspected.

## Findings

### P0 — visual review cannot be considered complete yet

- The six screens are still starter placeholders. There is no implemented end-to-end research flow from a market/list item into `SecurityDetailRoute`.
- The Market screen correctly refuses to invent market values, but currently presents only a missing-data card and three disabled research-entry rows. It does not yet provide useful source onboarding or explain what a user can do next.
- Screening presents a disabled search field, static filter rows and a disabled run button. The disabled state is not explained as a staged capability or linked to setup guidance.
- Strategy is a descriptive placeholder; it does not yet distinguish draft, validation, out-of-sample evidence or risk status.
- Watchlist has a generic empty state without a primary action to add a security.
- Settings rows are static list items. They visually resemble navigation choices but have no navigation/action behavior; this must be made explicit or implemented before visual acceptance.
- Security detail is reachable only by a typed route; no current screen launches it.

### P1 — shared visual system needs a rendered pass

- The current page frame uses the same title/subtitle/spacing pattern for every screen. Page-specific information hierarchy is not yet established.
- `SectionHeader` and `EmptyState` are intentionally minimal. Validate their visual rhythm in context rather than adding decorative complexity.
- Confirm the 5-tab navigation remains legible on narrow devices and with larger font scale.
- Confirm the data-quality badge's text and color are distinguishable in light theme and accessible semantics.
- Review touch targets, contrast, truncation, scroll behavior, system bars, and edge-to-edge behavior on an actual device.

## Visual acceptance checklist

- [ ] Render all six previews at the committed phone size and inspect every screen.
- [ ] Capture screenshots from a real Android device or a functioning emulator; retain evidence with the review.
- [ ] Repeat at 1.3× and 2.0× font scale; no clipped titles, controls or bottom navigation labels.
- [ ] Check narrow phone width and landscape behavior.
- [ ] Check TalkBack labels/selected state for all five navigation items and data-quality indicators.
- [ ] Verify all visible interactive affordances perform an action; otherwise render them as clearly disabled/non-interactive.
- [ ] Verify no missing, stale or unavailable market data is rendered as zero, a positive value, or a fresh quote.
- [ ] Review screenshots against the information hierarchy in `DESIGN-SYSTEM.md` and the research workflow in `PRODUCT-BASELINE.md`.

## Recommended implementation sequence

1. Finish preview rendering and screenshot review before adjusting colors, shapes or spacing by intuition.
2. Define page-specific hierarchy for Market and Screening, keeping empty/unavailable states honest and actionable.
3. Add a genuine security-entry path from a list/search result into the contextual detail route.
4. Make static Settings rows clearly non-interactive until their destinations exist.
5. Add accessibility and device-level navigation checks before declaring the shell accepted.

## Decision

The current UI is a structural scaffold, not a visually accepted product interface. Keep UI work in Draft PRs until rendered evidence and behavior checks support acceptance.
