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
| M3 Server domain | done | 2026-12-02; 65 server tests, `scripts/smoke.sh` green (in `check.sh --full`); code-reviewer: no HIGH, all MEDIUM + most LOW fixed (D-032) |
| M4 Android foundation + design system | done | 2026-12-02; `check.sh --full` green; code-reviewer HIGH/MEDIUM fixed, two ui-reviewer passes, no S1/S2 left (D-042) |
| M5 Android core flows | done | 2026-12-02; `check.sh --full` green; `JejuDemoPathTest` (QA.md 2–12 against the real server); ui-reviewer ×2 no S1/S2 left (D-047), code-reviewer no HIGH/MEDIUM (D-045, D-048); tag `demo-ready` |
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
- Robolectric renders with SDK 35 (SDK 36 needs Java 21; D-035). An **infinite animation** (indeterminate progress) in a
  screenshot makes every capture wait for its idle timeout (~2.5 min each): never put `LoadingLine`/spinners in screenshot states.
- `sed` is denied in this runner: use Edit (with `replace_all`) for renames.
- Compose lint rules are errors: read locale with `currentLocale()` (`LocalLocale`), strings in effects via `LocalResources.current`.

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
- `SplitTripApplication` → `AppContainer` (manual DI: `DataStoreSessionStore` + `KeystoreSessionCipher`, `ApiClient` on OkHttp,
  `HttpSplitTripApi`, `AuthRepository`, `TripRepository`, `clock`). `MainActivity` → `SplitTripTheme { SplitTripRoot(container) }`.
- `data/`: `ApiResult`/`ApiError` (SPEC 6 codes), `ApiClient` (explicit `ApiJson` encode/decode, 401 → `onUnauthorized(token)`),
  `SplitTripApi` (interface; add M5 routes here and in `HttpSplitTripApi` and `testing/FakeApi`), `SessionStore` (`SessionState`
  Loading/SignedOut(expired)/SignedIn(user)), `Repositories.kt`.
- `ui/theme/` (Color tokens `SplitTripTheme.colors`, Type `SplitTripTheme.type`, `Space`/`Size`/`Shapes`), `ui/components/`
  (ScreenHeader, SectionLabel, InitialsSquare, Hairline/EmphasisRule/Rule, Primary/Secondary/TextAction buttons, LabeledTextField,
  SelectChip, SegmentedControl, TextTabs, MoneyText, ListRow, BalanceBar, EmptyState/ErrorState/SplitMark/LoadingLine/SkeletonRows,
  ConfirmDialog/DialogPanel/SplitTripSnackbar(Host), FillingScrollColumn), `ui/format/` (MoneyFormat, DateFormat),
  `ui/common/Messages.kt` (`ApiError.messageRes()`), `ui/nav/SplitTripRoot.kt` (two NavHosts, routes, 200 ms fade+8dp slide),
  screens in `ui/auth`, `ui/trips`, `ui/profile` (each: `XxxRoute(viewModel)` + stateless `XxxScreen(state, callbacks)`).
- M5: `ui/trip/` (TripScreen + 4 tabs, `TripViewModel` with `busy`/`stale`/`locked` write guard), `ui/expense/` (`ExpenseForm` =
  typed text model with `:core` preview/validation, `ExpenseFormScreen` + `ExpenseRateParts`, `ExpenseDetailScreen`), `ui/join/`,
  `ui/profile/` (settings: language via AppCompat per-app locales, theme in `data/Settings.kt`), `ui/format/AmountInput.kt`
  (exact parsing + `GroupedAmountTransformation`), `data/LastUsedCurrencies`.
- Tests: `testing/Fakes.kt` (`MainDispatcherRule`, `FakeApi` with `gate` to observe in-flight states, `FakeSessionStore`, `ERWAN`,
  `trip()`, `jeju()`), `ui/Screenshots.kt` (`matrix(screen, devices) {}` / `capture`, `Device.TALL` = 360×1800 "full"),
  `ScreensScreenshotTest`, `ComponentsScreenshotTest` (gallery in `src/debug/.../ui/gallery`), `TripScreenshotTest`,
  `ExpenseFormScreenshotTest`. Record: `./gradlew :app:recordRoborazziDebug` (fast now that the jar is cached, < 1 min).
