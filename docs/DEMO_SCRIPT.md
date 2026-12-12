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
3. Check the rate provider once: open Paris in spring → *Add expense* → pick USD. If the rate row says *live rate*,
   good. If it says *last known rate* or *approximate rate*, that is fine too (see the end of this file). Back out
   without saving.
4. Have the fallback images (end of this file) open in a viewer, one click away.

## 1. Team: intro, roles, strengths (0:45, Erwan)

> "We are SplitTrip: Erwan, Noah and 리쥔이. I wrote the core logic: how money is split, converted and settled.
> Noah built the server: the REST API, accounts and security, the database and the server tests. 리쥔이 designed
> and built the Android app: the design system, the screens, accessibility and translations.
> Our strength as a team: we split the work along clear lines (logic, server, app) that meet in one shared
> module, and we are our own users: we study in Seoul, travel together, and between us speak the app's three
> languages: English, Korean and French."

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

> "What it took: Kotlin on both sides; Compose and Android architecture (ViewModels, navigation, encrypted
> storage with the Android Keystore); HTTP API design, JWT authentication, bcrypt; SQL and transactions;
> and some algorithms: exact integer money and an exponential-but-small dynamic program for the settle-up.
> Resources: one laptop runs everything, with no cloud account and no paid service. Fonts are open-source (Archivo,
> OFL), the exchange-rate API is free and keyless. Testing: about 340 automated tests, including tests against
> an independent Python implementation of the money rules."

## 5. Live demo (5:00)

Click path. What to **say** is in quotes; what to **show** is in the right column.

| # | Click | Say | Point at |
|---|---|---|---|
| 1 | Trips list (already open). | "These are Erwan's trips, loaded from our server. Each row shows where I stand." | The Jeju row: −₩40,000 with YOU OWE under it. |
| 2 | Tap **Jeju weekend** → **Expenses** tab. | "Three expenses: I paid the taxi, Noah the dinner, 리쥔이 the hotel, all split equally." | Day headers, "Paid by …", category chips (tap *Food*, then *All*). |
| 3 | **Balances** tab. | (Erwan) "₩210,000 in total. I owe 40,000, Noah owes 10,000, 리쥔이 is owed 50,000. Always a sign, a word and a bar, never colour alone." | −₩40,000 YOU OWE, outline vs solid bars, By category. |
| 4 | **Settle up** tab. | (Erwan) "Paying expense by expense would take **six** transfers. Our algorithm finds the minimum: **two**. It splits people into the largest number of groups that cancel out, which is provably minimal. The exact search runs for up to 12 people with a balance, which is any real trip." | "2 payments settle everything", "Saves 4 payments". |
| 5 | **Expenses** → **Add expense**. Type `24` · currency **EUR** · title `Museum tickets` · category *Activity* · paid by **Erwan** · mode **Percent**, set Erwan `50`, Noah `25`, 리쥔이 `25`. | (Erwan) "Shares update **while I type**: the app runs the same Kotlin module as the server. The rate row shows the rate, its source and date. If the provider is down, the server falls back to its cache and says so. I can also type a rate by hand." | Per-person shares, REMAINING reaching 0%, the rate row "1 EUR = … KRW" with "live rate · date" under it. |
| 6 | **Save expense** → tap the new expense. | "The expense keeps €24, the converted amount and the rate it was saved with, for good. If the euro moves tomorrow, this debt does not." | "Counts as ₩… in balances", "Live rate, kept with this expense", shares in € and ₩. |
| 7 | Back → **Settle up**. | "The plan updated from the server: still the minimum number of payments." | New amounts. |
| 8 | **Mark as paid** on "You pay 리쥔이" → confirm. | "Recording a payment changes the balances, and the plan shrinks." | Snackbar "Payment recorded.", PAYMENTS RECORDED. |
| 9 | **People** tab. | "Friends join with this 8-character code and pick their own name in the list. Only members can see a trip: the server checks membership on every request. As the owner I can also edit or delete the trip down here." | Invite code, *Copy*, "Has joined", *This trip* (do not delete the demo trip). |
| 10 | Back → profile square (top right) → language **한국어**. | (리쥔이) "The whole app in Korean, and in French. Every amount also carries a spoken label for TalkBack in each language: 'minus 40,000 won'." | Tabs 지출 · 잔액 · 정산 · 참여자. Then back to **System**. |
| 11 | Profile → theme **Dark** → back to the trip. | "Dark mode, designed rather than inverted. The key screens also work at 150 % font size." | Balances in dark. Then theme back to **System**. |

