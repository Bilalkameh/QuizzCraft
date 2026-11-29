// QC-42 release rehearsal: requirements §6.5 UAT-1..5 in headless Edge, plus API-level denial checks (ENG-03).
// Phase "before" runs everything up to the restart and saves state. Phase "after" runs after restarting
// PostgreSQL and Spring Boot, using the saved state.
// Usage: node qc42-uat.mjs <before|after> <node_modules with playwright-core> <out dir>
// Environment: ADMIN_PW = the dev-only demo admin password from backend/src/main/resources/data.sql.
import { randomUUID } from 'node:crypto';
import { createRequire } from 'node:module';
import { readFileSync, writeFileSync } from 'node:fs';

const [, , phase, modulesDir, outDir] = process.argv;
const require = createRequire(`${modulesDir}/`);
const { chromium } = require('playwright-core');
const base = 'http://127.0.0.1:5173';
const stateFile = `${outDir}/state.json`;
const results = [];
function check(id, ok, label) {
  results.push({ id, ok, label });
  console.log(`${ok ? 'PASS' : 'FAIL'} [${id}] ${label}`);
}
async function call(method, path, { body, token } = {}) {
  const headers = { 'Content-Type': 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  const r = await fetch(`${base}${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await r.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { json = text; }
  return { status: r.status, body: json };
}
const login = async (u) => (await call('POST', '/api/auth/login', { body: { email: u.email, password: u.password } })).body?.token;

const browser = await chromium.launch({ executablePath: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', headless: true });
async function newPage() {
  return (await browser.newContext({ viewport: { width: 1280, height: 900 } })).newPage();
}
async function signInHere(page, user) {
  await page.getByLabel('Email').fill(user.email);
  await page.getByLabel('Password').fill(user.password);
  await page.getByRole('button', { name: 'Sign in' }).click();
}
// Full page loads drop the in-memory token (QC-24), so a protected page redirects to /signin and returns.
async function visit(page, path, user) {
  await page.goto(`${base}${path}`);
  await page.waitForURL(/\/signin$/);
  await signInHere(page, user);
  await page.waitForURL((url) => url.pathname === path);
}
const shot = (page, name) => page.screenshot({ path: `${outDir}/${name}.png`, fullPage: true });
const radio = (page, name) => page.getByRole('radio', { name, exact: true });
const next = (page) => page.getByRole('button', { name: /^(Next|Skip) ▶$/ }).click();
const titles = async (page) => page.locator('.quiz-card h3').allTextContents();
const settle = (page) => page.waitForFunction(() => !document.querySelector('[aria-busy="true"]'));

if (phase === 'before') {
  const run = Date.now().toString(36);
  const admin = { email: 'admin@quizzcraft.local', password: process.env.ADMIN_PW };
  const playerA = { email: `playerA.${run}@example.test`, password: randomUUID(), displayName: `playerA ${run}` };
  const playerB = { email: `playerB.${run}@example.test`, password: randomUUID(), displayName: `playerB ${run}` };

  // ---------------- UAT-1 Visitor (CAT-01..05, ACC-03)
  const v = await newPage();
  await v.goto(`${base}/`);
  await v.locator('.quiz-card').first().waitFor();
  check('CAT-01', JSON.stringify(await titles(v)) === JSON.stringify(['Planets Warm-Up', 'Rivers and Mountains', 'Fractions Challenge']),
    `catalog shows the 3 published quizzes: ${(await titles(v)).join(', ')}`);
  const card = (await v.locator('.quiz-card').first().textContent()).replace(/\s+/g, ' ');
  check('CAT-01', /Science/.test(card) && /Easy/.test(card) && /Mixed/.test(card) && /Three quick questions/.test(card), 'card shows title, description, category, difficulty and format');
  await v.selectOption('#category-filter', { label: 'Science' });
  await v.getByRole('radio', { name: 'Easy' }).check();
  await v.getByRole('radio', { name: 'True / false' }).check();
  await settle(v);
  await v.waitForFunction(() => document.querySelectorAll('.quiz-card').length === 1);
  check('CAT-02/03/05', JSON.stringify(await titles(v)) === '["Planets Warm-Up"]', 'Science + Easy + True/false shows only Planets Warm-Up (mixed quiz once, draft Moon Basics absent)');
  await shot(v, 'uat1-filter-match');
  await v.locator('.filters').getByRole('button', { name: 'Clear filters' }).click();
  await v.waitForFunction(() => document.querySelectorAll('.quiz-card').length === 3);
  check('CAT-02', true, 'Clear filters restores all 3 quizzes');
  await v.selectOption('#category-filter', { label: 'Science' });
  await v.getByRole('radio', { name: 'Hard' }).check();
  await v.getByText('No quizzes match these filters.').waitFor();
  check('CAT-04', true, 'Science + Hard shows "No quizzes match these filters."');
  await shot(v, 'uat1-filter-empty');
  check('CAT-05', (await call('GET', '/api/quizzes/104')).status === 404, 'GET /api/quizzes/104 (private draft) returns 404');
  await v.locator('.results').getByRole('button', { name: 'Clear filters' }).click();
  await v.locator('.quiz-card', { hasText: 'Planets Warm-Up' }).getByRole('link', { name: 'Start quiz' }).click();
  await v.waitForURL(/\/signin$/);
  check('ACC-03', await v.getByText('Sign in to play quizzes.').count() === 1, 'signed out, Start quiz redirects to sign-in');
  await v.close();

  // ---------------- UAT-2 Accounts (ACC-01..04; ACC-05 after restart)
  const a = await newPage();
  for (const user of [playerA, playerB]) {
    await a.goto(`${base}/register`);
    await a.getByLabel('Display name').fill(user.displayName);
    await a.getByLabel('Email').fill(user.email);
    await a.getByLabel('Password').fill(user.password);
    await a.getByRole('button', { name: 'Create account' }).click();
    // Registration signs the new account in straight away (QC-24).
    await a.getByText(`Signed in as ${user.displayName}`).waitFor();
  }
  check('ACC-01', true, 'registered playerA and playerB through /register, each signed in automatically');
  await a.goto(`${base}/register`);
  await a.getByLabel('Display name').fill('Duplicate');
  await a.getByLabel('Email').fill(playerA.email);
  await a.getByLabel('Password').fill(randomUUID());
  await a.getByRole('button', { name: 'Create account' }).click();
  await a.getByText('An account with this email already exists.').waitFor();
  check('ACC-01', (await call('POST', '/api/auth/register', { body: { email: playerA.email, password: randomUUID(), displayName: 'dup' } })).body?.error === 'EMAIL_TAKEN',
    'duplicate email: UI message and API 409 EMAIL_TAKEN');
  await a.goto(`${base}/signin`);
  await signInHere(a, { email: playerA.email, password: 'wrong-password-123' });
  await a.getByText('Email or password is incorrect.').waitFor();
  const wrong = await call('POST', '/api/auth/login', { body: { email: playerA.email, password: 'wrong-password-123' } });
  check('ACC-02', wrong.status === 401 && wrong.body?.error === 'INVALID_CREDENTIALS', 'wrong password: one generic UI error and API 401 INVALID_CREDENTIALS');
  await signInHere(a, playerA);
  await a.getByText(`Signed in as ${playerA.displayName}`).waitFor();
  check('ACC-01', true, 'playerA signs in');
  check('ACC-04/MOD-04', await a.getByRole('link', { name: 'Admin' }).count() === 0, 'no Admin menu for a regular user');
  const sneaky = { email: `sneaky.${run}@example.test`, password: randomUUID(), displayName: 'Sneaky', role: 'ADMIN' };
  await call('POST', '/api/auth/register', { body: sneaky });
  const sneakyToken = await login(sneaky);
  const selfPromo = await call('POST', '/api/admin/categories', { body: { name: `Sneaky ${run}` }, token: sneakyToken });
  check('ACC-04', selfPromo.status === 403, `register with role ADMIN, then POST /api/admin/categories -> ${selfPromo.status}`);
  const tA = await login(playerA);
  const tB = await login(playerB);
  for (const [path, method] of [['/api/my/quizzes', 'POST'], ['/api/quizzes/101/play', 'GET'], ['/api/me/attempts', 'GET']]) {
    const r = await call(method, path, { body: method === 'POST' ? {} : undefined });
    check('ACC-03', r.status === 401, `signed out ${method} ${path} -> ${r.status}`);
  }

  // ---------------- UAT-3 Maker (MAKE-01..06)
  const q = (p, n) => p.locator('fieldset.question').nth(n - 1);
  const makerTitle = `Ocean Basics ${run}`;
  await a.getByRole('link', { name: 'My quizzes' }).click();
  await a.getByRole('button', { name: 'New quiz' }).click();
  await a.waitForURL(/\/my\/quizzes\/\d+\/edit$/);
  const editPath = new URL(a.url()).pathname;
  const makerQuiz = Number(editPath.match(/quizzes\/(\d+)\//)[1]);
  await a.getByLabel('Title').fill(makerTitle);
  await a.getByLabel('Description').fill('Five-minute warm-up about the oceans.');
  await a.getByLabel('Category').selectOption({ label: 'Geography' });
  await a.getByLabel('Difficulty').selectOption({ label: 'Easy' });
  await a.getByRole('button', { name: 'Add multiple-choice question' }).click();
  await q(a, 1).getByLabel('Question text').fill('Which is the largest ocean?');
  await q(a, 1).getByLabel('Choice 1 text').fill('Atlantic');
  await q(a, 1).getByLabel('Choice 2 text').fill('Pacific');
  await q(a, 1).getByLabel('Choice 2 is correct').check();
  await a.getByRole('button', { name: 'Add true / false question' }).click();
  await q(a, 2).getByLabel('Question text').fill('The Dead Sea is an ocean.');
  await a.getByRole('button', { name: 'Save draft' }).click();
  await a.getByText('Draft saved.').waitFor();
  await a.getByRole('button', { name: 'Sign out' }).click();
  await visit(a, editPath, playerA);
  await a.getByLabel('Title').waitFor();
  check('MAKE-01', await a.getByLabel('Title').inputValue() === makerTitle && await q(a, 1).getByLabel('Choice 2 is correct').isChecked()
    && await q(a, 2).getByLabel('Question text').inputValue() === 'The Dead Sea is an ocean.', 'draft reopened intact after sign-out and sign-in');
  check('MAKE-01', !(await call('GET', '/api/quizzes')).body.items.some((i) => i.title === makerTitle), 'the draft is not in the catalog');
  check('MAKE-02', (await q(a, 2).locator('.fixed-choice').allTextContents()).join('/') === 'True/False', 'TF question has exactly True/False');
  await a.getByRole('button', { name: 'Publish' }).click();
  await a.locator('.error-summary').waitFor();
  check('MAKE-03', await q(a, 2).evaluate((el) => el.classList.contains('has-error')), `publish without a correct choice on Q2 -> 422, Q2 highlighted: ${(await a.locator('.error-summary').textContent()).replace(/\s+/g, ' ')}`);
  await shot(a, 'uat3-validation');
  await q(a, 2).getByLabel('Choice 2 is correct').check();
  await a.getByRole('button', { name: 'Publish' }).click();
  await a.getByText('Published as revision 1.').waitFor();
  const catalogNow = (await call('GET', '/api/quizzes?categoryId=1&difficulty=EASY')).body.items.map((i) => i.title);
  check('MAKE-04', catalogNow.includes(makerTitle), `published straight into the catalog (Geography + Easy: ${catalogNow.join(', ')})`);
  const denied = await call('PUT', `/api/my/quizzes/${makerQuiz}/draft`, { body: { title: 'Hijack', questions: [] }, token: tB });
  check('MAKE-05', denied.status === 403, `playerB PUT playerA's draft -> ${denied.status}`);
  check('MAKE-05', (await call('POST', `/api/my/quizzes/${makerQuiz}/publish`, { token: tB })).status === 403, 'playerB publish of playerA\'s quiz -> 403');
  await q(a, 1).getByLabel('Question text').fill('Which ocean is the largest by area?');
  await a.getByRole('button', { name: 'Publish' }).click();
  await a.getByText('Published as revision 2.').waitFor();
  check('MAKE-06', true, 'playerA edits and republishes as revision 2');

  // ---------------- UAT-4 Player (PLAY-01..05, REV-01..03)
  const b = await newPage();
  const playResp = b.waitForResponse((r) => r.url().endsWith('/api/quizzes/101/play') && r.status() === 200);
  await visit(b, '/quizzes/101/play', playerB);
  const playBody = await (await playResp).text();
  check('PLAY-02', !/isCorrect|correctChoiceId|"correct"|points/.test(playBody), 'play payload has no answer key');
  await radio(b, 'Venus').check(); await radio(b, 'Mercury').check(); await next(b);
  await radio(b, 'True').check(); await next(b);
  await radio(b, '8').check(); await b.getByRole('button', { name: 'Clear answer' }).click();
  await b.getByRole('button', { name: 'Submit quiz' }).click();
  const sentReq = b.waitForRequest((r) => r.url().endsWith('/api/revisions/1001/attempts'));
  await b.getByRole('button', { name: 'Submit anyway' }).click();
  const sent = JSON.parse((await sentReq).postData());
  check('PLAY-03/04', JSON.stringify(sent.answers) === JSON.stringify([{ questionId: 5001, choiceId: 9002 }, { questionId: 5002, choiceId: 9004 }, { questionId: 5003, choiceId: null }]),
    'changed, cleared and skipped answers sent as the final screen state to revision 1001');
  await b.waitForURL(/\/attempts\/\d+$/);
  const attempt1 = Number(b.url().split('/').pop());
  await b.getByText('Score 1/3').waitFor();
  const rows1 = (await b.locator('.feedback li').allTextContents()).map((t) => t.replace(/\s+/g, ' '));
  check('PLAY-01/05', rows1[1].includes('Correct answer: False') && rows1[2].includes('blank') && rows1[2].includes('Correct answer: 8'), `attempt ${attempt1}: 1/3 with feedback`);
  await shot(b, 'uat4-result-1of3');
  await b.getByRole('link', { name: 'Retake' }).click();
  await b.getByText('0 of 3 answered').waitFor();
  await radio(b, 'Mercury').check(); await next(b); await radio(b, 'False').check(); await next(b); await radio(b, '8').check();
  await b.getByRole('button', { name: 'Submit quiz' }).click();
  await b.getByText('Score 3/3').waitFor();
  const attempt2 = Number(b.url().split('/').pop());
  await b.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "My history" }).click();
  await b.locator('tbody tr').first().waitFor();
  check('REV-02', (await b.locator('tbody tr').count()) === 2 && attempt2 !== attempt1, `retake is a separate attempt; history lists ${attempt2} and ${attempt1}`);
  const cross = await call('GET', `/api/attempts/${attempt1}`, { token: tA });
  check('REV-03', cross.status === 403, `playerA GET /api/attempts/${attempt1} (playerB's) -> ${cross.status}`);
  check('REV-03', (await call('GET', `/api/attempts/${attempt1}`)).status === 401, 'signed out GET of the attempt -> 401');

  // Admin republishes Planets Warm-Up (owner = seeded admin) with a changed question 2 (REV-01, MAKE-06).
  const tAdmin = await login(admin);
  check('setup', Boolean(tAdmin), 'demo admin signs in');
  const draft = (await call('GET', '/api/my/quizzes/101/draft', { token: tAdmin })).body;
  draft.questions[1].text = 'Saturn is a gas giant.';
  draft.questions[1].choices = [{ text: 'True', isCorrect: true }, { text: 'False', isCorrect: false }];
  await call('PUT', '/api/my/quizzes/101/draft', { body: draft, token: tAdmin });
  const repub = await call('POST', '/api/my/quizzes/101/publish', { token: tAdmin });
  check('MAKE-06', repub.status === 201, `Planets Warm-Up republished as revision ${repub.body?.revisionId}`);
  await visit(b, `/attempts/${attempt1}`, playerB);
  await b.getByText('Score 1/3').waitFor();
  check('REV-01', (await b.locator('.feedback li').nth(1).textContent()).includes('Jupiter is a rocky planet.'), `attempt ${attempt1} still shows revision 1001's question and 1/3`);

  // ---------------- UAT-5 Admin (MOD-01..04, PLAY-06; REV-04 after restart)
  const ad = await newPage();
  await visit(ad, '/admin/categories', admin);
  await ad.getByRole('heading', { name: 'Manage categories' }).waitFor();
  await ad.getByLabel('New category name').fill('History');
  await ad.getByRole('button', { name: 'Create category' }).click();
  await ad.getByLabel('Name for History').waitFor();
  await ad.getByLabel('Name for History').fill('World History');
  await ad.locator('form', { has: ad.getByLabel('Name for History') }).getByRole('button', { name: 'Rename' }).click();
  await ad.getByLabel('Name for World History').waitFor();
  const cats = (await call('GET', '/api/categories')).body.map((c) => c.name);
  check('MOD-01', cats.includes('World History') && !cats.includes('History'), `created "History" and renamed it "World History": ${cats.join(', ')}`);
  await ad.locator('form', { has: ad.getByLabel('Name for Science') }).getByRole('button', { name: 'Retire' }).click();
  await ad.waitForFunction(() => document.body.textContent.includes('Science · Retired'));
  await shot(ad, 'uat5-categories');
  const sci = (await call('GET', '/api/quizzes?categoryId=2')).body.items.map((i) => i.title);
  check('MOD-02', sci.includes('Planets Warm-Up'), `Science retired; filtering by Science still returns: ${sci.join(', ')}`);
  const retiredDraft = (await call('POST', '/api/my/quizzes', { body: {}, token: tA })).body.quizId;
  const rd = await call('PUT', `/api/my/quizzes/${retiredDraft}/draft`, { token: tA, body: {
    title: 'Retired category check', description: '', categoryId: 2, difficulty: 'EASY',
    questions: [{ type: 'TRUE_FALSE', text: 'Ice floats.', choices: [{ text: 'True', isCorrect: true }, { text: 'False', isCorrect: false }] }] } });
  const rp = rd.status === 422 ? rd : await call('POST', `/api/my/quizzes/${retiredDraft}/publish`, { token: tA });
  check('MOD-02', rp.status === 422 && JSON.stringify(rp.body).includes('retired'), `a draft using retired Science cannot be published: ${rp.status} ${JSON.stringify(rp.body?.fieldErrors)}`);

  // playerB opens play on Planets, admin removes the quiz, B submits -> 410 (PLAY-06, MOD-03).
  await visit(b, '/quizzes/101/play', playerB);
  await radio(b, 'Mercury').check();
  const historyBefore = (await call('GET', '/api/me/attempts', { token: tB })).body.items.length;
  await ad.getByRole('link', { name: 'Quizzes', exact: true }).click();
  await ad.getByRole('heading', { name: 'Manage published quizzes' }).waitFor();
  await ad.getByRole('row', { name: /Planets Warm-Up/ }).getByRole('button', { name: 'Remove' }).click();
  await ad.getByRole('button', { name: 'Confirm removal' }).click();
  await ad.locator('.success-text').waitFor();
  await b.getByRole('button', { name: 'Submit quiz' }).click();
  await b.getByRole('button', { name: 'Submit anyway' }).click();
  await b.getByText('This quiz was removed while you were playing. Your answers were not saved.').waitFor();
  check('PLAY-06', (await call('GET', '/api/me/attempts', { token: tB })).body.items.length === historyBefore, 'submit after removal -> 410 message, no attempt saved');
  await shot(b, 'uat5-removed-while-playing');
  check('MOD-03', !(await call('GET', '/api/quizzes')).body.items.some((i) => i.quizId === 101), 'removed quiz absent from the catalog');
  check('MOD-03', (await call('GET', '/api/quizzes/101')).status === 404, 'GET /api/quizzes/101 -> 404');
  check('MOD-03', (await call('GET', '/api/quizzes/101/play', { token: tB })).status === 404, 'GET /api/quizzes/101/play -> 404');
  check('MOD-04', (await call('DELETE', '/api/admin/quizzes/102', { token: tA })).status === 403, 'playerA DELETE /api/admin/quizzes/102 -> 403');
  check('MOD-04', (await call('POST', '/api/admin/categories', { body: { name: 'Nope' }, token: tA })).status === 403, 'playerA POST /api/admin/categories -> 403');

  writeFileSync(stateFile, JSON.stringify({ admin: { email: admin.email }, playerA, playerB, attempt1, attempt2, makerQuiz, makerTitle, staleToken: tB, run }, null, 2));
} else {
  const s = JSON.parse(readFileSync(stateFile, 'utf8'));
  // ---------------- After restarting PostgreSQL and Spring Boot
  check('secrets', (await call('GET', '/api/me/attempts', { token: s.staleToken })).status === 401, 'a token issued before the restart is rejected (no QUIZZCRAFT_JWT_SECRET set, new signing key)');
  const b = await newPage();
  await visit(b, `/attempts/${s.attempt1}`, s.playerB);
  await b.getByText('Score 1/3').waitFor();
  check('ACC-05', true, 'playerB signs in again after the restart');
  check('REV-04', (await b.locator('.feedback li').nth(1).textContent()).includes('Jupiter is a rocky planet.'), `attempt ${s.attempt1} reopens with its original revision and 1/3 after removal and restart`);
  await shot(b, 'after-restart-attempt');
  await b.getByRole("navigation", { name: "Main" }).getByRole("link", { name: "My history" }).click();
  await b.locator('tbody tr').first().waitFor();
  const rows = (await b.locator('tbody tr').allTextContents()).map((t) => t.replace(/\s+/g, ' '));
  check('REV-04', rows.length === 2 && rows.every((r) => r.includes('Quiz removed')), `history shows both attempts marked "Quiz removed": ${rows.join(' | ')}`);
  await shot(b, 'after-restart-history');
  const tA = await login(s.playerA);
  check('ACC-05', Boolean(tA), 'playerA signs in again after the restart');
  const cats = (await call('GET', '/api/categories')).body;
  check('MOD-01/02', cats.some((c) => c.name === 'World History') && cats.find((c) => c.name === 'Science')?.status === 'RETIRED', 'renamed and retired categories persisted');
  check('MAKE-06', (await call('GET', '/api/quizzes')).body.items.some((i) => i.title === s.makerTitle), `playerA's quiz "${s.makerTitle}" is still published`);
}

await browser.close();
const failed = results.filter((r) => !r.ok);
writeFileSync(`${outDir}/results-${phase}.json`, JSON.stringify(results, null, 2));
console.log(failed.length ? `${failed.length} of ${results.length} checks FAILED` : `All ${results.length} checks passed`);
process.exitCode = failed.length ? 1 : 0;