- `JejuDemoPathTest` (D-046): QA.md steps 2–12 through the real ViewModels + OkHttp against the real server in-process
  (`:app` has a test-only dependency on `:server`). It prints a harmless OkHttp "android.util.Log not mocked" trace.

## Next actions
Order per the PLAN time-pressure rule (deadline 2026-12-07 18:00): **minimal M7 first** (demoable deliverable), then M6, then rest of M7.
1. M7 minimal — `scripts/build-apk.sh`: `./gradlew :app:assembleDebug` (optionally `-PapiBaseUrl=…`), copy
   `app/build/outputs/apk/debug/app-debug.apk` to `dist/SplitTrip-v1.apk` (`dist/` git-ignored? decide + record); document
   the base URL options (emulator `10.0.2.2`, `adb reverse` + `localhost`, LAN IP) in README; check SPEC 10 seed vs QA.md
   "Also check" (Jeju / Paris / Busan) with `scripts/demo.sh --reset`.
2. M7 minimal — README: overview, 3–4 screenshots from `docs/screenshots` (trip_balances_light_1.0, trip_settle_light_1.0,
   add_expense_light_1.0_full, trips_light_1.0), setup/run/test, links to API.md / QA.md.
3. M6 — S3 backlog from D-047 (chip min height per FlowRow, payment-row baseline, settled mark, "₩… in KRW" wording,
   currency prefix in amount field, error-state title, one date-format helper, Join radio in accent, staggered transfer
   fade-in with reduced motion), then ko/fr strings (`values-ko`, `values-fr`, natural wording; keep "50 %" spacing in fr),
   dark/1.5/320×640 matrix review.
- Open LOW from the M3 review, accepted: the demo seed is not one transaction (D-032, `scripts/demo.sh --reset` recovers).
- Open LOW from the M4 code review, accepted: `KeystoreSessionCipher` has no automated test (Robolectric has no AndroidKeyStore);
  verify login persistence once on an emulator during M7 demo hardening.
- Notes for the app: `POST /me/password` returns a new `{token, user}`; store the new token or the session ends (D-026).
  `RateSource.NONE` = base-currency expense → hide the rate row (D-028). Error codes to map: see `docs/API.md` (409 codes).
  Demo server: `scripts/demo.sh` (prints emulator/USB/LAN URLs and the 3 demo accounts).

## Blockers
- (none)

## Session log (append only, newest last)
<!-- Format: YYYY-MM-DD HH:MM — what was done — what is next -->
- 2026-12-01 23:20 — s1: finished M0 (versions D-011), M1 core logic (vectors, property tests, review fixes), M2 server foundation (auth, profile, DB, review fixes D-026/D-027) — next: M3 trips/participants.
- 2026-12-02 — s2: finished M3 (trips/participants/join, expenses, payments, balances/settlement/summary, RateService on open.er-api, seed, demo.sh, smoke.sh, API.md, review fixes D-028…D-032) — next: M4 theme + fonts, data layer, auth screens.
- 2026-12-02 — s3: M4 built (theme + Archivo, DESIGN §2 components, Ktor client + encrypted session, nav, Welcome/Login/Register/Trips/New trip/Profile, 45+ app tests, Roborazzi matrix); join-preview server route (D-041); review fixes incl. the `.gitignore` that hid `app/.../data` (D-042); two ui-reviewer passes, M4 done with `check.sh --full` green — next: M5 trip screen (see Next actions).
- 2026-12-02 05:00 — s4: recovered an interrupted session (M5 screens committed, QA.md untracked); committed QA.md; added `JejuDemoPathTest` (D-046); ui-reviewer pass + verification (S1 tabs, S2s fixed, D-047), code-reviewer (no HIGH/MEDIUM, LOWs D-048); M5 done, tag `demo-ready` — next: minimal M7 (APK script, README), then M6.
