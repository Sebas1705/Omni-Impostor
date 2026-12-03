#!/usr/bin/env node
/**
 * Proposal pipeline of the concept map (docs/studies/word-collection/concept-map-spec.md, section 8).
 * Proposals are written by an AI (or by hand) into data/files/concepts/proposals/*.jsonl. They are NOT part of the
 * concept map until the owner reviews them and runs `apply`; so `concepts.jsonl` and `links.jsonl` only ever hold
 * approved data. Reviewing a batch = reading `review`, editing the file (delete a line to reject it, change a value to
 * correct it), then `apply`.
 *
 *   node scripts/words/proposals.mjs export labels <outDir> [size]   # batches of concepts that still need a Spanish label
 *   node scripts/words/proposals.mjs export types <outDir> [size]    # batches of concepts whose clue types are unreviewed
 *   node scripts/words/proposals.mjs export difficulty <outDir> [size] # batches, one category each, of unrated concepts
 *   node scripts/words/proposals.mjs export similar <outDir> [size]    # batches, one category each, with the ids to choose from
 *   node scripts/words/proposals.mjs compare <passA> <passB> <outDir>  # two difficulty or similar passes (files or folders): agreed / disputed
 *   node scripts/words/proposals.mjs sample <file> [n]               # evenly spread rows of a batch, for the spot check
 *   node scripts/words/proposals.mjs check <file...>                 # validate proposal files (exit 1 on any problem)
 *   node scripts/words/proposals.mjs review <file>                   # readable table of a batch
 *   node scripts/words/proposals.mjs apply <file...>                 # merge into the concept map, delete the file
 *
 * Record shapes (one JSON per line):
 *   labels-es-NNN.jsonl  {"id","es":{"text","hints":[...]}}      Spanish label and translated clues of an English-only concept
 *   types-NNN.jsonl      {"id","lang","clues":{"<clue text>":"synonym|broader|part|context|contrast"}}
 *                        only the clues that are NOT plain associations; everything else stays `association`
 *   difficulty-NNN.jsonl {"id","difficulty":1|2|3,"why"}              how widely the word is known (spec section 19)
 *   similar-NNN.jsonl    {"id","similar":["<id>",...],"why"}          at most 3 similar words, best first, [] for none
 *                        (spec section 20). Ids come from the batch's .candidates.jsonl file.
 *
 * `--dir <folder>` works on a copy of data/files/concepts instead of the real one.
 */
import { mkdirSync, readdirSync, statSync, unlinkSync, writeFileSync } from 'node:fs';
import { basename, join } from 'node:path';
import {
  DIFFICULTIES, LANGS, MAX_SIMILAR, REVEAL, SIMILAR, cmp, cmpLinks, compileConcept, conceptsDir, indexMap, inDegrees,
  isSimilar, labelOf, loadMap, norm, readJsonl, similarProblems, similarRules, tokens,
} from './lib.mjs';

const args = process.argv.slice(2);
const dirFlag = args.indexOf('--dir');
const dir = dirFlag >= 0 ? args.splice(dirFlag, 2)[1] : conceptsDir;
const [cmd, ...rest] = args;
const TYPES = new Set(Object.keys(REVEAL));
const TYPED = new Set(['synonym', 'broader', 'part', 'context', 'contrast']);
const jsonl = (rows) => rows.map((r) => JSON.stringify(r)).join('\n') + '\n';
/** The first ten of a list, one per line, to append to a message. */
const list = (items) => items.slice(0, 10).map((x) => `\n - ${x}`).join('');

function clueCandidates(map, indexed, inDeg, concept, lang) {
  const r = compileConcept(concept, lang, 'high', indexed, inDeg);
  return r ? r.clues : [];
}

function exportBatches(kind, outDir, size) {
  const map = loadMap(dir);
  const indexed = indexMap(map);
  const inDeg = inDegrees(map.links);
  mkdirSync(outDir, { recursive: true });
  let items;
  if (kind === 'labels') {
    items = map.concepts
      .filter((c) => !c.labels.es && c.labels.en)
      .map((c) => ({
        id: c.id,
        en: c.labels.en.text,
        categories: c.categories,
        clues: clueCandidates(map, indexed, inDeg, c, 'en'),
      }));
  } else if (kind === 'types') {
    items = map.concepts.flatMap((c) =>
      LANGS.filter((l) => labelOf(c, l)).map((lang) => ({
        id: c.id,
        lang,
        word: labelOf(c, lang).text,
        categories: c.categories,
        clues: clueCandidates(map, indexed, inDeg, c, lang),
      })).filter((x) => x.clues.length)
    );
  } else if (kind === 'difficulty') {
    return exportDifficulty(map, outDir, size);
  } else if (kind === 'similar') {
    return exportSimilar(map, outDir, size);
  } else throw new Error(`unknown kind ${kind}`);
  const batches = [];
  for (let i = 0; i < items.length; i += size) batches.push(items.slice(i, i + size));
  batches.forEach((b, i) => writeFileSync(join(outDir, `${kind}-${String(i + 1).padStart(3, '0')}.in.jsonl`), jsonl(b)));
  console.log(`${items.length} items in ${batches.length} batches written to ${outDir}`);
}

