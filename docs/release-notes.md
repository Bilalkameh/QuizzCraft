# QuizzCraft release notes

Release candidate: `master` at `abb98a2` plus the test fix `85a9046` (PR pending), rehearsed on 2026-11-29 ([QC-42 evidence](qc-42-evidence.md)). The final tested commit is recorded there after the fix merges.

QuizzCraft is a local desktop web application. Visitors browse and filter published quizzes. Signed-in users make, publish and play quizzes and keep a private history of scored attempts. Admins manage categories and remove quizzes. It uses React with Vite, Spring Boot with Java 21, and PostgreSQL.

## User guide

| Who | What they can do | Where |
| --- | --- | --- |
| **Visitor**, signed out | Browse published quizzes and combine Category, Difficulty and Format filters. A mixed quiz matches either format. **Clear filters** resets them. Any protected action leads to sign-in, then back. | Catalog `/`, `/signin`, `/register` |
| **User**, any registered account | **Make:** *My quizzes* → *New quiz*, add multiple-choice (2–6 choices) or true/false questions, mark one correct answer each, **Save draft** privately, **Publish**. Errors are highlighted beside each field and question. Editing a published quiz creates a new revision, and earlier results keep the old one. | `/my/quizzes`, `/my/quizzes/:id/edit` |
| | **Play:** **Start quiz** on a card. Untimed, with skip, jump, change and clear. Blank answers score 0, and the app asks before submitting with blanks. The result shows the score, ✓/✗, your answer and the correct one. **Retake** creates a new attempt. A picture for the quiz's category appears behind the play and result screens. | `/quizzes/:id/play`, `/attempts/:id` |
| | **History:** your attempts, newest first, each reopening the original questions and score. Quizzes removed later are tagged *Quiz removed*. Other users cannot see them. | `/me/attempts` |
| **Admin**, seeded only | **Categories:** create, rename and retire. A retired category stays filterable but cannot be used for new publications. **Quizzes:** remove a published quiz with confirmation. It disappears from the catalog and direct links, and earlier attempts are preserved. | *Admin* → `/admin/categories`, `/admin/quizzes` |

Sessions: the sign-in token is kept in memory only. **Reloading the page signs you out**, by design (QC-24), and a token expires after one hour.

## API summary

All routes are under `/api`. The full request and response shapes are in the [contract](../api-contract.md). Errors use one body, `{"error", "message", "fieldErrors"}` (contract §3).

| Route | Access | Notes |
| --- | --- | --- |
| `POST /api/auth/register` · `POST /api/auth/login` · `POST /api/auth/logout` · `GET /api/auth/me` | public, then signed in | `409 EMAIL_TAKEN`, `401 INVALID_CREDENTIALS`. A client-sent `role` is ignored. |
| `GET /api/categories` | public | Includes `status` (ACTIVE or RETIRED) |
| `GET /api/quizzes?categoryId=&difficulty=&format=` · `GET /api/quizzes/{id}` | public | Published, active quizzes only. Drafts and removed quizzes return `404`. |
| `GET /api/quizzes/{id}/play` | user | No answer key in the response |
| `POST /api/revisions/{revisionId}/attempts` | user | Graded against the opened revision. `422` for invalid ids, `410 QUIZ_REMOVED` if removed meanwhile. |
| `GET /api/me/attempts` · `GET /api/attempts/{id}` | owner | Another user's attempt returns `403` |
| `GET /api/my/quizzes` · `POST /api/my/quizzes` · `GET`/`PUT /api/my/quizzes/{id}/draft` · `POST /api/my/quizzes/{id}/publish` | owner | `403` for another user's quiz. Publishing returns `422` with `fieldErrors`. |
| `POST /api/admin/categories` · `PATCH /api/admin/categories/{id}` · `POST /api/admin/categories/{id}/retire` · `DELETE /api/admin/quizzes/{id}` | admin | A regular user gets `403`, and a signed-out caller gets `401` |

