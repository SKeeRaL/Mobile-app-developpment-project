# SplitTrip — Architecture

How the three modules fit together, how one expense travels from the keyboard to the settle-up plan, and the three
decisions that are not obvious from the code. The rules themselves are in `docs/SPEC.md` (section 4 is normative). Every
smaller choice is in `docs/DECISIONS.md` under its `D-NNN` number.

## 1. Modules

```mermaid
flowchart TB
    subgraph app[":app — Android (Compose)"]
        direction TB
        ui["ui/ screens + AppViewModel<br/>(Compose state)"] --> data["data/ SplitTripRepository → ApiRepository,<br/>ApiClient (Ktor client + OkHttp),<br/>SessionStore (DataStore + Keystore)"]
    end
    subgraph server[":server — Ktor (Netty)"]
        direction TB
        routes["routes /api/v1 + JWT"] --> services["services<br/>(membership check first)"] --> repos["repositories<br/>(Exposed DSL)"] --> sqlite[("SQLite file<br/>DATA_DIR/splittrip.db")]
        services --> rates["RateService<br/>cache + fallback"]
    end
    core[":core — pure Kotlin/JVM<br/>money, splits, conversion, balances,<br/>settle-up, text rules, API DTOs"]
    ui -. "live preview + client checks" .-> core
    data -- "DTOs" --> core
    services -- "authority for every number" --> core
    routes -- "DTOs" --> core
    data == "JSON over HTTP" ==> routes
    rates == "HTTPS, at most every 6 h" ==> ext["open.er-api.com"]
```

| Module | Depends on | Contains | Never contains |
|---|---|---|---|
| `core/` | kotlinx.serialization only | `Money.distribute`, `SplitCalculator`, `RateConverter`, `ExpenseCalculator`, `BalanceCalculator`, `SettlementPlanner`, `TextRules`, `ValidationError`, `api/Dtos.kt` + `ApiJson` | I/O, Android, Ktor, `Double`/`Float` (`scripts/check.sh` fails if one appears outside a comment) |
| `server/` | `:core`, Ktor, Exposed, sqlite-jdbc, bcrypt | HTTP, auth, authorization, persistence, exchange rates, demo seed | its own maths: every share, conversion, net and plan comes from `:core` |
| `app/` | `:core`, Compose, Ktor client | screens, design system, formatting, the session | its own maths: the live preview calls the same `:core` functions as the server |

**Why a shared `:core`.** The app must show each person's share *while the user types*, and the server must store exactly
that share. Two implementations would disagree on a rounding unit sooner or later. With one library, a form the app
accepts is one the server accepts (D-008, D-043). The server stays the authority: the app never sends shares, only the
inputs (amount, mode, per-person values), and the server recomputes everything.

### Package map

| Where | What to look at |
|---|---|
| `core/.../Money.kt` | `distribute` — largest remainder with `BigInteger` products (SPEC 4.2) |
| `core/.../SplitCalculator.kt` | the four modes, typed validation errors (`Validated<T>`, D-017) |
| `core/.../RateConverter.kt` | `toBaseMinor` — `BigDecimal`, one `HALF_UP` rounding at the end (SPEC 4.4) |
| `core/.../BalanceCalculator.kt` | nets from stored snapshots, Σ = 0 asserted; `naiveTransferCount` |
| `core/.../SettlementPlanner.kt` | greedy, optimal (bitmask DP), `savedCount` |
| `server/.../Application.kt`, `ServerContext.kt` | Ktor module, manual wiring, seed |
| `server/.../trips/Membership.kt` | `requireMembership` — the one authorization gate of every trip route |
| `server/.../expenses/ExpenseService.kt` | validation → rate quote → `ExpenseCalculator` → stored snapshot |
| `server/.../ledger/` | balances, settlement, summary — loads snapshots, calls `:core` |
| `server/.../rates/RateService.kt` | LIVE / CACHE / FALLBACK logic |
| `app/.../AppContainer.kt` | manual dependency injection (no Hilt) |
| `app/.../data/ApiClient.kt` | one HTTP stack, `ApiResult` instead of exceptions, 401 → session end |
| `app/.../ui/screens/`, `ui/AppViewModel.kt` | 리쥔이's screens and their one ViewModel (back stack of `Screen`s) |
| `app/.../data/SplitTripRepository.kt` | the interface the screens use; `FakeRepository` (memory) and `ApiRepository` (server) |
| `app/.../data/ApiRepository.kt` | UI models ↔ wire format; split values → integers; reads the trip back after each change |
| `app/.../data/SplitMath.kt` | the live preview through `:core`'s `SplitCalculator` |

