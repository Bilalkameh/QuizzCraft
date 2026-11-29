# QC-35 · Remove a published quiz and preserve its attempts

Tested on 29 November 2026 using Java 21, Spring Boot, PostgreSQL 17.12 and Chromium. Starting commit `feb645a`. [QC-35 in Jira](https://net-team-s2bxx850.atlassian.net/browse/QC-35)

## Browser walkthrough

On a fresh database, a player published **Night Sky Check**, a Science / Easy quiz with both question formats. The browser received quiz ID `105` and revision ID `1002`. Avery played it before removal. A second player, Robin, opened the quiz and left the play screen open.

| Action | Observed |
|---|---|
| Avery submitted two answers | Attempt `7001` scored **1/2**. Mars earned one point. True earned zero, and the feedback showed False as the correct answer. Retake was available. |
| An admin selected Remove, then Cancel | The quiz stayed in the admin list and its public detail still returned 200. [Confirmation screen](qc-35/confirm-removal.png) |
| The admin selected Confirm removal | The API returned 204 and the quiz disappeared from the admin list. [Removal confirmation](qc-35/admin-removed.png) |
| A visitor reopened the catalog and selected Science, Easy and True/false | The removed quiz was absent in both the full and filtered lists. Planets Warm-Up still matched. [Filtered catalog](qc-35/filtered-catalog.png) |
| A player followed the old links or submitted from the open play screen | Public detail and signed-in play both returned 404. Robin's open submission returned 410 `QUIZ_REMOVED`. Robin's attempt history stayed empty. |
| Spring Boot and PostgreSQL were stopped and restarted against the same data | After signing in again, Avery's history showed **Quiz removed** and **1/2**. The bookmarked result returned 200, with every saved field identical to the result before removal. Retake was hidden. [History](qc-35/history-after-restart.png) · [Original answers and feedback](qc-35/feedback-after-restart.png) |
| Robin tried to remove the quiz and open Avery's result | The removal request returned 403. Signed-out removal returned 401. Robin's request for attempt 7001 returned 403 and the result page showed a denial. |

In a separate Chromium run, Avery signed out after submitting and Robin signed in on the same tab. Using the browser Back button to return to Avery’s original attempt triggered a new result request. It returned 403 and the page displayed neither the score nor question feedback.

## Automated API checks

Run from `backend/` with the local PostgreSQL database in the README. The tests create and remove an isolated schema.

```sh
QUIZZCRAFT_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/quizzcraft mvn -B verify
```

- On the starting commit with the new lifecycle test, the admin DELETE returned 404 where the test expected 204. With QC-35 applied, all **32 tests passed**, including six attempt-history tests. Zero failed, errored or skipped. SpotBugs reported the same three existing findings recorded in QC-30.
- `onlyAnAdminCanRemoveAPublishedQuiz` checks signed-out and regular-user denial, continued public access after those denials and 404 for draft-only and unknown quizzes.
- `attemptKeepsItsOriginalRevisionAfterRepublicationRemovalAndRestart` uses three roles. A player scores **1/3** on revision 1001, the maker republishes with different wording, and the admin removes the quiz. Two DELETE requests return 204. Starting a new play returns 404. Submitting the old revision returns 410 and keeps the attempt list unchanged. After Spring restarts, the owner receives the original result including questions, choices, responses, score and timestamp. The quiz maker receives 403 trying to read it. [Test source](../backend/src/test/java/com/quizzcraft/attempt/AttemptHistoryIntegrationTest.java)
- From `frontend/`, `npm ci`, `npm run lint` and `npm run build` succeeded.

The Jira card describes quiz removal under MOD-02, HIST-01 and REV-01. In the repository, the same checks are traced under MOD-03/04, PLAY-06 and REV-03/04. [Requirements](requirements.md)
