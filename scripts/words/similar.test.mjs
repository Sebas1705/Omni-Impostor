// Run with: node --test scripts/words/similar.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { similarReport } from './compile.mjs';
import { run as edit } from './edit.mjs';
import { compileAll, loadMap, serialize, similarProblems, similarRules } from './lib.mjs';
import { mapRatings } from './ratings.mjs';

const script = join(dirname(fileURLToPath(import.meta.url)), 'proposals.mjs');
const jsonl = (rows) => rows.map((r) => JSON.stringify(r)).join('\n') + (rows.length ? '\n' : '');
const read = (file) => readFileSync(file, 'utf8').split('\n').filter(Boolean).map(JSON.parse);

const hints = () => ({ es: [{ t: 'Uno' }, { t: 'Dos' }, { t: 'Tres' }], en: [{ t: 'One' }, { t: 'Two' }, { t: 'Three' }] });
const concept = (id, es, extra = {}) =>
  ({ id, labels: { es: { text: es }, en: { text: `${es} en` } }, categories: ['animals'], hints: hints(), ...extra });

const concepts = () => [
  concept('cat', 'Gato', { hints: { ...hints(), es: [{ t: 'Minino', type: 'synonym' }, { t: 'Dos' }, { t: 'Tres' }] } }),
  concept('cheetah', 'Guepardo'),
  concept('dog', 'Perro'),
  concept('hound', 'Sabueso'),
  concept('kitty', 'Minino'),
  concept('leopard', 'Leopardo'),
  concept('lion', 'León'),
  concept('piano', 'Piano', { categories: ['music'] }),
  concept('tiger', 'Tigre'),
  concept('topic', 'Fauna', { clueOnly: true }),
];

function setup(links = [], list = concepts()) {
  const dir = mkdtempSync(join(tmpdir(), 'similar-'));
  writeFileSync(join(dir, 'concepts.jsonl'), jsonl(list));
  writeFileSync(join(dir, 'links.jsonl'), jsonl(links));
  return dir;
}

const similar = (from, to, extra = {}) => ({ from, to, type: 'similar', w: 5, ...extra });
const clue = (from, to, type = 'association') => ({ from, to, type, w: 3 });
const runScript = (dir, ...args) => spawnSync(process.execPath, [script, ...args, '--dir', dir], { encoding: 'utf8' });
const words = (dir) => Object.fromEntries(compileAll(loadMap(dir)).files.animals_es.map((e) => [e.conceptId, e]));

function pass(dir, name, rows) {
  const folder = join(dir, name);
  mkdirSync(folder);
  writeFileSync(join(folder, 'similar-animals-001.jsonl'), jsonl(rows));
  return folder;
}

test('similar words are symmetric, own choices first, at most three', () => {
  const dir = setup([
    similar('lion', 'tiger', { w: 3 }), similar('lion', 'leopard'), similar('cheetah', 'lion'),
    similar('dog', 'lion', { w: 4 }), similar('lion', 'hound', { status: 'proposed' }), similar('lion', 'topic'),
  ]);
  const w = words(dir);
  assert.deepEqual(w.lion.similar, ['Leopardo', 'Tigre', 'Guepardo']);
  assert.deepEqual(w.tiger.similar, ['León']);
  assert.deepEqual(w.dog.similar, ['León']);
  assert.equal(w.hound.similar, undefined);
  assert.match(serialize([w.tiger]), /"similar":\["León"\]/);
  assert.doesNotMatch(serialize([w.hound]), /similar/);
});

test('similar links are never clues and never make a hub', () => {
  const links = [clue('tiger', 'lion')];
  const others = ['cat', 'cheetah', 'dog', 'hound', 'kitty', 'leopard', 'piano', 'tiger', 'topic'];
  const piled = setup([...links, ...others.map((id) => similar(id, 'lion'))]);
  const strip = (files) => Object.fromEntries(Object.entries(files).map(([k, v]) => [k, v.map(({ similar: _, ...e }) => e)]));
  assert.deepEqual(strip(compileAll(loadMap(piled)).files), strip(compileAll(loadMap(setup(links))).files));
  assert.ok(!words(piled).lion.clues.includes('Tigre'));
  const rating = { word: 'Gato', category: 'animals', clue: 'León', positive: 1 };
  assert.equal(mapRatings([rating], loadMap(setup([similar('cat', 'lion')]))).rows.length, 0, 'a similar word is not a rated clue');
});

