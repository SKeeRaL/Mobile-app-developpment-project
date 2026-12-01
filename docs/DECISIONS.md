# Decisions

Append new decisions at the bottom with the next number. Never silently reverse one: add a new entry that supersedes it.
Format: `D-NNN — title — decision — why — consequences`.

## Inherited from the project proposal (fixed)
- D-001 — Platform — Native Android, Kotlin, Jetpack Compose, Material 3 components restyled by `docs/DESIGN.md` — course requires native Android/Kotlin — no cross-platform frameworks.
- D-002 — Backend — Own REST server in Kotlin with Ktor — course wants us to implement CRUD ourselves; Firebase-style services are excluded — all data flows through our API.
- D-003 — Database — SQLite through Exposed — zero-install demo hosting, single file, enough for a class project — migrations in code.
- D-004 — Auth — Email + password, BCrypt, JWT (7 days) — simple, standard, fully ours — no refresh tokens, no social login in v1.
- D-005 — Money — Integer minor units, `BigDecimal` rates, largest-remainder rounding, deterministic tie-breaks — avoids floating-point drift and makes results testable — see SPEC 4.
- D-006 — Rates — One public keyless exchange-rate API called by the server, cached, with fallback table; each expense stores its own rate snapshot — resilient demo, historical correctness.
- D-007 — Settle-up — Optimal (max zero-sum groups, ≤ 12 people) with Greedy fallback; shown with "saves N payments" — creativity point and a provable guarantee (≤ n − 1).
- D-008 — Shared logic — `:core` JVM module used by server and app — the app previews splits live with the same code the server trusts.
- D-009 — Design — Black/white + one blue `#3D5AFE`, Archivo, hairlines, no gradients/shadows — matches the proposal deck and avoids the "AI-generated" look.
- D-010 — Languages — UI in English by default, Korean and French added — team and audience context (Seoul, French/Korean members).

## Decided during the build
<!-- Add D-011… here: versions chosen (with the compatibility reasoning), screenshot tool (Roborazzi vs Paparazzi), HTTP client, rate API chosen, anything that deviates from the SPEC. -->
- D-011 — Toolchain and library versions (looked up 2026-12-01 with `scripts/versions.sh`, latest *stable* only) — Gradle 9.7.1 wrapper; AGP 9.5.3 (9.6 is alpha) with AGP 9 built-in Kotlin support (no `kotlin-android` plugin on `:app`); Kotlin 2.4.21 (2.5 is RC) for `kotlin-jvm`, `plugin.serialization`, `plugin.compose`; JDK 17 toolchain (foojay resolver; daemon JVM 17); compileSdk 37.2, targetSdk 37, minSdk 26; Compose BOM 2026.11.01, activity-compose 1.13.0, navigation-compose 2.10.2, lifecycle 2.11.1, core-ktx 1.19.1, appcompat 1.8.0, datastore 1.3.0, splashscreen 1.2.0; Ktor 3.6.2; Exposed 1.6.1; sqlite-jdbc 3.54.1.0; kotlinx-serialization 1.13.0; kotlinx-coroutines 1.11.0; at.favre bcrypt 0.10.2; logback 1.6.8; JUnit 6.1.3 (Jupiter) for `:core`/`:server`, JUnit 4.13.2 + Robolectric 4.18.1 for `:app`; Kover 0.9.11; Roborazzi 1.80.0 — all newest stable releases; AGP 9.5 requires Gradle ≥ 9.x and supports Kotlin 2.4; the clean multi-module build (`:core:test :server:test :app:lintDebug :app:assembleDebug`) passes with this set — catalog is `gradle/libs.versions.toml`, any bump must re-run `scripts/check.sh --full`.
- D-012 — No kotlinx-datetime — timestamps are ISO-8601 strings / `java.time` on the JVM (`:core` and `:server` are JVM, `:app` minSdk 26 has `java.time`) — one dependency fewer, no multiplatform need — dates in DTOs are `String` (ISO-8601) validated on the server.
- D-013 — Coverage tool: Kover (JetBrains, Gradle-native for Kotlin JVM) rather than JaCoCo — simpler config, no agent setup — `./gradlew :core:koverVerify` enforces the M1 ≥ 95 % line rule on logic packages.
- D-014 — Screenshot tool: Roborazzi + Robolectric (JVM, no emulator, runs in `scripts/check.sh --full` via `verifyRoborazziDebug`) rather than Paparazzi — works with AGP 9 and Robolectric already used for app unit tests — screenshots recorded to `docs/screenshots/` (configured in M4).