/** One category per batch, so that whoever rates a word can compare it with its neighbours. */
function exportDifficulty(map, outDir, size) {
  const unrated = map.concepts.filter((c) => !c.clueOnly && (c.status ?? 'approved') === 'approved' && c.difficulty === undefined);
  const byCategory = new Map();
  for (const c of unrated) {
    const category = c.categories[0]; // the primary one: every concept is rated exactly once
    if (!byCategory.has(category)) byCategory.set(category, []);
    byCategory.get(category).push({ id: c.id, es: labelOf(c, 'es')?.text, en: labelOf(c, 'en')?.text, categories: c.categories });
  }
  let batches = 0;
  for (const category of [...byCategory.keys()].sort(cmp)) {
    const items = byCategory.get(category);
    for (let i = 0, n = 1; i < items.length; i += size, n++, batches++) {
      writeFileSync(join(outDir, `difficulty-${category}-${String(n).padStart(3, '0')}.in.jsonl`), jsonl(items.slice(i, i + size)));
    }
  }
  console.log(`${unrated.length} items in ${batches} batches written to ${outDir}`);
}

/** A concept that can be a secret word, and so can have or be a similar word. */
const playable = (c) => !c.clueOnly && (c.status ?? 'approved') === 'approved';

/**
 * One category per batch. Next to every batch, `.candidates.jsonl` lists the concepts of the categories of its words with
 * their real ids: a similar word is chosen from that list, never written. `exclude` names the candidates of a word that
 * break a rule (synonyms, no shared language). Concepts that already chose similar words are left out.
 */
function exportSimilar(map, outDir, size) {
  const rules = similarRules(map);
  const chosen = new Set(map.links.filter(isSimilar).map((l) => l.from));
  const members = new Map();
  for (const c of map.concepts.filter(playable)) for (const category of c.categories) {
    if (!members.has(category)) members.set(category, []);
    members.get(category).push(c);
  }
  const shown = (c) => ({ id: c.id, es: labelOf(c, 'es')?.text, en: labelOf(c, 'en')?.text });
  const byCategory = new Map();
  for (const c of map.concepts.filter((x) => playable(x) && !chosen.has(x.id))) {
    const others = [...new Set(c.categories.flatMap((x) => members.get(x)))].filter((o) => o !== c);
    const exclude = others.filter((o) => rules(c.id, o.id)).map((o) => o.id).sort(cmp);
    if (exclude.length === others.length) continue; // nothing to choose from
    const category = c.categories[0];
    if (!byCategory.has(category)) byCategory.set(category, []);
    byCategory.get(category).push({ ...shown(c), categories: c.categories, ...(exclude.length ? { exclude } : {}) });
  }
  let batches = 0, total = 0;
  for (const category of [...byCategory.keys()].sort(cmp)) {
    const items = byCategory.get(category);
    total += items.length;
    for (let i = 0, n = 1; i < items.length; i += size, n++, batches++) {
      const batch = items.slice(i, i + size);
      const candidates = [...new Set(batch.flatMap((x) => x.categories).flatMap((x) => members.get(x)))]
        .sort((a, b) => cmp(a.id, b.id)).map((c) => ({ ...shown(c), categories: c.categories }));
      const name = `similar-${category}-${String(n).padStart(3, '0')}`;
      writeFileSync(join(outDir, `${name}.in.jsonl`), jsonl(batch));
      writeFileSync(join(outDir, `${name}.candidates.jsonl`), jsonl(candidates));
    }
  }
  console.log(`${total} items in ${batches} batches written to ${outDir}`);
}

/** The proposal files of one pass: a file, or every <kind>-*.jsonl of a folder (exported files excluded). */
function passFiles(path, kind) {
  if (!statSync(path).isDirectory()) return [path];
  return readdirSync(path)
    .filter((f) => f.startsWith(`${kind}-`) && f.endsWith('.jsonl') && !f.endsWith('.in.jsonl') && !f.endsWith('.candidates.jsonl'))
    .sort(cmp).map((f) => join(path, f));
}

/** What two passes are about, from their file names. */
function passKind(paths) {
  const kinds = ['difficulty', SIMILAR].filter((kind) => paths.some((p) => passFiles(p, kind).some((f) => basename(f).startsWith(`${kind}-`))));
  if (kinds.length !== 1) throw new Error('the two passes must hold difficulty-*.jsonl or similar-*.jsonl files (one kind only)');
  return kinds[0];
}