test('the rules reject what cannot be similar words', () => {
  const rules = similarRules(loadMap(setup([clue('dog', 'hound', 'synonym')])));
  assert.equal(rules('lion', 'tiger'), null);
  assert.match(rules('lion', 'lion'), /itself/);
  assert.match(rules('lion', 'nobody'), /unknown concept "nobody"/);
  assert.match(rules('lion', 'topic'), /clue-only/);
  assert.match(rules('lion', 'piano'), /share a category/);
  assert.match(rules('lion', 'tiger', ['fr']), /label in the language/);
  assert.match(rules('hound', 'dog'), /synonyms/);
  assert.match(rules('kitty', 'cat'), /synonyms/);
});

test('export lists the real ids next to every batch and leaves out what cannot be chosen', () => {
  const dir = setup([similar('lion', 'tiger')]);
  const out = join(dir, 'out');
  const r = runScript(dir, 'export', 'similar', out, '4');
  assert.equal(r.status, 0, r.stderr);
  assert.deepEqual(readdirSync(out).filter((f) => f.includes('001')), ['similar-animals-001.candidates.jsonl', 'similar-animals-001.in.jsonl']);
  const items = readdirSync(out).filter((f) => f.endsWith('.in.jsonl')).sort().flatMap((f) => read(join(out, f)));
  // lion already chose; piano is alone in its category; the topic is never a secret word
  assert.deepEqual(items.map((x) => x.id), ['cat', 'cheetah', 'dog', 'hound', 'kitty', 'leopard', 'tiger']);
  assert.deepEqual(items.find((x) => x.id === 'cat').exclude, ['kitty']);
  const candidates = read(join(out, 'similar-animals-001.candidates.jsonl')).map((x) => x.id);
  assert.deepEqual(candidates, ['cat', 'cheetah', 'dog', 'hound', 'kitty', 'leopard', 'lion', 'tiger']);
});

test('check rejects invented ids and broken rules', () => {
  const dir = setup([similar('lion', 'tiger')]);
  const file = join(dir, 'similar-bad.jsonl');
  writeFileSync(file, jsonl([
    { id: 'lion', similar: ['tiger', 'panther'] }, { id: 'cat', similar: ['kitty', 'cat', 'piano'] },
    { id: 'dog', similar: ['lion', 'tiger', 'leopard', 'cheetah'] }, { id: 'hound', similar: 'dog' },
    { id: 'tiger', similar: ['lion', 'lion'] }, { id: 'tiger', similar: [] },
  ]));
  const r = runScript(dir, 'check', file);
  assert.equal(r.status, 1);
  for (const message of [
    /lion -> panther: unknown concept "panther"/, /lion -> tiger: already linked/, /cat -> kitty: synonyms/,
    /cat -> cat: a concept is not similar/, /cat -> piano: similar words must share/, /dog: at most 3 similar words/,
    /hound: "similar" must be a list/, /tiger: repeated similar word/, /tiger: listed twice/,
  ]) assert.match(r.stderr, message);
});

