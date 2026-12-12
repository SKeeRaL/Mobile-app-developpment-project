# SplitTrip — Design system v1

> **Note (2026-12-12, D-062).** The app now ships 리쥔이's screens (`app/.../ui/screens/`), which follow the same palette
> (near-black, white, one blue `#3D5AFE`) and Archivo, but not every rule below (cards with rounded corners, Material
> chips and tabs, no skeletons). This document describes the earlier generated UI and stays as a reference.

Direction: **editorial, black and white, one blue.** It must not look "AI-generated": no gradients, no glassmorphism,
no big soft rounded cards, no emoji icons, no decorative blobs, no centered hero blocks, no confetti.
Think printed financial statement meeting a good transit map: hairlines, strong typography, big tabular numbers,
lots of white, one accent.
The deck the team presented uses the same language (Archivo, `#0A0A0A`, `#3D5AFE`, thick top rules on columns): stay consistent with it.

## 1. Tokens

### Colour (Compose `ColorScheme` mapped from these; do not use any other colour)
| Token | Light | Dark | Use |
|---|---|---|---|
| `ink` | `#0A0A0A` | `#FFFFFF` | primary text, primary button fill, hairlines on emphasis |
| `paper` | `#FFFFFF` | `#0A0A0A` | background |
| `surface` | `#F5F5F5` | `#141414` | quiet panels, input fill, selected row |
| `rule` | `#E4E4E4` | `#2A2A2A` | 1dp hairlines |
| `muted` | `#5F5F5F` | `#A8A8A8` | secondary text (contrast ≥ 4.5:1 on paper) |
| `accent` | `#3D5AFE` | `#3D5AFE` | filled primary action background (white text, contrast 5.1:1), selected-tab indicator, switch/checkbox on, focus ring |
| `accentText` | `#3D5AFE` | `#8C9EFF` | accent used as **text or icon** (links, "Mark as paid"): `#3D5AFE` is too dark on `#0A0A0A` (3.9:1) so dark mode uses `#8C9EFF` |
| `error` | `#B3261E` | `#F2B8B5` | validation and failure messages only. **Never** used for "you owe". |
Accent covers at most ≈ 5 % of any screen. One accent-filled button per screen at most.

### Typography — Archivo (bundled, OFL; include `OFL.txt`)
Weights bundled: 400, 500, 700, 800. Fallback: system sans.
| Style | Size / line | Weight | Notes |
|---|---|---|---|
| `display` | 40 / 44 | 800 | screen titles on Trips and Welcome; letter-spacing −0.5sp |
| `headline` | 28 / 32 | 700 | section titles |
| `title` | 20 / 26 | 700 | row titles, dialog titles |
| `body` | 16 / 24 | 400 | default |
| `bodyStrong` | 16 / 24 | 500 | emphasis |
| `label` | 12 / 16 | 700 | UPPERCASE, +1.2sp tracking; section labels ("TRIPS", "PAYMENTS") and field captions |
| `money` | 36 / 40 | 800 | hero amounts (balance on a trip) — tabular figures |
| `moneyRow` | 17 / 24 | 500 | amounts in lists — tabular figures, right-aligned |
Use `fontFeatureSettings = "tnum"` for every money text. Verify visually that columns of amounts align; if Archivo lacks tabular figures,
document it in DECISIONS and align with fixed-width containers.