function readSimilarPass(path) {
  const files = passFiles(path, SIMILAR);
  if (!check(files, { quiet: true })) throw new Error(`fix the proposals of ${path} first`);
  const rows = new Map();
  for (const file of files) for (const r of readProposals(file)) {
    if (rows.has(r.id)) throw new Error(`${basename(file)} ${r.id}: answered twice in the same pass`);
    rows.set(r.id, r);
  }
  return rows;
}

const pairOf = (a, b) => (cmp(a, b) < 0 ? `${a} ${b}` : `${b} ${a}`);

/**
 * Compares two independent similar-word passes pair by pair: similarity is symmetric, so a pair found by both passes
 * counts as agreed even when each one listed it under the other word. Only words answered by both passes are compared.
 * Agreed pairs go to similar-agreed.jsonl (at most 3 per word, best average position first). Every other pair goes once to
 * similar-disputed.jsonl, without a `similar` list, so it cannot be applied until the owner writes one.
 */
function compareSimilar(passA, passB, outDir) {
  const map = loadMap(dir);
  const a = readSimilarPass(passA), b = readSimilarPass(passB);
  const ids = [...a.keys()].filter((id) => b.has(id)).sort(cmp);
  const pairs = (pass) => new Set(ids.flatMap((id) => pass.get(id).similar.map((to) => pairOf(id, to))));
  const inA = pairs(a), inB = pairs(b);
  const agreedPairs = new Set([...inA].filter((p) => inB.has(p)));
  const position = (pass, id, to) => { const i = pass.get(id).similar.indexOf(to); return i < 0 ? MAX_SIMILAR : i; };
  const own = (id) => map.links.filter((l) => isSimilar(l) && l.from === id).length;
  const word = (id) => labelOf(map.byId.get(id), 'es')?.text ?? labelOf(map.byId.get(id), 'en')?.text;

  const agreed = new Map(); // id -> ids it keeps
  const listed = new Set();
  const proposals = new Map(); // disputed pair -> where each side listed it
  for (const id of ids) {
    const targets = [...new Set([...a.get(id).similar, ...b.get(id).similar])]
      .map((to) => ({ to, pa: position(a, id, to), pb: position(b, id, to) }))
      .sort((x, y) => x.pa + x.pb - (y.pa + y.pb) || x.pa - y.pa || cmp(x.to, y.to));
    const keep = targets.filter((t) => agreedPairs.has(pairOf(id, t.to))).slice(0, Math.max(0, MAX_SIMILAR - own(id))).map((t) => t.to);
    if (keep.length) agreed.set(id, keep);
    keep.forEach((to) => listed.add(pairOf(id, to)));
    for (const t of targets.filter((x) => !agreedPairs.has(pairOf(id, x.to)))) {
      const pass = t.pa < MAX_SIMILAR ? 'a' : 'b';
      const key = pairOf(id, t.to);
      if (!proposals.has(key)) proposals.set(key, []);
      proposals.get(key).push({ id, to: t.to, pass, rank: Math.min(t.pa, t.pb) + 1, why: (pass === 'a' ? a : b).get(id).why });
    }
  }

  const free = (id) => Math.max(0, MAX_SIMILAR - own(id) - (agreed.get(id)?.length ?? 0));
  const disputed = new Map(); // id -> candidates the owner decides on under that word
  for (const sides of proposals.values()) {
    const [best] = sides.sort((x, y) => Number(free(y.id) > 0) - Number(free(x.id) > 0) || x.rank - y.rank || cmp(x.id, y.id));
    if (!disputed.has(best.id)) disputed.set(best.id, []);
    disputed.get(best.id).push(best);
  }
  const agreedRows = [...agreed].map(([id, similar]) => ({ id, similar, why: a.get(id).why }));
  const disputedRows = [...disputed.keys()].sort(cmp).map((id) => ({
    id,
    word: word(id),
    free: free(id),
    agreed: agreed.get(id) ?? [],
    candidates: disputed.get(id).sort((x, y) => x.rank - y.rank || cmp(x.to, y.to)).map((c) => ({ to: c.to, word: word(c.to), pass: c.pass, why: c.why })),
  }));
  mkdirSync(outDir, { recursive: true });
  writeFileSync(join(outDir, 'similar-agreed.jsonl'), agreedRows.length ? jsonl(agreedRows) : '');
  writeFileSync(join(outDir, 'similar-disputed.jsonl'), disputedRows.length ? jsonl(disputedRows) : '');
  const total = agreedPairs.size + proposals.size;
  console.log(`words answered by both passes: ${ids.length}; pairs agreed ${agreedPairs.size}, disputed ${proposals.size} (${total ? ((100 * proposals.size) / total).toFixed(1) : '0.0'} %)`);
  const full = [...agreedPairs].filter((p) => !listed.has(p));
  if (full.length) console.log(`agreed pairs left out because both words already have ${MAX_SIMILAR}: ${full.length}${list(full)}`);
  const onlyA = [...a.keys()].filter((id) => !b.has(id)), onlyB = [...b.keys()].filter((id) => !a.has(id));
  if (onlyA.length || onlyB.length) console.log(`answered by one pass only: ${onlyA.length} in the first, ${onlyB.length} in the second (not compared)${list([...onlyA, ...onlyB])}`);
}

