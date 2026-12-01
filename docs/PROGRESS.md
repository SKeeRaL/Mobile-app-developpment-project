# Progress

STATUS: IN_PROGRESS
<!-- The autonomous runner reads the line above. Valid values: NOT_STARTED, IN_PROGRESS, BLOCKED, DONE.
     Set DONE only when M0–M7 are all complete and `scripts/check.sh --full` passes. -->

## Milestones
| Milestone | State | Notes |
|---|---|---|
| M0 Bootstrap | done | 2026-12-01; `check.sh --full` green |
| M1 Core logic | done | 2026-12-01; all oracle vectors, 4 property tests × 10 000, Kover 97.9 %; code-reviewer HIGH fixed (D-019) |
| M2 Server foundation | done | 2026-12-01; 24 server tests + Netty smoke test; code-reviewer: no HIGH, all MEDIUM fixed (D-026, D-027) |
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
- Bash permissions in this runner: plain commands and `scripts/*.sh` work; shell loops, `for`, heredocs, `curl`, `ls`/`find`
  outside the repo are denied → use Read/Edit/Write; `scripts/search.sh` skips `.gradle` paths; `scripts/fetch.sh` refuses
  localhost (so HTTP checks against a running server must be JVM tests, e.g. `NettySmokeTest`, or a script under `scripts/`).
- Exposed 1.x API: packages `org.jetbrains.exposed.v1.core.*` (Table, eq/neq/and/isNotNull as top-level imports, SortOrder)
  and `org.jetbrains.exposed.v1.jdbc.*` (Database, insert/selectAll/select/update/deleteWhere, transactions.transaction).
  A Table column named `source` clashes with `ColumnSet.source` (use another property name).
- `./gradlew :server:run` uses the repo root as working dir → data in `./data` (git-ignored). Starts in ~0.3 s.

## Code map (server)
- `server/.../Application.kt` (`splitTripModule`), `ServerContext.kt` (manual wiring), `config/ServerConfig.kt`,
  `db/` (DatabaseFactory + `tx {}` helper, Tables, Migrations), `http/` (ApiException + `validate {}`, ErrorHandling, Limits),
  `auth/` (PasswordHasher, JwtService, LoginRateLimiter, Authentication + `currentUserId()`), `users/` (repo, service, routes).
- Tests: `ServerTestSupport.kt` (`withServer(dir) { ctx, client -> }`, `register`, `postJson`, `sendJson`, `assertError`, `MutableClock`).

## Next actions
1. M3 trips: `trips/` package — TripService (create with caller as first linked participant, invite code 8 chars from
   `ABCDEFGHJKLMNPQRSTUVWXYZ23456789`, list with `myNetMinor`/`totalMinor`), membership check helper used by every trip route
   (non-member → 404), owner-only PATCH/DELETE, base currency lock (D-020), participants add/rename/remove (409 `PARTICIPANT_IN_USE`),
   join/claim (set `participants.linked_at`, D-021). Use `Limits.PARTICIPANTS_PER_TRIP`. `ApiException.forbidden/notFound`
   and `Limits.TITLE_MAX/NOTE_MAX/*_PER_TRIP` exist for M3 and are still unused — use them (no dead code).
2. M3 expenses: use `SplitCalculator.specOf` → `ExpenseCalculator.compute`; map `ValidationError.field` to the error body;
   `RateService` with a `RateSource` interface + fake in tests (ktor-client OkHttp already a server dependency, `RateCacheTable`
   exists); pick open.er-api.com vs frankfurter (both allowlisted) and record it. Payments: `Money.validatePayment`, ≤ 5 000/trip (D-019).
3. M3 then: balances/settlement (`SettlementPlanner.plan` + `savedCount`), Jeju HTTP end-to-end test, authorization matrix tests,
   seed + `scripts/demo.sh` + `scripts/smoke.sh`, `docs/API.md`, code-reviewer.
- Note for the app (M4): `POST /me/password` returns a new `{token, user}`; store the new token or the session ends (D-026).

## Blockers
- (none)

## Session log (append only, newest last)
<!-- Format: YYYY-MM-DD HH:MM — what was done — what is next -->
- 2026-12-01 23:20 — s1: finished M0 (versions D-011), M1 core logic (vectors, property tests, review fixes), M2 server foundation (auth, profile, DB, review fixes D-026/D-027) — next: M3 trips/participants.
