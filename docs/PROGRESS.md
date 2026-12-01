# Progress

STATUS: IN_PROGRESS
<!-- The autonomous runner reads the line above. Valid values: NOT_STARTED, IN_PROGRESS, BLOCKED, DONE.
     Set DONE only when M0–M7 are all complete and `scripts/check.sh --full` passes. -->

## Milestones
| Milestone | State | Notes |
|---|---|---|
| M0 Bootstrap | done | 2026-12-01; `check.sh --full` green |
| M1 Core logic | in progress | |
| M2 Server foundation | todo | |
| M3 Server domain | todo | |
| M4 Android foundation + design system | todo | |
| M5 Android core flows | todo | tag `demo-ready` when done |
| M6 Polish | todo | |
| M7 Demo hardening and delivery | todo | tag `v1.0` when done |

## Environment facts (filled by M0)
- OS: Linux 6.8 (Ubuntu), 14 GB RAM. git 2.43, python3 3.12.3.
- System Java 21 (JAVA_HOME unset); Gradle provisions JDK 17 toolchain + daemon JVM 17 through foojay.
- Android SDK: `/home/itier/Android/Sdk` (in untracked `local.properties`), platforms 34–37.2, licenses accepted.
- Claude Code 2.1.333. Branch `claude/v1`, remote `origin` on GitHub (push not enabled).
- Gradle 9.7.1, AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21 — full list in DECISIONS D-011.
- Bash in this runner: plain commands work; shell loops/heredoc scripts may be denied by the permission mode → use Read/Edit/Write tools.

## Next actions
1. M1: `Money`/`distribute`, `SplitCalculator` (4 modes, typed errors), `RateConverter`, `BalanceCalculator`, `SettlementPlanner`.
2. M1: vector test loading `vectors.json` from the test resources (already wired via `srcDir` in `core/build.gradle.kts`).
3. M1: property tests, DTOs, Kover ≥ 95 %.

## Blockers
- (none)

## Session log (append only, newest last)
<!-- Format: YYYY-MM-DD HH:MM — what was done — what is next -->
