// Run from the repository root with Vite and Spring Boot connected to a fresh QC-34 browser database.
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { mkdirSync } from 'node:fs';
import { chromium } from '../../.qc19/qc34-browser/node_modules/playwright-core/index.mjs';

const base = 'http://127.0.0.1:5173';
const adminPath = '/admin/categories';
const output = 'docs/qc-34';
mkdirSync(output, { recursive: true });

async function register(displayName) {
  const user = { email: `${randomUUID()}@example.test`, password: randomUUID(), displayName };
  const result = await fetch(`${base}/api/auth/register`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(user),
  });
  assert.equal(result.status, 201);
  return user;
}

async function signInFromAdminPath(page, user) {
  await page.goto(base + adminPath);
  await page.waitForURL('**/signin');
  await page.getByLabel('Email').fill(user.email);
  await page.getByLabel('Password').fill(user.password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.waitForURL(base + adminPath);
}

const player = await register('QC-34 Player');
const admin = await register('QC-34 Admin');
// Provision an admin in the disposable browser database using the same login flow as the player.
execFileSync('.qc19/pgsql/bin/psql.exe', [
  '-X', '-h', '127.0.0.1', '-p', '55432', '-U', 'quizzcraft', '-d', 'quizzcraft_qc34_browser',
  '-v', 'ON_ERROR_STOP=1', '-c', `UPDATE users SET role = 'ADMIN' WHERE email = '${admin.email}'`,
]);

const browser = await chromium.launch({ channel: 'msedge', headless: true });
try {
  const adminPage = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  await signInFromAdminPath(adminPage, admin);
  await adminPage.getByRole('link', { name: 'Admin', exact: true }).waitFor();
  await adminPage.getByRole('button', { name: 'Create category' }).click();
  await adminPage.getByRole('alert').filter({ hasText: 'Enter a category name' }).waitFor();
  await adminPage.getByLabel('New category name').fill('Science');
  await adminPage.getByRole('button', { name: 'Create category' }).click();
  await adminPage.getByRole('alert').filter({ hasText: 'Category name already exists' }).waitFor();
  await adminPage.getByLabel('New category name').fill('  History  ');
  await adminPage.getByRole('button', { name: 'Create category' }).click();
  await adminPage.getByLabel('Name for History', { exact: true }).waitFor();
  console.log('PASS Admin sees controls, blank and duplicate errors, and can create a category.');

  const science = adminPage.getByRole('listitem').filter({ has: adminPage.getByLabel('Name for Science', { exact: true }) });
  await science.getByRole('textbox').fill('Space Science');
  await science.getByRole('button', { name: 'Rename' }).click();
  const renamed = adminPage.getByRole('listitem').filter({ has: adminPage.getByLabel('Name for Space Science', { exact: true }) });
  await renamed.getByRole('button', { name: 'Retire' }).click();
  await renamed.getByRole('status').filter({ hasText: 'Category retired.' }).waitFor();
  assert.match(await renamed.innerText(), /Space Science · Retired/);
  await adminPage.screenshot({ path: `${output}/admin-retired-category.png`, fullPage: true });
  console.log('PASS Admin renamed and retired the seeded category used by Planets Warm-Up.');

  const playerPage = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  await signInFromAdminPath(playerPage, player);
  await playerPage.getByRole('alert').filter({ hasText: 'Access denied.' }).waitFor();
  assert.equal(await playerPage.getByRole('link', { name: 'Admin', exact: true }).count(), 0);
  assert.equal(await playerPage.getByRole('button', { name: 'Create category' }).count(), 0);
  console.log('PASS Regular user sees no Admin navigation or controls and direct access is denied.');

  await playerPage.getByRole('link', { name: 'Catalog' }).click();
  const filter = playerPage.getByLabel('Category', { exact: true });
  await filter.getByRole('option', { name: 'Space Science (retired)' }).waitFor({ state: 'attached' });
  const filtered = playerPage.waitForResponse((response) => response.url().endsWith('/api/quizzes?categoryId=2'));
  await filter.selectOption({ label: 'Space Science (retired)' });
  assert.equal((await filtered).status(), 200);
  const quiz = playerPage.locator('.quiz-card', { hasText: 'Planets Warm-Up' });
  await quiz.getByText('Space Science', { exact: true }).waitFor();
  assert.equal(await playerPage.locator('.quiz-card').count(), 1);
  await playerPage.screenshot({ path: `${output}/catalog-retired-category.png`, fullPage: true });
  await quiz.getByRole('link', { name: 'Start quiz' }).click();
  await playerPage.getByText('Which planet is closest to the Sun?', { exact: true }).waitFor();
  console.log('PASS Retired filter shows the renamed category and its existing quiz opens in play.');

  await playerPage.getByRole('link', { name: 'My quizzes' }).click();
  await playerPage.getByRole('button', { name: 'New quiz' }).click();
  const picker = playerPage.getByRole('combobox', { name: /^Category\b/ });
  await picker.getByRole('option', { name: 'Geography' }).waitFor({ state: 'attached' });
  assert.equal(await picker.getByRole('option', { name: /Space Science/ }).count(), 0);
  console.log('PASS The maker picker excludes the retired category for a new quiz.');
} finally {
  await browser.close();
}
