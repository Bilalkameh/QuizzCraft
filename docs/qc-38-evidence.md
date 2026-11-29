# QC-38 · Test audit and scoring-defect experiment

29 November 2026 · Ghadi · [Jira QC-38](https://net-team-s2bxx850.atlassian.net/browse/QC-38) · ENG-TEST-AUDIT, ENG-DEFECT, PLAY-01

**Result.** The suite catches a point awarded for a blank answer. The audit found three weaknesses that let other planted defects through. All three are corrected, and the corrected tests fail when their defect is planted. Production code is unchanged.

| | Tests | Planted defects caught |
| --- | --- | --- |
| Before, master `de950e0` | 34 pass | 8 of 11 |
| Corrected tests on `de950e0` | 44 pass | 11 of 11 |

## Method

A test was called weak or missing only when there was evidence: one defect was planted, the full suite ran against PostgreSQL, and the failing tests were recorded. Defects were planted one at a time in an exported copy, so the repository never held broken scoring. [`plant-defects.mjs`](qc-38/plant-defects.mjs) repeats this, and [`results.json`](qc-38/results.json) holds every result.

```sh
export QUIZZCRAFT_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/quizzcraft
cd backend && mvn -B verify && cd ..
node docs/qc-38/plant-defects.mjs backend results.json        # all defects
node docs/qc-38/plant-defects.mjs backend results.json S1     # blank answer earns a point
```

Environment: PostgreSQL 16.16, Temurin JDK 25.0.4 (the pom targets 21), Maven 3.9.8, Node 22.20.0. The green runs are in [`green-runs.txt`](qc-38/green-runs.txt).

QC-35 was merged during the audit, so the work was measured on two commits: `e7bab20`, where it started, and `de950e0`, which includes QC-35.

## Experiment: a blank answer earns a point

The defect in `PlayService.grade` was `int points = correct || chosen == null ? 1 : 0;`.

| Commit | Suite before | With the defect | Full suite afterwards, correct scoring and corrected tests |
| --- | --- | --- | --- |
| `e7bab20` | 33 pass | 7 fail | 43 pass |
| `de950e0` | 34 pass | 8 fail | 44 pass |

**Tests that failed on `de950e0`:**
- Submission tests: `mixedSubmissionReturnsOneOfThreeWithFeedback`, `finalSelectionsExplicitBlanksAndOmissionsAreGradedOnce`, `emptyAnswersListScoresZeroOfThree`, `republicationChangesNewPlayButStillGradesTheOpenedRevision`, `distinctRetakesCarryTheirOwnScores`
- History tests: `submittedAttemptReopensWithTheSameResultAndAppearsInHistory`, `retakesAreSeparateRecordsListedNewestFirst`, `attemptKeepsItsOriginalRevisionAfterRepublicationRemovalAndRestart`

**Test that unexpectedly passed on `e7bab20`:** `attemptKeepsItsOriginalRevisionAfterRepublicationRemovalAndRestart`. It compared the reopened attempt with an earlier read from the same API, so a stored score of 2/3 looked correct both times. QC-35 replaced that with the submission response and an explicit 1/3, and on `de950e0` the test fails as it should.

**Tests that passed and should:** the rollback, locking, owner-only and retired-category tests also submit blank answers. They check saving, locking, access and status codes, not the score.

**What it showed.**
- PLAY-01 is protected in several independent places, because the tests compare with the specification's 1/3 example.
- A test that takes its expected value from the code under test can miss a wrong score.
- The database adds a second defense. When the blank was also marked *correct* (S2), the `attempt_answers` check rejected the save with a 500, and 12 tests failed.

## Classification of a representative sample

The sample covers scoring, access, history, the maker and the catalog.

| Test or area | Class | Evidence (on `de950e0` unless noted) |
| --- | --- | --- |
| `mixedSubmissionReturnsOneOfThreeWithFeedback` | Meaningful | Fails under S1 and S2 |
| `finalSelections…`, `emptyAnswersListScoresZeroOfThree` | Meaningful | Fail under S1 and S2 |
| `distinctRetakesCarryTheirOwnScores` | Meaningful | Checks the stored rows; fails under S1 |
| `failedSecondAnswerInsertRollsBack…` | Meaningful | Counts rows after an injected failure |
| `submittedAttemptReopensWithTheSameResult…` | Meaningful | Fails under H1, a wrong score on reopening |
| `onlyAnAdminCanRemoveAPublishedQuiz` (QC-35) | Meaningful | Signs in as the real admin; fails under A1 |
| `attemptKeepsItsOriginalRevision…` | Weak on `e7bab20`, meaningful since QC-35 | Passed under S1 before, fails now |
| `playIncludesBothFormatsAndNeverRevealsKeysOrFeedback` | **Weak**, corrected | P1 passed all 34 tests |
| `makerPublishesInOrder…` (publish validation) | **Missing scenario**, corrected | M1 passed all 34 tests |
| Catalog filters | **Missing scenario**, corrected | C2 passed all 34 tests |
| `registerSignOutAndSignBackIn…`, the step after sign-out | **Wrong oracle**, not changed | It calls `/api/auth/me` with no token, so it gets `401` whether or not sign-out does anything. Judged by reading the code. |

Three more gaps existed on `e7bab20` and were closed by QC-35: mixed quizzes in a format filter (C1), removed quizzes in the catalog (C3), and a real admin sign-in (A1).

## Corrections

| # | Weakness | Expected behavior | Change | Defect before → after |
| --- | --- | --- | --- | --- |
| 1 | The play test rejected only a list of known field names | PLAY-02, contract §5.2: the response has only the agreed fields | [`PlaySubmissionIntegrationTest`](../backend/src/test/java/com/quizzcraft/play/PlaySubmissionIntegrationTest.java): exact fields for the quiz, every question and every choice | P1, key leaked as `answer`: 0 of 34 failed → 1 of 44 |
| 2 | Publishing was tested with no correct choice, never with two | MAKE-03: exactly one correct choice | [`AuthAccessIntegrationTest`](../backend/src/test/java/com/quizzcraft/auth/AuthAccessIntegrationTest.java): two correct choices in both question types return `422` on both questions, and the quiz stays unpublished (`404`) | M1, two correct accepted: 0 of 34 → 1 of 44 |
| 3 | No test covered the difficulty filter, and combined filters were barely checked | CAT-01 to CAT-05 and the titles in [requirements §6.4](requirements.md#64-test-data-from-the-qc-20-seed) | New [`CatalogFilterIntegrationTest`](../backend/src/test/java/com/quizzcraft/catalog/CatalogFilterIntegrationTest.java): the seven §6.4 rows plus Medium alone, the draft absent from all 48 filter combinations, and the card's exact fields | C2, difficulty ignored: 0 of 34 → 2 of 44 |

Correction 2 also matters for scoring. A published question with two correct choices makes grading stop with an error, so players could not submit that quiz.

## All planted defects

Each cell shows failing tests / tests run.

| ID | Defect | `e7bab20` | `de950e0` | Corrected |
| --- | --- | --- | --- | --- |
| S1 | Blank earns a point | 7 / 33 | 8 / 34 | 8 / 44 |
| S2 | Blank marked correct | 12 / 33 | 12 / 34 | 12 / 44 |
| P1 | Play leaks the key as `answer` | **0 / 33** | **0 / 34** | 1 / 44 |
| C1 | Format filter drops mixed quizzes | **0 / 33** | 1 / 34 | 5 / 44 |
| C2 | Difficulty filter ignored | **0 / 33** | **0 / 34** | 2 / 44 |
| C3 | Removed quizzes stay in the catalog | **0 / 33** | 1 / 34 | 1 / 44 |
| C4 | Difficulty combined with OR | not run | 1 / 34 | 5 / 44 |
| C5 | Private draft leaks | not run | 3 / 34 | 7 / 44 |
| A1 | Sign-in always issues a USER token | **0 / 33** | 2 / 34 | 2 / 44 |
| M1 | Two correct choices accepted | **0 / 33** | **0 / 34** | 1 / 44 |
| H1 | Reopened blanks show a point | 1 / 33 | 2 / 34 | 2 / 44 |

## For QC-40

Coverage did not change: 590 / 626 lines and 161 / 220 branches on `de950e0`, with or without the corrections. The corrected tests catch three more defects while running the same code, so coverage alone would not show this improvement. This fills metric M6 of the [QC-30 baseline](qc-30-quality-baseline.md).

## Limitations

- The sample is representative, not complete, and 11 hand-picked defects are not a mutation score.
- Some defects were chosen after reading the tests, to check a suspected gap. P1, M1 and C2 were therefore likely to go unnoticed before the corrections.
- Claude wrote part of the audited tests (QC-31) and carried out this audit, so a human review of the classification is needed.
- The frontend still has no automated tests (QC-30, metric M5).
