# SplitTrip

SplitTrip is a shared-trip expense app: friends record what each person paid during a trip, in any currency, and the app
tells them who owes whom with the **fewest possible payments**.

Native Android app (Kotlin, Jetpack Compose) backed by our own Ktor server and SQLite database — no BaaS, no
third-party split library: the money logic is ours, in `:core`.
Course project — Chung-Ang University, *Application Development for Mobile Computer*.

| Expenses | Settle up | Add expense | People |
|---|---|---|---|
| ![Expenses tab of the Jeju trip](docs/screenshots/trip_expenses_light.png) | ![Settle up: −40,000 / −10,000 / +50,000 and 2 payments](docs/screenshots/trip_settle_light.png) | ![Add-expense form](docs/screenshots/expense_add_light.png) | ![People tab with the invite code, dark theme](docs/screenshots/trip_people_dark.png) |

**Just want to run it?** See [HOW_TO_USE.md](HOW_TO_USE.md) (APK: `SplitTrip-v1.apk` at the repo root).

## What it does

- Accounts with email and password; trips with a base currency, members who join with an 8-character invite code.
  The trip owner can edit or delete the trip, and add, rename or remove people.
- Expenses in KRW, JPY, USD, EUR, GBP or CNY, split **equally, by exact amounts, by percent or by shares**; foreign amounts are
  converted once with a rate snapshot (automatic from a public exchange-rate API, or typed by hand).
- Balances per person and a **settle-up plan with the minimum number of payments**
  (the Jeju demo: 2 payments instead of 6). Payments can be marked as paid and the plan updates.
- Each trip card says where you stand ("You owe ₩40,000"); expenses are grouped by day with their category, and users
  can name their own categories; pull down to see what friends changed on their phones.
- Tap an expense for its details: the rate it was saved with and where that rate came from, and each person's share.
  A Stats tab shows spending by category and what each person paid against their share; the plan can be shared, a
  recorded payment undone, a rate typed by hand, and the whole trip exported as a CSV file for a spreadsheet. Expenses
  can be searched, carry a note and can be duplicated; *My trips* shows what you owe and get back across all trips.
  An edit made from an outdated copy is refused instead of overwriting a friend's change, and a save repeated after a
  lost answer never creates a duplicate.
- Light and dark theme (follows the system). The interface is in English.

## Architecture

```mermaid
flowchart LR
    subgraph Phone["Android app (:app)"]
        UI["Compose screens"] --> VM["AppViewModel"]
        VM --> Repo["ApiRepository"]
        Repo --> Client["ApiClient (Ktor + OkHttp)"]
        UI -. "live split preview" .-> CoreA[":core"]
    end
    subgraph Server["Ktor server (:server)"]
        Routes["REST routes /api/v1 + JWT auth"] --> Services["Services"]
        Services --> CoreS[":core (authority for all maths)"]
        Services --> DB[("SQLite via Exposed")]
        Services --> Rates["RateService (cache + fallback)"]
    end
    Client -- "JSON over HTTP" --> Routes
    Rates -- "at most every 6 h, cached in SQLite" --> ExtAPI["open.er-api.com"]
```

| Module | What it is |
|---|---|
| `core/` | Pure Kotlin/JVM library: money (`Long` minor units), the four split modes, currency conversion, balances, optimal settle-up, shared API DTOs. Checked against the oracle vectors in `docs/test-vectors/`. |
| `server/` | Ktor (Netty) REST server, SQLite through Exposed, bcrypt passwords, JWT auth, membership check on every trip route. |
| `app/` | Android app (Compose, Material 3 restyled to our design system), encrypted session storage, manual DI. |

More: `docs/SPEC.md` (product, API, money rules), `docs/API.md` (every route with examples), `docs/DESIGN.md`
(visual system), `docs/DECISIONS.md` (every decision and the chosen library versions).

## Requirements

- JDK 17 or newer on the `PATH` (Gradle provisions a JDK 17 toolchain itself).
- Android SDK with platform 37: set `sdk.dir` in `local.properties` (or `ANDROID_HOME`). Android Studio does both.
- An Android emulator (API 26+) or a phone with USB debugging.

## Run the demo (about 5 minutes)

