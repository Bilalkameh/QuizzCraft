// QC-38: plant one defect at a time in a temporary copy of the backend and record which tests notice.
// The repository itself is never changed. Usage, from the repository root with PostgreSQL running:
//   QUIZZCRAFT_TEST_DB_URL=jdbc:postgresql://127.0.0.1:55432/quizzcraft node docs/qc-38/plant-defects.mjs backend <results.json> [ids, e.g. S1,P1]
import { spawnSync } from 'node:child_process';
import { cpSync, existsSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const [, , source, resultsFile, only] = process.argv;
if (!process.env.QUIZZCRAFT_TEST_DB_URL) throw new Error('Set QUIZZCRAFT_TEST_DB_URL, or the integration tests are skipped');
const work = join(mkdtempSync(join(tmpdir(), 'qc38-')), 'backend');
const main = (p) => `src/main/java/com/quizzcraft/${p}`;

const MUTANTS = [
  { id: 'S1', what: 'Blank answer earns a point (points only; not marked correct)', file: main('play/PlayService.java'),
    from: 'int points = correct ? 1 : 0;', to: 'int points = correct || chosen == null ? 1 : 0;' },
  { id: 'S2', what: 'Blank answer is marked correct and earns a point', file: main('play/PlayService.java'),
    from: 'boolean correct = key.equals(chosen);', to: 'boolean correct = chosen == null || key.equals(chosen);' },
  { id: 'P1', what: 'Play response leaks the key under a new field name ("answer")', file: main('play/PlayService.java'),
    edits: [['new PlayChoice(c.choiceId(), c.text())', 'new PlayChoice(c.choiceId(), c.text(), c.correct())'],
      ['record PlayChoice(long choiceId, String text) {}', 'record PlayChoice(long choiceId, String text, boolean answer) {}']] },
  { id: 'C1', what: 'Format filter no longer matches MIXED quizzes', file: main('catalog/CatalogRepository.java'),
    from: "format IN (:format, 'MIXED')", to: 'format = :format' },
  { id: 'C2', what: 'Difficulty filter is ignored', file: main('catalog/CatalogRepository.java'),
    from: '(:difficulty IS NULL OR difficulty = :difficulty)', to: '(:difficulty IS NULL OR difficulty IS NOT NULL)' },
  { id: 'C3', what: 'Removed quizzes stay in the catalog', file: main('catalog/CatalogRepository.java'),
    from: "WHERE q.status = 'ACTIVE'", to: "WHERE q.status IN ('ACTIVE', 'REMOVED')" },
  { id: "C4", what: "Difficulty is combined with OR instead of AND", file: main("catalog/CatalogRepository.java"),
    from: "AND (:difficulty IS NULL", to: "OR (:difficulty IS NULL" },
  { id: "C5", what: "The private draft leaks into the catalog", file: main("catalog/CatalogRepository.java"),
    edits: [["r.id = q.latest_published_revision_id", "r.quiz_id = q.id"], [" AND r.state = 'PUBLISHED'", ""]] },
  { id: 'A1', what: 'Login always issues a USER token, so a real admin loses admin access', file: main('auth/AccountService.java'),
    from: '.claim("role", user.role())', to: '.claim("role", "USER")' },
  { id: 'M1', what: 'Publishing accepts a question with two correct choices', file: main('maker/MakerService.java'),
    from: 'choices.stream().filter(Choice::isCorrect).count() != 1', to: 'choices.stream().filter(Choice::isCorrect).count() < 1' },
  { id: 'H1', what: 'Reopened result reports every blank as worth a point', file: main('attempt/AttemptHistory.java'),
    from: 'correct, correct ? 1 : 0);', to: 'correct, correct || row.getObject("choice_id") == null ? 1 : 0);' },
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
