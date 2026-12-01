# SplitTrip — Team briefing

Each of us must be able to explain our part **from the code**, answer questions on it, and change it live if a professor
asks "what if…?". This document gives each member:

1. a reading list, in order, with what you must be able to say about each file;
2. ten likely questions with short answers;
3. three "change this live" exercises: what to change, how to show it, and how to undo it.

Everyone should read first (20 minutes): `README.md`, `docs/ARCHITECTURE.md` (the whole picture and the three key
decisions), and `docs/DEMO_SCRIPT.md` (who says what). Run the demo once yourself: `scripts/demo.sh --reset`, then
follow `docs/QA.md`.

Before any live change: `git status` must be clean. After it: `git restore .` puts every tracked file back (files the
change created must be deleted by hand; `git status` lists them). Never commit a live-demo change.

Shared vocabulary:
- **minor units**: the smallest unit of a currency (1 won, 1 euro cent). All amounts are `Long`s of minor units.
- **base currency**: the trip's currency. Balances and the plan are in it.
- **net**: what a person is owed (positive) or owes (negative). All nets add up to 0.
- **snapshot**: the rate, source and converted amounts stored with an expense when it is saved, never recomputed.
- **naive count**: payments needed when settling expense by expense. *Saves N* = naive count − plan size.

---

## Erwan — core logic (`:core`)

### Reading list
| # | File | Be able to explain |
|---|---|---|
| 1 | `docs/SPEC.md` §4 | The normative rules: minor units, largest remainder, the 4 modes, conversion, nets, greedy, optimal. |
| 2 | `core/.../Currency.kt` | The 6 currencies and their minor digits (KRW/JPY 0, others 2); `SplitMode`, `Category`, `RateSource`. |
| 3 | `core/.../Money.kt` → `distribute` | Floor, remainders, leftover units to the largest remainders, ties by id; why `BigInteger` (₩10^12 × 10,000 overflows a `Long`). |
| 4 | `core/.../SplitCalculator.kt` | Each mode → weights or exact amounts; percent in **basis points** (10000 = 100 %); every invalid input is an error, never a silent fix. |
| 5 | `core/.../ValidationError.kt` | `Validated<T>` (Valid / Invalid) instead of exceptions, so the app can show "remaining ₩3,000" from the error (D-017). |
| 6 | `core/.../RateConverter.kt` | Rate = base units per 1 unit of the expense currency; one `HALF_UP` at the end; bounds (D-015, D-019). |
| 7 | `core/.../ExpenseCalculator.kt` | Split, then convert, then distribute the base total by the shares, so base shares add up to the base total. |
| 8 | `core/.../BalanceCalculator.kt` | Nets from stored snapshots and payments; Σ = 0 asserted; `naiveTransferCount`. |
| 9 | `core/.../SettlementPlanner.kt` | Greedy; optimal = max zero-sum groups by bitmask DP then greedy per group; why m − groups is the minimum; the 12-person cap. |
| 10 | `core/src/test/.../VectorsTest.kt`, `PropertyTest.kt`, `HandComputedTest.kt` | The oracle (`docs/reference/reference.py` → `vectors.json`), the 10,000-case property tests, the worked examples. |

### Ten likely questions
1. **Why not `Double`?** Binary floating point cannot represent 0.1 exactly. Sums drift (`0.1 + 0.2 = 0.30000000000000004`),
   and a debt of 0.0000001 never reaches zero. Integers of minor units are exact. `scripts/check.sh` fails if `Double` or
   `Float` appears in `:core`.
2. **₩100,000 split three ways?** 33,334 / 33,333 / 33,333. The extra won goes to the largest remainder; all three
   remainders tie, so the smallest participant id gets it. Deterministic: same answer on every phone and on the server.
3. **Why basis points for percent?** "33.33 %" must be an integer to stay exact: 3333 bp. The inputs must add up to
   10,000, otherwise the server answers a validation error with how much is missing.
4. **How do you prove the settle-up is minimal?** Any plan's payment graph splits into connected components, each
   summing to zero; a component of s people needs ≥ s − 1 payments. So payments ≥ m − (number of zero-sum groups), and
   the DP finds the maximum number of groups (ARCHITECTURE §4.3).
5. **Complexity?** O(3^m) over subsets: for m = 12 about 531,000 steps, a few milliseconds. Above 12 non-zero people
   we use greedy, and the server reports `strategy: GREEDY`.
