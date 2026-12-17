# How to use SplitTrip

SplitTrip has two parts that must both run:

- **the server** (Kotlin/Ktor + SQLite), which holds all the data;
- **the Android app** (`SplitTrip-v1.apk` at the root of this repository), which talks to the server.

The APK in the repository is built for the **Android emulator**: it calls the server at `http://10.0.2.2:8080/`,
which is the emulator's address for "the computer it runs on". For a real phone, see [section 5](#5-on-a-real-phone).

## 1. Requirements

| What | Why | How to check |
|---|---|---|
| JDK 17 or newer | runs the server (Gradle downloads everything else) | `java -version` |
| Android Studio (or the Android SDK) | emulator + `adb` | `adb version` |
| An emulator, API 26 or newer | runs the app | Android Studio → Device Manager → Create device |

No other setup: no database to install, no account to create, no API key. The exchange-rate API is optional
(built-in fallback rates are used offline).

## 2. Start the server

From the repository root:

```bash
scripts/demo.sh            # macOS / Linux
```

The first start takes a minute or two (Gradle downloads its dependencies). The server is ready when it prints
its URLs. Check it in a browser: <http://localhost:8080/api/v1/health> should answer with `"status":"ok"`.

- `scripts/demo.sh --reset` starts again from fresh demo data.
- Windows (or without the script): `SEED=true ./gradlew :server:run` (PowerShell: `$env:SEED="true"; .\gradlew.bat :server:run`).
- Leave this terminal open. `Ctrl+C` stops the server. Data is kept in `./data`.

## 3. Install the app on the emulator

1. Start an emulator (Android Studio → Device Manager → ▶).
2. Install the APK, in a second terminal:

   ```bash
   adb install -r SplitTrip-v1.apk
   ```

   Or drag and drop `SplitTrip-v1.apk` onto the emulator window.
3. Open **SplitTrip** from the emulator's app list.

**macOS shortcut:** `scripts/mac-demo.sh --reset` does sections 2 and 3 in one command (server, emulator, app
built and opened).

## 4. Log in and try it

Demo accounts (created by the server on first start), password `demo-1234`:

| Email | Name |
|---|---|
| `erwan@demo.splittrip` | Erwan |
| `noah@demo.splittrip` | Noah |
| `rijun@demo.splittrip` | 리쥔이 |

They share three trips: *Jeju weekend* (KRW, 3 people), *Paris in spring* (EUR, 4), *Busan MT* (KRW, 5).
You can also tap **New here? Create an account** and start from an empty trip list.

A short tour:

1. **Trips** — every trip with its total and your balance; the top card sums up all your trips.
2. Open **Jeju weekend** → **Expenses** tab: who paid what, by day. Search with the magnifier. Tap an expense for
   its detail (split, exchange rate used, note).
3. **+** — add an expense: amount, currency (converted with the rate of the day), who paid, split equally,
   by shares, by percentage or by exact amounts.
4. **People** tab — members and their balances; **Invite someone** adds a member by email.
5. **Settle up** tab — the fewest payments that settle everyone. Tap **Mark as paid** to record one (**Undo** to
   cancel it), or **Share** the plan as text.
6. **Stats** tab — spending by category, and what each person paid for the group vs. their own share.
   **Export to a spreadsheet (CSV)** shares the whole trip as a CSV file.

Log in as a second account on another emulator (or after logging out) to see the same trip from the other side:
every screen comes from the server.

## 5. On a real phone

The APK in the repository cannot reach the server from a phone. Rebuild it with the address the phone can use
(needs the Android SDK, as above):

| Phone connected by | Build | Then |
|---|---|---|
| USB cable (USB debugging on) | `scripts/build-apk.sh http://localhost:8080/` | `adb reverse tcp:8080 tcp:8080` |
| Same Wi-Fi as the computer | `scripts/build-apk.sh http://<computer-LAN-IP>:8080/` | allow port 8080 in the firewall |

Install the new file with `adb install -r dist/SplitTrip-v1.apk`.

## 6. Troubleshooting

| Symptom | Fix |
|---|---|
| The app says it cannot reach the server | The server is not running, or not on port 8080: check <http://localhost:8080/api/v1/health> on the computer. |
| `adb: command not found` | Use the full path: `~/Library/Android/sdk/platform-tools/adb` (macOS), `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe` (Windows). |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | An older build with another signature is installed: `adb uninstall com.splittrip.app`, then install again. |
| Login refused for a demo account | The database was created without demo data: restart with `scripts/demo.sh --reset`. |
| Port 8080 already used | `PORT=8081 scripts/demo.sh` and rebuild the APK with `scripts/build-apk.sh http://10.0.2.2:8081/`. |
| Exchange rates marked *fallback* | No internet on the computer: built-in rates are used; everything else works. |

More: [README.md](README.md) (architecture, tests), [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) (demo walkthrough),
[docs/API.md](docs/API.md) (server API).