## Deployment notes

This release is **for local use and demonstration only**. Run it by following the [README](../README.md), which the QC-42 rehearsal verified on a clean clone.

| Setting | Default | Notes |
| --- | --- | --- |
| `QUIZZCRAFT_DB_URL`, `QUIZZCRAFT_DB_USER`, `QUIZZCRAFT_DB_PASSWORD` | `jdbc:postgresql://127.0.0.1:55432/quizzcraft`, `quizzcraft`, empty | The README cluster uses loopback-only **trust** authentication. Use a real password anywhere else. |
| `QUIZZCRAFT_JWT_SECRET` | empty, so a random key is generated at each start | Set a stable Base64 key of at least 32 bytes to keep sign-ins across restarts. Keep it out of Git. |
| `QUIZZCRAFT_TOKEN_TTL` | `PT1H` | ISO-8601 duration |
| `QUIZZCRAFT_TEST_DB_URL` | unset, so the integration tests are skipped | Needed for the full regression (61 tests) |
| Ports | 55432 PostgreSQL, 8080 API, 5173 React | `frontend/vite.config.js` proxies `/api` to 8080 |

Startup runs `schema.sql` and `data.sql`. Both are idempotent and safe on every restart, and `data.sql` seeds the original demo quizzes and the demo admin. Before any shared or hosted deployment:
- Remove or replace the demo admin.
- Use real database credentials and a fixed JWT secret.
- Serve over HTTPS.
- Build the frontend with `npm run build` and serve `dist/` behind the same origin as `/api`.

## Maintenance plan

| Area | What to know | Check after changing it |
| --- | --- | --- |
| Database schema (`schema.sql`) | Every statement must be idempotent, because it runs on every start. Function bodies are single-quoted, because Spring splits on semicolons. **Published revisions, questions and choices are immutable** (QC-37 triggers), and a quiz's publication pointer must reference its own published revision (QC-36). To create published content in SQL, such as a seed or fixture, insert a DRAFT, add questions and choices, then set it to PUBLISHED. | Full `mvn -B verify` with `QUIZZCRAFT_TEST_DB_URL`, plus a restart on an already seeded database |
| Seed (`data.sql`) | Original content only. The demo ids follow contract §5. Keep it repeatable (`ON CONFLICT`, children inserted only while their revision is a draft). | `docs/qc-20-catalog-check.sql` on a fresh database |
| API and contract | Keep [`api-contract.md`](../api-contract.md) and `common.ApiError` the single source for shapes and errors | Integration suites, plus `docs/qc-37/qc-37-error-bodies.mjs` for error bodies |
| Frontend | All API calls go through `src/api.js`, and the session through `src/auth.js`. Category pictures are in `src/backgrounds/`, matched by category **name**. | `npm run lint`, `npm run build`, and the UI checks in `docs/qc-2x/`, `docs/qc-3x/` and `docs/qc-42/` |
| Quality | JaCoCo and SpotBugs run on every `mvn verify`, with SpotBugs report-only. QC-30 has the baseline and QC-40 repeats it. | Compare against [QC-30](qc-30-quality-baseline.md) |
| Release | Repeat the [QC-42 rehearsal](qc-42-evidence.md): a clean clone, a fresh database, the README only, then [`qc-42/qc-42-uat.mjs`](qc-42/qc-42-uat.mjs) before and after a restart | All checks green at one named commit |
| Dependencies | Spring Boot 3.5.x, React 19, React Router 7, Vite 7. Update with `npm outdated` and the Spring Boot parent version, then rerun the release checks. Run `npm audit`, which reported 0 vulnerabilities at release. | Full regression and UAT |

Merging advice from this release: when two branches changed the same test or the same database rules, run the **full** suite after the merge, not only each branch's own tests. Both QC-42 blockers came from correct changes that conflicted only once combined.

## Asset and license review

