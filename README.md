# SplitTrip

SplitTrip is a shared-trip expense app: friends record what each person paid during a trip, in any currency, and the app
tells them who owes whom with the **fewest possible payments**.

Native Android app (Kotlin, Jetpack Compose) backed by our own Ktor server and SQLite database.
Course project — Chung-Ang University, *Application Development for Mobile Computer*.

## Modules

| Module | What it is |
|---|---|
| `core/` | Pure Kotlin/JVM library: money, split modes, currency conversion, balances, optimal settle-up, shared API DTOs. |
| `server/` | Ktor (Netty) REST server, SQLite through Exposed, JWT auth. Uses `:core` as the authority for all maths. |
| `app/` | Android app (Compose, Material 3 restyled). Uses `:core` to preview splits live. |

## Requirements

- JDK 17 or newer on the `PATH` (Gradle provisions a JDK 17 toolchain automatically).
- Android SDK with platform 37 (set `sdk.dir` in `local.properties` or `ANDROID_HOME`).

## Build and test

```bash
./gradlew :core:test :server:test        # logic and server tests
./gradlew :app:assembleDebug             # debug APK in app/build/outputs/apk/debug/
scripts/check.sh --full                  # the full project quality gate
```

## Run

Server and app run instructions arrive with milestones M2–M5 (see `docs/PLAN.md`).

## Documentation

- `docs/SPEC.md` — product, API, data model, money rules
- `docs/DESIGN.md` — visual system
- `docs/DECISIONS.md` — decisions and chosen versions

## Credits

Fonts and third-party libraries are listed here once they are added (fonts ship under the SIL Open Font License).