function readPass(path) {
  const rows = new Map();
  for (const file of passFiles(path, 'difficulty')) for (const r of readProposals(file)) {
    if (!DIFFICULTIES.includes(r.difficulty)) throw new Error(`${basename(file)} ${r.id}: difficulty must be 1, 2 or 3`);
    if (rows.has(r.id)) throw new Error(`${basename(file)} ${r.id}: rated twice in the same pass`);
    rows.set(r.id, r);
  }
  return rows;
}

/**
 * Compares two independent difficulty passes. Where they agree the value goes to difficulty-agreed.jsonl (ready for
 * `apply` after a spot check). Where they differ it goes to difficulty-disputed.jsonl without a `difficulty`, so it cannot
 * be applied until the owner writes one.
 */
function compare(passA, passB, outDir) {
  if (passKind([passA, passB]) === SIMILAR) return compareSimilar(passA, passB, outDir);
  const map = loadMap(dir);
  const a = readPass(passA), b = readPass(passB);
  const agreed = [], disputed = [];
  for (const id of [...a.keys()].filter((id) => b.has(id)).sort(cmp)) {
    const x = a.get(id), y = b.get(id);
    if (x.difficulty === y.difficulty) agreed.push({ id, difficulty: x.difficulty, why: x.why });
    else disputed.push({ id, word: labelOf(map.byId.get(id), 'es')?.text ?? labelOf(map.byId.get(id), 'en')?.text, a: x.difficulty, whyA: x.why, b: y.difficulty, whyB: y.why });
  }
  const onlyA = [...a.keys()].filter((id) => !b.has(id)), onlyB = [...b.keys()].filter((id) => !a.has(id));
  mkdirSync(outDir, { recursive: true });
  writeFileSync(join(outDir, 'difficulty-agreed.jsonl'), agreed.length ? jsonl(agreed) : '');
  writeFileSync(join(outDir, 'difficulty-disputed.jsonl'), disputed.length ? jsonl(disputed) : '');
  const both = agreed.length + disputed.length;
  console.log(`rated by both passes: ${both}; agreed ${agreed.length}, disputed ${disputed.length} (${both ? ((100 * disputed.length) / both).toFixed(1) : '0.0'} %)`);
  const far = disputed.filter((d) => Math.abs(d.a - d.b) > 1).length;
  if (far) console.log(`disputed by two levels (1 against 3): ${far}`);
  if (onlyA.length || onlyB.length) console.log(`rated by one pass only: ${onlyA.length} in the first, ${onlyB.length} in the second (not written)\n - ${[...onlyA, ...onlyB].slice(0, 10).join('\n - ')}`);
}

/** Evenly spread rows of a batch: the same ones on every run. */
function sample(file, n) {
  const rows = readProposals(file);
  const step = Math.max(1, rows.length / n);
  const picked = [];
  for (let i = 0; i < rows.length && picked.length < n; i += step) picked.push(rows[Math.floor(i)]);
  printReview(basename(file), kindOf(file), picked);
}

function readProposals(file) {
  return readJsonl(file).map((r) => ({ ...r, _file: file }));
}

function kindOf(file) {
  const b = basename(file);
  if (b.startsWith('labels-es-')) return 'labels';
  if (b.startsWith('types-')) return 'types';
  if (b.startsWith('difficulty-')) return 'difficulty';
  if (b.startsWith('similar-') && !b.endsWith('.candidates.jsonl')) return SIMILAR;
  throw new Error(`unknown proposal file name: ${b}`);
}

