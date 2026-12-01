# SplitTrip v1 — Self-evaluation

An honest assessment against the course's five grading criteria (creativity 15, functionality 40, UI/UX 25,
teamwork 10, presentation 10). Each claim points to evidence in the repository. Section 6 lists what is missing or
unverified. It is longer than we would like, and it is complete as far as we know.

Numbers after the final review (2026-12-02): 336 automated tests (`:core` 92, `:server` 67, `:app` 177), all green in
`scripts/check.sh --full`; 150 rendered screenshots in `docs/screenshots/`; 61 recorded decisions in `docs/DECISIONS.md`.

## 1. Creativity (15)

| What | Evidence |
|---|---|
| **Optimal settle-up** with a proof of minimality, and the "saves N payments" message (Jeju: 2 instead of 6). | `core/.../SettlementPlanner.kt`; proof sketch in `docs/ARCHITECTURE.md` §4.3; `PropertyTest` checks optimal = brute force for m ≤ 7 and optimal ≤ greedy; `HandComputedTest` has a case where greedy needs 4 payments and optimal 3; screenshot `trip_settle_light_1.0.png`. |
| **Per-expense rate snapshot**: each foreign expense keeps the rate it was saved with and its source (live / last known / approximate / by hand), so debts do not move with the market afterwards. | `ExpenseService`, `RateService`; `ExpenseRoutesTest`, `RatesTest`; screenshot `expense_detail_light_1.0_full.png`. |
| Four split modes with a **live preview** computed by the same library as the server. | `ui/expense/ExpenseForm.kt` → `:core` `ExpenseCalculator`; `ExpenseFormTest`; `add_expense_*` screenshots. |
| Three languages, including **money read aloud correctly** in each one ("마이너스 40,000원", "moins 40 000 wons"). | `values-ko`, `values-fr`, `SpokenMoneyTest`, D-050, D-052. |

Our assessment: strong for a course project. The twist is visible in the demo (steps 4–6 of `DEMO_SCRIPT.md`) and
backed by a proof, not just a claim. The individual ideas exist in other apps; our combination and the
minimality guarantee are what we add.

## 2. Functionality (40)

| Requirement (course brief / SPEC) | Status | Evidence |
|---|---|---|
| Login and user management | Done: register, log in, log out, edit name and language, change password (other sessions revoked), delete account (typed confirmation; trips transferred) | `AuthRoutesTest` (15), `AccountDeletionTest`, `ProfileViewModelTest`, D-023, D-026 |
| Data CRUD | Done: create, read, update, delete on trips, participants and expenses; payments are recorded, listed and deleted (a wrong payment is deleted and recorded again, not edited); 409 rules. In the app, the trip owner edits or deletes a trip from the People tab (*This trip*; added in the final review, D-061) | `TripRoutesTest`, `ExpenseRoutesTest`, `PaymentRoutesTest`, `JejuDemoPathTest` (edit + delete trip against the real server), `docs/API.md` |
| Own server and database, no BaaS | Done: Ktor + SQLite/Exposed; `scripts/check.sh` fails on BaaS dependencies | `server/`, check "constraints" |
| External API allowed, core logic ours | One public rate API, server-side, cached, with fallback; all split/settle logic in `:core`, no third-party split library | D-029, `RatesTest`, `:core` |
| Correct maths | Every field of the independent Python oracle's vectors; 10,000-case property tests; ≥ 95 % line coverage enforced | `VectorsTest`, `PropertyTest`, Kover gate |
| Authorization | Membership re-checked on every trip route; outsiders get 404 everywhere; owner and creator rules | `AuthorizationMatrixTest`, `Membership.kt` |
| Demo path works end to end | Steps 2–12 of the QA path (all but the composables) through the app's real ViewModels and HTTP client against the real server | `JejuDemoPathTest`, `JejuEndToEndTest`, `docs/QA.md` |
| Stable demo data | Seed with 3 accounts and 3 trips, fixed manual rates so numbers are identical every day | `DemoSeedTest`, `scripts/demo.sh`, D-032 |
| APK | `scripts/build-apk.sh` → `dist/SplitTrip-v1.apk` (non-debuggable `demo` build type) | D-049, D-056 |

Our assessment: complete against the MUST list of `docs/SPEC.md` §1, and every SHOULD is done (dark mode, ko/fr, share
plan, category summary, designed states). Of the COULD list, only the category filter on expenses is done; QR invite, CSV export, search, an archive
screen and CI are not.
The main risk is section 6.1: the APK has never run on a device.

## 3. UI/UX (25)

| What | Evidence |
|---|---|
| One coherent design system (black / white / one blue, Archivo, hairlines, no shadows or gradients) applied to every screen | `docs/DESIGN.md`, `ui/theme/`, `ui/components/`, `components_*` screenshots |
| Every screen in light and dark; key screens at font scale 1.5 and on 320×640 dp | 146 screenshots; `verifyRoborazziDebug` in `check.sh --full` |
| Loading (skeleton), empty, error and success states on every screen; *Go back* when retrying cannot help | D-054, D-055; `trips_loading_*`, `trips_empty_*`, `trips_error_*`, `trip_not_found_dark_1.0` |
| Accessibility: spoken money, merged rows, labelled icon buttons, ≥ 48dp targets, contrast ≥ 4.5:1, explicit focus order on the expense form | D-042, D-052, `ExpenseFormAccessibilityTest`, `SpokenMoneyTest` |
| Motion: 150–200 ms ease-out, staggered settle-up reveal, live "Remove animations" support | D-053, `MotionTest` |
| Independent UI review | Six `ui-reviewer` passes (two in M4, two in M5, the translations, the final full matrix); the last ended with 0 S1 and its one S2 fixed (D-042, D-047, D-051, D-058) |

