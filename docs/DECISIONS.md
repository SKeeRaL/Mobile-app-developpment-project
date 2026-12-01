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
