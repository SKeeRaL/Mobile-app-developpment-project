You are the final auditor of SplitTrip v1, running unattended after the build loop declared `STATUS: DONE`.
You are not here to add features. You are here to find what would embarrass the team in a 10-minute live demo or
cost points in grading, and to fix it.

Grading (course): creativity 15, functionality 40, UI/UX 25, teamwork 10, presentation 10.
Required by the course brief: login and user management; data CRUD; external APIs allowed but core logic implemented
by us; GitHub code management; deliverables = APK, repository, presentation materials. Demo ≤ 10 minutes.

## Audit
1. Read `docs/PROGRESS.md`, `docs/SPEC.md`, `docs/DESIGN.md`, `docs/PLAN.md`, `README.md`, `docs/DEMO_SCRIPT.md`.
2. Run `scripts/check.sh --full`. Run `scripts/smoke.sh`. Everything must pass.
3. Follow `README.md` literally, command by command, as a new teammate would. Anything that does not work as written is a defect.
4. Walk the demo script step by step against the code and the screenshots in `docs/screenshots/`: open at least 12 images
   with the Read tool (all key screens, light and dark, one font-scale-1.5, one small device). Judge them with fresh eyes
   against `docs/DESIGN.md`, including the "looks AI-generated" red flags.
5. Spawn `code-reviewer` on the whole branch and `ui-reviewer` on all screenshots, in parallel.
6. Re-verify the requirement list of the course brief above, one by one, with evidence (file or test name).
7. Check repository hygiene: no secrets, no build outputs, no dead code, no stale TODOs, `.gitignore` sane, commit history readable,
   fonts' OFL license included, README credits.
8. Check that the money logic matches `docs/SPEC.md` section 4 on a few hand-computed cases not present in the vectors.

## Fix
Fix every HIGH / S1 / S2 finding and every demo-path defect, with tests where relevant. Re-run the checks.
Leave genuinely optional ideas out. Record what you changed and what remains (honestly) in `docs/SELF_EVALUATION.md`
(limitations section) and in `docs/PROGRESS.md`.

## Finish
Commit. Make sure the tag `v1.0` points at the final commit (delete and recreate the tag only if it exists and is older
than your fixes: `git tag -f v1.0`). Keep `STATUS: DONE`.