function check(files, { quiet = false } = {}) {
  const map = loadMap(dir);
  const indexed = indexMap(map);
  const inDeg = inDegrees(map.links);
  const problems = [];
  const esLabels = new Map();
  for (const o of map.concepts) if (o.labels.es) {
    const k = norm(o.labels.es.text);
    if (!esLabels.has(k)) esLabels.set(k, []);
    esLabels.get(k).push(o);
  }
  const proposedLabels = new Map();
  const rated = new Set();
  const rules = similarRules(map);
  const proposedSimilar = new Map(); // id -> targets over all the files
  for (const file of files) {
    const kind = kindOf(file);
    const seen = new Set();
    for (const r of readProposals(file)) {
      const c = map.byId.get(r.id);
      const where = `${basename(file)} ${r.id}`;
      if (!c) { problems.push(`${where}: unknown concept`); continue; }
      if (kind === 'labels') {
        if (c.labels.es) problems.push(`${where}: already has a Spanish label`);
        // a proper name (`"translatable": false`) may leave out the text: it is the English one
        const es = { text: r.es?.text ?? (r.translatable === false ? c.labels.en?.text : undefined), hints: r.es?.hints };
        if (!es?.text || !es.text.trim()) { problems.push(`${where}: missing text`); continue; }
        if (tokens(es.text).length > 4 || /[()「」|;]/.test(es.text)) problems.push(`${where}: label "${es.text}" is not 1-4 clean words`);
        const hints = es.hints ?? [];
        if (hints.length < 3) problems.push(`${where}: needs at least 3 hints`);
        const ns = hints.map(norm);
        if (new Set(ns).size !== ns.length) problems.push(`${where}: repeated hint`);
        if (ns.includes(norm(es.text))) problems.push(`${where}: a hint equals the label`);
        const twins = (esLabels.get(norm(es.text)) ?? []).filter((o) => o.id !== r.id);
        if (twins.length) {
          if (!uniqueTwin(map, c, es.text)) {
            problems.push(`${where}: "${es.text}" is already the Spanish label of ${twins.map((t) => t.id + (t.labels.en ? ` (${t.labels.en.text})` : '')).join(', ')} and there is no single unpaired concept of the same category to merge into: rename this label`);
          }
        } else {
          const k = norm(es.text);
          if (!proposedLabels.has(k)) proposedLabels.set(k, []);
          proposedLabels.get(k).push({ where, c });
        }
        for (const h of hints) if (typeof h !== 'string' || !h.trim() || tokens(h).length > 3 || /[()「」|;]/.test(h)) problems.push(`${where}: bad hint "${h}"`);
      } else if (kind === 'difficulty') {
        if (rated.has(r.id)) problems.push(`${where}: rated twice`);
        rated.add(r.id);
        if (c.clueOnly) problems.push(`${where}: a clue-only concept is never a secret word`);
        if (c.difficulty !== undefined) problems.push(`${where}: already rated ${c.difficulty} (change it with edit.mjs difficulty)`);
        if (!DIFFICULTIES.includes(r.difficulty)) problems.push(`${where}: difficulty must be 1, 2 or 3`);
        if (r.why !== undefined && typeof r.why !== 'string') problems.push(`${where}: "why" must be a text`);
      } else if (kind === SIMILAR) {
        if (seen.has(r.id)) problems.push(`${where}: listed twice`);
        seen.add(r.id);
        if (c.clueOnly) problems.push(`${where}: a clue-only concept is never a secret word`);
        if (r.why !== undefined && typeof r.why !== 'string') problems.push(`${where}: "why" must be a text`);
        if (r.similar === undefined && r.candidates) { problems.push(`${where}: no decision yet: write "similar" ([] for none)`); continue; }
        if (!Array.isArray(r.similar) || r.similar.some((x) => typeof x !== 'string')) { problems.push(`${where}: "similar" must be a list of ids`); continue; }
        if (r.similar.length > MAX_SIMILAR) problems.push(`${where}: at most ${MAX_SIMILAR} similar words`);
        if (new Set(r.similar).size !== r.similar.length) problems.push(`${where}: repeated similar word`);
        for (const to of r.similar) {
          const reason = rules(r.id, to);
          if (reason) problems.push(`${where} -> ${to}: ${reason}`);
          if (map.links.some((l) => isSimilar(l) && l.from === r.id && l.to === to)) problems.push(`${where} -> ${to}: already linked`);
        }
        const all = proposedSimilar.get(r.id) ?? new Set(map.links.filter((l) => isSimilar(l) && l.from === r.id).map((l) => l.to));
        const before = all.size;
        r.similar.forEach((to) => all.add(to));
        proposedSimilar.set(r.id, all);
        if (before <= MAX_SIMILAR && all.size > MAX_SIMILAR) problems.push(`${where}: would have ${all.size} similar words (at most ${MAX_SIMILAR})`);
      } else {
        const key = `${r.id}|${r.lang}`;
        if (seen.has(key)) problems.push(`${where}: duplicate record for ${r.lang}`);
        seen.add(key);
        if (!labelOf(c, r.lang)) { problems.push(`${where}: no ${r.lang} label`); continue; }
        const known = new Set(clueCandidates(map, indexed, inDeg, c, r.lang).map(norm));
        for (const [clue, type] of Object.entries(r.clues ?? {})) {
          if (!TYPED.has(type)) problems.push(`${where}: type "${type}" for "${clue}"`);
          if (!known.has(norm(clue))) problems.push(`${where}: "${clue}" is not a clue of this concept in ${r.lang}`);
        }
      }
    }
  }
  // several English words proposed with the same Spanish label are one concept (aliases of each other): they must share a category
  for (const group of proposedLabels.values()) {
    for (const m of group.slice(1)) {
      if (!m.c.categories.some((x) => group[0].c.categories.includes(x))) {
        problems.push(`${m.where}: same Spanish label as ${group[0].c.id} but no shared category (homonym?): rename one of them`);
      }
    }
  }
  if (problems.length) { console.error(problems.slice(0, 40).join('\n') + (problems.length > 40 ? `\n... and ${problems.length - 40} more` : '')); return false; }
  if (!quiet) console.log(`${files.length} file(s) valid`);
  return true;
}

