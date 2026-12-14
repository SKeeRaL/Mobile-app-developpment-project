# Progress

STATUS: DONE
<!-- The autonomous runner reads the line above. Valid values: NOT_STARTED, IN_PROGRESS, BLOCKED, DONE.
     Set DONE only when M0–M7 are all complete and `scripts/check.sh --full` passes. -->

## Milestones
| Milestone | State | Notes |
|---|---|---|
| M0 Bootstrap | done | 2026-12-01; `check.sh --full` green |
| M1 Core logic | done | 2026-12-01; all oracle vectors, 4 property tests × 10 000, Kover 97.9 %; code-reviewer HIGH fixed (D-019) |
| M2 Server foundation | done | 2026-12-01; 24 server tests + Netty smoke test; code-reviewer: no HIGH, all MEDIUM fixed (D-026, D-027) |
| M3 Server domain | done | 2026-12-02; 65 server tests, `scripts/smoke.sh` green (in `check.sh --full`); code-reviewer: no HIGH, all MEDIUM + most LOW fixed (D-032) |
| M4 Android foundation + design system | done | 2026-12-02; `check.sh --full` green; code-reviewer HIGH/MEDIUM fixed, two ui-reviewer passes, no S1/S2 left (D-042) |
| M5 Android core flows | done | 2026-12-02; `check.sh --full` green; `JejuDemoPathTest` (QA.md 2–12 against the real server); ui-reviewer ×2 no S1/S2 left (D-047), code-reviewer no HIGH/MEDIUM (D-045, D-048); tag `demo-ready` |
| M6 Polish | done | 2026-12-02: ko/fr (D-050/051), icon + splash, accessibility (D-052), motion + reduced motion (D-053), states (D-054/055), performance + demo build type (D-056), code-review fixes (D-057), final full-matrix ui-review S1 0 / S2 fixed (D-058); `check.sh --full` green |
| UI merge (after v1.0) | done | 2026-12-12: 리쥔이's UI merged with its history and connected to the server (D-062); `check.sh --full` green |
| Features after the merge | done | 2026-12-15: expense details, Stats tab, payment history with undo, share plan, manual rate, CSV export, optimistic locking, search, idempotent creates, notes, duplicate, overview (D-069 to D-075) |
| M7 Demo hardening and delivery | done | 2026-12-02: seed, `scripts/build-apk.sh` → `dist/SplitTrip-v1.apk`, README (D-049); ARCHITECTURE, DEMO_SCRIPT, TEAM_BRIEFING, SELF_EVALUATION + `HandComputedTest` (D-059); code-reviewer on the docs, all fixed (D-060); `check.sh --full` green; tag `v1.0`; CI not done (optional); final review done (D-061: edit/delete trip added, review fixes), `v1.0` moved to it |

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
- Robolectric renders with SDK 35 (SDK 36 needs Java 21; D-035). An **infinite animation** (indeterminate progress) in a
  screenshot makes every capture wait for its idle timeout (~2.5 min each): never put `LoadingLine`/spinners in screenshot states.
- `sed` is denied in this runner: use Edit (with `replace_all`) for renames.
- Compose lint rules are errors: read locale with `currentLocale()` (`LocalLocale`), strings in effects via `LocalResources.current`.
- SDK tools (`aapt2` …) cannot be run in this runner: read merged manifests under `app/build/intermediates/` instead.
- A reviewer subagent running Gradle at the same time as you makes `:app:testDebugUnitTest` fail with `EOFException` /
  `NoSuchFileException …in-progress-results-generic.bin`: not a test failure, re-run once the other build is done.
- French digit grouping is U+202F (narrow no-break space) in both the JVM and Android: write it as ` ` in test strings.

## Code map (server)
- `server/.../Application.kt` (`splitTripModule`, seeds when `SEED=true`), `ServerContext.kt` (manual wiring; takes an
  `ExchangeRateSource` so tests inject a fake), `config/ServerConfig.kt`,
  `db/` (DatabaseFactory + `tx {}` helper, `Timestamps`, `newId`/`isId`, Tables, Migrations), `http/` (ApiException + `validate {}`,
  ErrorHandling, Limits incl. `parseDate`/`isNote`, CoreErrors = core `ValidationError` → 400 with field),
  `auth/` (PasswordHasher, JwtService, RateLimiter, Authentication + `currentUserId()`), `users/` (repo, service, routes).