test('two passes are compared pair by pair and only decided rows can be applied', () => {
  const dir = setup([clue('lion', 'tiger', 'contrast')]);
  const a = pass(dir, 'a', [
    { id: 'cheetah', similar: [] }, { id: 'dog', similar: ['hound'] }, { id: 'leopard', similar: ['cheetah'] },
    { id: 'lion', similar: ['tiger', 'leopard'], why: 'big cats' }, { id: 'tiger', similar: [] },
  ]);
  const b = pass(dir, 'b', [
    { id: 'cheetah', similar: ['lion'] }, { id: 'leopard', similar: [] }, { id: 'lion', similar: ['leopard'] },
    { id: 'tiger', similar: ['lion'] },
  ]);
  const out = join(dir, 'result');
  const r = runScript(dir, 'compare', a, b, out);
  assert.equal(r.status, 0, r.stderr);
  // lion~tiger is agreed although each pass listed it under the other word
  assert.match(r.stdout, /pairs agreed 2, disputed 2 \(50\.0 %\)/);
  assert.match(r.stdout, /1 in the first, 0 in the second/);
  const agreed = join(out, 'similar-agreed.jsonl');
  const disputed = join(out, 'similar-disputed.jsonl');
  assert.deepEqual(read(agreed).map((x) => [x.id, x.similar]), [['lion', ['leopard', 'tiger']], ['tiger', ['lion']]]);
  assert.deepEqual(
    read(disputed).map((x) => [x.id, x.candidates.map((c) => [c.to, c.pass])]),
    [['cheetah', [['lion', 'b']]], ['leopard', [['cheetah', 'a']]]],
  );
  assert.match(runScript(dir, 'review', disputed).stdout, /León \(lion\) by pass b/);

  const undecided = runScript(dir, 'apply', agreed, disputed);
  assert.equal(undecided.status, 1);
  assert.match(undecided.stderr, /no decision yet/);
  assert.ok(existsSync(agreed) && existsSync(disputed));

  writeFileSync(disputed, jsonl(read(disputed).map((x) => ({ ...x, similar: x.id === 'leopard' ? ['cheetah'] : [] }))));
  const applied = runScript(dir, 'apply', agreed, disputed);
  assert.equal(applied.status, 0, applied.stderr);
  assert.match(applied.stdout, /4 similar links/);
  assert.deepEqual(read(join(dir, 'links.jsonl')).map((l) => [l.from, l.to, l.type, l.w]), [
    ['leopard', 'cheetah', 'similar', 5], ['lion', 'leopard', 'similar', 5],
    ['lion', 'tiger', 'contrast', 3], ['lion', 'tiger', 'similar', 4], ['tiger', 'lion', 'similar', 5],
  ]);
  assert.deepEqual(words(dir).lion.similar, ['Leopardo', 'Tigre']);
  assert.ok(!existsSync(agreed) && !existsSync(disputed));
});

test('a pass with an invented id cannot be compared', () => {
  const dir = setup();
  const a = pass(dir, 'a', [{ id: 'lion', similar: ['panther'] }]);
  const b = pass(dir, 'b', [{ id: 'lion', similar: [] }]);
  const r = runScript(dir, 'compare', a, b, join(dir, 'result'));
  assert.notEqual(r.status, 0);
  assert.match(r.stderr, /unknown concept "panther"/);
  assert.ok(!existsSync(join(dir, 'result')));
});

test('applying a synonym clue type drops the similar link it contradicts', () => {
  const dir = setup([clue('dog', 'hound'), similar('dog', 'hound')]);
  const file = join(dir, 'types-001.jsonl');
  writeFileSync(file, jsonl([{ id: 'dog', lang: 'es', clues: { Sabueso: 'synonym' } }]));
  const r = runScript(dir, 'apply', file);
  assert.equal(r.status, 0, r.stderr);
  assert.match(r.stdout, /similar links dropped: 1/);
  assert.deepEqual(read(join(dir, 'links.jsonl')).map((l) => l.type), ['synonym']);
});

test('edit links and unlinks similar words without touching the clue links', () => {
  const dir = setup([clue('lion', 'tiger', 'contrast')]);
  const links = () => read(join(dir, 'links.jsonl')).map((l) => [l.from, l.to, l.type, l.w]);
  edit(['link', 'lion', 'tiger', 'similar'], dir);
  edit(['link', 'lion', 'leopard', 'similar'], dir);
  edit(['link', 'tiger', 'lion', 'similar'], dir);
  assert.deepEqual(links(), [
    ['lion', 'leopard', 'similar', 4], ['lion', 'tiger', 'contrast', 3], ['lion', 'tiger', 'similar', 5], ['tiger', 'lion', 'similar', 5],
  ]);
  assert.throws(() => edit(['link', 'lion', 'tiger', 'similar'], dir), /already exists/);
  assert.throws(() => edit(['link', 'lion', 'piano', 'similar'], dir), /share a category/);
  edit(['link', 'lion', 'dog', 'similar'], dir);
  assert.throws(() => edit(['link', 'lion', 'cheetah', 'similar'], dir), /already has 3 similar words/);
  edit(['type', 'lion', 'es', 'Tigre', 'broader'], dir);
  assert.deepEqual(links().filter((l) => l[1] === 'tiger').map((l) => l[2]), ['broader', 'similar']);
  edit(['unlink', 'lion', 'tiger'], dir);
  assert.throws(() => edit(['unlink', 'lion', 'tiger'], dir), /they are similar words/);
  edit(['unlink', 'lion', 'tiger', 'similar'], dir);
  assert.ok(links().every((l) => l[0] !== 'tiger' && l[1] !== 'tiger'));
  assert.deepEqual(JSON.parse(edit(['show', 'leopard'], dir)).similar, ['lion']);
});

