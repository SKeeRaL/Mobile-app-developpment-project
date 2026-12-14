# SplitTrip REST API (v1)

Written from the routes in `server/src/main/kotlin/com/splittrip/server/` and the DTOs in
`core/src/main/kotlin/com/splittrip/core/api/Dtos.kt`. Normative rules: `docs/SPEC.md` sections 4–8; details decided during
the build: `docs/DECISIONS.md` (D-020…D-031).

- Base URL: `http://<host>:8080/api/v1` (`/health` is also served at the root).
- JSON, UTF-8. Unknown fields are ignored; absent optional fields mean `null`; `null` fields are omitted in responses.
- Auth: `Authorization: Bearer <token>` on every route except `/health`, `/auth/register`, `/auth/login`.
  Tokens are JWT HS256, valid 7 days; changing the password invalidates every older token.
- Ids are lower-case UUID strings. Money is an integer in **minor units** of its currency, in fields named `…Minor`
  (KRW and JPY have 0 decimals, USD/EUR/GBP/CNY have 2: `1234` USD = $12.34).
- Rates are **decimal strings** (`"1480.55"`): units of the trip base currency per 1 unit of the other currency.
- Dates are `yyyy-MM-dd`; timestamps are UTC `yyyy-MM-ddTHH:mm:ss.SSSZ`.
- Enums: currency `KRW JPY USD EUR GBP CNY`; category `FOOD TRANSPORT LODGING ACTIVITY SHOPPING OTHER`;
  split mode `EQUAL EXACT PERCENT SHARES`; rate source `LIVE CACHE FALLBACK MANUAL NONE`; strategy `OPTIMAL GREEDY`.

## Errors

Every non-2xx answer has this body:

```json
{"error": {"code": "VALIDATION", "message": "Some fields are invalid", "fields": {"amountMinor": "Must be between 1 and 1000000000000 minor units"}}}
```

| Status | `code` | When |
|---|---|---|
| 400 | `VALIDATION` | invalid field (listed in `fields`), malformed JSON, missing field, unknown enum value, wrong content type |
| 401 | `UNAUTHORIZED` | missing, expired, forged or revoked token; wrong email/password at login |
| 403 | `FORBIDDEN` | a member tries an owner-only action, or to change an item created by someone else |
| 404 | `NOT_FOUND` | unknown route or id, **or a trip the caller is not a member of** (existence is not revealed) |
| 409 | specific code | `EMAIL_TAKEN`, `BASE_CURRENCY_LOCKED`, `PARTICIPANT_IN_USE`, `PARTICIPANT_IS_OWNER`, `PARTICIPANT_LINKED`, `ALREADY_MEMBER`, `NAME_TAKEN`, `TRIP_FULL`, `TOO_MANY_EXPENSES`, `TOO_MANY_PAYMENTS`, `EXPENSE_CHANGED`, `EXPENSE_STALE`, `REQUEST_ID_TAKEN`, `TRIP_CHANGED` |
| 413 | `PAYLOAD_TOO_LARGE` | body over 64 KB |
| 429 | `RATE_LIMITED` | login (10 / 10 min per address+email), registration (20 / 10 min per address), current-password checks (10 / 10 min per user), joins and join previews together (20 / 10 min per user) |
| 500 | `INTERNAL` | server bug (no details are leaked) |

Limits: names ≤ 80 characters, titles ≤ 120, notes ≤ 500; ≤ 50 people, ≤ 5 000 expenses and ≤ 5 000 payments per trip;
amounts 1 … 10^12 minor units; rates > 0, ≤ 10^6, ≤ 8 decimals.

## Who may do what

| Action | Any member | Creator of the item | Trip owner |
|---|---|---|---|
| Read the trip and everything in it | ✓ | | ✓ |
| Add or rename people, add expenses and payments | ✓ | | ✓ |
| Edit / delete an expense, delete a payment | | ✓ | ✓ |
| Edit / delete the trip, remove a person, new invite code | | | ✓ |

A *member* is an account linked to one of the trip's participants (by creating the trip or joining it).

---

## Health

### `GET /health`
```json
{"status": "ok", "version": "1.0.0", "time": "2026-12-01T14:03:12.410Z"}
```

## Accounts