- M3: `trips/` (TripRepository, TripService, `Membership` + `requireMembership(tripId, userId)` used by every trip route,
  TripRoutes + `tripId()`/`pathParam()`), `expenses/` (repository stores `ExpenseDto`, service uses `ExpenseCalculator`),
  `payments/`, `ledger/` (LedgerRepository loads snapshots → `Ledger.nets()/naiveCount()/totalMinor()`, LedgerService for
  balances/settlement/summary), `rates/` (`ExchangeRateSource`, `OpenErApiSource`, `FallbackRates`, `RateService` with
  `quote()`/`rates()`/`crossRate()`, `normalizedRate()`), `seed/DemoSeed.kt`.
- Tests: `ServerTestSupport.kt` (`withServer(dir, clock, rates) { ctx, client -> }`, `register`, `postJson`, `sendJson`, `getWith`,
  `deleteWith`, `ok<T>()`, `assertError`, `MutableClock`, `FakeRateSource`, `TEST_RATES` 1 USD = 1500 KRW), `TripFixtures.kt`
  (`sharedTrip()` = owner + 2 claimed members, `equalExpense`, `addExpense`, `addPayment`).
- Gotcha: a JUnit test written `= runBlocking { … }` whose last expression is not Unit is silently **not run**; use `runBlocking<Unit>`.
- `scripts/smoke.sh` (in `check.sh --full`) builds `installDist`, starts the server on a temp dir with the seed, uses curl + python3.

## Code map (app)
Since D-062 (2026-12-12) the screens are 리쥔이's:
- `ui/screens/` (AuthScreen, TripsScreen, TripDetailScreen with Expenses / People / Settle up, ExpenseEditScreen,
  ProfileScreen), `ui/AppViewModel.kt` (state + back stack of `Screen`, `task {}` for spinner/errors, session restore),
  `ui/components/Components.kt`, `ui/theme/Theme.kt` (his colours) + `Type.kt` (Archivo), `model/Models.kt`.
- `data/SplitTripRepository.kt` (interface) → `ApiRepository.kt` (server; DTO conversion, read-back after writes,
  `SessionExpiredException`) and `FakeRepository.kt` (memory; screenshots). `data/SplitMath.kt` = preview via `:core`.
- Unchanged data layer: `ApiClient`, `HttpSplitTripApi`, `SessionStore` + `KeystoreSessionCipher`, `AuthRepository`,
  `ProfileRepository`, `TripRepository`; `AppContainer` exposes `splitTripRepository`; home currency in
  `SharedPrefsHomeCurrency`.
- Tests: `ApiRepositoryServerTest` (real server in-process), `SplitMathTest`, `ScreensScreenshotTest` (record with
  `./gradlew :app:recordRoborazziDebug`), `ApiClientTest`, `SessionStoreTest`.

## Next actions
M0–M7, the final review and the UI merge (D-062) are done, `STATUS: DONE`. Left, for the team:
1. Merge the pull requests on GitHub (`feature/splittrip-v1`, then `feature/ui-integration`); push the tags `v1.0` and
   `demo-ready` (they point at the pre-merge v1).
2. On an emulator or phone: rebuild the APK (`scripts/build-apk.sh`), run `docs/QA.md` end to end with
   `scripts/demo.sh --reset`, check login persistence after a restart (`KeystoreSessionCipher`); rehearse
   `docs/DEMO_SCRIPT.md` with a stopwatch.
3. Accepted gaps of the merged UI: `docs/SELF_EVALUATION.md` §6.5.

## Blockers
- (none)

