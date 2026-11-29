# Category background pictures

2026-11-29 · Branch `category-backgrounds` from `master` at `de950e0` · Requested by Rim. **No Jira ticket yet** (see [Open items](#open-items)).

## What it does

Each category has one original picture. The play and result screens show the picture of the quiz's category behind the page, and the quiz content sits on a light, readable card. A category without a picture, or a removed quiz, shows no background, and the screens look as before.

| Category | Picture (original SVG) | File |
| --- | --- | --- |
| Geography | Mountains, river, sun and compass | [`geography.svg`](../frontend/src/backgrounds/geography.svg) |
| Science | Space with a ringed planet, stars and an atom | [`science.svg`](../frontend/src/backgrounds/science.svg) |
| Mathematics | Graph paper with shapes and formulas | [`mathematics.svg`](../frontend/src/backgrounds/mathematics.svg) |
| People | Gallery wall of portrait frames with music notes | [`people.svg`](../frontend/src/backgrounds/people.svg) |
| Entertainment | Cartoon desert stage with curtains, film strip and clapperboard | [`entertainment.svg`](../frontend/src/backgrounds/entertainment.svg) |

All five pictures were drawn for QuizzCraft. They contain no third-party art, characters or logos, so they need no license review.

## How it works

- [`CategoryBackdrop.jsx`](../frontend/src/backgrounds/CategoryBackdrop.jsx) reads the quiz's category from the public quiz detail (`GET /api/quizzes/{id}`). It matches the category **name** case-insensitively and renders the picture into `<body>` as a fixed, full-page layer behind the content.
- A `has-category-backdrop` body class turns `.player` and `.result` into a translucent white card ([`styles.css`](../frontend/src/styles.css)).
- [`PlayQuiz.jsx`](../frontend/src/player/PlayQuiz.jsx) and [`AttemptResult.jsx`](../frontend/src/player/AttemptResult.jsx) each add one `<CategoryBackdrop quizId=… />`.
- There is no database, API or contract change.

## Checks

- `npm.cmd run lint` reported no findings, and `npm.cmd run build` passed.
- [`check-backdrops.mjs`](category-backgrounds/check-backdrops.mjs) drove headless Edge on a local site running `master` at `feb645a`, signed in with a local test account. It opened a quiz in every category and one result page. The picture was set every time:

| Quiz | Category | Screenshot |
| --- | --- | --- |
| Looney Tunes Classics (local test quiz 113) | Entertainment | [play](category-backgrounds/backdrop-113-entertainment.png), [result](category-backgrounds/backdrop-result-entertainment.png) |
| Mozart: The Child Prodigy (local test quiz 114) | People | [play](category-backgrounds/backdrop-114-people.png) |
| Planets Warm-Up (101) | Science | [play](category-backgrounds/backdrop-101-science.png) |
| Rivers and Mountains (102) | Geography | [play](category-backgrounds/backdrop-102-geography.png) |
| Fractions Challenge (103) | Mathematics | [play](category-backgrounds/backdrop-103-mathematics.png) |

The first version placed the picture inside the quiz panel, because the panel's blur effect made it the containing block for fixed elements, and the panel's white background was painted under the picture. Moving the picture into `<body>` and dropping the blur fixed both.

## Limitations

- Pictures match the category **name**. If an admin renames a category (QC-34), its picture stops showing until the new name is added to `PICTURES` in `CategoryBackdrop.jsx`.
- People and Entertainment, quiz 113 and quiz 114 exist only in Rim's local test database. The seed has Geography, Science and Mathematics, so a fresh install shows those three pictures.
- The catalog cards do not show the pictures. Only the play and result screens do.

## Open items

- **Jira.** AGENTS.md expects a live ticket. Creating one was not done, so the team should create or choose a ticket before merging.