**On a Mac, one command:** `scripts/mac-demo.sh --reset` starts the server with the demo data, the Android
emulator, installs the app and opens it (Noah's account gets the password in `NOAH_PASSWORD`, default `test1234`).
The steps below do the same by hand.

1. **Start the server with the demo data**

   ```bash
   scripts/demo.sh            # add --reset to start again from fresh demo data
   ```

   It listens on port 8080 (`PORT=…` to change it), stores data in `./data` and prints the URLs below.
   Demo accounts, all with the password `demo-1234`:

   | Email | Name | Trips |
   |---|---|---|
   | `erwan@demo.splittrip` | Erwan | Jeju weekend (KRW, 3 people) · Paris in spring (EUR, 4) · Busan MT (KRW, 5) |
   | `noah@demo.splittrip` | Noah | same trips |
   | `rijun@demo.splittrip` | 리쥔이 | same trips |

2. **Build the APK** for the way your device reaches the server:

   | Device | Command | Extra step |
   |---|---|---|
   | Android emulator | `scripts/build-apk.sh` | none — the app uses `http://10.0.2.2:8080/` |
   | Phone over USB | `scripts/build-apk.sh http://localhost:8080/` | `adb reverse tcp:8080 tcp:8080` |
   | Phone on the same Wi-Fi | `scripts/build-apk.sh http://<computer-LAN-IP>:8080/` | allow port 8080 in the firewall |

   The APK lands in `dist/SplitTrip-v1.apk`: the `demo` build type, i.e. release code (not debuggable, so it runs at
   full speed) signed with the Android SDK debug key (no keystore in the repository), allowed to use plain HTTP to the
   demo server.

3. **Install and log in**: `adb install -r dist/SplitTrip-v1.apk`, open SplitTrip, log in as `erwan@demo.splittrip`.
   The step-by-step demo path with expected results is in `docs/QA.md`.

Without the scripts: `SEED=true ./gradlew :server:run` and `./gradlew :app:installDemo -PapiBaseUrl=http://…/` (or `installDebug` while developing).

### Server settings (environment variables)

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | `8080` | HTTP port |
| `DATA_DIR` | `./data` | SQLite database and the generated JWT secret |
| `JWT_SECRET` | generated into `DATA_DIR/jwt.secret` | signing key, at least 32 characters |
| `SEED` | `false` | `true` creates the demo accounts and trips when the database is empty |
| `RATES_BASE_URL` | `https://open.er-api.com/v6/latest/` | exchange-rate API; built-in fallback rates when unreachable |
| `BCRYPT_COST` | `12` | password hashing cost (4–16) |

## Test

```bash
scripts/check.sh           # core + server + app unit tests, coverage gate, course-constraint checks
scripts/check.sh --full    # adds Android lint, the APK build, screenshot verification and an HTTP smoke test of the server
```

- `:core` — oracle test vectors (generated by `docs/reference/reference.py`), property tests, ≥ 95 % line coverage (Kover).
- `:server` — integration tests of every route: happy path, missing auth, validation errors, cross-trip access.
- `:app` — `ApiRepositoryServerTest` runs the demo path (sign in, trips, expenses in all modes, settle up, mark as paid,
  join with a code) through the repository every screen uses, against the real server in-process; `SplitMathTest` for
  the live preview; Roborazzi screenshot tests of every screen in light and dark (images in `docs/screenshots/`).
- Re-record screenshots after a UI change: `./gradlew :app:recordRoborazziDebug`.

## Team

| Member | Role |
|---|---|
| Erwan | Core logic: money, split modes, balances, settle-up algorithm, test vectors |
| Noah | Server: REST API, authentication, database, server tests |
| 리쥔이 | UI/UX and the Android app: the screens, navigation and visual style (built in `ray-DDcode/SplitTrip`, merged here with its history) |

## Credits

- Font: [Archivo](https://github.com/Omnibus-Type/Archivo) by Omnibus-Type, SIL Open Font License 1.1
  (`app/src/main/assets/licenses/archivo-OFL.txt`).
- Exchange rates: [open.er-api.com](https://www.exchangerate-api.com/docs/free) (ExchangeRate-API, free endpoint, attribution required).
- Libraries (Apache 2.0 unless noted): Kotlin, kotlinx.serialization, kotlinx.coroutines, Ktor, Exposed,
  sqlite-jdbc, Logback (EPL 1.0 / LGPL 2.1), favre bcrypt, Jetpack Compose, Material 3, AndroidX (Lifecycle,
  DataStore, AppCompat, Core SplashScreen), OkHttp; tests: JUnit 5 (EPL 2.0), JUnit 4 (EPL 1.0), Robolectric (MIT),
  Roborazzi, Kover.
