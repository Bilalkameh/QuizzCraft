// Screenshots of the category backgrounds on the local site, signed in as Rim's local account.
import { createRequire } from 'node:module';

const [, , modulesDir, outDir] = process.argv;
const require = createRequire(`${modulesDir}/`);
const { chromium } = require('playwright-core');
const base = 'http://127.0.0.1:5173';

const browser = await chromium.launch({ executablePath: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', headless: true });
const page = await (await browser.newContext({ viewport: { width: 1280, height: 800 } })).newPage();

async function visit(path) {
  await page.goto(`${base}${path}`);
  await page.waitForURL(/\/signin$/);
  await page.getByLabel('Email').fill('rim.local@example.test');
  await page.getByLabel('Password').fill(process.env.RIM_PW);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.waitForURL((url) => url.pathname === path);
}

for (const [quizId, name] of [[113, 'entertainment'], [114, 'people'], [101, 'science'], [102, 'geography'], [103, 'mathematics']]) {
  await visit(`/quizzes/${quizId}/play`);
  await page.locator('.category-backdrop').waitFor({ timeout: 10000 });
  const style = await page.locator('.category-backdrop').getAttribute('style');
  const title = await page.locator('#player-title').textContent();
  console.log(`quiz ${quizId} "${title}" -> backdrop set: ${/background-image/.test(style)}`);
  await page.screenshot({ path: `${outDir}/backdrop-${quizId}-${name}.png` });
}

// The result screen shows the same picture: answer the first Looney Tunes question and submit.
await visit('/quizzes/113/play');
await page.getByRole('radio', { name: "What's up, Doc?", exact: true }).check();
await page.getByRole('button', { name: 'Submit quiz' }).click();
await page.getByRole('button', { name: 'Submit anyway' }).click();
await page.waitForURL(/\/attempts\/\d+$/);
await page.locator('.category-backdrop').waitFor({ timeout: 10000 });
console.log(`result ${page.url().split('/').pop()}: backdrop shown, ${(await page.locator('.score').textContent()).trim()}`);
await page.screenshot({ path: `${outDir}/backdrop-result-entertainment.png` });
await browser.close();