6. **Is greedy ever worse?** Yes: nets +6, +4, −3, −3, −4 → greedy 4 payments, optimal 3 (`HandComputedTest`).
7. **Why ties by id?** So results never depend on map order or the device. The Python oracle uses the same rule, and the
   tests compare the transfer order exactly.
8. **What is the oracle?** An independent Python implementation of SPEC §4 (`docs/reference/reference.py`) that also
   checks optimal against brute force. It generated `vectors.json`; `VectorsTest` must match every field.
9. **Why does the app contain the same logic?** It is not a copy: the app calls the same `:core` library for the live
   preview, and the server recomputes with it on save. One implementation, so the preview and the stored result agree.
10. **Rounding in conversion?** Only once, at the end: `amount / 10^digits × rate × 10^baseDigits`, then `HALF_UP`.
    €24.00 × 1523.37 = 36,560.88 → ₩36,561. Then the base total is split by the same weights as the shares.

### Change this live
1. **Show the oracle catching a mistake.** In `Money.distribute` (`core/.../Money.kt`), change `.thenBy { it }` to
   `.thenByDescending { it }` (ties now go to the largest id). Run `./gradlew :core:test`: `VectorsTest` and
   `HandComputedTest` fail, with the expected and actual shares in the report. Restore the file.
2. **Turn the optimal search off.** In `SettlementPlanner.kt` set `OPTIMAL_MAX_PARTICIPANTS = 0`. Run
   `./gradlew :core:test --tests '*HandComputedTest*'`: "optimal needs 3 payments where greedy needs 4" now fails,
   because the planner fell back to greedy. Say: "This is exactly why the cap exists, and why it is 12, not 0."
   Restore the file.
3. **Add a hand-computed case.** In `HandComputedTest.kt` add:
   ```kotlin
   @Test
   fun `10 won by shares 2-1-1`() {
       assertEquals(mapOf("a" to 5L, "b" to 3L, "c" to 2L), Money.distribute(10, mapOf("a" to 2L, "b" to 1L, "c" to 1L)))
   }
   ```
   Explain it on the board first (floors 5 / 2 / 2, remainders 0 / 2 / 2, one leftover unit → tie → `b`). Run the test.

---

## Noah — server, authentication, database, tests (`:server`)

### Reading list
| # | File | Be able to explain |
|---|---|---|
| 1 | `docs/SPEC.md` §5–7, `docs/API.md` | Tables, routes, error body, codes, security rules. |
| 2 | `server/.../Application.kt`, `ServerContext.kt`, `config/ServerConfig.kt` | Ktor module, plugins, manual wiring, env variables, seed on `SEED=true`. |
| 3 | `server/.../db/DatabaseFactory.kt`, `Migrations.kt`, `Tables.kt` | SQLite with foreign keys, WAL, `BEGIN IMMEDIATE`; migrations in raw SQL with `schema_version` (D-025). |
| 4 | `server/.../auth/Security.kt`, `Authentication.kt` | bcrypt, JWT (7 days, `sub`, `ver`), token version checked against the DB (D-026), rate limiters. |
| 5 | `server/.../users/UserService.kt` | Register, login (dummy hash for unknown emails), password change returns a new token, account deletion rules (D-021, D-023). |
| 6 | `server/.../trips/Membership.kt` | `requireMembership`: 404 for non-members; `requireOwner` / `requireCreatorOrOwner`: 403. |
| 7 | `server/.../trips/TripService.kt` | Invite codes (8 chars, no ambiguous letters), join / claim / preview, rotation when a linked person is removed (D-030, D-032, D-041). |
| 8 | `server/.../expenses/ExpenseService.kt` | Validation, rate quote outside the transaction, `:core` computes, `409 EXPENSE_CHANGED` guard (D-031). |
| 9 | `server/.../rates/RateService.kt`, `ExchangeRateSource.kt` | LIVE / CACHE / FALLBACK, 6 h TTL, 5 min back-off, cross rates with `BigDecimal` (D-029). |
| 10 | `server/src/test/.../AuthorizationMatrixTest.kt`, `JejuEndToEndTest.kt`, `ServerTestSupport.kt` | How a test starts a server on a temp DB with fake rates (and a movable clock when needed). |

### Ten likely questions
1. **How do you stop user A reading trip B?** Every trip route calls `requireMembership(tripId, userId)` in the same
   transaction as the work. Non-members get **404** (not 403), so they cannot even learn the trip exists.
   `AuthorizationMatrixTest` calls every trip route as an outsider.
