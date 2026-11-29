# QC-40 · Repeated quality measurement and improvement

29 November 2026 · Ghadi · [Jira QC-40](https://net-team-s2bxx850.atlassian.net/browse/QC-40) · Repeats the [QC-30 baseline](qc-30-quality-baseline.md)

**Result.** The baseline's main finding was that half of the decisions in the sign-in and access code (`auth`) were never tested. 41 of 42 are now tested (baseline 21, before this work 23). Ten defects planted in that code went unnoticed by every test before, and all ten are caught now. The work also fixed a server crash and removed two new SpotBugs findings.

## Comparison

Three commits are compared, because most of the code was added by the team between the baseline and QC-40. "Before" is the fair starting point for this work.

| Metric (QC-30) | Baseline `4b7be93` | Before, `6b25f8f` | After QC-40 |
| --- | --- | --- | --- |
| Backend tests | 7 | 61 | **85**, 0 failures |
| M1 line coverage | 159 / 173 = 91.9% | 587 / 623 = 94.2% | 599 / 627 = **95.5%** |
| M2 branch coverage | 23 / 46 = 50.0% | 163 / 220 = 74.1% | 183 / 222 = **82.4%** |
| M2 in `auth`, the selected finding | 21 / 42 = 50.0% | 23 / 42 = 54.8% | 41 / 42 = **97.6%** |
| Instruction coverage | 876 / 981 = 89.3% | 3571 / 3806 = 93.8% | 3631 / 3818 = 95.1% |
| M3 SpotBugs findings / classes | 3 / 23 | 5 / 71 | **3 / 71** |
| M4 ESLint errors, warnings / files | 0, 0 / 15 | not rerun (no frontend change) | 0, 0 / 18 |
| M5 frontend tests | 0 | 0 | 0 |
| M6 planted scoring defect caught | not measured | yes, 8 tests fail ([QC-38](qc-38-evidence.md)) | yes, 8 of 85 tests fail |
| Planted `auth` defects caught | not measured | **0 / 10** | **10 / 10** |

Raw reports: [JaCoCo before](qc-40/before-jacoco.csv) and [after](qc-40/after-jacoco.csv) · [SpotBugs before](qc-40/before-spotbugs.xml) and [after](qc-40/after-spotbugs.xml) · [ESLint](qc-40/after-eslint.json) · [test runs](qc-40/test-runs.txt) · [planted defects](qc-40/defect-results.json)

## Selected finding A: untested sign-in and access decisions

**Why it is significant.** The QC-30 goal is correct scoring, private history and access control. Every private route depends on the token checks in `AuthSecurity`. The baseline named branch coverage in `auth` as its main signal.

**Verified in the code.** JaCoCo's line report showed the untested decisions: the configured signing key and its minimum length, the token's role and subject, the token lifetime, the 72-byte password limit and incomplete sign-in requests. To confirm that this was a real gap, each rule was broken in a temporary copy, and all 61 tests still passed.

**Correction.**
- New [`TokenRulesTest`](../backend/src/test/java/com/quizzcraft/auth/TokenRulesTest.java), 21 cases that need no database: key generation, configured and short keys, token lifetime, and tokens with a bad or missing role, subject, expiry, issuer or signature. Each rejected token differs from an accepted one in a single claim.
- [`AuthAccessIntegrationTest`](../backend/src/test/java/com/quizzcraft/auth/AuthAccessIntegrationTest.java): passwords are limited by bytes and never cut short, and incomplete or oversized sign-in gets the same public error as a wrong password.

The sign-in rules themselves were already correct. All the new `auth` tests passed without a production change.

| ID | Planted defect | Tests failing before | After |
| --- | --- | --- | --- |
| K1 | A signing key shorter than 32 bytes is accepted | 0 / 61 | 1 / 85 |
| K2 | The configured signing key is ignored | 0 / 61 | 2 / 85 |
| T1 | A token with any role is accepted | 0 / 61 | 4 / 85 |
| T2 | A token with any subject is accepted | 0 / 61 | 6 / 85 |
| T3 | A token without an expiry is accepted | 0 / 61 | 1 / 85 |
| T4 | A token from another issuer is accepted | 0 / 61 | 1 / 85 |
| T5 | Expired tokens stay valid for one more minute | 0 / 61 | 1 / 85 |
| L1 | A zero token lifetime is accepted | 0 / 61 | 1 / 85 |
| P1 | The password limit counts characters, not bytes | 0 / 61 | 1 / 85 |
| P2 | Sign-in without a password is not handled | 0 / 61 | 1 / 85 |

## Finding B: an invalid category name crashed the request

**Verified.** On a running copy of `6b25f8f`, creating or renaming a category with a null character in its name returned `500`. PostgreSQL text cannot hold that character. Accounts and quiz drafts already refused it with `422`.

**Correction.** [`AdminCategoryController`](../backend/src/main/java/com/quizzcraft/category/AdminCategoryController.java) now returns `422` on `name`. The test was added first and failed (`500`, not `422`), then passed. Removing the check makes it fail again (C1). It affects admins only.

## Finding C: two new SpotBugs findings

`EI_EXPOSE_REP` and `EI_EXPOSE_REP2` in `ApiError`, the record shared by the APIs since QC-37: it kept the caller's list, so an error could change after it was created. No current caller does that, so this is prevention. [`ApiError`](../backend/src/main/java/com/quizzcraft/common/ApiError.java) now copies the list. The new test failed before the change and passes after it, and undoing the copy makes it fail again (E1).

**Remaining SpotBugs findings.** The same three as the baseline, explained in [QC-30](qc-30-quality-baseline.md#one-finding-explained): `DMI_RANDOM_USED_ONLY_ONCE` and `UWF_UNWRITTEN_FIELD` (false positives), and `CT_CONSTRUCTOR_THROW` (low risk). They were not rewritten only to lower the count.

## QC-30 targets

| Proposed target | Result |
| --- | --- |
| Branch coverage in `auth` above 50%, new packages measured | Met: 97.6%. `play` 40 / 48, `attempt` 7 / 8, `admin` 4 / 4, `catalog` 4 / 4, `category` 7 / 8, `maker` 80 / 108 |
| Every SpotBugs finding fixed or explained | Met: 2 fixed, 3 explained |
| 0 ESLint errors | Met |
| One automated frontend test, or an agreed reason for none | **Not met.** There is no test runner. The screens were checked with the headless-browser scripts in QC-23, QC-24, QC-31, QC-32 and QC-33. The team still has to agree on a reason. |

## Same tools, settings and scope

Versions are those pinned in QC-30: JaCoCo 0.8.16, SpotBugs plugin 4.10.5.0 at its default effort and threshold, and ESLint 9.39.5 with the same `eslint.config.js`. Environment: PostgreSQL 16.16, Temurin JDK 25.0.4 (the pom targets 21), Maven 3.9.8 and Node 22.20.0. The scope is `backend/src/main` and `frontend/src`. "Before" was measured on a `git archive` export of `6b25f8f`.

```sh
export QUIZZCRAFT_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/quizzcraft
cd backend && mvn -B clean verify && cd ../frontend && npm run lint && cd ..
node docs/qc-40/plant-defects.mjs backend results.json     # planted defects, in a temporary copy
```

## Limitations

- **The code grew.** SpotBugs analyzed 23 classes at the baseline and 71 now, so overall percentages mix the team's new code and tests with this work. The `auth` package is the closest like-for-like comparison: 42 branches at each point.
- **Coverage is not proof.** QC-38 caught three more planted defects with no change in coverage. That is why both measures are reported here.
- **The defects were chosen by hand**, one for each untested rule, so 10 of 10 shows that those gaps closed. It is not a general mutation score.
- **One `auth` branch remains**, in `AccountService`, and `maker` still has the most untested branches (28).
- **Not corrected:** some invalid IDs and filters return Spring's own 4xx body instead of the contract §3 error body (for example `GET /api/attempts/abc`). It was found while probing and left because the change would touch shared error handling late in the sprint.
- **Author overlap:** Claude wrote the tests and the planted defects, so a human review is needed. B changes Bilal's controller and C changes Rim's record.