function review(file) {
  printReview(basename(file), kindOf(file), readProposals(file));
}

function printReview(title, kind, rows) {
  const map = loadMap(dir);
  const out = [`# ${title}`, ''];
  const name = (id) => `${labelOf(map.byId.get(id), 'es')?.text ?? labelOf(map.byId.get(id), 'en')?.text ?? '?'} (${id})`;
  if (kind === SIMILAR) {
    out.push('| id | Spanish | English | similar words, best first | why |', '|---|---|---|---|---|');
    for (const r of rows) {
      const c = map.byId.get(r.id);
      const decided = r.similar ? r.similar.map(name).join(', ') || '(none)' : '?';
      const open = r.candidates ? ` [free ${r.free}; agreed: ${r.agreed.map(name).join(', ') || 'none'}]` : '';
      const why = r.candidates ? r.candidates.map((x) => `${name(x.to)} by pass ${x.pass}${x.why ? `: ${x.why}` : ''}`).join(' / ') : r.why ?? '';
      out.push(`| ${r.id} | ${labelOf(c, 'es')?.text ?? ''} | ${labelOf(c, 'en')?.text ?? ''} | ${decided}${open} | ${why} |`);
    }
  } else if (kind === 'difficulty') {
    out.push('| id | Spanish | English | level | why |', '|---|---|---|---|---|');
    for (const r of rows) {
      const c = map.byId.get(r.id);
      const level = r.difficulty ?? `? (${r.a} or ${r.b})`;
      const why = r.why ?? [r.whyA, r.whyB].filter(Boolean).join(' / ');
      out.push(`| ${r.id} | ${labelOf(c, 'es')?.text ?? ''} | ${labelOf(c, 'en')?.text ?? ''} | ${level} | ${why} |`);
    }
  } else if (kind === 'labels') {
    out.push('| id | English | Spanish proposal | Spanish hints |', '|---|---|---|---|');
    for (const r of rows) {
      const c = map.byId.get(r.id);
      out.push(`| ${r.id} | ${c?.labels.en?.text} | ${r.es.text ?? '(same name)'} | ${r.es.hints.join(', ')} |`);
    }
  } else {
    out.push('| id | lang | word | typed clues |', '|---|---|---|---|');
    for (const r of rows) {
      const c = map.byId.get(r.id);
      out.push(`| ${r.id} | ${r.lang} | ${labelOf(c, r.lang)?.text} | ${Object.entries(r.clues).map(([k, v]) => `${k} (${v})`).join(', ')} |`);
    }
  }
  console.log(out.join('\n'));
}

/** The one unpaired concept with the same Spanish label and a shared category that an English-only concept can merge into. */
function uniqueTwin(map, c, esText) {
  const found = map.concepts.filter((o) => o.id !== c.id && !o.merged && o.labels.es && !o.labels.en &&
    norm(o.labels.es.text) === norm(esText) && o.categories.some((x) => c.categories.includes(x)));
  return found.length === 1 ? found[0] : null;
}

const unionHints = (a = [], b = []) => {
  const seen = new Set(a.map((h) => norm(h.t)));
  return [...a, ...b.filter((h) => !seen.has(norm(h.t)))];
};

/**
 * Folds the English-only concept `from` into `into`: they are the same concept. When `into` already has an English label the
 * second English word becomes an alias of it (never shown, only used to reject clues that give the word away) and its
 * clues are merged.
 */
