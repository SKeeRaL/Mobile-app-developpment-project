# SplitTrip — manual QA: the 12-step demo path

This is the path shown in the demo. Each step says what to do and what you must see. Run it on an emulator (or a phone
with `adb reverse tcp:8080 tcp:8080`) before every demo; it takes about 6 minutes.
The same numbers are checked automatically: `docs/test-vectors/vectors.json` (`jeju_deck_example`, `:core` tests), the
server's `JejuEndToEndTest`, and `app/src/test/.../JejuDemoPathTest.kt`, which runs steps 2–12 through the app's real
ViewModels and HTTP client against the real server started in-process (everything except the composables).

## Setup
- Server: `scripts/demo.sh --reset` (fresh demo data; prints the URLs and the three demo accounts, password `demo-1234`).
- App: install the demo APK (`./gradlew :app:installDemo`, or `dist/SplitTrip-v1.apk` from `scripts/build-apk.sh`). The emulator reaches the
  server at `http://10.0.2.2:8080/` (default `API_BASE_URL`).
- Phone in English, light theme, font size default. Clear the app's data if it was used before.

## Steps

| # | Do | Expect |
|---|---|---|
| 1 | Open the app. | Welcome: “Split trip costs, fairly.”, blue rule, *Create account* (black) and *Log in* (outlined). |
| 2 | *Create account*: name `Erwan`, a new email (e.g. `erwan+qa@demo.splittrip`), password `demo-1234`, submit. | Trips screen, empty state “No trips yet.”, accent *New trip*, *Join with a code*, initials square “E” top right. |
| 3 | *New trip*: name `Jeju weekend`, currency **KRW**, dates 12 → 15 of a month, add `Noah` and `리쥔이`, *Create trip*. | The trip opens on **Expenses**: header “TRIP · KRW / Jeju weekend”, empty state “No expenses yet.”, accent *Add expense* pinned at the bottom. Back goes to Trips (not to the form). |
| 4 | *Add expense*: amount `30000`, title `Taxi from the airport`, category *Transport*, paid by **Erwan**, split between all three, *Equal*. Watch the per-person shares while typing. | Shares update live: ₩10,000 each; no rate row (KRW is the trip currency). *Save expense* returns to the list with the taxi under its day header. |
| 5 | *Add expense*: `60000`, `Black pork dinner`, *Food*, paid by **Noah**, equal. | ₩20,000 each in the preview; the list shows it with “Paid by Noah”. |
| 6 | *Add expense*: `120000`, `Hotel, two nights`, *Lodging*, paid by **리쥔이**, equal. | ₩40,000 each; the list has 3 expenses; filter chips All / Food / Transport / Lodging appear and filter the list. |
| 7 | Open **Balances**. | TOTAL SPENT · KRW **₩210,000**. Erwan (you) **−₩40,000 YOU OWE** (outlined bar to the left), Noah **−₩10,000 OWES**, 리쥔이 **+₩50,000 IS OWED** (solid bar to the right). By category: Lodging 57 %, Food 29 %, Transport 14 %. |
| 8 | Open **Settle up**. | “**2 payments settle everything**”, “Saves **4** payments versus paying each expense separately.” Transfers (their order depends on the people's ids, so it can differ between runs): “Erwan pays 리쥔이 **₩40,000**”, “Noah pays 리쥔이 **₩10,000**”, each with *Mark as paid*. (Settling expense by expense would need 6 payments.) |
| 9 | *Share plan*. | The system share sheet opens with “Jeju weekend: settle-up plan” and one line per transfer. Cancel it. |
| 10 | *Mark as paid* on “Erwan pays 리쥔이” → confirm *Mark as paid*. Then the same for Noah. | Snackbar “Payment recorded.” each time; the plan shrinks to 1 then to “**All settled.**”; PAYMENTS RECORDED lists both. Balances show everyone SETTLED. Back on Trips the row says SETTLED. |
| 11 | Currency and split modes: open an expense → *Edit expense* → change currency to **EUR** (amount `24.00`), mode **Percent** with 50 / 25 / 25, save. Open it again. | The form shows the rate row “1 EUR = … KRW · live rate · date” and the converted total; REMAINING reaches 0 %. The detail shows €24.00, the KRW amount, each share with its percent, and “Exchange rate … Live rate, kept with this expense”. Balances and the plan change accordingly. |
| 12 | **People** tab: note the invite code, *Copy*. Log out (profile square → *Log out*), log in as `rijun@demo.splittrip` / `demo-1234`, *Join with a code*, paste the code, *Find trip*, under “Who are you in this trip?” choose **리쥔이**, *Join trip*. | Join shows “Jeju weekend · 12–15 … · 3 people” and lists Noah and 리쥔이 (not Erwan, already joined). After joining, the trip opens; People shows 리쥔이 “(you) · Has joined”; Balances shows 리쥔이 as “(you)”. |

## Also check before a demo (2 minutes)
- Profile: switch theme to *Dark* — every screen follows; switch back to *System*.
- Profile: switch language to *한국어*, then *Français* — the app restarts its screen in that language (tabs read 지출 · 잔액 ·
  정산 · 참여자, then Dépenses · Soldes · Régler · Membres; amounts show `₩40 000` in French); back to *System*. The launcher
  shows the black icon with the split square; on Android 13+ with themed icons on, the outlined monochrome version.
- Kill the server while on the trip screen, pull to refresh: the content stays, a snackbar says the server can’t be reached;
  restart it, pull again: fresh data. On a first load with the server down: an error state with *Try again*.
- Seeded trips (log in as `erwan@demo.splittrip`): **Jeju weekend** shows −40,000 / −10,000 / +50,000 and a 2-payment plan;
  **Paris in spring** has EUR + KRW expenses in all four modes and one partial payment; **Busan MT** has a USD expense.
