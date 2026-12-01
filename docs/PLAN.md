# SplitTrip — Build plan

Work milestones in order. A milestone is done when **all** its boxes are ticked, `scripts/check.sh --full` is green,
the reviewers (see CLAUDE.md) have no open HIGH / S1 / S2 findings, `docs/PROGRESS.md` is updated, and the work is committed.
Tick a box only when its acceptance criterion is verified. Add new tasks under the right milestone if you discover them.

**Time pressure rule.** The demo date is not known (12/08 or 12/15). Always keep a demoable state:
M0 → M1 → M2 → M3 → M4 → M5 (then tag `demo-ready`) → minimal M7 (seed + APK + README) → M6 → rest of M7.
If `.claude/state/deadline` exists and is less than 36 h away and M5 is not finished, skip all nice-to-haves.

---

## M0 — Bootstrap
- [x] Create/switch to branch `claude/v1`. Confirm `scripts/doctor.sh` passes; record environment facts (JDK, SDK path, OS, claude version) in PROGRESS.
- [x] Look up latest stable versions (Gradle, AGP, Kotlin, KSP if needed, Compose BOM, Ktor, Exposed, sqlite-jdbc, kotlinx.serialization/coroutines/datetime, BCrypt lib, JUnit 5, Roborazzi or Paparazzi, Robolectric, Coil not needed). Verify compatibility; write the set in `docs/DECISIONS.md` and `gradle/libs.versions.toml`.
- [x] `scripts/bootstrap-gradle.sh <version>`; multi-module build `:core`, `:server`, `:app` with convention-free simple Kotlin DSL; JDK 17 toolchain; `./gradlew projects` works.
- [x] `:core` and `:server` compile with one trivial test each; `:app` assembles an empty Compose activity; `scripts/check.sh --full` green.
- [x] README skeleton (English): what it is, modules, how to run; license note for fonts later.
**Accept**: clean clone → `./gradlew :core:test :server:test :app:assembleDebug` succeeds.

## M1 — Core logic (`:core`)
- [x] `Currency` (6 currencies, minor digits), formatting-free `Money` helpers, ids as `String`.
- [x] `distribute` (largest remainder with `BigInteger`-safe multiplication) and `SplitCalculator` for 4 modes with validation errors (typed).
- [x] `RateConverter` with `BigDecimal`, HALF_UP exactly as SPEC 4.4; per-participant base shares.
- [x] `BalanceCalculator` (expenses + payments → nets; assert Σ = 0).
- [x] `SettlementPlanner`: greedy + optimal (bitmask DP, m ≤ 12) + `naiveCount` + strategy flag.
- [x] Shared DTOs (`api` package) with kotlinx.serialization: auth, trip, participant, expense, split, balance, settlement, payment, rates, error.
- [x] Tests: load `docs/test-vectors/vectors.json` (add as test resource via Gradle `srcDir`, do not copy the file) and compare **every** field exactly; property tests (seeded) listed in SPEC 4.7; invalid-input cases.
- [x] Line coverage ≥ 95 % on logic packages (JaCoCo or Kover; pick one).
**Accept**: all vector cases pass; property tests pass with 10 000 random cases; no Double/Float in `core` money code (grep check added to `scripts/check.sh` if missing).

## M2 — Server foundation
- [x] Ktor app (Netty), config from env, structured logging, `GET /health`.
- [x] SQLite + Exposed, migration runner, all tables of SPEC 5, repositories.
- [x] StatusPages → error body of SPEC 6; content negotiation; request size limit.
- [x] Auth: register, login (BCrypt, rate limiter), JWT (secret handling per SPEC 3), `GET/PATCH /me`, password change, delete account (with the transfer/anonymise rules).
- [x] Integration tests with `testApplication` and a temp DB: every auth route happy path + failures (duplicate email, bad password, missing/expired/forged token, rate limit).
**Accept**: `./gradlew :server:test` green; `./gradlew :server:run` serves `/health`.

## M3 — Server domain
- [x] Trips CRUD + participants + invite code + join/claim (SPEC 5/6 rules incl. 409s).
- [x] Expenses CRUD using `:core` for shares/conversion/rounding; rate snapshot; validation (participants belong to trip, mode inputs).
- [x] Balances, settlement plan, payments CRUD, category summary, trips list with `myNetMinor`.
- [x] `RateService` (live source + cache + fallback table + manual override), fake source in tests; `GET /rates`.
- [x] Authorization matrix tests: user A cannot read/change anything of trip B (every route); owner-only routes; creator-or-owner edit rules.
- [x] End-to-end test reproducing the Jeju scenario through HTTP: nets −40,000 / −10,000 / +50,000, plan of 2 payments, `naiveCount` 6.
- [x] Demo seed (SPEC 10) behind `SEED=true`; `scripts/demo.sh` (starts server with seed, prints credentials and URL); `scripts/smoke.sh` (starts server, hits main routes, stops it).
- [x] `docs/API.md` written from the real routes with examples.
**Accept**: `scripts/smoke.sh` passes; all server tests green; `code-reviewer` has no HIGH.

