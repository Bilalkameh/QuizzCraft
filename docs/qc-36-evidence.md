# QC-36 design fix and refactoring evidence

2026-11-29 · Sprint 3 · Local branch `QC-36` · Base `de950e0ac2790b48cb7ea7297c38e5ec5a6b6df7`.

The checkout was clean on `QC-34`. Switched to `master`, fast-forwarded it with `git pull --ff-only origin master`, and created `QC-36` from the fetched master, including QC-35. [Jira QC-36](https://net-team-s2bxx850.atlassian.net/browse/QC-36) · [QC-26 design review](qc-26-review.md)

## Design fix

**Important.** The original foreign key in `schema.sql` checked only that the revision existed. A draft or cross-quiz pointer could pass the database check and make the quiz disappear from public reads because of the catalog's eligibility conditions. Hady agreed to enforce a same-quiz published target in PostgreSQL, retain those read conditions and the transactional pointer update, and check overlapping publishes. [Hady's review decision](https://github.com/Bilalkameh/QuizzCraft/pull/11#issuecomment-7244504549)

The composite foreign key matches quiz ID, revision ID, and a generated constant `PUBLISHED` against the revision's owner, ID, and state. PostgreSQL enforces the relationship on changes to either row, including changes to the referenced revision's owner or state. `MATCH SIMPLE` permits a null pointer. Startup validates the new FK before dropping the old one and skips recreating the validated constraint on restart. A database that already contains an invalid pointer fails validation and requires a data correction before startup. The catalog eligibility checks, maker row lock, draft uniqueness, and promote-then-point transaction are retained. [Schema](../backend/src/main/resources/schema.sql) · [Catalog repository](../backend/src/main/java/com/quizzcraft/catalog/CatalogRepository.java) · [Maker service](../backend/src/main/java/com/quizzcraft/maker/MakerService.java)

### PostgreSQL verification

Used the README's running loopback PostgreSQL 16.16 cluster, with a new disposable database and per-suite schemas.

```powershell
# Repository root
& .qc19/pgsql/bin/createdb.exe -h 127.0.0.1 -p 55432 -U quizzcraft quizzcraft_qc36
cd backend
$env:QUIZZCRAFT_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:55432/quizzcraft_qc36'
mvn -B verify
```

Surefire ran 35 PostgreSQL-backed tests with zero failures, errors, or skips across AuthAccess (13), AttemptHistory (6), and PlaySubmission (16). Maven reported `BUILD SUCCESS`. SpotBugs reported three existing findings.

| Check | Observed |
| --- | --- |
| Pointer invariant | `publicationPointerRejectsInvalidTargetsAndTargetChanges` verified a null pointer on creation and PostgreSQL rejection of a draft pointer, a cross-quiz pointer, demotion of a pointed-to revision, and moving it to another quiz. Each rejection named the new FK. The seeded public detail remained readable. |
| Valid publication and overlap | `makerPublishesInOrderAndPreservesThePreviouslyPublishedRows` published revision 1 through the API. Two simultaneous draft opens returned the same content and left one draft. The test held a SQL row lock and observed two publish requests queued behind it before releasing it. One publish returned `201` and promoted that draft to revision 2. The other returned `422` on `draft`. Exactly two revision rows remained, both published. Catalog and detail returned revision 2, and revision 1's question and choice rows matched their original snapshot. |
| Ordinary republication, removal and earlier attempts | `attemptKeepsItsOriginalRevisionAfterRepublicationRemovalAndRestart` republished quiz 101 through the maker API, removed it through the admin API, checked public list/detail/play behavior, and reopened the original attempt after restart with identical score and feedback. Access by another user returned `403`. |
| Fresh and existing data | Maven started the application against new schemas and restarted it during integration tests. A separate `psql -X -v ON_ERROR_STOP=1` check loaded the base schema and seed into a new schema, then applied the QC-36 schema and seed twice. Both runs retained the three valid seed pointers, nine published questions, and the null pointer on quiz 104. The new FK was validated and the old FK was absent. |

[Auth and maker tests](../backend/src/test/java/com/quizzcraft/auth/AuthAccessIntegrationTest.java) · [Removal and attempt tests](../backend/src/test/java/com/quizzcraft/attempt/AttemptHistoryIntegrationTest.java)

### QC-37 compatibility

Reviewed PR #22 at `13556552cdafdd3c55dd7a296f9385f7cd761306`. The shared SQL file has separate changes. PR #22 adds content guards after the choice table and seeds revisions as drafts before promoting them and assigning pointers. The two Java refactorings below touch files outside PR #22's diff. Its shared API error record stays in QC-37. For a direct SQL compatibility check, used PR #22's `schema.sql` with its original pointer block replaced by QC-36's, followed by PR #22's `data.sql`. Ran both scripts twice in a fresh schema via `psql -X -v ON_ERROR_STOP=1`. Both passes produced the same seed and constraint checks as the legacy upgrade above. Full combined application regression and peer review of the fix are pending. [PR #22 diff](https://github.com/Bilalkameh/QuizzCraft/pull/22/files)

## Refactoring 1 · Extract CategoryResponse

**Smell.** The catalog's repository and read model imported a record owned by an HTTP controller. **Technique.** Move the record to a top-level type in the category package, and reuse it in public category, admin category, and catalog mappings.

```diff
-import com.quizzcraft.category.CategoryController.CategoryResponse;
+import com.quizzcraft.category.CategoryResponse;

-    public record CategoryResponse(long id, String name, String status) {
-    }
+public record CategoryResponse(long id, String name, String status) {}
```

The category record can now be reused without coupling data access to a controller. The admin lifecycle test compares the write response with the same category in public categories and quiz detail, and checks that filtered catalog entries still match detail. The maker publication test also checks catalog/detail agreement. [Before](https://github.com/Bilalkameh/QuizzCraft/blob/de950e0ac2790b48cb7ea7297c38e5ec5a6b6df7/backend/src/main/java/com/quizzcraft/category/CategoryController.java) · [After](../backend/src/main/java/com/quizzcraft/category/CategoryResponse.java)

## Refactoring 2 · Extract ordered question loading

**Smell.** `MakerRepository.load` both assembled a question/choice hierarchy from joined rows and read revision metadata. **Technique.** Extract `loadQuestions(revisionId)`, including the existing left join, order, and grouping. `load` now combines the question list with the metadata query.

```diff
 DraftInput load(long revisionId) {
+    List<Question> questions = loadQuestions(revisionId);
+    return jdbc.sql("SELECT title, description, category_id, difficulty FROM quiz_revisions WHERE id = :revision")
+            .param("revision", revisionId)
+            .query((row, index) -> new DraftInput(row.getString("title"), row.getString("description"),
+                    row.getObject("category_id", Long.class), row.getString("difficulty"), questions)).single();
+}
+
+private List<Question> loadQuestions(long revisionId) {
     List<Question> questions = new ArrayList<>();
     …
-    return jdbc.sql("SELECT title, description, category_id, difficulty FROM quiz_revisions WHERE id = :revision")
-            .param("revision", revisionId)
-            .query((row, index) -> new DraftInput(row.getString("title"), row.getString("description"),
-                    row.getObject("category_id", Long.class), row.getString("difficulty"), questions)).single();
+    return questions;
 }
```

The grouping and SQL ordering can be maintained in one focused method. The maker test round-trips a mixed draft with an empty choice list, checks True before False and the correct-choice flag, and compares a draft cloned from a publication against the original question and choice order. [Before](https://github.com/Bilalkameh/QuizzCraft/blob/de950e0ac2790b48cb7ea7297c38e5ec5a6b6df7/backend/src/main/java/com/quizzcraft/maker/MakerRepository.java) · [After](../backend/src/main/java/com/quizzcraft/maker/MakerRepository.java)

## Draft Jira comment

QC-36 enforces same-quiz published pointers in PostgreSQL, including changes to the referenced revision. Two publish requests blocked on the same quiz lock produced one publication and one missing-draft rejection. Catalog and detail agreed on the new revision, and the earlier attempt still opened after republication, removal, and restart. The category record and ordered question loading refactorings preserve their existing behavior. All 35 PostgreSQL tests passed. Verified the legacy schema upgrade and PR #22 seed ordering in isolated schemas. Evidence is in `docs/qc-36-evidence.md`. Peer review is pending.
