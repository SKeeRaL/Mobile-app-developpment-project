# SplitTrip

SplitTrip is a shared-trip expense app: friends record what each person paid during a trip, in any currency, and the app
tells them who owes whom with the **fewest possible payments**.

Native Android app (Kotlin, Jetpack Compose) backed by our own Ktor server and SQLite database — no BaaS, no
third-party split library: the money logic is ours, in `:core`.
Course project — Chung-Ang University, *Application Development for Mobile Computer*.

| Expenses | Balances | Settle up | Add expense |
|---|---|---|---|
| ![Expenses tab of the Jeju trip](docs/screenshots/trip_expenses_light_1.0.png) | ![Balances tab: −40,000 / −10,000 / +50,000](docs/screenshots/trip_balances_light_1.0.png) | ![Settle-up tab: 2 payments settle everything](docs/screenshots/trip_settle_light_1.0.png) | ![Add-expense form](docs/screenshots/add_expense_light_1.0.png) |

## What it does

- Accounts with email and password; trips with a base currency, members who join with an 8-character invite code.
  The trip owner can edit or delete the trip, and add, rename or remove people.
- Expenses in KRW, JPY, USD, EUR, GBP or CNY, split **equally, by exact amounts, by percent or by shares**; foreign amounts are
  converted once with a rate snapshot (automatic from a public exchange-rate API, or typed by hand).
- Balances per person, spending by category, and a **settle-up plan with the minimum number of payments**
  (the Jeju demo: 2 payments instead of 6). Payments can be marked as paid and the plan updates.
- English, Korean and French (switchable in the app), light and dark theme (or follow the system), layouts that hold at
  font scale 1.5 and on 320 × 640 dp screens.
- TalkBack support: amounts are read as words in the app's language ("minus 40,000 won", "moins 40 000 wons"), each row
  and balance is one spoken sentence, every icon button has a label, and the keyboard's Next walks the expense form in order.

## Architecture

```mermaid
flowchart LR
    subgraph Phone["Android app (:app)"]
        UI["Compose screens"] --> VM["ViewModels"]
        VM --> Repo["Repositories"]
        Repo --> Client["ApiClient (Ktor + OkHttp)"]
        VM -. "live split preview" .-> CoreA[":core"]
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
- `:app` — ViewModel and formatting tests, Roborazzi screenshot tests of every screen (light/dark, font scale 1.0/1.5,
  small screen; images in `docs/screenshots/`), and `JejuDemoPathTest`, which runs the QA demo path through the app's
  ViewModels against the real server in-process.
- Re-record screenshots after a UI change: `./gradlew :app:recordRoborazziDebug`.

## Team

| Member | Role |
|---|---|
| Erwan | Core logic: money, split modes, balances, settle-up algorithm, test vectors |
| Noah | Server: REST API, authentication, database, server tests |
| 리쥔이 | UI/UX and the Android app: design system, screens, accessibility |

## Credits

- Font: [Archivo](https://github.com/Omnibus-Type/Archivo) by Omnibus-Type, SIL Open Font License 1.1
  (`app/src/main/assets/licenses/archivo-OFL.txt`).
- Exchange rates: [open.er-api.com](https://www.exchangerate-api.com/docs/free) (ExchangeRate-API, free endpoint, attribution required).
- Libraries (Apache 2.0 unless noted): Kotlin, kotlinx.serialization, kotlinx.coroutines, Ktor, Exposed,
  sqlite-jdbc, Logback (EPL 1.0 / LGPL 2.1), favre bcrypt, Jetpack Compose, Material 3, AndroidX (Navigation, Lifecycle,
  DataStore, AppCompat, Core SplashScreen), OkHttp; tests: JUnit 5 (EPL 2.0), JUnit 4 (EPL 1.0), Robolectric (MIT),
  Roborazzi, Kover.
