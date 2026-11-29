# QC-42 release rehearsal from a clean clone

ENG-04, ENG-01–03 and every **M** requirement through the acceptance scripts in [requirements §6.5](requirements.md#65-user-acceptance-scripts). The release documents are the [release notes](release-notes.md) (user/API, deployment, maintenance, assets and licenses, limitations), the [demo script](demo-script.md) and the [traceability matrix](requirements.md#67-traceability-matrix).

## Result

| Run | Commit | Outcome |
| --- | --- | --- |
| 1 | `master` at `abb98a2` (after QC-34 to QC-38 and the category backgrounds) | **Blocked.** `mvn -B verify` fails on every fresh clone. See [Release blockers](#release-blockers-found). |
| 1, with the fix | `abb98a2` + `85a9046` (branch `qc42-fix-attempt-history-test`, tests only) | **Pass.** 61 automated tests, 42/42 UAT checks before the restart, 7/7 after the restart, persistence and secret handling all pass. |
| 2 (final) | `master` after the fix merges | *Pending.* The same commands and script are rerun on one named commit. |

The release exit criterion in §6.6 needs one named commit with everything green, so it is met only after run 2.

## Environment

- Windows 11, PowerShell, headless Microsoft Edge for the browser checks.
- Temurin JDK 21.0.13, Apache Maven 3.9.16, Node.js 24.13.0, npm 11.6.2.
- **PostgreSQL 18.1.** The README asks for 16. Nothing in the run depended on the version, as noted in the [release notes](release-notes.md#known-limitations).
- Repository: `git clone https://github.com/Bilalkameh/QuizzCraft.git`, then `git checkout abb98a2`. The clone had no `.qc19`, `node_modules`, `target` or `dist`, and `git status` was clean.
- The local site that normally uses ports 55432, 8080 and 5173 was stopped for the run, with Rim's approval, so every README command ran unchanged.

## Steps and observed results (run 1)

| # | README section and command | Observed |
| --- | --- | --- |
| 1 | *Local setup*: `initdb`, `pg_ctl … start`, `createdb` | Cluster on `127.0.0.1:55432` and an empty `quizzcraft` database. In this automated shell, `pg_ctl start` was launched with `Start-Process` and output redirected, because the server process holds the caller's output pipe open. In a normal terminal the README command works as written. |
| 2 | *Start the application*: `mvn -B verify` with `QUIZZCRAFT_TEST_DB_URL` from the *Account API and tests* section | **At `abb98a2`: BUILD FAILURE**, test compilation error. With the fix: **BUILD SUCCESS, 61 tests, 0 failures, 0 errors, 0 skipped.** The suites: AttemptHistoryIntegrationTest 6, AuthAccessIntegrationTest 13, CatalogFilterIntegrationTest 10, ApiErrorJsonTest 2, PublishedContentGuardIntegrationTest 14, PlaySubmissionIntegrationTest 16. JaCoCo and SpotBugs reports were written, with 5 SpotBugs findings, all report-only. |
| 3 | `java -jar target/quizzcraft-api-0.1.0-SNAPSHOT.jar` | Started in about 6–10 s and created the schema and seed on the empty database |
| 4 | `npm.cmd ci --cache ../.qc19/npm-cache`, `npm.cmd run build`, `npm.cmd run lint` (QC-30), `npm.cmd run dev` | 263 packages, **0 vulnerabilities**. Build passed, ESLint reported no findings, and Vite served `http://127.0.0.1:5173/` |
| 5 | README URLs | React returned `200`. `GET http://127.0.0.1:8080/api/categories` returned `200` with Geography, Science and Mathematics. |
| 6 | Seed check: `psql … -f docs/qc-20-catalog-check.sql` (ENG-02) | 3 categories, 1 user, 4 quizzes (3 published plus the Moon Basics draft), 11 questions and 27 choices. No invalid answer keys. All 8 filter rows matched §6.4. The next ids are quiz 105 and revision 1002. |
| 7 | UAT-1 to UAT-5 before the restart: [`qc-42/qc-42-uat.mjs`](qc-42/qc-42-uat.mjs) `before` | **42/42 pass** ([results](qc-42/results-before.json)). The database was reset to empty and the backend restarted first, so this is one uninterrupted pass. |
| 8 | *Verify database persistence*: insert `QC-19-32153c8d…` with `psql`, then SELECT and GET | id 5, returned by both |
| 9 | Stop Spring Boot, `pg_ctl … restart`, start the same `java -jar` | PostgreSQL PID changed from 18308 to 6824. Spring Boot started again. |
| 10 | SELECT and GET again | id 5 with the same name in both. **Persistence passes.** |
| 11 | UAT after the restart: `qc-42-uat.mjs after` | **7/7 pass** ([results](qc-42/results-after.json)) |
| 12 | Secret handling | Pass. See [below](#secret-handling). |

### Acceptance results (§6.5)

| UAT | Requirements | Checks | Key observations |
| --- | --- | --- | --- |
| UAT-1 Visitor | CAT-01–05, ACC-03 | 7/7 | 3 published quizzes with all card fields. Science + Easy + True/false shows only Planets Warm-Up, the mixed quiz shown once and the draft hidden ([screenshot](qc-42/uat1-filter-match.png)). Clear filters restores all three. Science + Hard shows the "no match" message ([screenshot](qc-42/uat1-filter-empty.png)). Draft 104 returns `404`. Start quiz while signed out redirects to sign-in. |
| UAT-2 Accounts | ACC-01–05 | 9/9 + 2 after the restart | Registration signs in automatically. A duplicate email shows the UI message and returns `409 EMAIL_TAKEN`. A wrong password shows one generic error and returns `401 INVALID_CREDENTIALS`. There is no Admin menu for a user. Registering with `"role":"ADMIN"` and then calling an admin route returns `403`. Signed-out create, play and history return `401`. Both players sign in again after the restart. |
| UAT-3 Maker | MAKE-01–06 | 8/8 | The draft (1 MC, 1 TF) reopens intact after signing out and in, and is not in the catalog. Publishing without a correct answer on Q2 returns `422` and highlights Q2 ([screenshot](qc-42/uat3-validation.png)). The fixed quiz publishes into the catalog. playerB's PUT and publish return `403`. The republish is revision 2. |
| UAT-4 Player | PLAY-01–05, REV-01–03 | 9/9 | The play payload has no answer key. Change, clear and skip produce exactly `[5001→9002, 5002→9004, 5003→null]` sent to revision 1001. **Attempt 7001 scores 1/3** with feedback ([screenshot](qc-42/uat4-result-1of3.png)). The retake is attempt 7002 at 3/3, and history lists both. playerA reading 7001 gets `403`, and signed out gets `401`. After the admin republished Planets Warm-Up, 7001 still shows revision 1001's question and 1/3. |
| UAT-5 Admin | MOD-01–04, PLAY-06, REV-04 | 9/9 + 5 after the restart | Created "History" and renamed it "World History". Retired Science, which still filters to Planets Warm-Up ([screenshot](qc-42/uat5-categories.png)). A draft using Science returns `422 Category is retired`. playerB had play open when the admin removed the quiz, and the submit shows the removal message with no attempt saved ([screenshot](qc-42/uat5-removed-while-playing.png)). The catalog omits the quiz, and its detail and play return `404`. playerA's admin calls return `403`. After the restart, 7001 reopens at 1/3 with its original question ([screenshot](qc-42/after-restart-attempt.png)), history marks both attempts "Quiz removed" ([screenshot](qc-42/after-restart-history.png)), and the category changes persisted. |

### Secret handling

- No secret files are tracked, and no password, key or token values appear in tracked code. `.gitignore` excludes `.qc19/`, `target/`, `node_modules/` and `dist/`, and after the whole run `git status` showed only the two test fixes.
- `QUIZZCRAFT_JWT_SECRET` defaults to empty, so a random key is generated at each start, and a configured key shorter than 32 bytes is refused. A token issued before the restart was rejected with `401` afterwards.
- The only credential in the repository is the documented dev-only demo admin in a `data.sql` comment, which §6.3 allows for local demos. It is listed as a limitation in the release notes.
- The UAT script reads the admin password from the environment and generates random passwords for test accounts. Its state file, which holds those passwords, is not committed.

## Release blockers found

| # | Location | Problem | Fix (`85a9046`, review pending) |
| --- | --- | --- | --- |
| 1 | `AttemptHistoryIntegrationTest.attemptKeepsItsOriginalRevisionAfterRepublicationRemovalAndRestart` | **Does not compile.** The QC-37 merge resolution (`80db71f`) kept two lines of the old test next to QC-35's rewrite, so `attempt` and `original` are declared twice. Every `mvn -B verify` on `master` fails. | Remove the two leftover lines and keep QC-35's version, which republishes through the maker API |
| 2 | `AuthAccessIntegrationTest.publicationPointerRejectsInvalidTargetsAndTargetChanges` | Expects QC-36's foreign key to refuse changing published revision 1001, but QC-37's trigger refuses first ("Published revision 1001 is immutable"). The behavior is correct and the oracle was too specific. Each change passed on its own branch, and the failure appeared only once both were merged. | Accept either guard for the two revision-side statements. The pointer-side statements still require `quizzes_latest_publication_fk`. |

## Other findings

These are not blockers. They are recorded in the [release notes](release-notes.md#known-limitations). Findings 1–3 are corrected in the README on the `QC-42` branch.

1. The README says PostgreSQL 16. The rehearsal used 18.1 without problems.
2. The README's persistence section says to "record the ID and name shown in the table" on the React page. That category table was replaced by the catalog in QC-23. The new category appears in the catalog's Category filter instead.
3. On Windows, `mvn -B verify` fails at `repackage` if `java -jar` is still running from the same `target/` folder, because the jar is locked. The README runs `verify` first, so following its order avoids this.
4. SpotBugs reports 5 findings, report-only per QC-30. Two of them, `EI_EXPOSE_REP` and `EI_EXPOSE_REP2` on `common.ApiError`, are new since the QC-30 baseline and come from the QC-37 refactoring, because the record exposes its mutable `fieldErrors` list. This is a candidate for QC-40.