test('edit refuses what would break similar words', () => {
  const dir = setup([similar('lion', 'tiger'), similar('dog', 'hound')]);
  const content = () => readFileSync(join(dir, 'concepts.jsonl'), 'utf8') + readFileSync(join(dir, 'links.jsonl'), 'utf8');
  const before = content();
  for (const command of [
    ['categories', 'lion', 'music'], ['clue-only', 'tiger', 'true'], ['add-hint', 'lion', 'es', 'Tigre', 'synonym'],
    ['link', 'hound', 'dog', 'synonym'],
  ]) assert.throws(() => edit(command, dir), /would break similar words/, command.join(' '));
  assert.equal(content(), before);
  edit(['categories', 'lion', 'animals,music'], dir);
});

test('rename, delete and merge keep similar links consistent', () => {
  const dir = setup([
    similar('lion', 'tiger', { w: 3 }), similar('leopard', 'tiger'), similar('leopard', 'lion'),
    similar('cheetah', 'dog'), clue('lion', 'dog', 'synonym'),
  ]);
  const links = () => read(join(dir, 'links.jsonl')).filter((l) => l.type === 'similar').map((l) => [l.from, l.to, l.w]);
  edit(['rename', 'tiger', 'tiger~cat'], dir);
  assert.deepEqual(links(), [['cheetah', 'dog', 5], ['leopard', 'lion', 5], ['leopard', 'tiger~cat', 5], ['lion', 'tiger~cat', 3]]);
  // leopard into lion: their own link becomes a self link, the two links to the tiger become one with the better weight
  edit(['merge', 'lion', 'leopard'], dir);
  assert.deepEqual(links(), [['cheetah', 'dog', 5], ['lion', 'tiger~cat', 5]]);
  edit(['delete', 'tiger~cat'], dir);
  assert.deepEqual(links(), [['cheetah', 'dog', 5]]);
  // the lion and the dog are synonyms: once the cheetah is folded into the lion, cheetah ~ dog cannot stay
  assert.match(edit(['merge', 'lion', 'cheetah'], dir), /dropped 1 similar link\(s\): lion ~ dog \(synonyms/);
  assert.deepEqual(links(), []);
  assert.deepEqual(similarProblems(loadMap(dir)), []);
});

test('merging an English-only concept moves its similar links', () => {
  const lioness = { id: 'lioness', labels: { en: { text: 'Lioness' } }, categories: ['animals'] };
  const dir = setup([clue('lioness', 'tiger'), similar('lioness', 'tiger')], [...concepts(), lioness]);
  const r = runScript(dir, 'merge', 'lioness', 'lion');
  assert.equal(r.status, 0, r.stderr);
  assert.deepEqual(read(join(dir, 'links.jsonl')).map((l) => [l.from, l.to, l.type]), [['lion', 'tiger', 'association'], ['lion', 'tiger', 'similar']]);
});

test('the report counts the concepts with a similar word per language', () => {
  const dir = setup([similar('lion', 'tiger', { langs: ['es'] })]);
  const [es, en] = similarReport(compileAll(loadMap(dir)).files);
  assert.deepEqual([es.lang, es.concepts, es.covered, es.percent.toFixed(1)], ['es', 9, 2, '22.2']);
  assert.deepEqual([en.covered, en.percent], [0, 0]);
});