## 2. Data flow: one expense, end to end

```mermaid
sequenceDiagram
    actor U as User
    participant F as ExpenseEditScreen + ApiRepository (:app)
    participant C as :core
    participant S as ExpenseService (:server)
    participant R as RateService
    participant DB as SQLite
    participant L as LedgerService (:server)

    U->>F: types "24", EUR, Percent 50/25/25
    F->>F: Currency.parseMinor: text → 2400 minor units (exact, never rounded)
    F->>C: SplitMath → SplitCalculator.split(2400, PERCENT, {5000, 2500, 2500})
    C-->>F: shares €12.00 / €6.00 / €6.00 (preview)
    U->>F: Save
    F->>S: POST /trips/{id}/expenses {amountMinor 2400, currency EUR, mode PERCENT, splits [5000, 2500, 2500]}
    S->>DB: requireMembership(trip, user) — 404 if not a member
    S->>R: quote(EUR → KRW)
    R-->>S: rate + source (LIVE / CACHE / FALLBACK), or MANUAL if the user typed one
    S->>C: ExpenseCalculator.compute(…, quoted rate)
    S->>DB: one transaction: expense row (rate, rate_source, base_amount_minor) + expense_splits (share, base share)
    S-->>F: 201 ExpenseDto
    F->>S: GET the trip and its expenses (the screen shows what was stored)
    F->>L: (Settle up tab) GET balances and settlement in parallel
    L->>DB: load stored snapshots (no rate is read again)
    L->>C: BalanceCalculator.nets → SettlementPlanner.plan
    L-->>F: nets, transfers, naiveCount, savedCount
```

Points worth knowing:

- **Exact on the way out.** The amount is parsed with `BigDecimal` into minor units; per-person values become minor
  units, basis points or whole shares, and a value that does not fit (too many decimals, 1.5 shares) is an error, not a
  rounding (D-062).
- **The rate lookup is outside the write transaction.** The provider can take up to 5 s, and SQLite transactions must
  stay short. The service reads the trip's base currency, asks for the quote, then re-checks the trip and the expense
  inside the write transaction (`409 TRIP_CHANGED`, `409 EXPENSE_CHANGED`; D-031, D-032).
- **Read back after every write.** After a change the repository reads the trip and its expenses back from the server;
  the Settle up tab reloads balances and the plan after each change and after *Mark as paid* (D-062).
- **Errors are values.** `:core` returns `Validated.Invalid(error)` with the request field. The server turns it into the
  SPEC 6 error body (`400 VALIDATION`, `fields`). The app's `ApiClient` returns `ApiResult.Err`;
  `ApiRepository` turns it into a message that `AppViewModel` shows under the form.

## 3. Security and authorization

- Passwords: bcrypt (cost 12, 4 in tests), 8 characters to 71 UTF-8 bytes. Unknown emails still pay a dummy bcrypt
  check, so response time does not reveal which emails exist (D-023).
- JWT HS256, 7 days. The `ver` claim is checked against `users.token_version`, so changing the password kills every
  other session (D-026). The secret comes from `JWT_SECRET`, or is generated once into `DATA_DIR/jwt.secret` (mode 600).
- **Every trip route starts with `requireMembership(tripId, userId)`**, inside the same transaction as the work. A
  non-member gets `404`, the same answer as for a trip that does not exist, so the existence of a trip never leaks. Then
  `requireOwner()` (trip edit/delete, remove person, new invite code) or `requireCreatorOrOwner()` (edit or delete an
  expense, delete a payment; payments cannot be edited) answers `403`. `AuthorizationMatrixTest` calls every trip route as an outsider (404) and without a token (401), checks
  that a member of two trips cannot reach one trip's items through the other's URL, and checks the owner-only and
  creator-or-owner rules.
- Limits: in-memory rate limiters (login, registration, password checks, join codes), 64 KB bodies, text rules shared
  with the app through `core/TextRules` (no control or bidi characters in names; D-027, D-045).
- On the phone: the token and the user are one AES-256-GCM blob in DataStore, under a non-exportable Android Keystore key
  (D-037). `allowBackup=false`. Plain HTTP is allowed only in the debug and `demo` builds; `release` is HTTPS-only.