### `POST /auth/register` → 201
```json
{"email": "erwan@demo.splittrip", "password": "demo-1234", "displayName": "Erwan"}
```
Response (also for login):
```json
{"token": "eyJhbGciOi…", "user": {"id": "6f1c…", "email": "erwan@demo.splittrip", "displayName": "Erwan", "locale": "system", "createdAt": "2026-12-01T14:03:12.410Z"}}
```
Password: 8 characters to 71 UTF-8 bytes. Email is trimmed and lower-cased. `409 EMAIL_TAKEN` if used.

### `POST /auth/login`
`{"email": "…", "password": "…"}` → `{token, user}`; `401` for a wrong email or password (same answer for both).

### `GET /me` · `PATCH /me`
`PATCH` body (every field optional): `{"displayName": "Erwan I.", "locale": "fr"}` — locale ∈ `system en ko fr`. Answers the user.

### `POST /me/password`
`{"currentPassword": "demo-1234", "newPassword": "new-password-1"}` → `{token, user}`. Store the new token: all older ones
stop working. A wrong current password is `400 VALIDATION` on `currentPassword` (never 401).

### `DELETE /me` → 204
`{"password": "demo-1234"}`. Trips the user owns go to the earliest-joined other member, or are deleted if there is none;
their participants are kept, unlinked.

## Trips

### `GET /trips`
The caller's trips, newest first.
```json
[{"id": "0b6e…", "name": "Jeju weekend", "baseCurrency": "KRW", "startDate": "2026-11-22", "endDate": "2026-11-24",
  "memberCount": 3, "totalMinor": 210000, "myNetMinor": -40000, "archived": false}]
```
`myNetMinor` > 0: the caller is owed money; < 0: the caller owes; 0: settled.

### `POST /trips` → 201
```json
{"name": "Jeju weekend", "baseCurrency": "KRW", "startDate": "2026-11-22", "endDate": "2026-11-24", "participantNames": ["Noah", "리쥔이"]}
```
The caller becomes owner and first participant (named after their account). Names must be distinct (case-insensitive).
Response: the trip detail.

### `GET /trips/{tripId}`
```json
{"id": "0b6e…", "name": "Jeju weekend", "baseCurrency": "KRW", "startDate": "2026-11-22", "endDate": "2026-11-24",
 "ownerUserId": "6f1c…", "inviteCode": "K7QM2XPA", "archived": false, "createdAt": "2026-12-01T14:03:12.950Z",
 "participants": [
   {"id": "a1…", "name": "Erwan", "userId": "6f1c…"},
   {"id": "b2…", "name": "Noah", "userId": "9d0e…"},
   {"id": "c3…", "name": "리쥔이"}]}
```
Participants are in the order they were added; `userId` is present when the person is linked to an account.

### `PATCH /trips/{tripId}` (owner)
All fields optional: `{"name", "baseCurrency", "startDate", "endDate", "clearDates": true, "archived"}`. The base currency
can change only while the trip has no expense and no payment (`409 BASE_CURRENCY_LOCKED`). Answers the trip detail.

### `DELETE /trips/{tripId}` (owner) → 204
Deletes the trip with its people, expenses and payments.

### `POST /trips/join`
```json
{"code": "k7qm2xpa", "claimParticipantId": "c3…"}
```
The code is case-insensitive. With `claimParticipantId`, the caller takes over that unlinked person ("this is me");
without it, a new person named after the account is added. Answers the trip detail. Joining a trip one is already in
returns it unchanged. Errors: `404` unknown code, `409 PARTICIPANT_LINKED`, `409 ALREADY_MEMBER`, `409 TRIP_FULL`.

### `POST /trips/join/preview`
`{"code": "k7qm2xpa"}` → what the code leads to, **without joining**, so the app can offer "this is me":
```json
{"tripId": "0b6e…", "name": "Jeju weekend", "baseCurrency": "KRW", "startDate": "2026-03-12", "endDate": "2026-03-15",
 "participants": [{"id": "a1…", "name": "Erwan", "linked": true}, {"id": "c3…", "name": "Noah", "linked": false}],
 "myParticipantId": null}
```
Account ids are never shown; `linked` says whether the place is taken. `myParticipantId` is set when the caller is already
in the trip. Counts against the same join limit (20 / 10 min per user). `404` unknown code.

