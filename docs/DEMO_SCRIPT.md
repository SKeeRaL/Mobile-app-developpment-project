# SplitTrip — Demo script (10 minutes)

The six sections the course asks for, in order, with who speaks, the exact click path, and what to say. The times add up
to 9:30, which leaves 30 seconds of margin. Rehearse it once with a stopwatch. The click path is the seeded data
(`scripts/demo.sh --reset`), so nothing is typed live except one expense.

| # | Section | Speaker | Time | Ends at |
|---|---|---|---|---|
| 1 | Team: intro, roles, strengths | Erwan | 0:45 | 0:45 |
| 2 | Topic and motivation | Erwan | 0:45 | 1:30 |
| 3 | Background: related apps and technology | Noah | 1:00 | 2:30 |
| 4 | Skill and resource requirements | Noah | 0:45 | 3:15 |
| 5 | Live demo | 리쥔이 drives the phone, Erwan narrates the money part | 5:00 | 8:15 |
| 6 | Project-management status and self-evaluation | Noah | 1:15 | 9:30 |

## Before the room opens (10 minutes before)

1. Laptop: `scripts/demo.sh --reset` (fresh seed: the Jeju numbers are exactly −40,000 / −10,000 / +50,000).
   Keep the terminal visible on a second screen: the server log is a nice "it's really our server" moment.
2. Build the APK for the device (README "Run the demo"). Emulator: `scripts/build-apk.sh`. Phone over USB:
   `scripts/build-apk.sh http://localhost:8080/`, then `adb reverse tcp:8080 tcp:8080`. Then
   `adb install -r dist/SplitTrip-v1.apk` and clear the app's data. Log in as `erwan@demo.splittrip` / `demo-1234`, which lands on the Trips list. Phone language English, light
   theme, default font size, **Do Not Disturb on**.
3. On the phone, open *Paris in spring* and back out, to check the phone reaches the server. The server log shows
   whether the exchange-rate provider answered; if it did not, the server uses its cache or fallback table and the demo
   works the same.
4. Have the fallback images (end of this file) open in a viewer, one click away.

## 1. Team: intro, roles, strengths (0:45, Erwan)

> "We are SplitTrip: Erwan, Noah and 리쥔이. I wrote the core logic: how money is split, converted and settled.
> Noah built the server: the REST API, accounts and security, the database and the server tests. 리쥔이 designed
> and built the Android app's screens, which we then connected to the server.
> Our strength as a team: we split the work along clear lines (logic, server, app) that meet in one shared
> module, and we are our own users: we study in Seoul and travel together."

## 2. Topic and motivation (0:45, Erwan)

> "When friends travel, one person pays the taxi, another the dinner, a third the hotel, sometimes in won,
> sometimes in euros. At the end, nobody knows who owes whom, and people end up sending six small transfers when two would do.
> SplitTrip records each expense in its own currency, splits it four different ways, and computes the **smallest
> possible number of payments** to settle the whole trip."

## 3. Background: related apps and technology (1:00, Noah)

> "Apps like Splitwise, Tricount or Settle Up already exist. They are what people use today, and they set the
> bar. Two things we do differently: first, each foreign expense keeps the exchange rate **it was saved with**, so balances
> do not move with the market afterwards. Second, our settle-up is provably **optimal**: it finds the minimum number of payments, not just
> a good one, and tells you how many payments it saved."
>
> "Technology: native Android in Kotlin with Jetpack Compose, our own server in Kotlin with Ktor, SQLite through
> Exposed. No Firebase or any backend-as-a-service, and no split library: the algorithms are ours. The only
> external service is a public exchange-rate API, called by our server with a cache and a fallback."

(Optional slide: the Mermaid diagram from `README.md` / `docs/ARCHITECTURE.md`.)

## 4. Skill and resource requirements (0:45, Noah)

> "What it took: Kotlin on both sides; Compose and Android architecture (a ViewModel driving every screen, the
> session token encrypted with the Android Keystore); HTTP API design, JWT authentication, bcrypt; SQL and transactions;
> and some algorithms: exact integer money and an exponential-but-small dynamic program for the settle-up.
> Resources: one laptop runs everything, with no cloud account and no paid service. Fonts are open-source (Archivo,
> OFL), the exchange-rate API is free and keyless. Testing: about 340 automated tests, including tests against
> an independent Python implementation of the money rules."

## 5. Live demo (5:00)

Click path. What to **say** is in quotes; what to **show** is in the right column.