## 4. The three non-obvious decisions

### 4.1 Integer money (D-005, SPEC 4.1–4.3)

**Decision.** Every amount is a `Long` in the currency's *minor unit* (won for KRW, cents for EUR). Rates are
`BigDecimal` and travel as decimal **strings** in JSON (D-016). No `Double` or `Float` anywhere near money;
`scripts/check.sh` fails if one appears in `:core`'s main code outside a comment.

**Why.** `0.1 + 0.2 != 0.3` in binary floating point. A debt that ends up as `−0.000000001` instead of `0` breaks the
settle-up plan, and two devices could round the same expense differently. With integers, rounding happens at exactly
one place, under one rule.

**The rule: largest remainder.** Splitting ₩100,000 between three people cannot give three equal integers. `distribute`
gives each person `floor(total · w / W)` and hands the leftover units, one each, to the largest remainders. Ties go to
the smaller participant id:

| Person (id order) | Exact share | Floor | Remainder | Leftover unit | Share |
|---|---|---|---|---|---|
| a | 33,333.33… | 33,333 | 1 | +1 (tie, smallest id) | **33,334** |
| b | 33,333.33… | 33,333 | 1 | — | **33,333** |
| c | 33,333.33… | 33,333 | 1 | — | **33,333** |

The shares always add up to the total, and the result is the same on every device and on the server. The products
`total · w` use `BigInteger`, because ₩10^12 × 10,000 basis points overflows a `Long`.

### 4.2 The rate snapshot (D-006, D-018, D-028, D-029, SPEC 4.4)

**Decision.** When an expense in a foreign currency is saved, the server stores three things with it: the `rate` (units
of base currency per 1 unit of the expense currency), its `rate_source` (`LIVE`, `CACHE`, `FALLBACK`, `MANUAL`, or `NONE`
for a base-currency expense) and the converted `base_amount_minor`, plus each person's base share. These are **never
recomputed**. Balances are built from the stored base shares only. `BalanceCalculator` does not even receive rates.