### `POST /trips/{tripId}/invite-code` (owner)
No body. Replaces the invite code and answers the trip detail with the new `inviteCode`; the old code stops working.

## People

### `POST /trips/{tripId}/participants` → 201
`{"name": "Camille"}` → `{"id": "d4…", "name": "Camille"}`. `409 NAME_TAKEN`, `409 TRIP_FULL`.

### `PATCH /trips/{tripId}/participants/{participantId}`
`{"name": "Camille B."}` → the participant.

### `DELETE /trips/{tripId}/participants/{participantId}` (owner) → 204
`409 PARTICIPANT_IN_USE` if the person paid, shares an expense or appears in a payment; `409 PARTICIPANT_IS_OWNER` for
the owner's own participant. Removing a linked person removes that account's access to the trip and replaces the
invite code, so they cannot rejoin with the code they knew.

## Expenses

### `POST /trips/{tripId}/expenses` → 201
```json
{"title": "Museum passes", "category": "ACTIVITY", "amountMinor": 9000, "currency": "EUR",
 "paidByParticipantId": "b2…", "mode": "SHARES",
 "splits": [{"participantId": "a1…", "value": 2}, {"participantId": "b2…", "value": 1}, {"participantId": "c3…", "value": 1}],
 "spentOn": "2026-11-28", "note": "Louvre + Orsay", "rateOverride": null}
```
`splits` lists the people sharing the expense. `value` is absent for `EQUAL`; minor units for `EXACT` (must sum to the
amount); basis points for `PERCENT` (10000 = 100 %, must sum to 10000); share units ≥ 1 for `SHARES`.
The server computes the shares with `:core` (largest remainder, ties by participant id), converts to the base currency
with the current rate (or `rateOverride`, source `MANUAL`) and stores that rate with the expense.
Optional `customCategory` (1–30 characters, single line): a category the users named themselves, sent with
`"category": "OTHER"`, which it refines (summaries count it under OTHER). It is returned as is, and absent when not set.

Response:
```json
{"id": "e5…", "tripId": "0b6e…", "title": "Museum passes", "category": "ACTIVITY", "amountMinor": 9000, "currency": "EUR",
 "rate": "1", "rateSource": "NONE", "baseAmountMinor": 9000, "paidByParticipantId": "b2…", "mode": "SHARES",
 "splits": [{"participantId": "a1…", "value": 2, "shareMinor": 4500, "baseShareMinor": 4500},
            {"participantId": "b2…", "value": 1, "shareMinor": 2250, "baseShareMinor": 2250},
            {"participantId": "c3…", "value": 1, "shareMinor": 2250, "baseShareMinor": 2250}],
 "spentOn": "2026-11-28", "note": "Louvre + Orsay", "createdByUserId": "9d0e…",
 "createdAt": "2026-12-01T14:03:13.120Z", "updatedAt": "2026-12-01T14:03:13.120Z"}
```
A KRW expense in a EUR trip would show, with the illustrative rate 1 EUR = 1 875 KRW,
`"rate": "0.00053333", "rateSource": "LIVE", "baseAmountMinor": 4533` for 85 000 KRW (85 000 × 0.00053333 = 45.33 EUR). Splits are ordered by participant id. Validation errors point at `title`, `note`, `amountMinor`, `spentOn`,
`paidByParticipantId`, `splits`, `rateOverride` or `customCategory`.

Optional `clientRequestId` (a lower-case UUID made once per form): sending the same request again returns the expense
the first one created instead of a duplicate; the same id from another user or trip → `409 REQUEST_ID_TAKEN`.
`POST /payments` takes the same field.

### `GET /trips/{tripId}/expenses`
All expenses, newest first (`spentOn`, then creation time).

### `GET /trips/{tripId}/expenses/{expenseId}`

### `PUT /trips/{tripId}/expenses/{expenseId}` (creator or owner)
Same body as `POST`; replaces everything. The stored rate is kept unless the currency or the date changes or a
`rateOverride` is sent. `409 EXPENSE_CHANGED` if someone else saved it at the same moment. Optional `expectedUpdatedAt` (the `updatedAt` the
client read): if the stored expense has another one, `409 EXPENSE_STALE` and nothing is written (optimistic locking;
the app always sends it).

### `DELETE /trips/{tripId}/expenses/{expenseId}` (creator or owner) → 204

