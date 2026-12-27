# Architecture Baseline

Initial delivery is a modular monolith organized by dependency direction. The starter keeps a single Android module temporarily to make the first runnable shell small; feature/domain/data packages are separated now, and Gradle module extraction is the next architecture task.

Dependency direction:
- ui → domain
- data → domain
- domain → no Android framework / no data-source SDK
- app composition root wires implementations

Planned modules after the shell build is green:
- :app
- :core:domain
- :core:database
- :core:network
- :core:designsystem
- :feature:market
- :feature:screening
- :feature:security
- :feature:strategy
- :feature:watchlist
- :feature:settings
- :feature:research-assistant

Persistence is not enabled yet. Before its introduction: schema versioning, migration tests, integrity checks, export/restore and corruption recovery must ship together.