**Why.** If balances used today's rate, the debts of a trip would move every day with the exchange market, and a
settled trip could become unsettled overnight. The amount you owe for the dinner in Paris is the one fixed when the
dinner was recorded, the same for everyone. (The rate is the latest one at that moment, not a historical rate for the
expense's date: no free keyless API gives reliable historical KRW rates; D-029.)

**Worked example** (trip in KRW, €24.00 split 50 / 25 / 25, rate `1523.37`):

1. Shares in EUR: `distribute(2400, {5000, 2500, 2500})` = €12.00 / €6.00 / €6.00.
2. Base total: `24.00 × 1523.37 = 36,560.88` → `HALF_UP` → **₩36,561**. This is the only rounding, done at the end.
3. Base shares: `distribute(36561, {1200, 600, 600})` → floors 18,280 / 9,140 / 9,140 (sum 36,560), and the one leftover
   won goes to the largest remainder → **₩18,281 / ₩9,140 / ₩9,140**, which adds up to ₩36,561.

**Where rates come from.** `RateService` calls `open.er-api.com` (one keyless public API, one request returns every
currency against USD, cross rates computed with `BigDecimal`). It keeps the table for 6 h in memory and in the
`rate_cache` table. When the provider is down, it serves the last cache (`CACHE`), or a bundled table (`FALLBACK`).
After a failure it waits 5 minutes before trying again, so a dead provider does not slow every request. The user can
always type the rate (`MANUAL`). The form shows the source, and the expense detail shows what was stored.

**Edits.** `PUT` keeps the stored rate unless the currency or the date changes, or a manual rate is given (SPEC 6). The
base currency of a trip is locked once it has an expense or a payment (`409 BASE_CURRENCY_LOCKED`, D-020), because
stored base amounts cannot be converted again.

### 4.3 Optimal settle-up (D-007, SPEC 4.6)

**Problem.** Given the nets (positive = is owed, negative = owes, Σ = 0), find the fewest payments that bring everyone
to zero.

**Key fact.** If the `m` people with a non-zero net can be split into `k` groups that each sum to zero, each group
settles alone with (size − 1) payments, so `m − k` in total. Fewer is impossible: draw any valid plan as a graph (people
= nodes, payments = edges). Money only moves along edges, so each connected component sums to zero, and a connected
component of `s` people needs at least `s − 1` edges. A plan with `c` components therefore has at least `m − c`
payments, and `c` is at most the largest number of zero-sum groups. (A plan may route money through someone whose
net is 0. That only adds nodes, and edges ≥ nodes − components still holds, so the bound does not move.) So **minimum payments = m − (maximum number of
zero-sum groups)**. Finding that maximum is NP-hard in general (it contains subset-sum), but `m` is small on a trip.

**Algorithm** (`SettlementPlanner.optimal`, O(3^m), used when m ≤ 12, greedy above that):

1. Sort the non-zero people by id. For every subset (bitmask) compute its sum incrementally:
   `total[mask] = total[mask without lowest bit] + value[lowest bit]`.
2. For each zero-sum subset, try every split into two zero-sum parts that contain its lowest member (so each split is
   seen once): `groups[mask] = max(1, groups[sub] + groups[rest])`.
3. Rebuild the best partition from the stored splits and run the greedy rule inside each group (largest debtor pays
   largest creditor, ties by id). Output is sorted by `(from, to)`, so the plan is deterministic.

**Example where it matters.** The oracle vectors contain a case where greedy is strictly worse. The property tests check
optimal ≤ greedy on random cases, and optimal = brute force for m ≤ 7. A small example by hand, with nets
A +6, B +4, C −3, D −3, E −4:

| Strategy | Payments |
|---|---|
| Greedy (largest with largest) | E→A 4, C→B 3, D→A 2, D→B 1 — **4 payments** |
| Optimal (groups {B, E} and {A, C, D}) | E→B 4, C→A 3, D→A 3 — **3 payments** |

**"Saves N payments".** `naiveCount` is what settling expense by expense would cost: for each expense, the number of
people with a share who are not the payer. In the Jeju demo, 3 expenses × 2 others = 6 payments. The optimal plan needs
2 (Erwan → 리쥔이 ₩40,000, Noah → 리쥔이 ₩10,000), so the app says *Saves 4 payments*. `savedCount` is clamped at 0
(a trip with only payments has `naiveCount` 0; D-020).

## 5. How correctness is checked

| Layer | Evidence |
|---|---|
| Money rules | `docs/reference/reference.py` (independent Python oracle) → `docs/test-vectors/vectors.json`. `VectorsTest` compares **every** field, transfer order included. `PropertyTest`: 10,000 seeded random cases per property (shares sum, Σ net = 0, the plan settles everything, ≤ m − 1 transfers, optimal ≤ greedy, optimal = brute force for m ≤ 7). `HandComputedTest` pins the worked examples of section 4. Kover ≥ 95 % line coverage, enforced. |
| Server | `testApplication` integration tests on a temp SQLite per test: every route's happy path, auth failures, validation, cross-trip access (`AuthorizationMatrixTest`), the Jeju scenario over HTTP (`JejuEndToEndTest`), the seed (`DemoSeedTest`), the real Netty engine (`NettySmokeTest`), plus `scripts/smoke.sh` with curl against the installed distribution. |
| App | `ApiRepositoryServerTest`: the demo path (sign in, trips, all split modes, settle up, mark as paid, join with a code, session end) through the repository the screens use and the real HTTP client, against the real server in-process; `SplitMathTest` (preview); `ApiClientTest`, `SessionStoreTest`; Roborazzi screenshots of every screen in light and dark in `docs/screenshots/`. |
| Constraints | `scripts/check.sh`: no BaaS dependency, no `Double`/`Float` in `:core`, no ignored source file, no secret in tracked files. |

## 6. Runtime and build

- Server: `./gradlew :server:run` (or `scripts/demo.sh`), port 8080, data in `./data`. It migrates the schema on start
  (`schema_version` + ordered migrations), with WAL mode and `BEGIN IMMEDIATE` transactions (D-025).
- App: `BuildConfig.API_BASE_URL`, default `http://10.0.2.2:8080/` (emulator), set with `-PapiBaseUrl=…`. Three build
  types: `debug` (development), `demo` (release code, not debuggable, debug-signed, plain HTTP allowed: the APK we hand
  in; D-056), `release` (HTTPS only).
- Versions: `gradle/libs.versions.toml`, chosen and checked in D-011 (Gradle 9.7.1, AGP 9.5.3, Kotlin 2.4.21, Ktor 3.6.2,
  Exposed 1.6.1, Compose BOM 2026.11.01, JDK 17 toolchain, minSdk 26, targetSdk 37).
