# QC-37 second design-review fix and third refactoring

2026-11-29 · Branch `QC-37` from `master` at `feb645a` · ENG-REVIEW, ENG-REFACTOR, REV-01.

Two separate commits, verified separately: the refactoring changes no behavior, and the fix does.

| Commit | Kind | What |
| --- | --- | --- |
| `0877bf9` | Refactoring (behavior-preserving) | One shared API error record |
| `836da27` | Fix (behavior change) | Database guard for published quiz content |

The two do not overlap. The refactoring touches Java error bodies only, and the fix touches SQL, the seed and test fixtures only.

## Fix: published content lacks a database write guard

- **Finding.** "Published content lacks a database write guard", from the [QC-26 review](qc-26-review.md#verified-findings), which marks it as a candidate for QC-37.
- **Location.** [`schema.sql`](../backend/src/main/resources/schema.sql), tables `quiz_revisions`, `questions` and `choices`.
- **Severity.** Important (QC-26).
- **Evidence.** Saved attempts point at a published revision, its questions and its choices (contract §2, REV-01). Only the maker code kept those rows unchanged. Before the fix, PostgreSQL accepted every write in the table below without error. For example, `UPDATE choices SET is_correct = NOT is_correct WHERE id IN (9001, 9002)` silently changed the answer key behind every saved Planets Warm-Up attempt.
- **Team decision.** On 2026-11-29 Rim chose the **full guard** recommended by the review: block edits, deletions and additions, not only edits and deletions. This accepts small changes to teammates' fixtures, listed below. The alternative left additions open, and an added question would appear in earlier results.
- **Rationale.** A database rule holds for every writer, including SQL scripts, fixtures, future features and manual fixes, not only the maker service. Publishing stays a one-way move from DRAFT to PUBLISHED, which matches how QC-27 already works (`MakerRepository.replace` only touches `state = 'DRAFT'` rows).

### Change

[`schema.sql`](../backend/src/main/resources/schema.sql) adds three `BEFORE INSERT OR UPDATE OR DELETE` row triggers. Each raises `restrict_violation` with a message containing "immutable".

| Table | Refused | Still allowed |
| --- | --- | --- |
| `quiz_revisions` | Any update or delete of a PUBLISHED row. Inserting a row that is already PUBLISHED. | Everything on drafts, including DRAFT → PUBLISHED |
| `questions` | Insert, update or delete in a PUBLISHED revision, including moving a question into one | Everything in drafts |
| `choices` | Insert, update or delete under a question of a PUBLISHED revision | Everything in drafts |

Quiz-level fields (`quizzes.status`, `latest_published_revision_id`) are not content and stay writable for removal (QC-35) and the publication pointer (QC-36). The function bodies are single-quoted because Spring splits `schema.sql` on semicolons outside quotes. Every statement is idempotent, as the file requires.

Four files built published revisions with direct inserts. They now insert a DRAFT, add questions and choices, then publish:

| File | Owner | Change |
| --- | --- | --- |
| [`data.sql`](../backend/src/main/resources/data.sql) | Ghadi (QC-20) | Seeded revisions 1001, 902 and 903 are inserted as drafts. Questions and choices are inserted only while their revision is a draft, then the three are published. On restart they are already published, so those inserts select no rows and the seed stays repeatable. Moon Basics already followed this pattern. |
| [`PlaySubmissionIntegrationTest`](../backend/src/test/java/com/quizzcraft/play/PlaySubmissionIntegrationTest.java) | Hady (QC-29) | Revision 1002 is built as a draft, then published |
| [`AttemptHistoryIntegrationTest`](../backend/src/test/java/com/quizzcraft/attempt/AttemptHistoryIntegrationTest.java) | Ghadi (QC-31) | Revision 2 is built as a draft, then published |
| [`check-catalog.ps1`](../backend/scripts/check-catalog.ps1) | Bilal (QC-22) | Revision 1002 is built as a draft, then published |

### Verification

New test [`PublishedContentGuardIntegrationTest`](../backend/src/test/java/com/quizzcraft/maker/PublishedContentGuardIntegrationTest.java) runs against PostgreSQL in its own schema. It was written before the triggers.

| Check | Before the fix | After |
| --- | --- | --- |
| 12 direct writes to published content each raise "immutable" and leave revision 1001's questions and answer key unchanged. The writes: update title, set state back to DRAFT, delete revision, update or delete a question, add a question, move a draft question in, flip the answer key, rename or delete a choice, add a choice, and insert a revision that is already PUBLISHED. | 12 failed: 10 writes succeeded silently, and 2 deletes failed only on foreign keys | 12 pass |
| Through the real maker API: save a draft twice, publish revision 1, open and change a new draft, publish revision 2. Revision 1's rows are identical afterwards. | Pass | Pass |
| Restart the app on the same schema. The seed reruns, and 1001, 902 and 903 stay published with their questions, while 904 stays a draft. | Failed, because an unguarded write had set 1001 back to DRAFT | Pass |

Before the fix: 14 tests, 13 failures. After: 14 of 14 pass.

Full suite: `mvn -B -Dspring-boot.repackage.skip=true verify` with `QUIZZCRAFT_TEST_DB_URL` set to a dedicated test database on PostgreSQL 18.1, JDK 21.0.13 and Maven 3.9.16. The result was **47 tests, 0 failures, 0 errors**. The integration suites from QC-21, QC-29 and QC-31 ran with their updated fixtures. Repackaging was skipped only because a backend from an earlier session held the jar file open.

Manual checks with the packaged app:
- **Upgrade.** Started on a database seeded and used by the old `master` code. Startup succeeded, the catalog still listed the 3 quizzes, and flipping choice 9002 in `psql` returned `Choices of a published revision are immutable (question 5001)`.
- **Catalog fixture.** On a fresh database, the updated `check-catalog.ps1` SQL ran without error. `?format=TRUE_FALSE` returned Planets Revised and Rivers and Mountains, and `?format=MULTIPLE_CHOICE` returned Fractions Challenge, as the script expects. Running the whole script locally hung after `pg_ctl start`, a known Windows output-pipe problem in this environment that also affected QC-19. The rest of the script was not changed.

## Refactoring: one shared API error record

- **Smell.** Duplicated code. Four packages each declared the contract §3 error body `{error, message, fieldErrors}`: `auth.AuthError` (with `FieldError`), `maker.MakerModels.ApiError` and `FieldError`, `play.PlayController.ErrorBody` and `attempt.AttemptController.ErrorBody`. Their field-error types also differed (`List<FieldError>`, `List<?>` and `List<Object>`).
- **Technique.** Extract Class: a new public record [`common.ApiError`](../backend/src/main/java/com/quizzcraft/common/ApiError.java) with a nested `FieldError` and an `of(error, message)` factory. The four copies were removed and every caller now uses it, which is 10 files in commit `0877bf9`.
- **Maintenance benefit.** The response shape every client relies on is defined and tested once. A change, such as adding a field, cannot silently diverge between APIs. New APIs (QC-34, QC-35) can reuse it instead of adding a fifth copy.
- **Distinct from QC-36.** This smell is not in the QC-26 review, so it cannot clash with Bilal's two QC-36 refactorings.

### Verification

| Check | Before (`feb645a`) | After (`0877bf9`) |
| --- | --- | --- |
| Full suite | 31 tests, 0 failures | 33 tests, 0 failures. Adds [`ApiErrorJsonTest`](../backend/src/test/java/com/quizzcraft/common/ApiErrorJsonTest.java), which pins the exact JSON. |
| 11 real HTTP error responses, covering signed-out 401, admin 403, wrong password, invalid registration, malformed JSON, unknown quiz, publishing an empty draft, malformed draft, unknown revision, malformed submission and unknown attempt | [before](qc-37/error-bodies-before.json) | [after](qc-37/error-bodies-after.json), **byte-identical**, statuses included |

[`qc-37/qc-37-error-bodies.mjs`](qc-37/qc-37-error-bodies.mjs) captured both files from packaged apps on a fresh database. The existing tests asserted only the `error` code and had no maker coverage, which is why the HTTP comparison was added.

## Open items

- **Peer review.** QC-37 needs a teammate to review the fix before it merges.
- **Teammates to inform.** The seed, two integration fixtures and the catalog script changed as listed above. Their owners should know that a published revision must now be built as a draft and then published.
- **QC-26 table.** The review's "Human decision" and "Fix link" columns for this finding can now point here. That file is Bilal's, so it was not edited.