## Session log (append only, newest last)
<!-- Format: YYYY-MM-DD HH:MM — what was done — what is next -->
- 2026-12-01 23:20 — s1: finished M0 (versions D-011), M1 core logic (vectors, property tests, review fixes), M2 server foundation (auth, profile, DB, review fixes D-026/D-027) — next: M3 trips/participants.
- 2026-12-02 — s2: finished M3 (trips/participants/join, expenses, payments, balances/settlement/summary, RateService on open.er-api, seed, demo.sh, smoke.sh, API.md, review fixes D-028…D-032) — next: M4 theme + fonts, data layer, auth screens.
- 2026-12-02 — s3: M4 built (theme + Archivo, DESIGN §2 components, Ktor client + encrypted session, nav, Welcome/Login/Register/Trips/New trip/Profile, 45+ app tests, Roborazzi matrix); join-preview server route (D-041); review fixes incl. the `.gitignore` that hid `app/.../data` (D-042); two ui-reviewer passes, M4 done with `check.sh --full` green — next: M5 trip screen (see Next actions).
- 2026-12-02 05:00 — s4: recovered an interrupted session (M5 screens committed, QA.md untracked); committed QA.md; added `JejuDemoPathTest` (D-046); ui-reviewer pass + verification (S1 tabs, S2s fixed, D-047), code-reviewer (no HIGH/MEDIUM, LOWs D-048); M5 done, tag `demo-ready` — next: minimal M7 (APK script, README), then M6.
- 2026-12-02 04:40 — s5: minimal M7 (build-apk.sh, README with screenshots/Mermaid/credits, seed verified; D-049); M6 ko/fr translations (D-050) + ui-review fixes (edge-to-edge tabs, Korean word breaks/tracking, measured subtitles, locale decimal mark, one date format; D-051), chips wrap and share one height, launcher icon + monochrome + splash; `check.sh --full` green — next: M6 accessibility (spoken money), motion/reduced motion, remaining S3.
- 2026-12-02 06:30 — s6: M6 accessibility (spoken money en/ko/fr, merged rows, expense-form focus chain; D-052), motion + live reduced motion (D-053), D-047 S3 backlog closed (D-054), error states with *Go back* after 404/403 (D-055), performance pass + `demo` build type for the APK (D-056), code-reviewer fixes (D-057); final full-matrix ui-review: S1 0, S2 (tab scroll offset) fixed + 6 S3 (D-058); **M6 done**, `check.sh --full` green — next: M7 docs (ARCHITECTURE, DEMO_SCRIPT, TEAM_BRIEFING, SELF_EVALUATION).
- 2026-12-02 05:40 — s7: M7 docs written (ARCHITECTURE with proof + worked examples pinned by `HandComputedTest`, DEMO_SCRIPT 9:30 on seeded data + fallback, TEAM_BRIEFING, SELF_EVALUATION with honest limits; D-059); `check.sh --full` green; code-reviewer on the docs (2 HIGH: phone APK step, last-write-wins overclaim; all fixed + stricter float guard in `check.sh`, D-060); M7 done, tag `v1.0`, `STATUS: DONE` — next: `prompts/final-review.md`, then the team's device checklist (SELF_EVALUATION §6.1).
- 2026-12-02 06:00 — s8 (final review, in progress): `check.sh --full`, `smoke.sh`, `build-apk.sh` green; README walked; 15 screenshots opened; `SpecHandCasesTest` (6 hand-computed SPEC 4 cases) added; ui-reviewer S1 0, S2 fixed (D-061) — next: code-reviewer findings, `check.sh --full`, SELF_EVALUATION, tag.
- 2026-12-02 07:00 — s8 (final review, done): code-reviewer HIGH fixed — owner can edit/delete a trip in the app (People tab *This trip*, New trip form in edit mode, nav args); MEDIUMs fixed (New trip double submit, lost-answer writes reload/warn); LOWs fixed (login limiter reset on success, KDoc, unused imports); 336 tests, 150 screenshots, `check.sh --full` green (run alone: the stop hook's quick check running at the same time gives the known `in-progress-results-generic.bin` error); SELF_EVALUATION §6.4, D-061; `v1.0` moved — next: team pushes the branch + PR, device checklist (SELF_EVALUATION §6.1), rehearsal.
- 2026-12-12 — interactive session (not the runner): branch pushed as `feature/splittrip-v1` (PR #1); 리쥔이's repository
  `ray-DDcode/SplitTrip` merged on `feature/ui-integration` (D-062): his screens are the app, `ApiRepository` connects them
  to the server, the old UI and its tests removed, `ApiRepositoryServerTest` + `ScreensScreenshotTest` added; docs updated
  (README, QA, DEMO_SCRIPT, TEAM_BRIEFING, ARCHITECTURE, SELF_EVALUATION, DESIGN note). Not yet run on a phone.