2. **How are passwords stored?** bcrypt, cost 12, never logged or returned. Unknown emails still run a bcrypt check
   on a dummy hash, so response time does not reveal who has an account.
3. **What is in the JWT?** HS256, `sub` = user id, `ver` = token version, 7-day expiry. Changing the password bumps the
   version, so every other session dies at once. The secret is `JWT_SECRET` or a generated file (mode 600).
4. **Brute force?** In-memory sliding-window limiters: login 10 per 10 min per (address, email) → 429; registration 20,
   join codes 20 per user, password checks 10 per user.
5. **Why SQLite?** One file, no installation, enough for a class project and a demo; Exposed gives typed queries.
   WAL and `BEGIN IMMEDIATE` avoid the deadlock where two readers both try to upgrade to writers.
6. **What happens if the exchange-rate API is down?** The last cached table is served as `CACHE`; with no cache at
   all, a bundled table as `FALLBACK`. After a failure we wait 5 minutes before asking again. The source is stored with
   each expense and shown in the app.
7. **Two people edit the same expense?** The `PUT` re-reads the expense inside its write transaction and compares it
   with what it read before the rate lookup; any difference → `409 EXPENSE_CHANGED`. Be precise: this only catches a
   change that lands *during* one save. If A opens the form, B saves, then A saves, A's version wins (last write wins);
   requests carry no version number. It is listed as a known limit in `SELF_EVALUATION.md`.
8. **What happens to my trips if I delete my account?** Your participants keep their names but are unlinked. Trips you
   own go to the earliest-joined other member, or are deleted if there is none.
9. **Why does the server use `:core`?** The server is the authority: the app sends only the inputs (amount, mode,
   values), never shares, and the server computes and stores them with the same library the preview used.
10. **How is the server tested?** ~66 integration tests with Ktor's `testApplication`, each on a fresh temp database,
    with a fake rate source, and a movable clock (`MutableClock`) where time matters (token expiry, rate cache,
    limiters); `NettySmokeTest` and `scripts/smoke.sh` hit a real running server.

### Change this live
1. **Version in `/health`.** In `Application.kt` change `SERVER_VERSION = "1.0.0"` to `"1.0.1-live"`. Restart
   `scripts/demo.sh`, open `http://localhost:8080/health` in a browser: the new version is in the JSON. Restore.
2. **Show a test pinning a security rule.** In `users/UserService.kt` line 33, give the first limiter (login)
   `maxAttempts = 3`: `RateLimiter(clock, maxAttempts = 3)`. Run `./gradlew :server:test --tests '*AuthRoutesTest*'`:
   "login is rate limited per address and email" fails, because SPEC 7 says 10 attempts and the test pins it. Restore.
