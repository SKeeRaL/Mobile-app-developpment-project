# SplitTrip v1 — Self-evaluation

An honest assessment against the course's five grading criteria (creativity 15, functionality 40, UI/UX 25,
teamwork 10, presentation 10). Each claim points to evidence in the repository. Section 6 lists what is missing or
unverified. It is longer than we would like, and it is complete as far as we know.

Numbers after merging 리쥔이's UI (2026-12-12, D-062): 182 automated tests (`:core` 92, `:server` 67, `:app` 23), all green
in `scripts/check.sh --full`; 14 rendered screenshots in `docs/screenshots/`; 62 recorded decisions in `docs/DECISIONS.md`.

## 1. Creativity (15)

| What | Evidence |
|---|---|
| **Optimal settle-up** with a proof of minimality, and the "saves N payments" message (Jeju: 2 instead of 6). | `core/.../SettlementPlanner.kt`; proof sketch in `docs/ARCHITECTURE.md` §4.3; `PropertyTest` checks optimal = brute force for m ≤ 7 and optimal ≤ greedy; `HandComputedTest` has a case where greedy needs 4 payments and optimal 3; screenshot `trip_settle_light.png`. |
| **Per-expense rate snapshot**: each foreign expense keeps the rate it was saved with and its source (live / last known / approximate / by hand), so debts do not move with the market afterwards. | `ExpenseService`, `RateService`; `ExpenseRoutesTest`, `RatesTest`; the expense row shows the stored converted amount ("≈ ₩…"). |
| Four split modes with a **live preview** computed by the same library as the server. | `ui/screens/ExpenseEditScreen.kt` → `data/SplitMath.kt` → `:core` `SplitCalculator`; `SplitMathTest`; `expense_add_*` screenshots. |

Our assessment: strong for a course project. The twist is visible in the demo (steps 4–6 of `DEMO_SCRIPT.md`) and
backed by a proof, not just a claim. The individual ideas exist in other apps; our combination and the
minimality guarantee are what we add.

## 2. Functionality (40)

| Requirement (course brief / SPEC) | Status | Evidence |
|---|---|---|
| Login and user management | Done in the app: register, log in, log out, stay signed in across restarts, edit name and home currency. The server also has change password and delete account (not in the app since D-062) | `AuthRoutesTest` (15), `AccountDeletionTest`, `ApiRepositoryServerTest`, D-023, D-026 |
| Data CRUD | Done: create, read, update, delete on trips, participants and expenses; payments are recorded, listed and deleted (a wrong payment is deleted and recorded again, not edited); 409 rules. In the app: create, rename and delete trips (menu on each trip card), add and remove people, add, edit and delete expenses, mark a payment as paid | `TripRoutesTest`, `ExpenseRoutesTest`, `PaymentRoutesTest`, `ApiRepositoryServerTest`, `docs/API.md` |
| Own server and database, no BaaS | Done: Ktor + SQLite/Exposed; `scripts/check.sh` fails on BaaS dependencies | `server/`, check "constraints" |
| External API allowed, core logic ours | One public rate API, server-side, cached, with fallback; all split/settle logic in `:core`, no third-party split library | D-029, `RatesTest`, `:core` |
| Correct maths | Every field of the independent Python oracle's vectors; 10,000-case property tests; ≥ 95 % line coverage enforced | `VectorsTest`, `PropertyTest`, Kover gate |
| Authorization | Membership re-checked on every trip route; outsiders get 404 everywhere; owner and creator rules | `AuthorizationMatrixTest`, `Membership.kt` |
| Demo path works end to end | The QA path (all but the composables) through the repository the screens use and the real HTTP client, against the real server | `ApiRepositoryServerTest`, `JejuEndToEndTest`, `docs/QA.md` |
| Stable demo data | Seed with 3 accounts and 3 trips, fixed manual rates so numbers are identical every day | `DemoSeedTest`, `scripts/demo.sh`, D-032 |
| APK | `scripts/build-apk.sh` → `dist/SplitTrip-v1.apk` (non-debuggable `demo` build type) | D-049, D-056 |

Our assessment: complete against the MUST list of `docs/SPEC.md` §1. Since D-062 several SHOULD items are no longer in
the app (ko/fr, share plan, category summary); dark mode is (it follows the system). The COULD list is not done.
The main risk is section 6.1: the APK has never run on a device.

## 3. UI/UX (25)