## Balances, settle-up, summary

### `GET /trips/{tripId}/balances`
```json
{"baseCurrency": "KRW", "balances": [
  {"participantId": "a1…", "name": "Erwan", "netMinor": -40000},
  {"participantId": "b2…", "name": "Noah", "netMinor": -10000},
  {"participantId": "c3…", "name": "리쥔이", "netMinor": 50000}]}
```
`net = paid − share + payments made − payments received`; the nets always sum to 0.

### `GET /trips/{tripId}/settlement`
```json
{"baseCurrency": "KRW", "strategy": "OPTIMAL",
 "transfers": [{"fromParticipantId": "a1…", "toParticipantId": "c3…", "amountMinor": 40000},
               {"fromParticipantId": "b2…", "toParticipantId": "c3…", "amountMinor": 10000}],
 "naiveCount": 6, "savedCount": 4}
```
The fewest transfers that settle everyone (optimal up to 12 people with a non-zero balance, greedy above), sorted by
(from, to). `naiveCount` = payments needed if each expense were settled on its own; `savedCount = max(0, naiveCount − transfers)`.

### `GET /trips/{tripId}/summary`
```json
{"baseCurrency": "KRW", "totalMinor": 210000, "categories": [
  {"category": "LODGING", "totalMinor": 120000}, {"category": "FOOD", "totalMinor": 60000}, {"category": "TRANSPORT", "totalMinor": 30000}]}
```
Non-empty categories only, largest first.

### `GET /trips/{tripId}/export.csv`
The trip's expenses as a CSV file (`text/csv; charset=utf-8`, `Content-Disposition: attachment; filename="splittrip-<trip>.csv"`),
for a spreadsheet. UTF-8 with a byte-order mark (Excel shows Hangul), CRLF line ends, RFC 4180 quoting.
```
date,title,category,paid_by,amount,currency,rate,rate_source,amount_KRW,share_Erwan_KRW,share_Noah_KRW,share_리쥔이_KRW
2026-12-01,Taxi,Transport,Erwan,30000,KRW,1,NONE,30000,10000,10000,10000
...
,TOTAL,,,,,,,210000,70000,70000,70000
```
One row per expense (by date, then creation), the **stored** amounts, rate and shares (never recomputed), then a total
row. Text cells starting with `=`, `+`, `-`, `@`, tab or CR get a leading `'` so a spreadsheet does not run them as
formulas (CSV injection). Members only, like every trip route.

## Payments

### `POST /trips/{tripId}/payments` → 201
```json
{"fromParticipantId": "a1…", "toParticipantId": "c3…", "amountMinor": 40000, "note": "Toss"}
```
In the trip base currency; may be partial or differ from the plan. Response:
```json
{"id": "f6…", "tripId": "0b6e…", "fromParticipantId": "a1…", "toParticipantId": "c3…", "amountMinor": 40000,
 "note": "Toss", "createdByUserId": "6f1c…", "createdAt": "2026-12-01T14:05:00.000Z"}
```

### `GET /trips/{tripId}/payments`
Newest first.

### `DELETE /trips/{tripId}/payments/{paymentId}` (creator or owner) → 204

## Exchange rates

### `GET /rates?base=KRW`
```json
{"base": "KRW", "asOf": "2026-12-01T00:02:31.000Z", "source": "LIVE",
 "rates": {"JPY": "10", "USD": "1500", "EUR": "1875", "GBP": "2000", "CNY": "200"}}
```
(Illustrative round rates, the ones the server tests use.) Rates have at most 8 decimals. Each value is what 1 unit of that currency is worth in `base`. `source`: `LIVE` (fetched from open.er-api.com less than
6 hours ago), `CACHE` (provider unreachable, last known rates of any age), `FALLBACK` (no cache: rates bundled with the
server, dated `asOf`).

## Try it

`scripts/demo.sh` starts a seeded server; `scripts/smoke.sh` runs the main routes end to end with `curl`. Example:

```bash
TOKEN=$(curl -s localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"erwan@demo.splittrip","password":"demo-1234"}' | python3 -c 'import json,sys; print(json.load(sys.stdin)["token"])')
curl -s localhost:8080/api/v1/trips -H "Authorization: Bearer $TOKEN"
```