3. **Show authorization live.** With the demo server running, log in as `erwan@demo.splittrip`, copy the token from the
   response (`POST /api/v1/auth/login`, e.g. with the IDE's HTTP client), call `GET /api/v1/trips` with it and copy the
   `id` of *Jeju weekend*. Then register a new account (`POST /api/v1/auth/register`) and call
   `GET /api/v1/trips/{that id}` with the new token: `404 NOT_FOUND`. With Erwan's token: `200`. Say: "the server checks
   membership on every request, not the app."

---

## 리쥔이 — UI/UX and the Android app (`:app`)

### Reading list
| # | File | Be able to explain |
|---|---|---|
| 1 | `docs/DESIGN.md` | The visual system: black / white / one blue, Archivo, hairlines, no shadows; screen specs. |
| 2 | `app/.../ui/theme/` (`Color.kt`, `Type.kt`, `Dimens.kt`, `Motion.kt`) | Tokens; tabular figures for money; ease-out 150/200 ms; reduced motion followed live (D-053). |
| 3 | `app/.../ui/components/MoneyText.kt`, `BalanceBar.kt`, `ListRow.kt` | Money formatting with a true minus sign, spoken money for TalkBack (D-052), the diverging bar (solid = owed, outline = owes). |
| 4 | `app/.../AppContainer.kt`, `ui/nav/SplitTripRoot.kt` | Manual dependency injection; two NavHosts chosen by the session, so logging out drops everything (D-038). |
| 5 | `app/.../data/ApiClient.kt`, `SessionStore.kt`, `KeystoreSessionCipher.kt` | One HTTP client, `ApiResult` instead of exceptions, 401 → session end; token encrypted with an Android Keystore key (D-036, D-037). |
| 6 | `app/.../ui/expense/ExpenseForm.kt`, `ExpenseFormViewModel.kt`, `ui/format/AmountInput.kt` | Inputs kept as text, exact parsing, live preview with `:core`, remaining indicator (D-043). |
| 7 | `app/.../ui/trip/TripViewModel.kt`, `TripScreen.kt` and the 4 tabs | One snapshot for the four tabs, `busy` / `stale` / `locked` so a plan is never paid twice (D-043, D-045). |
| 8 | `app/.../ui/components/States.kt` | Skeleton, empty, error states; *Go back* instead of *Try again* after 404/403 (D-055). |
| 9 | `app/src/main/res/values*/strings.xml` | Every visible string is a resource; Korean 해요체 with no particles after names; French spacing (D-050). |
| 10 | `app/src/test/.../ui/Screenshots.kt`, `TripScreenshotTest.kt`, `JejuDemoPathTest.kt` | Roborazzi screenshot matrix into `docs/screenshots/`; the demo path through real ViewModels against the real server. |

### Ten likely questions
1. **Why Compose and not XML views?** Declarative UI: the screen is a function of the state, which fits one-way
   data flow (ViewModel `StateFlow` → screen → callbacks). It is also the current Android standard.
2. **How does the app know the shares before saving?** The form calls `:core`'s `ExpenseCalculator` on every
   keystroke, the same code the server runs on save, so the preview is exactly what will be stored.
3. **Where is the token stored?** In DataStore, as one AES-256-GCM blob whose key lives in the Android Keystore and
   cannot be exported. If the blob cannot be decrypted, the user is simply logged out.
4. **What happens on a 401?** The session ends and the signed-in navigation graph is thrown away, so no screen of the
   old session stays visible; Login says "Your session has ended".
5. **How do you handle errors and slow networks?** Every screen has loading (skeleton, no spinner), empty, error and
   success states; failures never crash; a write keeps the screen busy until the reload is done.
6. **Accessibility?** Every amount carries a spoken label in words ("minus 40,000 won", "moins 40 000 wons",
   "마이너스 40,000원"), each row is one TalkBack stop, all touch targets ≥ 48dp, contrast ≥ 4.5:1, the key screens hold
   at font scale 1.5 and on 320×640 screens, animations follow "Remove animations". Tested as semantics in JVM tests;
   try it once with TalkBack on the emulator before the demo, so you can say you did.
7. **Why never colour alone for owe / owed?** Colour-blind users and grayscale screens: each balance has a sign,
   a word (OWES / IS OWED) and a bar that is outlined or solid.
8. **How does the language switch work?** Android's per-app language API (`AppCompatDelegate.setApplicationLocales`),
   stored by the system; the choice is also saved to the profile.
9. **How do you test the UI without a phone?** Robolectric renders the composables on the JVM; Roborazzi saves PNGs
   for every screen in light / dark, font scale 1.0 / 1.5, small screen, Korean and French. `verifyRoborazziDebug` fails
   when a pixel changes unexpectedly.
10. **Why the black/white/blue look?** One accent (#3D5AFE) used only for primary actions and selection, so the
    eye goes to what matters; no gradients or shadows: an editorial look that does not look like a template.

### Change this live
1. **Change the accent colour and let the screenshot tests notice.** In `ui/theme/Color.kt` change the three
   `Color(0xFF3D5AFE)` (lines 27, 28, 39) to `Color(0xFFE91E63)`. Run `./gradlew :app:verifyRoborazziDebug`: it fails,
   names the screens that changed, and writes `*_compare.png` images (old, new, and the difference side by side). Open
   one. Then `git restore .`, and delete any `*_compare.png` that `git status` lists as untracked. Rehearse this one
   once before the demo day, because the full verification takes a few minutes.
2. **Change a sentence in three languages.** In `res/values/strings.xml`, `settle_headline` is a `<plurals>`: change
   its `other` item ("%d payments settle everything") to "%d payments and you are done", and the `other` item of the
   same plurals in `values-ko/` and `values-fr/`. Install with
   `./gradlew :app:installDebug`, open Settle up. Say: "no text is hard-coded in the screens." Restore.
3. **Slow the motion down to show it.** In `ui/theme/Motion.kt` set `MEDIUM_MS = 1000`. Install, open a trip: the
   fade + 8dp slide is now visible. Then on the phone: Settings › Accessibility › Remove animations: navigation becomes
   instant at once, without restarting the app. Restore.
