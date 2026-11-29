// QC-37 refactoring check: captures the status and exact JSON body of one error from every API that used
// its own error record (auth, security filter, maker, play, attempt). Run it against the code before and
// after the refactoring and compare the two output files byte for byte.
// Usage: node qc-37-error-bodies.mjs <API base, e.g. http://127.0.0.1:8080> <output .json file>
import { randomUUID } from 'node:crypto';
import { writeFileSync } from 'node:fs';

const [, , base, outFile] = process.argv;

async function call(method, path, { body, raw, token } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined || raw !== undefined) headers['Content-Type'] = 'application/json';
  const response = await fetch(`${base}${path}`, {
    method, headers, body: raw ?? (body === undefined ? undefined : JSON.stringify(body)), signal: AbortSignal.timeout(10000),
  });
  return { status: response.status, body: await response.text() };
}

// A fresh account per run. Its email and password never appear in an error body.
const user = { email: `qc37.${randomUUID()}@example.test`, password: randomUUID(), displayName: 'QC-37 check' };
await call('POST', '/api/auth/register', { body: user });
const token = JSON.parse((await call('POST', '/api/auth/login', { body: { email: user.email, password: user.password } })).body).token;
const quizId = JSON.parse((await call('POST', '/api/my/quizzes', { body: {}, token })).body).quizId;

const cases = {
  'security: signed out (401)': () => call('GET', '/api/me/attempts'),
  'security: regular user on admin route (403)': () => call('GET', '/api/admin/categories', { token }),
  'auth: wrong password (401)': () => call('POST', '/api/auth/login', { body: { email: user.email, password: 'wrong-password' } }),
  'auth: invalid registration (422, fieldErrors)': () => call('POST', '/api/auth/register', { body: { email: 'not-an-email', password: '', displayName: '' } }),
  'auth: malformed JSON (400)': () => call('POST', '/api/auth/login', { raw: '{' }),
  'maker: unknown quiz (404)': () => call('GET', '/api/my/quizzes/999999/draft', { token }),
  'maker: publish empty draft (422, fieldErrors)': () => call('POST', `/api/my/quizzes/${quizId}/publish`, { token }),
  'maker: malformed draft JSON (400)': () => call('PUT', `/api/my/quizzes/${quizId}/draft`, { raw: '{', token }),
  'play: unknown revision (404)': () => call('POST', '/api/revisions/999999/attempts', { body: { answers: [] }, token }),
  'play: malformed JSON (400)': () => call('POST', '/api/revisions/1001/attempts', { raw: '{', token }),
  'attempt: unknown attempt (404)': () => call('GET', '/api/attempts/999999', { token }),
};

const results = {};
for (const [name, run] of Object.entries(cases)) {
  console.error(`  calling: ${name}`);
  const { status, body } = await run();
  // The auth field errors are sorted so ordering inside Spring's binding result cannot cause a false difference.
  let normalized = body;
  try {
    const json = JSON.parse(body);
    if (Array.isArray(json.fieldErrors)) json.fieldErrors.sort((a, b) => `${a.field}${a.message}`.localeCompare(`${b.field}${b.message}`));
    normalized = JSON.stringify(json);
  } catch { /* keep non-JSON bodies as they are */ }
  results[name] = { status, body: normalized };
  console.log(`${status} ${name}: ${normalized}`);
}
writeFileSync(outFile, `${JSON.stringify(results, null, 2)}\n`);
