# QC-34 category administration evidence

2026-11-29 · Sprint 3 · Local branch `QC-34` · Base `feb645a7f2c806e45e9bcdaf69c2b5585d1ba170`.

The working tree was clean on `QC-27` before switching to `master`. `git pull --ff-only origin master` advanced it from `4b7be93` to `feb645a`. `git switch -c QC-34` created the local branch at the fetched `origin/master`.

Scope follows MOD-01, MOD-02, MOD-04, the category steps in UAT-5, and contract decision D5. Quiz removal belongs to QC-35. [Jira QC-34](https://net-team-s2bxx850.atlassian.net/browse/QC-34) · [Requirements](requirements.md) · [QC-18 API contract](https://github.com/Bilalkameh/QuizzCraft/blob/QC-18-api-contract/api-contract.md)

## PostgreSQL and API

Used the [README](../README.md) loopback-only PostgreSQL 16.16 cluster. The test classes created and removed their own schemas.

```powershell
# Repository root, then backend
& .qc19/pgsql/bin/pg_ctl.exe -D .qc19/pgdata -l .qc19/pgdata.log -o '-h 127.0.0.1 -p 55432' -w start
cd backend
$env:QUIZZCRAFT_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:55432/quizzcraft'
mvn -B verify
```

Maven reported `BUILD SUCCESS`. Surefire reported **33 tests, 0 failures, 0 errors, 0 skipped** across AuthAccess (12), AttemptHistory (5), and PlaySubmission (16). SpotBugs reported three findings in existing code (`AccountService`, `AuthSecurity`, and `Category`).

| Check | Observed |
| --- | --- |
| Create, rename, repeat retirement | `201`, `200`, then identical `200` retirement responses with the original category ID and `RETIRED` status. |
| Name validation | Input was trimmed. Blank and oversized names returned `422` with the `name` field. PostgreSQL name conflicts returned `409 CATEGORY_NAME_CONFLICT` for active and retired names. Names remain reserved while any category has that name. |
| Permissions | All three writes returned `403 FORBIDDEN` for a regular user and `401 UNAUTHORIZED` when signed out. |
| Existing publication | Public categories and the filtered catalog returned the retired category. Public detail and authenticated play returned the original publication, and submission returned `201`. |
| Maker restrictions | New draft assignment and publication of a previously saved draft each returned `422` with `categoryId: Category is retired`. The existing publication remained available. |

The two QC-34 cases are `adminCategoryValidationAndAuthorization` and `retiredCategoryStaysWithItsPublicationAndBlocksMakerWrites`. [Integration tests](../backend/src/test/java/com/quizzcraft/auth/AuthAccessIntegrationTest.java)

## Frontend and browser

Installed frontend dependencies with the lockfile. The first install needed registry access for cache misses. The build needed to run outside the sandbox after esbuild returned `spawn EPERM`. ESLint reported zero findings and Vite built successfully with a React Router warning about an ignored `use client` directive.

```powershell
# From frontend
$env:npm_config_offline = 'false'
npm.cmd ci --cache ../.qc19/npm-cache --fetch-retries=1
npm.cmd run lint
npm.cmd run build
npm.cmd run dev
```

The Edge walkthrough used a separate database seeded by the packaged API. The script registered disposable accounts with generated credentials and provisioned one as an administrator in that database. The first pass reached catalog and play, then timed out on an overly strict maker-picker selector. After correcting the selector, the two category fixtures were reset in the browser database for the rerun.

```powershell
# From the repository root
& .qc19/pgsql/bin/createdb.exe -h 127.0.0.1 -p 55432 -U quizzcraft quizzcraft_qc34_browser
$env:npm_config_offline = 'false'
npm.cmd install --prefix .qc19/qc34-browser --cache .qc19/npm-cache --no-save --no-package-lock playwright-core

# Separate terminal from backend
$env:QUIZZCRAFT_DB_URL = 'jdbc:postgresql://127.0.0.1:55432/quizzcraft_qc34_browser'
java -jar target/quizzcraft-api-0.1.0-SNAPSHOT.jar

# From the repository root once the API and Vite are ready
node docs/qc-34/browser-check.mjs
```

The rerun passed all five browser checks.

- The admin saw blank and duplicate-name feedback, created History, renamed Science to Space Science, and retired category 2. [Admin screenshot](qc-34/admin-retired-category.png)
- The regular user saw no Admin navigation or controls, and direct navigation displayed “Access denied.”
- Selecting Space Science (retired) returned `200` and showed Planets Warm-Up as the only result. Its first question opened when the regular user selected **Start quiz**. [Catalog screenshot](qc-34/catalog-retired-category.png)
- The maker picker omitted Space Science for a new quiz. [Browser script](qc-34/browser-check.mjs)

Public quiz detail was exercised through the API. The current React catalog links directly to play. The current history screen has no category field to update. Bilal's review is pending. Changes are local and uncommitted.
