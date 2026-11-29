// QC-40: plant one defect at a time in a temporary copy of the backend and record which tests notice.
// The repository itself is never changed. Usage, from the repository root with PostgreSQL running:
//   QUIZZCRAFT_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/quizzcraft node docs/qc-40/plant-defects.mjs backend <results.json> [ids, e.g. K1,T1]
import { spawnSync } from 'node:child_process';
import { cpSync, existsSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const [, , source, resultsFile, only] = process.argv;
if (!process.env.QUIZZCRAFT_TEST_DB_URL) throw new Error('Set QUIZZCRAFT_TEST_DB_URL, or the integration tests are skipped');
const work = join(mkdtempSync(join(tmpdir(), 'qc40-')), 'backend');
const main = (p) => `src/main/java/com/quizzcraft/${p}`;

const SECURITY = main('auth/AuthSecurity.java');
const ACCOUNTS = main('auth/AccountService.java');
const MUTANTS = [
  { id: 'K1', what: 'A signing key shorter than 32 bytes is accepted', file: SECURITY, from: 'key.length < 32', to: 'key.length < 1' },
  { id: 'K2', what: 'The configured signing key is ignored', file: SECURITY, from: 'if (encodedKey.isEmpty())', to: 'if (encodedKey != null)' },
  { id: 'T1', what: 'A token with any role is accepted', file: SECURITY, from: '"USER".equals(role) || "ADMIN".equals(role)', to: 'true' },
  { id: 'T2', what: 'A token with any subject is accepted', file: SECURITY, from: 'subject != null && subject.matches("[1-9][0-9]*")', to: 'true' },
  { id: 'T3', what: 'A token without an expiry is accepted', file: SECURITY, from: 'Objects::nonNull', to: 'expiry -> true' },
  { id: 'T4', what: 'A token from another issuer is accepted', file: SECURITY, from: 'new JwtIssuerValidator(ISSUER), ', to: '' },
  { id: 'T5', what: 'Expired tokens stay valid for one more minute', file: SECURITY, from: 'Duration.ZERO', to: 'Duration.ofMinutes(1)' },
  { id: 'L1', what: 'A zero token lifetime is accepted', file: ACCOUNTS, from: 'ttl.isNegative() || ttl.isZero()', to: 'ttl.isNegative()' },
  { id: 'P1', what: 'The 72-byte password limit counts characters', file: ACCOUNTS, from: 'password.getBytes(StandardCharsets.UTF_8).length > 72', to: 'password.length() > 72' },
  { id: 'P2', what: 'Sign-in without a password is not handled', file: ACCOUNTS, from: 'request.password() == null || ', to: '' },
  { id: 'C1', what: 'A category name with a null character reaches the database', file: main('category/AdminCategoryController.java'), from: 'name.indexOf(0) >= 0', to: 'name.indexOf(0) >= 1000' },
  { id: 'E1', what: 'ApiError keeps the caller list', file: main('common/ApiError.java'), from: 'fieldErrors = List.copyOf(fieldErrors);', to: 'fieldErrors = java.util.Objects.requireNonNull(fieldErrors);' },
];

function run() {
  const r = spawnSync(`mvn -B ${process.env.QC38_MAVEN_ARGS ?? ''} test`, { cwd: work, shell: true, encoding: 'utf8', maxBuffer: 1 << 28 });
  const reports = join(work, 'target/surefire-reports');
  const tests = [];
  if (existsSync(reports)) {
    for (const f of readdirSync(reports).filter((n) => n.startsWith('TEST-') && n.endsWith('.xml'))) {
      const xml = readFileSync(join(reports, f), 'utf8');
      for (const m of xml.matchAll(/<testcase name="([^"]+)" classname="([^"]+)"[^>]*?(\/>|>([\s\S]*?)<\/testcase>)/g)) {
        const bad = m[4] && /<(failure|error)[ >]/.exec(m[4]);
        const msg = bad ? (/message="([^"]*)"/.exec(m[4])?.[1] ?? '') : '';
        tests.push({ test: `${m[2].split('.').pop()}.${m[1]}`, status: bad ? bad[1] : 'pass', message: msg.replace(/&#10;|\s+/g, ' ').slice(0, 160) });
      }
    }
  }
  return { exit: r.status, compiled: !/COMPILATION ERROR/.test(r.stdout), tests };
}

const results = existsSync(resultsFile) ? JSON.parse(readFileSync(resultsFile, 'utf8')) : {};
for (const m of MUTANTS) {
  if (only && !only.split(',').includes(m.id)) continue;
  rmSync(work, { recursive: true, force: true });
  mkdirSync(work, { recursive: true });
  cpSync(join(source, 'src'), join(work, 'src'), { recursive: true });
  cpSync(join(source, 'pom.xml'), join(work, 'pom.xml'));
  const path = join(work, m.file);
  let text = readFileSync(path, 'utf8');
  for (const [from, to] of m.edits ?? [[m.from, m.to]]) {
    if (text.split(from).length !== 2) throw new Error(`${m.id}: expected exactly one match for: ${from}`);
    text = text.replace(from, () => to);
  }
  writeFileSync(path, text);
  const r = run();
  const failed = r.tests.filter((t) => t.status !== 'pass');
  const verdict = !r.compiled ? 'DID NOT COMPILE' : !r.tests.length ? 'NO TESTS RAN' : failed.length ? 'CAUGHT' : 'NOT CAUGHT';
  results[m.id] = { what: m.what, verdict, ran: r.tests.length, failed };
  writeFileSync(resultsFile, JSON.stringify(results, null, 2));
  console.log(`${m.id} ${verdict}: ${m.what} (${failed.length} of ${r.tests.length} tests failed)`);
  failed.forEach((t) => console.log(`    ${t.status} ${t.test}: ${t.message}`));
}
rmSync(join(work, '..'), { recursive: true, force: true });