function mergeInto(map, into, from) {
  if (into.labels.en) {
    const en = into.labels.en;
    en.aliases = [...new Set([...(en.aliases ?? []), from.labels.en.text])];
  } else {
    into.labels = { ...into.labels, en: from.labels.en };
  }
  into.categories = [...new Set([...into.categories, ...from.categories])].sort();
  into.difficulty ??= from.difficulty;
  if (from.hints?.en) into.hints = { ...(into.hints ?? {}), en: unionHints(into.hints?.en, from.hints.en) };
  const rewritten = new Map();
  for (const l of map.links) {
    const a = l.from === from.id ? into.id : l.from;
    const b = l.to === from.id ? into.id : l.to;
    if (a === b) { l.drop = true; continue; }
    const key = `${a}>${b}>${isSimilar(l)}`; // a clue link and a similar link of one pair are two records
    if (rewritten.has(key)) {
      const kept = rewritten.get(key);
      kept.langs = kept.langs && l.langs ? [...new Set([...kept.langs, ...l.langs])].sort() : undefined;
      if (!kept.langs) delete kept.langs;
      if (isSimilar(kept)) kept.w = Math.max(kept.w ?? 3, l.w ?? 3);
      l.drop = true;
    } else { l.from = a; l.to = b; rewritten.set(key, l); }
  }
  for (let i = map.links.length - 1; i >= 0; i--) if (map.links[i].drop) map.links.splice(i, 1);
  from.merged = true;
}

/**
 * Removes the similar links that applying or merging made invalid (a synonym clue now joins the two words, or they ended
 * up with the same text) and says which. `before` holds the ones already broken, which stay for the validator.
 */
function dropBrokenSimilar(map, before) {
  const broken = similarProblems(map).filter((p) => !before.has(p.link));
  for (const p of broken) map.links.splice(map.links.indexOf(p.link), 1);
  if (broken.length) console.log(`similar links dropped: ${broken.length}\n - ${broken.map((p) => `${p.link.from} ~ ${p.link.to} (${p.reason})`).join('\n - ')}`);
}

/**
 * Two concepts with the same label in a language are homonyms and their ids must carry a sense tag (`espacio~universo`).
 * Concepts that applying labels made clash get `~<first category>`; links follow the new id. Returns how many were renamed.
 */
function ensureSenseTags(map) {
  const live = map.concepts.filter((c) => !c.merged);
  const groups = new Map();
  for (const c of live) for (const lang of LANGS) {
    const l = labelOf(c, lang);
    if (!l) continue;
    const k = lang + '|' + norm(l.text);
    if (!groups.has(k)) groups.set(k, new Set());
    groups.get(k).add(c);
  }
  const taken = new Set(live.map((c) => c.id));
  const renames = new Map();
  for (const group of groups.values()) {
    if (group.size < 2) continue;
    for (const c of group) {
      if (c.id.includes('~') || renames.has(c.id)) continue;
      const tag = [...c.categories].sort()[0].replace(/_/g, '-');
      let id = `${c.id}~${tag}`, n = 2;
      while (taken.has(id)) id = `${c.id}~${tag}-${n++}`;
      taken.add(id);
      renames.set(c.id, id);
    }
  }
  for (const c of live) if (renames.has(c.id)) c.id = renames.get(c.id);
  for (const l of map.links) { l.from = renames.get(l.from) ?? l.from; l.to = renames.get(l.to) ?? l.to; }
  return renames.size;
}

