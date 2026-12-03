#!/usr/bin/env node
/**
 * Reports on the concept map (data/files/concepts) as the app will compile it, and keeps the shared test fixture honest.
 *
 *   node scripts/words/compile.mjs            # report what would not play well and refresh docs/word-map/index.html
 *   node scripts/words/compile.mjs --golden   # rewrite the expected lists of the fixture (after changing lib.mjs rules)
 *   node scripts/words/compile.mjs --check    # exit 1 when the fixture's expected lists are out of date
 *   node scripts/words/compile.mjs --require-difficulty  # the report, and exit 1 while a playable concept is unrated
 *
 * The app does NOT read compiled lists: it bundles concepts.jsonl / links.jsonl and compiles them on the device with
 * ConceptCompiler.kt, a port of compileAll in lib.mjs. The fixture in scripts/words/fixtures/graph (with its expected
 * lists) is what both implementations are tested against. Rules: docs/studies/word-collection/concept-map-spec.md, section 6.
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { spawnSync } from 'node:child_process';
import { DIFFICULTIES, LANGS, cmp, compileAll, loadMap, root, serialize } from './lib.mjs';

export const fixtureDir = join(root, 'scripts/words/fixtures/graph');

/** The words of one language as the Kotlin compiler returns them: one list, sorted by word then concept id. */
export function flatLists(files, lang) {
  return Object.entries(files)
    .filter(([name]) => name.endsWith(`_${lang}`))
    .flatMap(([, entries]) => entries)
    .sort((a, b) => cmp(a.word, b.word) || cmp(a.conceptId, b.conceptId));
}

/**
 * Difficulty coverage of the compiled words: for every `category_lang` list, how many words each level has and their
 * average number of clues. `unrated` counts distinct concepts; `emptyLevels` lists fully rated lists lacking a level.
 */
export function difficultyReport(files) {
  const lists = [];
  const unrated = new Set();
  for (const name of Object.keys(files).sort(cmp)) {
    const entries = files[name];
    for (const e of entries) if (!e.difficulty) unrated.add(e.conceptId);
    const levels = DIFFICULTIES.map((level) => {
      const words = entries.filter((e) => e.difficulty === level);
      return { level, words: words.length, clues: words.length ? words.reduce((n, e) => n + e.clues.length, 0) / words.length : 0 };
    });
    lists.push({ name, total: entries.length, rated: entries.filter((e) => e.difficulty).length, levels });
  }
  const emptyLevels = lists.filter((l) => l.rated === l.total)
    .flatMap((l) => l.levels.filter((x) => !x.words).map((x) => `${l.name}: no word of level ${x.level}`));
  return { lists, unrated: [...unrated].sort(cmp), emptyLevels };
}

function printDifficulty({ lists, unrated, emptyLevels }) {
  if (!lists.some((l) => l.rated)) { console.log(`difficulty: no concept rated yet (${unrated.length} pending)`); return; }
  console.log('difficulty, words per level (average clues):');
  for (const l of lists) {
    const cells = l.levels.map((x) => `${x.level}: ${x.words} (${x.clues.toFixed(1)})`).join('  ');
    console.log(`  ${l.name}  ${cells}${l.rated < l.total ? `  unrated: ${l.total - l.rated}` : ''}`);
  }
  console.log(`difficulty: ${unrated.length} concept(s) unrated`);
  if (emptyLevels.length) console.log(` - ${emptyLevels.join('\n - ')}`);
}

/** Per language, how many of the playable concepts have at least one similar word (the eligible ones of that mode). */
export function similarReport(files) {
  return LANGS.map((lang) => {
    const words = flatLists(files, lang);
    const concepts = new Set(words.map((e) => e.conceptId)).size;
    const covered = new Set(words.filter((e) => e.similar?.length).map((e) => e.conceptId)).size;
    return { lang, concepts, covered, percent: concepts ? (100 * covered) / concepts : 0 };
  });
}

function printSimilar(report) {
  const cells = report.map((r) => `${r.lang} ${r.covered} of ${r.concepts} concepts (${r.percent.toFixed(1)} %)`);
  console.log(`with at least one similar word: ${cells.join(', ')}`);
}

export function expectedFixture() {
  const { files } = compileAll(loadMap(fixtureDir));
  return Object.fromEntries(LANGS.map((lang) => [lang, serialize(flatLists(files, lang))]));
}

if (process.argv[1] && import.meta.url.endsWith(process.argv[1].replace(/[\\]/g, '/').split('/').pop())) {
  const check = process.argv.includes('--check');
  const golden = process.argv.includes('--golden');
  if (check || golden) {
    const expected = expectedFixture();
    const stale = [];
    for (const lang of LANGS) {
      const file = join(fixtureDir, `expected_${lang}.json`);
      if (golden) { writeFileSync(file, expected[lang]); continue; }
      let current = '';
      try { current = readFileSync(file, 'utf8'); } catch { /* missing */ }
      if (current.replace(/\r\n/g, '\n') !== expected[lang].replace(/\r\n/g, '\n')) stale.push(`expected_${lang}.json`);
    }
    if (check && stale.length) {
      console.error(`fixture is out of date (${stale.join(', ')}). Run: node scripts/words/compile.mjs --golden`);
      process.exit(1);
    }
    console.log(golden ? 'fixture lists written' : 'fixture lists are up to date');
  } else {
    const { files, underfilled, weakAtNormal } = compileAll(loadMap());
    const total = LANGS.map((lang) => `${lang} ${flatLists(files, lang).length}`).join(', ');
    console.log(`the app will compile: ${total} entries`);
    if (underfilled.length) console.log(`not playable (fewer than 3 clues): ${underfilled.length}\n - ${underfilled.slice(0, 15).join('\n - ')}`);
    console.log(`fewer than 3 clues at help level normal (the app falls back to all clues): ${weakAtNormal.length}`);
    const difficulty = difficultyReport(files);
    printDifficulty(difficulty);
    printSimilar(similarReport(files));
    const v = spawnSync(process.execPath, [join(root, 'scripts/words/export-viewer.mjs')], { stdio: 'inherit' }); // keep docs/word-map in step
    if (v.status !== 0) process.exit(v.status ?? 1);
    if (process.argv.includes('--require-difficulty') && difficulty.unrated.length) {
      console.error(`unrated: ${difficulty.unrated.slice(0, 15).join(', ')}${difficulty.unrated.length > 15 ? ', ...' : ''}`);
      process.exit(1);
    }
  }
}