## M4 — Android foundation and design system
- [x] Theme from DESIGN tokens (light/dark), Archivo fonts bundled (download via `scripts/fetch.sh`, include OFL.txt), typography with tabular figures, shapes, spacing constants.
- [x] Components of DESIGN §2 as reusable composables with previews: ScreenHeader, MoneyText, ListRow, tabs, buttons, TextField, chips, segmented control, BalanceBar, EmptyState, dialogs, snackbar.
- [x] API client + token store + session handling (401 → login), repositories, `AppContainer`, base URL config (SPEC 3).
- [x] Navigation graph; Welcome, Register, Log in screens working against the real server (manual run via emulator is optional; ViewModel tests with a fake API are mandatory).
- [x] Screenshot test harness (Roborazzi+Robolectric or Paparazzi): renders to `docs/screenshots/` per DESIGN §6. Choose one, record in DECISIONS.
- [x] Trips list + New trip screens.
- [x] First `ui-reviewer` pass on everything built so far; fix S1/S2.
**Accept**: `./gradlew :app:assembleDebug` and screenshot generation work; components gallery screenshot reviewed.

## M5 — Android core flows
- [x] Trip screen with tabs; Expenses list (grouped by day, filter chips).
- [x] Add/Edit expense with live split preview from `:core`, all 4 modes, remaining indicator, currency picker, rate row with source and override, validation.
- [x] Expense detail; delete with confirmation.
- [x] Balances tab (BalanceBar, totals, category summary).
- [x] Settle up tab (plan, saves-N message, mark as paid with confirm, history, delete payment, share plan).
- [x] People tab (invite code copy/share, add/rename/remove, 409 messages), Join trip screen (uses `POST /trips/join/preview` to offer "this is me", D-041; wire `onJoin` on Trips).
- [x] Profile & settings (name, password, logout, delete account with typed confirmation; language/theme controls wired even if ko/fr strings arrive in M6).
- [x] ViewModel unit tests for every screen's state machine (loading/empty/error/success).
- [x] Screenshot tests for all screens; `ui-reviewer` and `code-reviewer` passes; fix S1/S2/HIGH.
- [x] Manual-style end-to-end test script `docs/QA.md`: the 12-step demo path, each step with expected result.
- [x] Automated acceptance: `JejuDemoPathTest` runs QA.md steps 2–12 through the app's ViewModels against the real server (D-046).
**Accept**: the Jeju scenario can be created and settled through the UI path described in QA.md. Tag `demo-ready`.

## M6 — Polish
- [x] Dark mode verified on every screen; font scale 1.5 and 320×640 verified on key screens.
- [x] Korean and French translations (`values-ko`, `values-fr`), natural wording; in-app language switch works (per-app locale API).
- [x] Loading / empty / error states reviewed one by one; skeletons; retry actions.
- [x] Motion per DESIGN §1; reduced-motion respected.
- [x] Adaptive launcher icon + monochrome layer; splash.
- [x] Accessibility pass: content descriptions, focus order, TalkBack labels on money ("minus 40,000 won").
- [x] Performance pass: lists keyed, no recomposition storms on the expense form, release-mode sanity.
- [x] Final `ui-reviewer` pass: zero S1, zero S2.
**Accept**: DESIGN §6 matrix fully generated and reviewed.

## M7 — Demo hardening and delivery
- [x] Seed data polished (SPEC 10); `scripts/demo.sh` documented; the three scenarios reproducible.
- [x] Debug-signed APK copied to `dist/SplitTrip-v1.apk` by `scripts/build-apk.sh` (no keystore in git); API base URL options documented (emulator, LAN, `adb reverse`).
- [x] README (English): overview, screenshots (3–4 from `docs/screenshots`), architecture diagram (Mermaid), setup, run, test, API link, credits (fonts OFL, libraries), team roles.
- [x] `docs/ARCHITECTURE.md`: modules, data flow, the three non-obvious decisions (integer money, rate snapshot, optimal settle-up).
- [x] `docs/DEMO_SCRIPT.md`: ≤ 10 min, following the course sections (team intro/roles/strengths · topic and motivation · background of related apps/tech · skill and resource requirements · demo · project-management status and self-evaluation) with exact click path and what to say; plus a 60-second fallback if the network or the server fails (pre-recorded GIFs/screenshots listed).
- [x] `docs/TEAM_BRIEFING.md`: for each member (Erwan: core logic; Noah: server/auth/DB/tests; 리쥔이: UI/UX/app) a guided reading list of the files they must be able to explain, 10 likely questions with answers, and 3 "change this live" exercises.
- [x] `docs/SELF_EVALUATION.md`: honest assessment against the five grading criteria, with evidence (tests, screenshots, commits) and known limitations.
- [ ] Optional: `.github/workflows/ci.yml` running `:core:test :server:test` (stretch). — not done, see D-059 (5).
- [ ] Final session: `prompts/final-review.md` audit; all checks green; tag `v1.0`; set `STATUS: DONE`. — s7: checks green, `v1.0` tagged, `STATUS: DONE`; the `final-review.md` audit runs after DONE (its own prompt), tick it then.
**Accept**: a teammate can clone, follow the README and see the demo in under 10 minutes.

---

## Stretch (only when all milestones above are done and verified)
QR invite · CSV export · expense search · archive trip · CI workflow · Korean/French screenshots in README.