| Asset | Source | License | Shipped to users? |
| --- | --- | --- | --- |
| Quiz content: seed quizzes, demo questions | Written for QuizzCraft (QC-20) | Project-owned | Yes, as seed data |
| Category pictures (`frontend/src/backgrounds/*.svg`) | Drawn for QuizzCraft, with no third-party art, characters or logos | Project-owned | Yes |
| Icons and fonts | Unicode symbols (✓ ✗ ♪ ◀ ▶) and the system font stack | n/a | Yes |
| React 19.3.1, React DOM, React Router 7.18.7 | npm | MIT | Yes, in the bundle |
| Vite 7.3.8, ESLint 9.39.5 and plugins, `globals` | npm, dev only | MIT | No. Among the 261 installed packages that declare a license, a few build-only tools are ISC, BSD-2/3, Apache-2.0, Python-2.0 or CC-BY-4.0. None reach the bundle. |
| Spring Boot 3.5.16, Spring Framework 6.2, Tomcat 10.1, Jackson 2.21, Nimbus JOSE+JWT 9.37 | Maven Central | Apache-2.0 | Yes, in the jar |
| Hibernate ORM 6.6.53 (via Spring Data JPA) | Maven Central | **LGPL-2.1-or-later** | Yes, unmodified, as a separate library in the jar. That is allowed. Keep its notice if the jar is distributed. |
| PostgreSQL JDBC 42.7.11 | Maven Central | BSD-2-Clause | Yes |
| JUnit 5, AssertJ, Awaitility (tests), JaCoCo, SpotBugs (build) | Maven Central | EPL-2.0, Apache-2.0, LGPL-2.1 | No, build and test only |
| PostgreSQL server, Temurin JDK, Maven, Node.js | Installed tools | PostgreSQL License, GPLv2+CE, Apache-2.0, MIT | No, they run alongside |
| `playwright-core` | Installed only under the ignored `.qc19/` folder for the check scripts | Apache-2.0 | No, and not a project dependency |

The licenses were read from each package's `package.json` in a clean `npm ci` and from the Maven POMs on 2026-11-29. Re-check before any distribution beyond local use.

## Known limitations

1. **Demo admin credential.** `admin@quizzcraft.local` with its password is documented in a `data.sql` comment for local demos (§6.3). It must never reach a shared deployment.
2. **Local-only security.** The README cluster uses trust authentication. There is no HTTPS, no rate limiting, no password reset or change, and no account deletion.
3. **Reload signs you out**, because the token is kept in memory (QC-24). Without `QUIZZCRAFT_JWT_SECRET`, every backend restart also signs everyone out.
4. **No quiz detail page.** Catalog cards link straight to play (*Start quiz*). The detail screen in requirements §5.1 was not built, and `GET /api/quizzes/{id}` exists for it.
5. **Category pictures match by name.** A renamed or new category shows no background until it is added to `src/backgrounds/CategoryBackdrop.jsx`. The pictures appear on play and result screens, not catalog cards. The feature has no Jira ticket yet.
6. **README drift, fixed on the `QC-42` branch.** The README now says PostgreSQL 16 or newer (verified with 16 and 18.1). Its persistence section now points to the catalog's Category filter instead of the category *table* that QC-23 replaced.
7. **Windows build lock.** `mvn verify` fails at `repackage` if the app is still running from the same `target/` jar. The README now says to stop it first.
8. **SpotBugs: 5 report-only findings.** `DMI_RANDOM_USED_ONLY_ONCE` (AuthSecurity, high priority), `CT_CONSTRUCTOR_THROW` (AccountService), `UWF_UNWRITTEN_FIELD` (Category), and `EI_EXPOSE_REP` / `EI_EXPOSE_REP2` (`common.ApiError`, new since QC-30 and caused by the QC-37 refactoring). They are candidates for QC-40.
9. **Out of scope** for this release, from requirements §4.8: mobile layouts, load testing and hosted deployment.