| # | Click | Say | Point at |
|---|---|---|---|
| 1 | Trips list (already open). | "These are Erwan's trips, loaded from our server. Each card shows the total and where I stand." | The Jeju card: ₩210,000 and *You owe ₩40,000*. |
| 2 | Tap **Jeju weekend** (Expenses tab). | "Three expenses, by day: I paid the taxi, Noah the dinner, 리쥔이 the hotel, all split equally." | Day headers with the day's total, "Erwan paid · Transport · Equal split". |
| 3 | **Settle up** tab, top half. | (Erwan) "₩210,000 in total. I owe 40,000, Noah owes 10,000, 리쥔이 gets back 50,000." | The three balances, each with a word: *owes* / *gets back*. |
| 4 | **Settle up**, bottom half. | (Erwan) "Paying expense by expense would take **six** transfers. Our algorithm finds the minimum: **two**. It splits people into the largest number of groups that cancel out, which is provably minimal. The exact search runs for up to 12 people with a balance, which is any real trip." | WHO PAYS WHOM, "2 payments instead of 6". |
| 5 | **Expenses** → **Add expense**. Title `Museum tickets` · amount `24` · currency **EUR** · category *Activity* (or *New category* → `Museums`, to show custom categories) · paid by **Erwan** · split **Percent**: Erwan `50`, Noah `25`, 리쥔이 `25`. | (Erwan) "Shares update **while I type**: the preview runs the same Kotlin module as the server. Foreign amounts are converted with today's rate, saved with the expense." | Per-person shares in the right column; the error line until the percentages add up to 100. |
| 6 | **Add expense**. | "The server stores €24, the converted amount and the rate it was saved with, for good. If the euro moves tomorrow, this debt does not." | The new row: €24.00 with "≈ ₩…" under it. |
| 6b | Tap the **Museum tickets** row. | "Every expense keeps the rate it was saved with, and says where it came from." | Expense details: "1 EUR = … KRW", "Live rate when the expense was saved", each person's share. Back. |
| 7 | **Settle up**. | "The plan updated from the server: still the minimum number of payments." | New amounts. |
| 8 | **Mark as paid** on "Erwan → 리쥔이" → confirm. | "Recording a payment changes the balances, and the plan shrinks." | Toast "Payment recorded", the shorter plan. |
| 9 | **People** tab. | "Friends join with this 8-character code from *Join* on their trips list. Only members can see a trip: the server checks membership on every request." | INVITE CODE card, *Copy*, "Has joined" under Noah and 리쥔이. |
| 10 | Phone in dark mode (quick settings), back to the app. | (리쥔이) "The app follows the system theme; dark mode uses the same blue, lighter for contrast." | The trip in dark. Then back to light. |
| 11 | **Stats** tab → *Export to a spreadsheet (CSV)*. | "Where the money went, and the whole trip as a file our server writes, with the stored rates." | Category bars, paid vs. share; the share sheet with `splittrip-jeju-weekend.csv`. |

If time is short, skip 9 and 10 (they save 40 seconds). Never skip 4 or 5: they are the creativity points.

Questions likely right after the demo, and the short answers:
- *Why not just use floats?* "0.1 + 0.2 is not 0.3 in floating point. Money is an integer number of won or cents;
  rounding happens once, with one rule, and the shares always add up."
- *What if two people edit the same expense?* "The app sends the version it opened. If a friend saved in between, the
  server refuses with 'someone changed this expense, reload it', so nobody's change is lost silently."
- *Is the optimal algorithm slow?* "3^12 is about half a million steps; above 12 people with a balance we switch to the greedy plan, and the server reports which one it used."

## 6. Project-management status and self-evaluation (1:15, Noah)

> "Status: every milestone of our plan is done: core logic, server, app, polish and delivery. The work is on a
> feature branch with about fifty small commits, each one green on our check script; every decision is written down
> with its reason in `DECISIONS.md` (about sixty of them)."
>
> "Self-evaluation against the grading: **functionality**: full login and account management, full create, read,
> update and delete on trips, people and expenses, recording and deleting payments, with the maths proven by tests against an independent
> implementation. **UI/UX**: one consistent visual style in light and dark, live previews of every split, and
> the same rules on screen as on the server. **Creativity**: the rate snapshot and the optimal settle-up."
>
> "Limits we know about: exchange rates are 'latest', not historical, because no free API gives reliable
> historical won rates; the app is in English only; there are no push notifications and no offline mode; and we tested on the emulator, not on many
> real phones. Details and evidence are in `SELF_EVALUATION.md`. Thank you!"

## 60-second fallback (network or server failure)

**Decide fast.** If the app shows an error state or the server does not answer within 10 seconds, say:
> "The live server is not reachable from this room, so here is the same path from our recorded screens."

Then switch to the images below (they come from the screenshot tests, which render every screen from the
in-memory sample trip: Alice, Bob and Chloe instead of our names, same Jeju numbers).

| Order | Image (`docs/screenshots/`) | Say (≈ 8 s each) |
|---|---|---|
| 1 | `trip_expenses_light.png` | "Expenses of the Jeju trip: who paid, how it was split." |
| 2 | `expense_add_light.png` | "Adding an expense: currency, category, who paid, four split modes, shares as you type." |
| 3 | `trip_settle_light.png` | "Balances, then two payments instead of six." |
| 4 | `trip_people_dark.png` | "Friends join with the invite code. In dark mode." |

No video is committed (it would bloat the repository). During the rehearsal, record one as an extra fallback:
`adb shell screenrecord /sdcard/splittrip-demo.mp4` (stops itself after 3 minutes; Ctrl+C earlier), then
`adb pull /sdcard/splittrip-demo.mp4`. Keep it on the laptop, not in git.

If only the **exchange-rate provider** is down, there is nothing to do: the rate row says *last known rate* (cache) or
*approximate rate* (the bundled table) and the demo continues. Say: "The provider is down, so the server serves its
last known rate and says so. That's the fallback working."
