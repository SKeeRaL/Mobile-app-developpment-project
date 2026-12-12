# SplitTrip — manual QA: the 12-step demo path

This is the path shown in the demo. Each step says what to do and what you must see. Run it on an emulator (or a phone
with `adb reverse tcp:8080 tcp:8080`) before every demo; it takes about 6 minutes.
The same numbers are checked automatically: `docs/test-vectors/vectors.json` (`jeju_deck_example`, `:core` tests), the
server's `JejuEndToEndTest`, and `app/src/test/.../ApiRepositoryServerTest.kt`, which runs this path through the app's
repository (the one every screen uses) and HTTP client against the real server started in-process (everything except
the composables, which `ScreensScreenshotTest` renders).

## Setup
- Server: `scripts/demo.sh --reset` (fresh demo data; prints the URLs and the three demo accounts, password `demo-1234`).
- App: install the demo APK (`./gradlew :app:installDemo`, or `dist/SplitTrip-v1.apk` from `scripts/build-apk.sh`). The emulator reaches the
  server at `http://10.0.2.2:8080/` (default `API_BASE_URL`).
- Phone in English, light theme, font size default. Clear the app's data if it was used before.

## Steps

| # | Do | Expect |
|---|---|---|
| 1 | Open the app. | Sign-in screen: "Split**Trip**" (Trip in blue), *Welcome back*, Email, Password, *Sign in*, *New here? Create an account*. |
| 2 | *Create an account*: name `Erwan`, a new email (e.g. `erwan+qa@demo.splittrip`), password `demo-1234`, home currency **₩ KRW**, *Sign up*. | *My trips* with "No trips yet", *Join* and the avatar "E" top right, *+ New trip*. |
| 3 | *+ New trip*: name `Jeju weekend`, settle up in **₩ KRW**, *Save*. | The trip opens on **Expenses**: "No expenses yet". **People** lists Erwan only, with the INVITE CODE card. |
| 4 | **People** → *+ Invite*: `Noah`, *Add*; again for `리쥔이`. | Both listed with "No account yet" and *Remove*. |
| 5 | **Expenses** → *+ Add expense*: `Taxi from the airport`, `30000`, ₩ KRW, *Transport*, paid by **Erwan**, *Equal*, everyone ticked. | ₩10,000 shown next to each person while typing; *Date* says Today. *Add expense* returns to the list under today's header: "Erwan paid · Transport · Equal split". |
| 6 | *Add expense*: `Black pork dinner`, `60000`, *Food*, paid by **Noah**, equal. | ₩20,000 each in the preview. |
| 7 | *Add expense*: `Hotel by the sea`, `120000`, *Lodging*, paid by **리쥔이**, equal. | Total spent **₩210,000**, 3 expenses. |
| 8 | **Settle up**. | BALANCES IN KRW: 리쥔이 *gets back ₩50,000*, Noah *owes ₩10,000*, Erwan *owes ₩40,000*. WHO PAYS WHOM: Erwan → 리쥔이 ₩40,000, Noah → 리쥔이 ₩10,000. "2 payments instead of 6 …". |
| 9 | *Mark as paid* on Erwan → 리쥔이 → confirm. | Toast "Payment recorded"; Erwan is *settled*, one payment left. |
| 10 | **Expenses** → tap the taxi → change currency to **€ EUR**, amount `24`, split **Percent** 50 / 25 / 25, *Save changes*. | While the percentages do not add up to 100 an error line says so. Saved: the row shows €24.00 and "≈ ₩…" (converted with the server's rate, kept with the expense). Settle up changes accordingly. |
| 11 | Open the dinner → *Delete* → confirm. | Back on the list with 2 expenses; balances recomputed. |
| 12 | **People**: note the invite code. Profile (*Erwan* top right) → *Sign out*. Sign in as `rijun@demo.splittrip` / `demo-1234` → *Join* → type the code → *Join*. | The trip opens; it is also in 리쥔이's trip list (next to the three seeded trips). |

## Also check before a demo (2 minutes)
- Dark theme: switch the phone to dark mode; every screen follows (the app follows the system theme).
- Profile (avatar top right): change the name, *Save*: "Profile saved"; the avatar's initial follows.
- *My trips*: each card says *You owe* / *You get back* / *Settled* for the signed-in user.
- Expense form: *New category* → `Coffee` → *Add*: the chip is selected and offered on the next expense of the trip
  (also to the other members). *Date* → pick yesterday: the expense moves under yesterday's header; future days are greyed.
- Two phones on the same trip: add an expense on one, pull down on the other: it appears, and Settle up updates.
- Kill the server, then pull an action (e.g. *Add expense*): an error line says the server can't be reached; restart it
  and the same action works.
- Seeded trips (sign in as `erwan@demo.splittrip`): **Jeju weekend** shows −40,000 / −10,000 / +50,000 and a 2-payment
  plan; **Paris in spring** has EUR + KRW expenses in all four modes and one partial payment; **Busan MT** has a USD expense.
