# AI work log

## 2026-11-27 · QC-19 · ENG-01 and ENG-04

- **Tool and request** — Codex. Bilal approved the local setup plan and asked for a public category endpoint, a React table, and before-and-after evidence from PostgreSQL, the API, and the browser.
- **Inputs** — The live [QC-19 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-19), both team handoff documents, the [requirements](requirements.md), and the [QC-18 draft API contract](https://github.com/Bilalkameh/QuizzCraft/blob/QC-18-api-contract/api-contract.md). Local branch `QC-19` starts at `origin/master` commit `0e44b4b`.
- **Implementation** — Added a Spring Boot and JPA backend, PostgreSQL category schema, and a React/Vite client with a same-origin API proxy. The endpoint lists category IDs, names, and statuses. The browser shows each category's database ID and name. The application initializes the schema. The verification operator inserts the category once.
- **Build checks** — `mvn -B verify` passed and produced the runnable JAR. Maven reported no tests to run. `npm.cmd ci --cache ../.qc19/npm-cache` and `npm.cmd run build` passed. The first clean install hit a Windows sandbox child-process restriction. The rerun succeeded outside the sandbox.
- **Restart check** — PostgreSQL SELECT, HTTP 200 from `GET /api/categories`, and the React table in Edge showed the same ID and unique name before and after PostgreSQL and Spring Boot restarted. A PowerShell capture fix reused the original inserted row. The [evidence](qc-19-evidence.md) records the outputs and process IDs.
- **Review** — Bilal approved implementation locally and reserved commit, push, and Jira update for his review. File and evidence review is pending. Proposal submission and instructor or teammate access also await Bilal's confirmation.

## 2026-11-27 · QC-20 · ENG-02 and CAT-01…05 seed

- **Tool and request** — Claude Code (Claude Opus 5.5). Ghadi asked for the QC-20 seed: original published quizzes across categories, difficulties and both formats, one mixed quiz and one private draft, run on a clean database with the expected filter results recorded.
- **Inputs** — The live [QC-20 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-20) (read only), [requirements](requirements.md) §4.1 and §6.3–6.4, and the [QC-18 contract](https://github.com/Bilalkameh/QuizzCraft/blob/QC-18-api-contract/api-contract.md) §2 and §5. Local branch `qc-20-seeding` starts at `master` commit `e371bdb`.
- **Human decisions** — Ghadi kept the work in QC-20, including the tables the seed needs. They chose a seed that loads on startup, approved the proposed quizzes and categories, and chose a known, simple, dev-only admin password. They also approved downloading PostgreSQL 16 into the ignored `.qc19/` folder. Ghadi updates Jira himself. Claude made no Jira changes.
- **Implementation** — `schema.sql` adds users, quizzes, quiz revisions, questions and choices per contract §2, with identity ids that accept explicit values, a check that published revisions are complete, and a limit of one draft per quiz. `data.sql` seeds three categories, the admin, Planets Warm-Up with the contract's ids, two single-format quizzes and the "Moon Basics" draft. Inserts skip rows that already exist and the identity sequences are advanced afterwards. Claude wrote the quiz content and checked every answer. The admin's bcrypt hash came from pgcrypto in the separate `postgres` database, and the extension was dropped afterwards.
- **Checks** — `mvn -B "-Dmaven.repo.local=../.qc19/m2" verify` passed. The sandbox blocked `~/.m2`. On a fresh PostgreSQL 16.16 database, Spring Boot ran on port 8081 because Apache held 8080. It seeded the data, and `docs/qc-20-catalog-check.sql` returned every §6.4 title. After a restart of both servers the output was identical. See the [evidence](qc-20-evidence.md).
- **Review** — Ghadi's review of the files is pending. Commit, push and Jira updates are reserved for Ghadi. The seeded dev password appears in a `data.sql` comment, as §6.3 allows, and is kept out of this log and the evidence.

## 2026-11-27 · QC-22 · CAT-02 and related catalog checks

- **Tool and request** — Codex. Bilal requested the public catalog and detail endpoints, combined filters, revision and visibility rules, and repeatable signed-out checks using the merged QC-20 seed.
- **Inputs** — Live [QC-22](https://net-team-s2bxx850.atlassian.net/browse/QC-22), [AGENTS.md](../AGENTS.md), [README](../README.md), [API contract](../api-contract.md), [requirements §6.4](requirements.md#64-test-data-from-the-qc-20-seed), and the merged PostgreSQL schema and seed. Branch `QC-22` starts at `origin/master` commit `a56cc38`.
- **Implementation** — One PostgreSQL read query powers both routes. It uses the quiz's latest published revision pointer, groups question types by revision, and maps only public metadata. Detail uses the same metadata fields as a catalog item. List order is by quiz ID for a stable result.
- **Checks** — `mvn -B verify` passed with no Maven tests. The PowerShell API check used a separate PostgreSQL cluster and database, seeded by Spring Boot. See the [observed results and QC-23 example](qc-22-evidence.md).
- **Review** — Bilal owns review, commit, push, and the Jira update. QC-23 owns the React filters.

## 2026-11-27 · QC-23 · CAT-01, CAT-02 and CAT-04 catalog UI

- **Tool and request** — Claude Code (Claude Opus 5.5). Rim asked for the next ticket after QC-17. The contract hand-offs assign QC-23 to Rim, and Rim connected the Atlassian and GitHub tools so Claude could read the live tickets.
- **Inputs** — The live [QC-23 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-23) and [QC-22 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-22), both read only. Also [requirements](requirements.md) §4.1, §5.2 and §6.4, and the [QC-18 contract](https://github.com/Bilalkameh/QuizzCraft/blob/QC-18-api-contract/api-contract.md) §4 and §5.1. Local branch `QC-23` starts at `master` commit `a56cc38`.
- **Human decisions** — Rim chose a new branch over committing to `master`. Rim approved downloading Temurin JDK 21 and Maven 3.9.16 into the ignored `.qc19/` folder, and Claude checked both against their published checksums. At Rim's request Claude committed `f71c0f1` and pushed branch `QC-23`. The GitHub connector was refused permission to open the pull request (403), so Rim opened it. At Rim's request Claude also added a comment on QC-23 with the commit, PR, evidence and screenshot links, and moved QC-23 to Done.
- **Implementation** — `frontend/src/catalog/Catalog.jsx` replaces the QC-19 category table with the catalog. It has a category select, Any/Easy/Medium/Hard and Any/Multiple choice/True / false radio buttons, cards with all five contract fields plus question count, a "No quizzes match these filters." state with "Clear filters", and a retry on load errors. Superseded requests are aborted. `styles.css` adds the desktop layout from §5.2. Format uses radio buttons instead of the sketch's checkboxes, because the API accepts one format value.
- **Checks** — `npm.cmd ci` and `npm.cmd run build` passed. QC-22 was still in review (PR #4), so its backend ran from a detached worktree under `.qc19/` and was not merged into `QC-23`. On a fresh PostgreSQL 18.1 database, a headless Edge run of `docs/qc-23/qc-23-ui-check.mjs` passed every step. Science + Easy + True / false showed only Planets Warm-Up, with the draft absent. Science + Hard showed the empty message, and both Clear filters buttons restored all three quizzes. See the [evidence](qc-23-evidence.md) and screenshots.
- **Check on master** — After Bilal merged #5 (QC-23) and #4 (QC-22), `master` at `59bc4b5` was rebuilt with `mvn -B verify` and `npm.cmd run build`, and started on a new, empty `quizzcraft_master` database, which it seeded. The same `docs/qc-23/qc-23-ui-check.mjs` run passed every step again, with the same requests and titles.
- **Review** — Rim reviewed the work and had it committed, pushed and merged as #5. This entry's formatting was restored after the #4 merge resolution flattened it.

## 2026-11-27 · QC-32 · MAKE-01…05 maker screens (interim)

- **Tool and request** — Claude Code (Claude Opus 5.5). Rim asked to start QC-32.
- **Inputs** — The live [QC-32 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-32), plus [QC-27](https://net-team-s2bxx850.atlassian.net/browse/QC-27) and [QC-21](https://net-team-s2bxx850.atlassian.net/browse/QC-21), all read only. Both dependencies were To Do. Also [requirements](requirements.md) §3 J2, §4.3, §5.1 and §7, and the [QC-18 contract](https://github.com/Bilalkameh/QuizzCraft/blob/QC-18-api-contract/api-contract.md) §2–§4 and §5.6. Local branch `QC-32` starts at `master` commit `3bb9306`.
- **Human decisions** — Rim chose to start QC-32 before QC-27 and QC-21 exist, as the ticket allows. With Rim's approval, Claude committed `bc4a834`, pushed branch `QC-32` and moved QC-32 to In Progress. At Rim's request, it also posted a progress comment and a reply mentioning Bilal about the proposed shapes. The GitHub connector was refused permission to open pull requests (403), so Rim opened #7.
- **Implementation** — `/my/quizzes` and `/my/quizzes/:quizId/edit` use `react-router` 7. The editor handles both question types, one correct answer per question, Save draft, Publish (save then publish), and `422` field errors highlighted on each field and question. It also handles `401` and `403`. All maker calls are in `api.js`, and `auth.js` is a token placeholder for QC-21. Contract §4 has no bodies for the draft and My quizzes routes, so Claude proposed them in the [evidence](qc-32-evidence.md) for Bilal to confirm.
- **Checks** — `npm.cmd run build` passed. A stand-in Node API (`docs/qc-32/qc-32-stand-in-api.mjs`) implemented the proposed shapes and the contract's publication rules on port 8080. `docs/qc-32/qc-32-ui-check.mjs` passed all 14 checks in headless Edge. These cover sign-in required, empty publish errors, TF choices, save and reopen, question 2 highlighted, publish to revision 1 and 2, the catalog listing, and playerB's `403`. The QC-23 catalog check still passed against the real `master` backend.
- **Review** — Rim reviewed the work. Ghadi merged #7 on 2026-11-28, before QC-27 and QC-21 merged. The real-API walkthrough is recorded in the 2026-11-28 entry below.

## 2026-11-27 · QC-33 · PLAY-01…06 and REV-01 player, result and history (interim)

- **Tool and request** — Claude Code (Claude Opus 5.5). Rim asked to start QC-33 before QC-29, QC-31 and QC-21 land.
- **Inputs** — The live [QC-33 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-33), and [QC-29](https://net-team-s2bxx850.atlassian.net/browse/QC-29) and [QC-31](https://net-team-s2bxx850.atlassian.net/browse/QC-31), all To Do. Also the approved `QC-25-scoring-and-submission.md` attached to [QC-25](https://net-team-s2bxx850.atlassian.net/browse/QC-25), all read only. Plus [requirements](requirements.md) §3 J3, §4.4–4.5, §5.2 and §7 items 4 and 9, and the [QC-18 contract](https://github.com/Bilalkameh/QuizzCraft/blob/QC-18-api-contract/api-contract.md) §3 and §5.2–5.5. Local branch `QC-33` is stacked on `QC-32` at `bc4a834` to reuse its API helper and routing.
- **Human decisions** — Rim chose to start QC-33 now rather than wait for Hady. With Rim's approval, Claude committed `a45e31e`, pushed branch `QC-33`, moved QC-33 to In Progress and posted a progress comment. Rim opened #8.
- **Implementation** — The play screen has one question at a time, Previous/Next/Skip, a jump strip, change and Clear answer, and a confirmation before submitting with blanks. It submits every question with `null` for blanks to the opened revision, and handles `410`, `422` and `401`. The result screen shows the score, ✓ or ✗, your answer, the correct answer, points, Retake and My history. My history is newest first, with a Removed tag. The catalog cards gained a Start quiz link. All bodies follow contract §5.2–5.5, so no new shapes were proposed.
- **Checks** — `npm.cmd run build` passed. A stand-in Node API (`docs/qc-33/qc-33-stand-in-api.mjs`) served the contract's quiz 101 ids and a true/false fixture, and graded per QC-25. `docs/qc-33/qc-33-ui-check.mjs` passed 18 of 18 headless Edge checks, covering QC-25 cases 01, 02, 03, 05, 06, 07, 08 and 09. Two script selector errors were fixed during the run, and the app was not changed. The QC-32 check (14/14, stand-in) and the QC-23 catalog check (real `master` backend) still passed on this branch.
- **Review** — Rim reviewed the work. Ghadi merged #8 on 2026-11-28, before QC-29, QC-31 and QC-21 merged. The integrated walkthrough is recorded in the 2026-11-28 entry below.
## 2026-11-28 · QC-21 · Registration and sign-in

- **Task and inputs.** Hady asked Codex to implement his active Sprint 1 tasks. QC-21 uses the QC-18 account API contract, ACC-01 through ACC-05, the existing PostgreSQL users table, and the signed-out catalog on master at `3bb9306`.
- **Implementation decisions.** Codex implemented the backend, preserved the existing schema and seeded BCrypt accounts, and documented the one-hour token and in-memory client storage choice for QC-24. Hady’s scope covers the server. The client screen remains Ghadi’s ticket.
- **Review and corrections.** A code review identified input containing a null character that PostgreSQL could reject during account creation or lookup. Codex added validation and regression checks. These are changes from agent review. Human code review can be recorded in the pull request.
- **Observed verification.** Maven verification with PostgreSQL passed all seven account integration tests, including application restart. The frontend built, and a second run exercised the packaged JAR through Vite. [Commands and observations](qc-21-evidence.md).

## 2026-11-28 · QC-24 · ACC-01…03 desktop sign-in

- **Tool and request** — Claude Code (Claude Opus 5.5). Ghadi asked to build QC-24 and run the app to check it.
- **Inputs** — The live [QC-24 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-24) (read only), [requirements](requirements.md) ACC-01…03 and §5.1, the [contract](../api-contract.md) auth routes and token rule, and the QC-21 API on `origin/master` at `c75cdc6`.
- **Human decisions** — Ghadi chose to redirect signed-out visitors to `/signin` and return them afterwards, and to sign new accounts in automatically after registration. Ghadi asked Claude to stop the local `PEMHTTPD-x64` Apache service holding port 8080, which was done through a Windows UAC prompt. Ghadi created the branch and owns the commit, push and Jira updates.
- **Implementation** — The token is held in memory per the contract, replacing the `localStorage` placeholder, and is dropped on sign-out, JWT expiry, an API `401` or reload. Added the sign-in and registration screens and the top-bar account menu. The shared `SignInRequired` component now redirects, so the maker and player screens needed no change.
- **Checks** — `npm.cmd run build` passed. Against the live API on 8080 with Vite on 5173, `docs/qc-24/qc-24-ui-check.mjs` passed 24 of 24 headless Edge checks, including one successful and one denied sign-in. Screenshot review found two problems, a premature "signed in" screenshot and a top bar that grew 8 px after sign-in, and both were fixed before the final run. See the [evidence](qc-24-evidence.md).
- **Review** — Ghadi's review is pending. The checkers for QC-32 and QC-33 still inject a `localStorage` token and need updating by their owner.

## 2026-11-28 · QC-27 · Private drafts and publication

- **Scope** — Bilal requested the maker backend on `QC-27` from `4b7be93f68b8463a5370624d5e71641a59c08b59`. Implemented MAKE-01–06, ACC-03 and revision preservation for REV-01 using live QC-27, the QC-18 contract and QC-32 payloads.
- **Decisions** — Owner identity comes from the JWT subject. Maker transactions lock the owned quiz row. Publication promotes the draft and updates the public pointer atomically. Later drafts copy question and choice content to new rows. The optional description and 2–6 multiple-choice options follow QC-32. Human review is Pending.
- **Checks** — `mvn -B verify` against a separate PostgreSQL 16 database passed all 10 tests. The signed-out `./backend/scripts/check-catalog.ps1` regression passed. Real API requests confirmed validation, ownership denials, preserved revision rows and the catalog switch. [Commands, results and QC-32 payloads](qc-27-evidence.md)
## QC-29 and QC-14 · 28 November 2026

Hady requested the Sprint 2 work that could start immediately. Codex used the approved QC-25 examples, the QC-18 API contract and the current sprint assignments. For QC-29, the first signed-in test expected 201 and observed 404 before implementation. The full run had seven expected failures across sixteen tests. The team’s decision on the proposed implementation is pending. For QC-14, the sprint goal, selected work and review agenda are recorded. Actual effort, demo results and retrospective feedback will be recorded at the team session. [Test commands and results](qc-29-test-results.md) · [Implementation proposal](qc-29-implementation-proposal.md) · [Sprint planning](qc-14-sprint-planning.md)

## QC-29 · Bilal Kameh’s review, 28 November 2026

Hady relayed Bilal’s conditional approval of the scoring design. Bilal will preserve prior published revisions in QC-27. He requested explicit test ownership and one transaction for the removal check, attempt insert and all answer inserts. Codex mapped the nine approved cases, separated the empty-list and invalid-request examples, and strengthened the two-revision test. The PostgreSQL regression run executed 19 checks with 10 expected failures on missing routes. Ghadi’s confirmation and the real-store rollback check remain open. [Review and test ownership](qc-29-implementation-proposal.md) · [Commands and results](qc-29-test-results.md)

## QC-29 · Submission implementation, 28 November 2026

Hady reported that Ghadi delegated the transaction decision and asked Codex to proceed. QC-29 now locks the quiz row in the submission transaction and uses a write adapter that requires that transaction. It saves the authenticated owner, opened revision, score and every answer together. Ghadi can use those tables for QC-31’s private history reads.

The original failing example at `4421457` now returns 201 and 1/3. The focused run passed, then `mvn -B verify` passed all 23 PostgreSQL-backed tests with zero skipped. Forcing the second answer insert to fail rolled back the first answer and the attempt. Two concurrent-transaction tests verified the quiz lock through saving and the removal-first 410 outcome. A signed-in Chromium run displayed 1/3, and the same saved rows survived a PostgreSQL and Spring Boot restart. [Test commands and observed results](qc-29-test-results.md) · [Review and transaction decision](qc-29-implementation-proposal.md)
## 2026-11-28 · QC-26 · Catalog boundary review

- **Scope** — At `4b7be93f68b8463a5370624d5e71641a59c08b59`, reviewed CAT-01–05, MAKE-05/06, PLAY-01/02/04/05, REV-01 and ENG-03 using live Jira, the QC-18 contract and the approved QC-25 attachment. [Review and source record](qc-26-review.md)
- **Commands and outcome** — `git status --short` was empty. Switched to master, ran `git pull --ff-only origin master` and created QC-26. `mvn -B verify` with the README's PostgreSQL test URL passed all 7 tests. `./backend/scripts/check-catalog.ps1` passed all signed-out checks, including metadata shape and revision 1001 → 1002 after a SQL pointer update.
- **Human review** — Pending. Publication pointer constraints and published-content immutability are proposed for QC-36 and QC-37. QC-27 ownership and QC-29 privacy and grading still need backend verification. Fix links are Pending.

## 2026-11-28 · QC-31 · REV-01…04 attempt store and private history

- **Tool and request** — Claude Code (Claude Opus 5.5). Ghadi asked to start QC-31 after checking the Sprint 2 tickets.
- **Inputs** — The live [QC-31 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-31) (read only), the approved QC-25 specification attached to [QC-25](https://net-team-s2bxx850.atlassian.net/browse/QC-25), contract §2, §3, §5.4–5.5 and D4, the QC-33 screens on master, and Hady's `hady/sprint2-scoring` branch (failing QC-29 tests and an implementation proposal), which was read but not merged. Branch `QC-31` is at `origin/master` `cf2a29b`.
- **Human decisions** — Ghadi chose to look at Hady's QC-29 branch before building. Hady's proposal assigns the attempt tables, save and history routes to QC-31, and Claude implemented his proposed save interface unchanged. Ghadi owns the commit, push and Jira updates, and coordinating the interface with Hady.
- **Implementation** — Added `attempts` and `attempt_answers` (ids from 7001), `AttemptStore` (a transactional save that checks the graded result against the published revision, plus result and history reads) and `AttemptController` (`GET /api/me/attempts` and `GET /api/attempts/{id}`, with 401/403/404). The first test run showed that `@Repository` exception translation turned the documented `IllegalArgumentException` into a Spring exception, so the store became a plain `@Component`.
- **Checks** — `mvn -B verify` against PostgreSQL 16.16 ran 12 tests with 0 failures (5 new and 7 from QC-21). These include reopening an attempt unchanged after republication, removal and an application restart. A live headless Edge check of the QC-33 history and result screens with sample graded attempts passed 8 of 8. See the [evidence](qc-31-evidence.md).
- **Review** — Ghadi's review is pending. The live submission flow waits for QC-29.

## 2026-11-28 · QC-31 · Merge fix after QC-29

- **Request** — After pulling master, Ghadi asked Claude to check what was new and then to fix what it found.
- **Finding** — Master now included QC-29 (PR #12), with its own `play/AttemptStore`. On the pushed `QC-31` commit `5330fbb`, `mvn -B verify` failed at startup with `ConflictingBeanDefinitionException` for bean `attemptStore`, so every integration test failed. `schema.sql` also still contained merge conflict markers.
- **Human decision** — Ghadi approved the proposed fix: QC-29's store remains the only writer, and QC-31's class becomes read-only. Hady's code is unchanged.
- **Fix** — Resolved `schema.sql` to one `attempts` definition (QC-29's `statement_timestamp()` default, plus QC-31's 7001 start and history index). Replaced `attempt/AttemptStore` with the read-only `AttemptHistory`, and rewrote the QC-31 tests and live check to create attempts through the real `POST /api/revisions/{id}/attempts` instead of sample data.
- **Checks** — `mvn -B verify` against PostgreSQL 16.16 ran 28 tests with 0 failures (QC-31 5, QC-21 7, QC-29 16). The headless Edge play, submit and history check passed 8 of 8. See the [evidence](qc-31-evidence.md).

## 2026-11-28 · QC-30 · ENG-GQM quality baseline

- **Tool and request** — Claude Code (Claude Opus 5.5). Ghadi asked to do QC-30 after QC-31.
- **Inputs** — The live [QC-30 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-30) (read only), requirements §6.2 (the Quality row), and QC-40, which repeats the measurement. The baseline commit is `4b7be93`. Branch `QC-30` was fast-forwarded to `origin/master` `3a9dcf2` at Ghadi's request.
- **Human decisions** — Ghadi chose `4b7be93`, the last Sprint 1 master commit, as the baseline, and chose to add the tools to the build so QC-40 can rerun one command. Ghadi owns the commit, push and Jira updates.
- **Implementation** — Added the JaCoCo 0.8.16 and SpotBugs plugin 4.10.5.0 plugins to `pom.xml` (SpotBugs reports without failing the build), and ESLint 9.39.5 with pinned React plugins, `eslint.config.js` and `npm run lint` to the frontend. The baseline commit was exported with `git archive` and measured with the same pinned versions from the command line. Local paths were removed from the saved SpotBugs report.
- **Checks** — Baseline: 7 tests, 91.9% lines, 50.0% branches, 3 SpotBugs findings (all judged false positive or low risk; the priority-1 `DMI_RANDOM_USED_ONLY_ONCE` is explained) and 0 ESLint problems in 15 files. A planted lint file produced the expected 4 errors. On the branch, `mvn -B verify` ran 31 tests with both reports and BUILD SUCCESS, and `npm run lint` passed. A first baseline run was discarded because PowerShell's `Select-Object -First` cut Maven off mid-run. See the [baseline](qc-30-quality-baseline.md).
- **Review** — Ghadi's review is pending. The QC-40 targets in the baseline are proposals for the team.

## 2026-11-28 · QC-32 and QC-33 · real-system walkthroughs

- **Tool and request** — Claude Code (Claude Opus 5.5). Rim pulled `master` and asked whether QC-32 and QC-33 could be merged. Both were already merged (#7 and #8, by Ghadi on 2026-11-28), and every dependency (QC-21, QC-24, QC-27, QC-29, QC-31) was merged and Done. Rim asked Claude to run the real-system walkthroughs both tickets require.
- **Inputs** — The live Jira statuses and GitHub pull requests, read only. `master` at `569f382`, including QC-27's `MakerController`/`MakerModels`, QC-29's `PlayService` and QC-31's `AttemptHistory`. Branch `qc-32-33-integration` from that commit.
- **Contract check** — QC-27 adopted the maker shapes proposed in `qc-32-evidence.md` field for field. Play, result and history match contract §5.2–5.5. Both "another user" cases return `403`. No API-related frontend change was needed.
- **Checks** — These ran on a fresh `quizzcraft_qc3233` database on the local PostgreSQL 18.1 cluster, with the real backend and Vite.
  - Backend `mvn -B verify` passed, with integration tests skipped (no `QUIZZCRAFT_TEST_DB_URL`) and three report-only SpotBugs findings outside these tickets. Frontend `npm.cmd run lint` and `npm.cmd run build` passed.
  - `docs/qc-32/qc-32-real-check.mjs` passed 12 of 12 on its second run. The first run's one failure was a script check that read the `401` before sign-in.
  - `docs/qc-33/qc-33-real-check.mjs` passed 15 of 15, with real attempt IDs 7009–7012. Test accounts were registered per run with random, unrecorded passwords.
- **Bug fixed** — The QC-33 walkthrough found that a reloaded result page reused the submission result from the browser's saved navigation state and showed it without a session. `AttemptResult.jsx` now uses that state only while signed in. Otherwise it loads from the server, which asks for sign-in. A walkthrough check covers it.
- **Not covered** — The QC-33 check against the real API does not cover removal during play (`410`, D3), because no admin removal route exists yet (QC-35). The stand-in check still covers it.
- **Review** — Rim's review of the fix, evidence and screenshots is pending. Commit, push, the pull request and the Jira updates wait for Rim's go-ahead.

## 2026-11-29 · QC-37 · second design-review fix and third refactoring

- **Tool and request** — Claude Code (Claude Opus 5.5). Rim asked to start Sprint 3. Rim's tickets are QC-37 and QC-42, and QC-42 is left until the other Sprint 3 work lands.
- **Inputs** — The live [QC-37](https://net-team-s2bxx850.atlassian.net/browse/QC-37) and the other Sprint 3 issues, all read only. Also the [QC-26 review](qc-26-review.md), whose finding "Published content lacks a database write guard" names QC-37, plus `schema.sql`, `data.sql`, `MakerRepository` and the integration tests. Branch `QC-37` from `master` at `feb645a`.
- **Human decisions** — Rim chose the full guard (edits, deletions and additions) over guarding only edits and deletions, which accepts small changes to Ghadi's seed, the QC-29 and QC-31 fixtures and Bilal's catalog script. For the refactoring, Rim chose the shared error record (duplicated code), which is not in the QC-26 review and so cannot overlap with QC-36. Rim also asked that commits and pull requests carry no Claude attribution, so these commits have none. This log still records the AI use, as AGENTS.md requires.
- **Implementation** — Commit `0877bf9` extracts `common.ApiError` from four duplicated error records. Commit `836da27` adds PostgreSQL triggers that refuse changes to published revisions, questions and choices, and changes the seed and the three fixtures to build a draft and then publish it. See the [evidence](qc-37-evidence.md).
- **Checks** — The baseline at `feb645a` passed 31 tests. After the refactoring, 33 tests passed, and 11 real error responses were byte-identical before and after. The new guard test failed 13 of 14 before the triggers and passed 14 of 14 after. The full suite passed 47 tests with 0 failures. The packaged app started on a database seeded by the old code and refused an answer-key change. The updated catalog-script SQL produced the expected catalog.
- **Incident** — The first `mvn verify` overwrote `backend/target` while the earlier session's backend on port 8080 was running from it. That process can no longer load some classes, and its 403 responses hang. Stopping it was refused because Rim had asked to keep the servers running, so it is left for Rim to decide. Later builds skipped repackaging or used copies under the ignored `.qc19/` folder.
- **Review** — Rim's review is pending, and QC-37 also needs a teammate's peer review. Push, the pull request and Jira updates wait for Rim's go-ahead.
## 2026-11-29 · QC-34 · Category administration

- **Request and inputs** — Bilal asked Codex to implement Sprint 3 category administration locally. Read live QC-34, AGENTS.md, README.md, MOD-01/MOD-02/MOD-04, UAT-5 category steps, and the QC-18 admin routes and D5. Started from a clean checkout and fast-forwarded master before branching at `feb645a7f2c806e45e9bcdaf69c2b5585d1ba170`.
- **Implementation decisions** — Reused the ADMIN guard and the maker's category-status checks. PostgreSQL enforces global name uniqueness, including names held by retired rows. Rename and retirement update the existing row, and the maker picker disables an existing retired selection while excluding it for new assignments. Quiz removal belongs to QC-35.
- **Checks** — `mvn -B verify` with `QUIZZCRAFT_TEST_DB_URL` ran 33 PostgreSQL integration tests with zero failures, errors, or skips. `npm.cmd run lint` and `npm.cmd run build` passed. Edge verified the admin and regular-user flows with the real API. [Commands, results, and screenshots](qc-34-evidence.md)
- **Human review** — Bilal requested local changes for review and retained responsibility for commit, push, merge, and Jira updates. Review is pending.

## 2026-11-29 · QC-35 · Admin removal and preserved attempts

Hady asked Codex to implement and verify QC-35. The implementation sets the quiz status to REMOVED. This PostgreSQL update takes the quiz-row lock that the submission service already uses to serialize a save with removal. Published revisions, responses and scores stay available to the attempt owner.

During code review, Codex found that the result screen could reuse graded answers from browser navigation history after an account switch. Result and history views now check the current session, and the result page loads feedback through the owner-checked API. The Retake action checks current public availability, including when opening a bookmarked result.

The new lifecycle check failed with 404 on the starting commit, then passed with QC-35. All 32 database-backed tests passed. Chromium also verified cancel, confirm, filtered catalog visibility, denied actions, and the saved result after restarting Spring and PostgreSQL. The frontend passed lint and its production build. Human PR review is pending. [Commands, observations and screenshots](qc-35-evidence.md)

### QC-35 integration after QC-34

Hady asked Codex to fetch the updated master and redo the integration for his open PR. Master at `e7bab20` and the QC-35 branch at `dff51e4` both added an **Admin** link. Codex resolved the navigation conflict with one admin entry and separate Categories and Quizzes sections, and preserved both teams' AI-log entries.

All 34 PostgreSQL-backed tests passed. Chromium verified both admin workflows, including removal from a retired category and private history after an application and database restart. ESLint and the production build passed. [Combined verification](qc-35-evidence.md#integration-with-qc-34-on-29-november)

## 2026-11-29 · QC-38 · ENG-TEST-AUDIT, ENG-DEFECT and PLAY-01

- **Tool and request** — Claude Code (Claude Opus 5.5). Ghadi asked to start QC-38 before QC-40.
- **Inputs** — The live [QC-38 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-38) (read only), requirements §4.1–4.6 and §6.4, contract §5.1–5.2, and the backend tests and code at `e7bab20`. QC-35 was merged during the work, so the results were repeated on `de950e0`.
- **Human decisions** — Claude stopped with a draft classification before editing tests. Ghadi chose three of the four proposed corrections (hidden answer key, two correct choices, catalog filters), left the sign-out check unchanged, and chose to edit the weak tests in place with one new catalog class. Ghadi owns the commit, push and Jira updates.
- **Correction** — Claude first told Ghadi that the maker and admin category code had no test classes. Reading the files showed that their tests are in `AuthAccessIntegrationTest`.
- **Checks** — Green baselines: 33 tests on `e7bab20` and 34 on `de950e0`. A point for a blank answer failed 7 and 8 tests. Of 11 planted defects on `de950e0`, the original tests caught 8 and the corrected tests 11. With correct scoring, the corrected suite passed 44 of 44 on the branch after Ghadi pulled `de950e0`. Defects were planted only in exported copies, and production code is unchanged. See the [evidence](qc-38-evidence.md).
- **Review** — Ghadi's review of the classification is pending. Claude wrote some of the audited tests, so that review matters.
## 2026-11-29 · QC-36 · Publication pointer and two refactorings

- **Request and inputs** — Bilal asked Codex to implement ENG-REVIEW and ENG-REFACTOR for QC-36. Read the live Jira ticket, working agreements, README, requirements, QC-26 review, Hady's decision, and PR #22's file list and SQL diff. Fast-forwarded master and branched locally at `de950e0ac2790b48cb7ea7297c38e5ec5a6b6df7`. [Hady's review decision](https://github.com/Bilalkameh/QuizzCraft/pull/11#issuecomment-7244504549)
- **Implementation** — Used a composite PostgreSQL foreign key to enforce same-quiz published pointers in both directions. Retained the catalog guards and the maker transaction and lock. Moved the category response to a top-level record and extracted ordered question loading from maker metadata loading.
- **Verification** — `mvn -B verify` with `QUIZZCRAFT_TEST_DB_URL` ran 35 PostgreSQL integration tests with zero failures, errors, or skips. The concurrent publish test demonstrated overlapping requests at the database lock. Separate SQL checks covered a populated legacy upgrade and PR #22's draft-first seed with the new pointer constraint. [Commands, results and refactoring diffs](qc-36-evidence.md)
- **Human review** — Hady approved the design direction. Peer review of the implementation is pending. Bilal retained commit, push, merge and Jira updates.

## 2026-11-29 · No ticket yet · category background pictures

- **Tool and request** — Claude Code (Claude Opus 5.5). Rim asked for background pictures on two local quizzes, then changed the request to one picture per category, shown behind any quiz in that category.
- **Inputs** — `master` at `de950e0` (including QC-34 and QC-35). The public quiz detail route (`GET /api/quizzes/{id}`) already returns the category, so no backend change was needed. Branch `category-backgrounds`.
- **Human decisions** — Rim chose original drawings over third-party or public-domain images, and a team feature over a local-only change. Rim stopped the first ticket draft, which described per-quiz pictures, to change the scope. A second ticket attempt was blocked by Claude Code's permission check, so this work has no Jira ticket yet. Commits carry no Claude attribution, at Rim's request.
- **Implementation** — Five original SVGs, one per category. `CategoryBackdrop.jsx` matches the category name and renders the picture full-page into `<body>`. `PlayQuiz` and `AttemptResult` use it, and the quiz shows on a translucent card. See [category-backgrounds.md](category-backgrounds.md).
- **Checks** — `npm.cmd run lint` and `npm.cmd run build` passed. A headless Edge run showed the picture for all five categories and on a result page. The first layout placed the picture inside the panel, and it was fixed by rendering into `<body>`.
- **Review** — Rim's review is pending. A Jira ticket is needed before merging.

## 2026-11-29 · QC-40 · ENG-GQM repeated measurement and improvement

- **Tool and request** — Claude Code (Claude Opus 5.5). Ghadi asked to check and do the last Sprint 3 ticket.
- **Inputs** — The live [QC-40 issue](https://net-team-s2bxx850.atlassian.net/browse/QC-40) (read only), the [QC-30 baseline](qc-30-quality-baseline.md), QC-38, and master at `6b25f8f`.
- **Human decisions** — Claude presented four verified findings. Ghadi chose A (untested `auth` decisions), B (category null character, `500`) and C (two SpotBugs findings in `ApiError`), and left D (some 4xx bodies outside the contract shape) as a limitation. Ghadi owns the commit, push and Jira updates.
- **Implementation** — Tests first. B and C failed as expected before the fixes, and the new `auth` tests passed without a production change. Added `TokenRulesTest` and two account tests, a null-character check in `AdminCategoryController`, and a defensive copy in `ApiError`.
- **Checks** — Same pinned tools as QC-30. 85 tests, 0 failures. `auth` branches 21 / 42 at the baseline, 23 before and 41 after. Overall branches 163 / 220 to 183 / 222. SpotBugs 5 to 3. ESLint 0 problems in 18 files. Ten planted `auth` defects: 0 caught before, 10 after. See the [comparison](qc-40-quality-improvement.md).
- **Review** — Ghadi's review is pending. Bilal and Rim should review the changes to `AdminCategoryController` and `ApiError`.
## 2026-11-29 · QC-42 · Clean-clone release rehearsal and release documents

- **Tool and request** — Claude Code (Claude Opus 5.5). Rim asked to update Jira for the merged QC-37, start QC-42, push the test fix, restore the local site, post the blocker on QC-42 and write the release documents.
- **Inputs** — The live [QC-42](https://net-team-s2bxx850.atlassian.net/browse/QC-42) and the Sprint 3 issues, the [README](../README.md), [requirements](requirements.md) §4, §6.5–6.7, the contract, and every ticket's evidence file. A fresh `git clone` of `master` at `abb98a2`.
- **Human decisions** — Rim approved stopping the local site's servers so the README could run on its fixed ports, and restoring the site afterwards. Rim approved pushing the test-fix branch and posting the QC-42 blocker comment, which mentions Hady and Bilal for review. Commits carry no Claude attribution, at Rim's request.
- **Findings** — `mvn -B verify` fails on every fresh clone of `abb98a2`. The QC-37 merge resolution left `AttemptHistoryIntegrationTest` uncompilable, and a QC-36 test asserted which of two correct guards refuses a write. Commit `85a9046` on `qc42-fix-attempt-history-test` fixes both, changing tests only. Other findings: README drift (PostgreSQL version and the persistence "table"), the Windows jar lock during `mvn verify`, and 5 report-only SpotBugs findings, 2 of them introduced by the QC-37 `ApiError` refactoring.
- **Checks** — These ran on a clean clone with fresh PostgreSQL 18.1, using the README commands. The full regression ran 61 tests with 0 failures, with the fix. `npm ci` (0 vulnerabilities), lint and build passed. The seed check matched §6.4. `docs/qc-42/qc-42-uat.mjs` passed UAT-1 to UAT-5 at 42/42 before and 7/7 after restarting PostgreSQL and Spring Boot. Persistence and secret handling also passed. Three script selector errors were fixed during the run, and the database was reset so the recorded pass is one uninterrupted run.
- **Documents** — [QC-42 evidence](qc-42-evidence.md), [release notes](release-notes.md) (user guide, API summary, deployment notes, maintenance plan, asset and license review from actual package metadata, and limitations), the [demo script](demo-script.md), and the full [traceability matrix](requirements.md#67-traceability-matrix) with 34 of 34 M requirements.
- **Review** — The fix PR needs review by Hady or Bilal. Run 2 on the merged commit is pending, and so are Rim's review of the documents and the QC-42 Jira closure.
