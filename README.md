# SplitTrip — Android app (UI/UX part)

Kotlin + Jetpack Compose, built with the same Gradle/AGP/Compose versions as the course labs.
Runs on its own today with an in-memory fake backend, so every screen can be demoed.

## Screens
| Screen | File | What it does |
|---|---|---|
| Sign in / Sign up | `ui/screens/AuthScreen.kt` | Email + password, name and home currency on sign-up |
| My trips | `ui/screens/TripsScreen.kt` | List trips with total spent; create, rename, delete |
| Trip detail | `ui/screens/TripDetailScreen.kt` | Tabs: Expenses, People (invite/remove), Settle up (balances + who pays whom) |
| Add / edit expense | `ui/screens/ExpenseEditScreen.kt` | Amount + currency, payer, 4 split modes with live per-person preview, delete |
| Profile | `ui/screens/ProfileScreen.kt` | Name, home currency, sign out |

## Connecting the real backend (Noah)
All screens go through `data/SplitTripRepository.kt`. `data/FakeRepository.kt` implements it in memory.
Write an `ApiRepository` that calls the Ktor REST API (JWT in the `Authorization` header) and pass it to
`AppViewModel` instead of `FakeRepository()`. No screen needs to change.

## Core logic (Erwan)
`data/SplitMath.kt` has a client-side version of the 4 split modes and a greedy settle-up (≤ n − 1 payments)
so the UI can preview shares and the fake can settle. Replace it with the real core module when it is ready.
`app/src/test/.../SplitMathTest.kt` checks the Jeju example from the proposal (6 payments → 2).

## Try it
Open this folder in Android Studio and run `app`. The fake has one seeded account and the Jeju trip;
see the comment at the top of `FakeRepository.kt`. You can also create a new account on the sign-up screen.