If time is short, skip 9 and 11 (they save 40 seconds). Never skip 4 or 5: they are the creativity points.

Questions likely right after the demo, and the short answers:
- *Why not just use floats?* "0.1 + 0.2 is not 0.3 in floating point. Money is an integer number of won or cents;
  rounding happens once, with one rule, and the shares always add up."
- *What if two people edit the same expense?* "Each save is checked and written in one transaction, so the data never
  ends up half-written, and a change that lands while a save is in progress is refused with 'changed meanwhile, reload'.
  But if you had the form open while your friend saved, your save wins: last write wins. Full versioning is a known
  limit of v1."
- *Is the optimal algorithm slow?* "3^12 is about half a million steps; above 12 people with a balance we switch to the greedy plan, and the server reports which one it used."

## 6. Project-management status and self-evaluation (1:15, Noah)

> "Status: every milestone of our plan is done: core logic, server, app, polish and delivery. The work is on a
> feature branch with about fifty small commits, each one green on our check script; every decision is written down
> with its reason in `DECISIONS.md` (about sixty of them)."
>
> "Self-evaluation against the grading: **functionality**: full login and account management, full create, read,
> update and delete on trips, people and expenses, recording and deleting payments, with the maths proven by tests against an independent
> implementation. **UI/UX**: one design system, dark mode, three languages, accessibility, every screen with loading,
> empty and error states. **Creativity**: the rate snapshot and the optimal settle-up."
>
> "Limits we know about: exchange rates are 'latest', not historical, because no free API gives reliable
> historical won rates; there are no push notifications and no offline mode; and we tested on the emulator, not on many
> real phones. Details and evidence are in `SELF_EVALUATION.md`. Thank you!"

## 60-second fallback (network or server failure)

**Decide fast.** If the app shows an error state or the server does not answer within 10 seconds, say:
> "The live server is not reachable from this room, so here is the same path from our recorded screens."

Then switch to the images below (the app itself also shows its error state with *Try again*, which is worth
three seconds: "even failures are designed"). The images come from the screenshot tests, which render each screen from
a fixed sample, not from one consistent trip: the total spent includes a €24 museum expense that the sample balances
leave out, and the settle-up image lists a ₩5,000 payment next to the original plan. Show them as screens, and do not
add up their numbers aloud.

| Order | Image (`docs/screenshots/`) | Say (≈ 8 s each) |
|---|---|---|
| 1 | `trip_expenses_light_1.0.png` | "Expenses of the Jeju trip, each in its own currency." |
| 2 | `add_expense_light_1.0_full.png` | "Adding an expense: four split modes; the percentages must add up to 100 %, and what remains is shown as you type; the rate with its source." |
| 3 | `expense_detail_light_1.0_full.png` | "€24 kept with its rate: counts as ₩35,412 forever." |
| 4 | `trip_balances_light_1.0.png` | "Balances: sign, word and bar." |
| 5 | `trip_settle_light_1.0_full.png` | "Two payments instead of six." |
| 6 | `trip_settle_settled_dark_1.0.png` | "After marking them paid: all settled. In dark mode." |
| 7 | `trip_balances_ko_light_1.0.png`, `trip_balances_fr_light_1.0.png` | "And in Korean and French." |

No video is committed (it would bloat the repository). During the rehearsal, record one as an extra fallback:
`adb shell screenrecord /sdcard/splittrip-demo.mp4` (stops itself after 3 minutes; Ctrl+C earlier), then
`adb pull /sdcard/splittrip-demo.mp4`. Keep it on the laptop, not in git.

If only the **exchange-rate provider** is down, there is nothing to do: the rate row says *last known rate* (cache) or
*approximate rate* (the bundled table) and the demo continues. Say: "The provider is down, so the server serves its
last known rate and says so. That's the fallback working."