function apply(files) {
  const kinds = new Set(files.map(kindOf));
  if (kinds.has(SIMILAR) && kinds.has('labels')) throw new Error('apply similar and labels proposals in separate runs (labels merge concepts)');
  if (!check(files)) process.exit(1);
  const map = loadMap(dir);
  const brokenBefore = new Set(similarProblems(map).map((p) => p.link));
  const links = map.links;
  map.linksRef = links;
  let labels = 0, typedLinks = 0, typedHints = 0, merges = 0, difficulties = 0, similarLinks = 0;
  const labelTargets = new Map(); // Spanish label (normalised) -> concept that received it in this run
  for (const file of files) {
    const kind = kindOf(file);
    for (const r of readProposals(file)) {
      const c = map.byId.get(r.id);
      if (kind === SIMILAR) {
        for (const to of r.similar) {
          const chosen = links.filter((l) => isSimilar(l) && l.from === c.id);
          if (chosen.some((l) => l.to === to)) continue; // the same choice in two files
          links.push({ from: c.id, to, type: SIMILAR, w: 5 - chosen.length }); // the weight keeps the order: best first
          similarLinks++;
        }
      } else if (kind === 'difficulty') {
        c.difficulty = r.difficulty;
        difficulties++;
      } else if (kind === 'labels') {
        const text = r.es?.text ?? c.labels.en.text;
        const isName = r.translatable === false || norm(text) === norm(c.labels.en.text);
        const twin = uniqueTwin(map, c, text);
        const target = twin ?? labelTargets.get(norm(text));
        if (target) {
          labelTargets.set(norm(text), target);
          mergeInto(map, target, c);
          if (!twin) target.hints.es = unionHints(target.hints.es, r.es.hints.map((t) => ({ t }))).slice(0, 8);
          if (isName && target.translatable === undefined) target.translatable = false;
          merges++;
          continue;
        }
        if (isName) c.translatable = false;
        else c.labels = { es: { text }, ...c.labels };
        c.hints = { ...(c.hints ?? {}), es: r.es.hints.map((t) => ({ t })) };
        c.todo = (c.todo ?? []).filter((l) => l !== 'es');
        if (!c.todo.length) delete c.todo;
        labelTargets.set(norm(text), c);
        labels++;
      } else {
        for (const [clue, type] of Object.entries(r.clues)) {
          const n = norm(clue);
          const hint = (c.hints?.[r.lang] ?? []).find((h) => norm(h.t) === n);
          if (hint) { hint.type = type; typedHints++; continue; }
          const link = links.find((l) => l.from === c.id && !isSimilar(l) && (!l.langs || l.langs.includes(r.lang)) &&
            labelOf(map.byId.get(l.to), r.lang) && norm(labelOf(map.byId.get(l.to), r.lang).text) === n);
          if (link) { link.type = type; typedLinks++; }
        }
      }
    }
  }
  const retagged = ensureSenseTags(map);
  dropBrokenSimilar(map, brokenBefore);
  links.sort(cmpLinks);
  const sortedConcepts = map.concepts.filter((c) => !c.merged).sort((a, b) => cmp(a.id, b.id));
  writeFileSync(join(dir, 'concepts.jsonl'), jsonl(sortedConcepts));
  writeFileSync(join(dir, 'links.jsonl'), jsonl(links));
  files.forEach((f) => unlinkSync(f));
  console.log(`applied: ${labels} Spanish labels, ${merges} merged into an existing Spanish concept, ${retagged} ids given a sense tag, ${typedLinks} typed links, ${typedHints} typed hints, ${difficulties} difficulty ratings, ${similarLinks} similar links. Now run: node scripts/words/compile.mjs`);
}

/** Removes type proposals whose concept or clue no longer exists (after labels were applied and concepts merged). */
function prune(files) {
  const map = loadMap(dir);
  const indexed = indexMap(map);
  const inDeg = inDegrees(map.links);
  let kept = 0, dropped = 0;
  for (const file of files) {
    if (kindOf(file) !== 'types') continue;
    const rows = [];
    for (const r of readProposals(file)) {
      const c = map.byId.get(r.id);
      const known = c && labelOf(c, r.lang) ? new Set(clueCandidates(map, indexed, inDeg, c, r.lang).map(norm)) : new Set();
      const clues = Object.fromEntries(Object.entries(r.clues).filter(([k]) => known.has(norm(k))));
      dropped += Object.keys(r.clues).length - Object.keys(clues).length;
      kept += Object.keys(clues).length;
      if (Object.keys(clues).length) rows.push({ id: r.id, lang: r.lang, clues });
    }
    writeFileSync(file, jsonl(rows));
  }
  console.log(`type proposals pruned: ${kept} typed clues kept, ${dropped} dropped`);
}

/** Merge by hand: `merge <from> <into>` folds an English-only concept into another one (alias, clues, categories, links). */
function mergeCommand(fromId, intoId) {
  const map = loadMap(dir);
  const from = map.byId.get(fromId), into = map.byId.get(intoId);
  if (!from || !into) throw new Error('unknown concept');
  if (!from.labels.en || from.labels.es) throw new Error('only an English-only concept can be merged');
  const brokenBefore = new Set(similarProblems(map).map((p) => p.link));
  mergeInto(map, into, from);
  dropBrokenSimilar(map, brokenBefore);
  writeFileSync(join(dir, 'concepts.jsonl'), jsonl(map.concepts.filter((c) => !c.merged).sort((a, b) => a.id.localeCompare(b.id))));
  writeFileSync(join(dir, 'links.jsonl'), jsonl(map.links));
  console.log(`${fromId} merged into ${intoId}`);
}

switch (cmd) {
  case 'merge': mergeCommand(rest[0], rest[1]); break;
  case 'prune': prune(rest); break;
  case 'export': exportBatches(rest[0], rest[1], Number(rest[2] ?? 250)); break;
  case 'check': process.exit(check(rest) ? 0 : 1); break;
  case 'review': review(rest[0]); break;
  case 'compare': compare(rest[0], rest[1], rest[2]); break;
  case 'sample': sample(rest[0], Number(rest[1] ?? 50)); break;
  case 'apply': apply(rest); break;
  default: console.error('usage: proposals.mjs export|check|review|sample|compare|apply ...'); process.exit(2);
}