Our assessment: the strongest part after the maths. Accepted small defects are listed in D-058 (e.g. text actions
a few dp off the gutter, Korean date ranges repeating the month).

## 4. Teamwork (10)

| What | Evidence |
|---|---|
| Clear roles: core logic (Erwan), server (Noah), UI/UX and app (리쥔이), matching the module boundaries | `README.md` Team, `docs/TEAM_BRIEFING.md` |
| A plan with milestones and acceptance criteria, followed in order; progress tracked | `docs/PLAN.md`, `docs/PROGRESS.md` |
| Every decision written down with its reason | `docs/DECISIONS.md` (D-001…) |
| Small, conventional commits on a feature branch (`claude/v1`), each with the check green; `main` untouched | `git log` |
| Each member can explain and change their part live | `docs/TEAM_BRIEFING.md` (reading list, 10 Q&A, 3 live exercises each) |

**Honest note.** The code on this branch was produced in AI-assisted sessions (Claude Code) under one git account,
following our specification, plan and review rules. Git authorship therefore does not show who did what. The roles
above are the areas each member owns and must be able to defend. The briefing exists so that each of us understands
the code, not just the demo. Graders may weigh this as they see fit. We prefer to say it.

## 5. Presentation (10)

| What | Evidence |
|---|---|
| A 10-minute script in the course's six sections, with speakers, timings, exact click path and lines | `docs/DEMO_SCRIPT.md` |
| A 60-second fallback if the network or server fails, with the images listed | `DEMO_SCRIPT.md`, last section |
| A README a teammate can follow to run the demo | `README.md` "Run the demo" |
| Architecture and the three non-obvious decisions explained with worked numbers | `docs/ARCHITECTURE.md` |

Our assessment: well prepared on paper. The score depends on rehearsal: the script must be run at least once with a
stopwatch on the real setup (section 6.1).

## 6. Known limitations (honest list)

### 6.1 Not verified on a device
The build sessions ran on a machine without an emulator or phone. Everything visible was checked through Robolectric
renders and JVM tests, which cover a lot but not the following. **Run these on an emulator before the demo**:
- the `demo` APK installs and starts (R8 is off, so reflection-based serialization is not at risk, D-056);
- login survives an app restart (`KeystoreSessionCipher` has no automated test: Robolectric has no AndroidKeyStore; D-048);
- Hangul looks right next to Archivo on the device font (Robolectric's fallback font is not the device's; D-051);
- TalkBack actually reads the spoken-money labels (tested as semantics, not with the screen reader);
- the share sheet, the per-app language switch below Android 13, the splash screen and themed icons.

### 6.2 Product limits
- Exchange rates are the **latest** rates, not the rates of the expense's date: no free keyless API gives reliable
  historical KRW rates (D-029). The rate is still frozen at save time, and can be typed by hand.
- No offline mode, no push notifications, no password reset by email, no receipts (out of scope, SPEC §1).
- COULD items not done: QR invite, CSV export, text search, an archive screen, CI workflow.
- **Concurrent edits are last-write-wins.** If two people open the same expense and both save, the second save
  replaces the first without a warning. The server only refuses (`409 EXPENSE_CHANGED`) a change that lands while one
  save is in progress; requests carry no version number (D-031).
- The trip screen loads its six parts with separate requests. If someone else writes at the same moment, two tabs can
  disagree until the next reload (D-045).
- French "many" plural wording ("de wons") needs Android 12+; older phones say "1 000 000 wons" (D-057).
- A write whose answer is lost (the request reached the server, the reply did not) is not deduplicated: the app reloads
  the trip and says to check before trying again, and a new expense says it may already be saved, but requests carry no
  idempotency key (D-061).
- Typed input survives rotation but not Android killing the app in the background (no `SavedStateHandle`); the
  settle-up confirmation dialogs close on rotation (D-061).

### 6.3 Engineering limits
- One server instance: rate limiters are in memory and reset on restart; SQLite suits a demo, not heavy concurrent use.
- The demo build talks plain HTTP to the demo server (allowed only in `debug`/`demo`; `release` is HTTPS-only, but has no
  deployed HTTPS server).
- The demo seed is not one transaction. If the server crashes in the middle of seeding, `scripts/demo.sh --reset` recreates it (D-032).
- The APK is debug-signed (no keystore in git, on purpose; D-049).
- The branch `claude/v1` is not pushed yet (pushing was not enabled for the build sessions): GitHub has only `main`.
  The course asks for GitHub code management, so push the branch and open a pull request to `main` before the deadline.

### 6.4 Final review (2026-12-02): what changed, what remains
An independent code review and UI review of the whole branch ran after `STATUS: DONE` (D-061).
- **Fixed**: the app could not edit or delete a trip (the server could): now the owner's *This trip* section on the
  People tab; New trip could create a trip twice on a fast second tap; a payment or expense whose answer was lost could
  be repeated without a warning; successful logins counted towards the login limit (a rehearsal could lock the demo
  account for 10 minutes); tab labels cut at the left edge at large font sizes and on small screens; the not-found trip
  message; light Korean labels; category bars that did not match their percentages; fallback images that contradicted
  the narration. Six hand-computed money cases were added (`SpecHandCasesTest`), all passing.
- **Remains (polish, accepted)**: skeleton blocks are faint on a projector; percent signs are written "50 %" in the
  inputs and "50%" elsewhere; the Korean same-year date range repeats the year; the language setting uses chips where
  theme uses a segmented control; the Join radio mark looks like a checkbox; the main Trips image includes the
  stress-test trip; no screenshots of the trip and expense loading states; `ExpenseFormScreen.kt` is over 400 lines.
- **Still unverified on a device**: everything in 6.1.
