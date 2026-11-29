# QuizzCraft demo script

A live walkthrough for the Sprint 3 review and the final release demo, about 12 minutes. It follows journeys J1–J5 and the acceptance scripts in [requirements §6.5](requirements.md#65-user-acceptance-scripts). The same steps are automated in [`qc-42/qc-42-uat.mjs`](qc-42/qc-42-uat.mjs). The expected results below were observed in the [QC-42 rehearsal](qc-42-evidence.md).

## Before the demo (5 minutes, off screen)

1. Start from a fresh clone and an empty database by following the [README](../README.md). Run `mvn -B verify` with `QUIZZCRAFT_TEST_DB_URL` set and keep the summary line on screen: **61 tests, 0 failures**.
2. Start Spring Boot (`java -jar …`) and React (`npm.cmd run dev`). Open <http://127.0.0.1:5173/>.
3. Open three browser windows (or profiles): **Visitor/playerA**, **playerB** and **Admin**. Each window keeps its own sign-in, and a page reload signs that window out.
4. Have the demo admin credentials ready from the `data.sql` comment. Do not show them on screen.

## Script

| # | Presenter | Window | Do | Expect | Covers |
| --- | --- | --- | --- | --- | --- |
| 1 | Visitor finds a quiz | Visitor | Open the catalog | Planets Warm-Up, Rivers and Mountains, Fractions Challenge, each with description, category, difficulty and format | CAT-01 |
| 2 | | Visitor | Category **Science**, Difficulty **Easy**, Format **True / false** | Only **Planets Warm-Up**. It is mixed, so it matches either format and appears once. The draft Moon Basics never appears. | CAT-02, 03, 05 |
| 3 | | Visitor | Difficulty **Hard** | "No quizzes match these filters." Then **Clear filters** shows all three. | CAT-04 |
| 4 | | Visitor | **Start quiz** on Planets Warm-Up | Redirected to sign-in: "Sign in to play quizzes." | ACC-03 |
| 5 | Accounts | Visitor | **Register** as playerA | Signed in straight away as playerA, with no Admin menu | ACC-01, 04 |
| 6 | | playerB | Register as playerB. Then try registering playerA's email again. | "An account with this email already exists." | ACC-01 |
| 7 | Maker publishes | playerA | *My quizzes* → **New quiz**: title, Geography, Easy, one multiple-choice question and one true/false question. Leave Q2 without a correct answer and click **Save draft**. | "Draft saved." The quiz is not in the catalog. | MAKE-01, 02 |
| 8 | | playerA | **Publish** | "Quiz cannot be published", and question 2 is outlined: "Exactly one choice must be correct" | MAKE-03 |
| 9 | | playerA | Mark the answer, then **Publish** | "Published as revision 1." The quiz is in the catalog under Geography + Easy. | MAKE-04 |
| 10 | Player plays | playerB | **Start quiz** on Planets Warm-Up. Open DevTools → Network → `play`. | No `isCorrect` or correct ids in the response | PLAY-02 |
| 11 | | playerB | Q1 Venus, then change to **Mercury**. Q2 **True**. Q3 pick 8, then **Clear answer**. **Submit quiz** → **Submit anyway**. | Result **1/3**: ✓ Mercury, ✗ True (correct: False), ✗ blank (correct: 8). Note the attempt number. | PLAY-01, 03, 04, 05 |
| 12 | | playerB | **Retake**, answer all correctly | 3/3. *My history* lists both attempts. | REV-02 |
| 13 | Denied access | playerA | Open playerB's attempt URL `/attempts/<id>` | "This result belongs to another player." (API `403`) | REV-03 |
| 14 | Revision | Admin | Sign in as the demo admin. *My quizzes* → edit Planets Warm-Up, change question 2, **Publish**. | Revision 2. playerB reopens the first attempt and still sees "Jupiter is a rocky planet." and 1/3. | MAKE-06, REV-01 |
| 15 | Moderation | Admin | *Admin* → *Categories*: create "History", rename it "World History", then **Retire** Science | The Science filter still shows Planets Warm-Up. The quiz editor no longer offers Science for new quizzes, and through the API a draft using Science gets `422` "Category is retired". | MOD-01, 02 |
| 16 | | playerB | Start Planets Warm-Up and answer Q1, **without submitting** | | |
| 17 | | Admin | *Admin* → *Quizzes* → **Remove** Planets Warm-Up → **Confirm removal** | The quiz disappears from the catalog. `/api/quizzes/101` and its play route return 404. | MOD-03 |
| 18 | | playerB | **Submit quiz** | "This quiz was removed while you were playing. Your answers were not saved." | PLAY-06 |
| 19 | | playerA | Try an admin route, for example `DELETE /api/admin/quizzes/102` with playerA's token | `403`, and no Admin menu | MOD-04, ENG-03 |
| 20 | Restart and history | terminal | Stop Spring Boot, `pg_ctl … restart`, start Spring Boot again | | ENG-01 |
| 21 | | playerB | Sign in again → *My history* → open the first attempt | Both attempts are tagged *Quiz removed*. The first shows its original questions and 1/3. | ACC-05, REV-04 |

## If something goes wrong

- **A page shows "Sign in…" unexpectedly.** The page was reloaded, which signs that window out by design. Sign in again and you return to the same page.
- **`mvn -B verify` fails at `repackage` on Windows.** The app is still running from `target/`. Stop it first.
- **A filter shows extra quizzes.** The database is not fresh. Recreate it with `dropdb`/`createdb` as in the README, then restart Spring Boot.