| What | Evidence |
|---|---|
| Screens designed and built by 리쥔이: sign in / sign up, trips, trip (Expenses, People, Settle up), add / edit expense, profile | `app/.../ui/screens/`, D-062 |
| One palette (near-black, white, one blue #3D5AFE), Archivo like the proposal deck, light and dark | `ui/theme/`, `docs/screenshots/*_light.png` / `*_dark.png` |
| Live per-person shares while typing, in all four split modes, with the same code as the server | `SplitMath` → `:core` `SplitCalculator`, `expense_add_*` |
| Balances say *owes* / *gets back*, not colour alone; confirmations before deleting; errors shown under the form | `trip_settle_*`, `TripsScreen.kt`, `AppViewModel.task` |
| Screenshot tests of every screen | `ScreensScreenshotTest`, `verifyRoborazziDebug` in `check.sh --full` |

Our assessment: a clean, readable UI. Weaker than before on breadth: English only, no TalkBack labels for amounts, no
loading skeletons (a spinner on actions), no category summary or expense detail screen (section 6.5).

## 4. Teamwork (10)

| What | Evidence |
|---|---|
| Clear roles: core logic (Erwan), server (Noah), UI/UX and app (리쥔이), matching the module boundaries | `README.md` Team, `docs/TEAM_BRIEFING.md` |
| A plan with milestones and acceptance criteria, followed in order; progress tracked | `docs/PLAN.md`, `docs/PROGRESS.md` |
| Every decision written down with its reason | `docs/DECISIONS.md` (D-001…) |
| Feature branches merged into `main` through pull requests (`feature/splittrip-v1`, `feature/ui-integration`), each commit with the check green | `git log`, GitHub pull requests |
| Each member can explain and change their part live | `docs/TEAM_BRIEFING.md` (reading list, 10 Q&A, 3 live exercises each) |

**Honest note.** The app's screens are 리쥔이's work, merged with their own commit and author (D-062). The rest of
the code on this branch was produced in AI-assisted sessions (Claude Code) under one git account, following our
specification, plan and review rules, and so was the connection of 리쥔이's screens to the server. Git authorship therefore does not show who did what. The roles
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
- 리쥔이's screens connected to the server (D-062): they ran on the phone with the fake backend before the merge;
  with the server they are covered by `ApiRepositoryServerTest` and the screenshot tests, not yet by a run on a phone;
- the splash screen and themed icons.

### 6.2 Product limits
- Exchange rates are the **latest** rates, not the rates of the expense's date: no free keyless API gives reliable
  historical KRW rates (D-029). The rate is still frozen at save time, and can be typed by hand.
- No offline mode, no push notifications, no password reset by email, no receipts (out of scope, SPEC §1).
- COULD items not done: QR invite, CSV export, text search, an archive screen, CI workflow.
- **Concurrent edits** are refused, not overwritten, since D-072: the app sends the version it read and the server
  answers `409 EXPENSE_STALE` if someone saved the expense since. Older clients that omit the version keep
  last-write-wins.
- The trip screen loads its six parts with separate requests. If someone else writes at the same moment, two tabs can
  disagree until the next reload (D-045).
- French "many" plural wording ("de wons") needs Android 12+; older phones say "1 000 000 wons" (D-057).
- A write whose answer is lost is safe to repeat since D-074: new expenses and payments carry a request id made once
  per form, and the server returns the first result instead of creating a duplicate.
- Typed input survives rotation but not Android killing the app in the background (no `SavedStateHandle`); the
  settle-up confirmation dialogs close on rotation (D-061).

### 6.3 Engineering limits
- One server instance: rate limiters are in memory and reset on restart; SQLite suits a demo, not heavy concurrent use.
- The demo build talks plain HTTP to the demo server (allowed only in `debug`/`demo`; `release` is HTTPS-only, but has no
  deployed HTTPS server).
- The demo seed is not one transaction. If the server crashes in the middle of seeding, `scripts/demo.sh --reset` recreates it (D-032).
- The APK is debug-signed (no keystore in git, on purpose; D-049).
- The work is on GitHub as pull requests to `main` (`feature/splittrip-v1`, then `feature/ui-integration`).

### 6.4 Final review (2026-12-02): what changed, what remains
An independent code review and UI review of the whole branch ran after `STATUS: DONE` (D-061).
- **Fixed**: the app could not edit or delete a trip (the server could): now the owner's *This trip* section on the
  People tab; New trip could create a trip twice on a fast second tap; a payment or expense whose answer was lost could
  be repeated without a warning; successful logins counted towards the login limit (a rehearsal could lock the demo
  account for 10 minutes); tab labels cut at the left edge at large font sizes and on small screens; the not-found trip
  message; light Korean labels; category bars that did not match their percentages; fallback images that contradicted
  the narration. Six hand-computed money cases were added (`SpecHandCasesTest`), all passing.
- **Remains (polish, accepted; most of it concerned the UI replaced in D-062, see 6.5)**: skeleton blocks are faint on a projector; percent signs are written "50 %" in the
  inputs and "50%" elsewhere; the Korean same-year date range repeats the year; the language setting uses chips where
  theme uses a segmented control; the Join radio mark looks like a checkbox; the main Trips image includes the
  stress-test trip; no screenshots of the trip and expense loading states; `ExpenseFormScreen.kt` is over 400 lines.
- **Still unverified on a device**: everything in 6.1.

### 6.5 After merging 리쥔이's UI (2026-12-12, D-062)
Added back on top of 리쥔이's screens afterwards (D-063 to D-068): the user's balance on each trip card, real icons,
pull to refresh, expenses grouped by day with their category, categories named by the users, the day of an expense.
Added back on 2026-12-15 (D-069 to D-071): the expense detail screen with the stored rate and its source, a Stats
tab (spending by category, paid vs. share per person), typing a rate by hand, sharing the settle-up plan, undoing a
recorded payment, a CSV export made by the server (`GET /trips/{id}/export.csv`), optimistic locking of expense edits
(D-072), an expense search (D-073), idempotent creates (D-074), notes, Duplicate, a smarter default currency and an
*Across your trips* overview (D-075).
Still not in the app (the server supports the ones marked *server*): Korean and French; TalkBack labels for amounts;
trip dates (*server*); theme and language settings; change password and delete account (*server*). Text is written in the screens, not in string resources. The trip list loads each trip's details (one
request per trip), fine for a few trips. Rates in the app's models are `Double` for display only: amounts stay `Long`
and the server computes every converted amount.
