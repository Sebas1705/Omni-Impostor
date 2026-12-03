// Run with: node --test scripts/words/difficulty.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { difficultyReport } from './compile.mjs';
import { compileAll, loadMap, serialize } from './lib.mjs';

const script = join(dirname(fileURLToPath(import.meta.url)), 'proposals.mjs');
const jsonl = (rows) => rows.map((r) => JSON.stringify(r)).join('\n') + '\n';
const read = (file) => readFileSync(file, 'utf8').split('\n').filter(Boolean).map(JSON.parse);

const concept = (id, es, category, extra = {}) =>
  ({ id, labels: { es: { text: es } }, categories: [category], hints: { es: [{ t: 'Uno' }, { t: 'Dos' }, { t: 'Tres' }] }, ...extra });

function setup() {
  const dir = mkdtempSync(join(tmpdir(), 'difficulty-'));
  writeFileSync(join(dir, 'concepts.jsonl'), jsonl([
    concept('gato', 'Gato', 'animals'),
    concept('okapi', 'Okapi', 'animals'),
    concept('perro', 'Perro', 'animals'),
    concept('piano', 'Piano', 'music'),
    concept('selva', 'Selva', 'animals', { clueOnly: true }),
    concept('vaca', 'Vaca', 'animals', { difficulty: 1 }),
  ]));
  writeFileSync(join(dir, 'links.jsonl'), '');
  return dir;
}

const run = (dir, ...args) => spawnSync(process.execPath, [script, ...args, '--dir', dir], { encoding: 'utf8' });

function pass(dir, name, rows) {
  const folder = join(dir, name);
  mkdirSync(folder);
  writeFileSync(join(folder, 'difficulty-animals-001.jsonl'), jsonl(rows));
  return folder;
}

test('export writes one category per batch and only unrated secret words', () => {
  const dir = setup();
  const out = join(dir, 'out');
  assert.equal(run(dir, 'export', 'difficulty', out, '2').status, 0);
  assert.deepEqual(readdirSync(out).sort(), ['difficulty-animals-001.in.jsonl', 'difficulty-animals-002.in.jsonl', 'difficulty-music-001.in.jsonl']);
  const ids = readdirSync(out).sort().flatMap((f) => read(join(out, f)).map((r) => r.id));
  assert.deepEqual(ids, ['gato', 'okapi', 'perro', 'piano']);
});

test('check rejects bad levels, unknown, rated and clue-only concepts and repeats', () => {
  const dir = setup();
  const file = join(dir, 'difficulty-bad.jsonl');
  writeFileSync(file, jsonl([
    { id: 'gato', difficulty: 4 }, { id: 'nada', difficulty: 1 }, { id: 'vaca', difficulty: 2 },
    { id: 'selva', difficulty: 2 }, { id: 'perro', difficulty: 1 }, { id: 'perro', difficulty: 1 },
  ]));
  const r = run(dir, 'check', file);
  assert.equal(r.status, 1);
  for (const message of [/gato: difficulty must be/, /nada: unknown concept/, /vaca: already rated 1/, /selva: a clue-only/, /perro: rated twice/]) {
    assert.match(r.stderr, message);
  }
});

test('compare separates agreement from disputes, and only decided rows can be applied', () => {
  const dir = setup();
  const a = pass(dir, 'a', [{ id: 'gato', difficulty: 1 }, { id: 'okapi', difficulty: 3 }, { id: 'perro', difficulty: 1 }]);
  const b = pass(dir, 'b', [{ id: 'gato', difficulty: 1 }, { id: 'okapi', difficulty: 1 }]);
  const out = join(dir, 'result');
  const r = run(dir, 'compare', a, b, out);
  assert.equal(r.status, 0, r.stderr);
  assert.match(r.stdout, /agreed 1, disputed 1 \(50\.0 %\)/);
  assert.match(r.stdout, /disputed by two levels \(1 against 3\): 1/);
  assert.match(r.stdout, /1 in the first, 0 in the second/);
  const agreed = join(out, 'difficulty-agreed.jsonl');
  const disputed = join(out, 'difficulty-disputed.jsonl');
  assert.deepEqual(read(disputed).map((x) => [x.id, x.a, x.b]), [['okapi', 3, 1]]);
  assert.equal(run(dir, 'apply', disputed).status, 1);
  assert.ok(existsSync(disputed));

  writeFileSync(disputed, jsonl(read(disputed).map((x) => ({ ...x, difficulty: 3 }))));
  const applied = run(dir, 'apply', agreed, disputed);
  assert.equal(applied.status, 0, applied.stderr);
  const levels = Object.fromEntries(read(join(dir, 'concepts.jsonl')).map((c) => [c.id, c.difficulty]));
  assert.deepEqual(levels, { gato: 1, okapi: 3, perro: undefined, piano: undefined, selva: undefined, vaca: 1 });
  assert.ok(!existsSync(agreed));
});

test('sample takes evenly spread rows', () => {
  const dir = setup();
  const file = join(dir, 'difficulty-agreed.jsonl');
  writeFileSync(file, jsonl(['gato', 'okapi', 'perro', 'piano'].map((id) => ({ id, difficulty: 1 }))));
  const r = run(dir, 'sample', file, '2');
  assert.equal(r.status, 0, r.stderr);
  assert.match(r.stdout, /\| gato \|/);
  assert.match(r.stdout, /\| perro \|/);
  assert.doesNotMatch(r.stdout, /\| okapi \|/);
});

test('the compiled words carry the level and the report counts it', () => {
  const dir = setup();
  const { files } = compileAll(loadMap(dir));
  assert.match(serialize(files.animals_es), /"Vaca".*"difficulty":1/);
  assert.doesNotMatch(serialize(files.music_es), /difficulty/);
  const report = difficultyReport(files);
  assert.deepEqual(report.unrated, ['gato', 'okapi', 'perro', 'piano']);
  assert.deepEqual(report.lists.find((l) => l.name === 'animals_es').levels.map((x) => x.words), [1, 0, 0]);
  assert.deepEqual(report.emptyLevels, []);
  const rated = difficultyReport({ animals_es: files.animals_es.filter((e) => e.difficulty) });
  assert.deepEqual(rated.emptyLevels, ['animals_es: no word of level 2', 'animals_es: no word of level 3']);
});