### Space, shape, elevation
- 4dp grid; steps 4, 8, 12, 16, 24, 32, 48. Screen gutter 20dp. Minimum touch target 48dp.
- Radius: 2dp on inputs and buttons, 0 on panels. Avatars/initials are **squares** (32dp) with a hairline.
- **No elevation, no shadows.** Separation = hairlines (`rule`, 1dp) and space. Emphasis = a 2dp `ink` top rule (like the deck's columns).
- Icons: a small custom set of simple line icons (24dp, 1.75dp stroke) as vector drawables, or `material-icons-core` only. No emoji, no icon packs of cartoons.

### Motion
150–220 ms, ease-out, for state changes and navigation (fade + 8dp slide). No bouncing, no parallax. Honour the system "remove animations" setting.
The only "delightful" moment: the settle-up screen reveals its transfers with a short staggered fade (≤ 40 ms between rows).

## 2. Components

- **ScreenHeader**: `label` line above (e.g. "TRIP"), title in `display`/`headline` below, left-aligned, 2dp ink rule underneath on top-level screens. Back arrow is a plain icon, no circle.
- **MoneyText(amountMinor, currency, signed, size)**: formats with the user's locale grouping; KRW/JPY with no decimals; currency symbol before the number (`₩40,000`, `€12.50`) and ISO code in `label` size when ambiguous; **true minus U+2212** and explicit `+`; always tabular.
- **ListRow**: min height 64dp; leading text block (title `title`, subtitle `muted`), trailing `MoneyText`; hairline below; whole row clickable with a `surface` pressed state.
- **Tabs**: text tabs, `label` style, 2dp `accent` underline on selected; no pills.
- **Buttons**: primary = ink fill / paper text (or accent fill for the single hero action); secondary = 1dp ink outline; text button = `accentText`. Height 52dp, radius 2dp, `bodyStrong` text, sentence case.
- **TextField**: caption `label` above, field 52dp, 1dp `rule` border → 2dp `ink` on focus (accent focus ring for keyboard/accessibility), error text below in `error`. No floating labels.
- **Chip** (participants, categories): square, 1dp border, 40dp high; selected = ink fill. Min 48dp touch area.
- **Segmented control** for split modes: 4 equal cells, 1dp border, selected cell ink fill.
- **BalanceBar**: centered axis; owed = solid ink bar to the right; owes = **outlined** bar to the left (1.5dp ink stroke, no fill); length proportional to |net| / max|net|; value and words alongside. Color is never the only signal.
- **EmptyState**: one `headline` sentence, one `muted` line, one button. No illustration — or a single geometric mark (a square split diagonally, half accent).
- **Dialog / bottom sheet**: paper background, 0 radius at the top edge, 2dp ink rule on top, plain buttons.
- **Snackbar**: ink background, paper text, 2dp radius, used for transient confirmations ("Payment recorded").
- **Skeleton loading**: `surface` rectangles with no shimmer; or a thin 2dp indeterminate line under the header.

## 3. Screens (layout contracts)

**Welcome**: left-aligned. `label` "SPLITTRIP", `display` "Split trip costs, fairly." (3 lines max), one `body` sentence, then two buttons stacked at the bottom (*Create account* filled ink, *Log in* outlined). A thick (4dp) accent rule is the only decoration.

**Trips**: header (`label` "YOUR TRIPS", `display` greeting-free title "Trips"), list of ListRows. Row: trip name, `muted` "12–15 Mar · 4 people", trailing net: "+₩50,000" with `label` "OWED TO YOU" below, or "−₩40,000" "YOU OWE", or "SETTLED". Bottom: two text actions *New trip* (primary, accent filled) and *Join with a code*. Profile entry = initials square top right.

**Trip → Expenses**: sticky day headers in `label` ("SAT 14 MAR"), rows with title, "Paid by Alice", trailing amount in expense currency, and below in `muted` the base amount if different. Category filter chips in a horizontal row. Primary action *Add expense* (accent filled) fixed at the bottom, full width minus gutters.

**Trip → Balances**: top: `money` total spent, `label` "TOTAL SPENT · KRW". Then BalanceBar rows (name, bar, signed amount, words). Then "BY CATEGORY" simple horizontal proportional bars in ink/grey tints (no pie chart).

**Trip → Settle up**: top `headline` "3 payments settle everything" and `muted` "Saves 3 versus paying each expense separately." Then transfers as large sentences (`title`): "Alice pays Chloe" with `money`-size amount on the next line and a text button *Mark as paid*. Below, `label` "PAYMENTS RECORDED" history. Footer *Share plan* (outlined). When all settled: `headline` "All settled." and one `muted` line.

**Add expense**: amount first — a huge `money` input at the top with the currency selector as a text button to its right; then title, category chips, date, "Paid by" chips, "Split between" chips, segmented mode control, per-person rows (name · input · computed share), a `label` "REMAINING" indicator for exact/percent that turns `error` only when > 0 at save time, the rate row (`1 EUR = 1,480.55 KRW · live · today` + *Change*), and a sticky *Save expense* button.

**People / Join / Profile / Expense detail**: same ListRow + header grammar; destructive actions (delete, remove) are text buttons in `error` colour behind a confirmation dialog.

## 4. Content and tone
Sentence case. Short, concrete, no exclamation marks, no emoji, no "Oops", no jokes. Errors say what happened and what to do
("Can't reach the server. Check your connection and try again."). Numbers are never truncated; names truncate with ellipsis after 2 lines.
Default English; Korean and French translations in M6 must be natural, not literal (Korean uses polite 해요체).

## 5. Platform
- Edge-to-edge with correct insets; status/navigation bars follow theme.
- Light and dark are both designed; dark uses `#0A0A0A` background (not pure grey) and the `accentText` variant.
- Adaptive launcher icon: black background, a white square split by a diagonal into white and `#3D5AFE`; monochrome layer provided.
- Splash: system splash with the icon on `paper`; no animation beyond the default.

## 6. Verification matrix (screenshot tests)
Every screen in section 3 is rendered by a JVM screenshot test (Roborazzi + Robolectric, or Paparazzi — pick one in M4 and record it)
with realistic data from the Jeju vector and a long-name/large-number stress case:
- themes: light, dark
- font scale: 1.0, 1.5
- device: 360×800 dp; plus 320×640 dp for Add expense, Settle up and Balances
Images are written to `docs/screenshots/<screen>_<theme>_<scale>[_<device>].png` and reviewed by the `ui-reviewer` subagent
(it must open them). Fix every S1 and S2 finding before a milestone is ticked.

## 7. "Looks AI-generated" — red flags to reject
Purple/indigo gradients · cards with 16dp+ radius and soft shadow · emoji or cartoon icons · centered stacks of icon + title + text ·
all elements the same size · rainbow category colours · "Welcome back! 👋" · Lorem-like filler · stock illustrations ·
glowing buttons · inconsistent spacing · too many font weights · pure grey dark mode with blue gradients.
