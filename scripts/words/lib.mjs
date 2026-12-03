/**
 * Shared helpers of the word tooling (docs/studies/word-collection/concept-map-spec.md).
 * Source of truth: data/files/concepts/{concepts,links}.jsonl. The app bundles these files and compiles them on the device (ConceptCompiler.kt, a port of compileAll below).
 */
import { readFileSync, existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

export const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
export const conceptsDir = join(root, 'data/files/concepts');

export const LANGS = ['es', 'en'];

/** Code unit order: the same on every machine (localeCompare depends on the OS locale and the ICU data). */
export const cmp = (a, b) => (a < b ? -1 : a > b ? 1 : 0);
export const REVEAL = { association: 1, context: 1, contrast: 2, broader: 2, part: 2, synonym: 3 };
export const MAX_REVEAL = { low: 1, normal: 2, high: 3 };
export const LIMITS = { maxClues: 8, minClues: 3, floor: 0.2, hubK: 8 };
/** How widely a word is known: 1 everyday, 2 less common, 3 niche or specialised (one value per concept). */
export const DIFFICULTIES = [1, 2, 3];
/**
 * A `similar` link joins two words of one family that are clearly different things (tiger/lion). It is symmetric and is
 * never a clue: it only feeds the `similar` list of a word, so it counts neither as a clue link nor towards in-degrees.
 */
export const SIMILAR = 'similar';
export const MAX_SIMILAR = 3;
export const isSimilar = (link) => link.type === SIMILAR;

export const norm = (s) =>
  s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim().replace(/\s+/g, ' ').replace(/^(the|el|la|los|las|un|una)\s/, '');
export const tokens = (s) => s.trim().split(/\s+/).filter(Boolean);

export function slug(s) {
  return s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
}

export function readJsonl(file) {
  if (!existsSync(file)) return [];
  return readFileSync(file, 'utf8').replace(/^﻿/, '').split(/\r?\n/).filter((l) => l.trim()).map((l) => JSON.parse(l));
}

/**
 * Player ratings of clues (data/files/concepts/ratings.jsonl, written by ratings.mjs): one line per
 * {id, lang, clue, pos, neg}. Fewer than RATING.minVotes votes say nothing, so they leave the clue alone.
 */
export const RATING = { minVotes: 5, z: 1.645, floor: 0.25 };

/** Lower bound of the Wilson interval of the share of positive votes. */
export function wilsonLowerBound(pos, total, z = RATING.z) {
  if (total <= 0) return 0;
  const p = pos / total;
  const z2 = z * z;
  return (p + z2 / (2 * total) - z * Math.sqrt((p * (1 - p) + z2 / (4 * total)) / total)) / (1 + z2 / total);
}

/** 1 until there are enough votes; then 0.25 + lower bound, capped at 1 (so a clue players dislike sinks to 0.25). */
export function ratingFactor(pos, neg) {
  const total = pos + neg;
  if (total < RATING.minVotes) return 1;
  return Math.min(1, RATING.floor + wilsonLowerBound(pos, total));
}

export function loadMap(dir = conceptsDir) {
  const concepts = readJsonl(join(dir, 'concepts.jsonl'));
  const links = readJsonl(join(dir, 'links.jsonl'));
  const ratings = new Map(
    readJsonl(join(dir, 'ratings.jsonl')).map((r) => [`${r.id}|${r.lang}|${norm(r.clue)}`, ratingFactor(r.pos ?? 0, r.neg ?? 0)])
  );
  return { concepts, links, ratings, byId: new Map(concepts.map((c) => [c.id, c])) };
}

const approved = (x) => (x.status ?? 'approved') === 'approved';

/**
 * The label of a concept in a language. A concept marked `translatable: false` is a proper name (Spiderman, The Beatles):
 * a language without its own label uses the text of another one, unless it carries an explicit label of its own
 * (Los Beatles).
 */
export function labelOf(concept, lang) {
  if (!concept) return undefined;
  const own = concept.labels[lang];
  if (own) return own;
  if (concept.translatable === false) return concept.labels.es ?? concept.labels.en ?? Object.values(concept.labels)[0];
  return undefined;
}

/** In-degree of every concept over approved clue links (language neutral). */
export function inDegrees(links) {
  const m = new Map();
  for (const l of links.filter((x) => approved(x) && !isSimilar(x))) m.set(l.to, (m.get(l.to) ?? 0) + 1);
  return m;
}

/**
 * Compiles one concept for one language: returns { clues, similar, ... } or null when the concept has no label there.
 * clues = ranked clue texts (spec section 6); fewer than minClues means the concept cannot be emitted.
 * similar = labels of at most MAX_SIMILAR similar words, best first (spec section 20).
 */
const rated = (map, id, lang, text) => map.ratings?.get(`${id}|${lang}|${norm(text)}`) ?? 1;

export function compileConcept(concept, lang, level, map, inDeg) {
  const label = labelOf(concept, lang);
  if (!label) return null;
  const own = new Set([label.text, ...(label.aliases ?? [])].map(norm));
  const candidates = [];
  for (const l of map.outgoing.get(concept.id) ?? []) {
    if (l.langs && !l.langs.includes(lang)) continue;
    const target = labelOf(map.byId.get(l.to), lang);
    if (!target) continue;
    const factor = Math.min(1, Math.sqrt(LIMITS.hubK / Math.max(inDeg.get(l.to) ?? 1, 1)));
    candidates.push({ text: target.text, type: l.type ?? 'association', w: l.w ?? 3, factor: factor * rated(map, concept.id, lang, target.text) });
  }
  for (const h of concept.hints?.[lang] ?? []) {
    if (approved(h)) candidates.push({ text: h.t, type: h.type ?? 'association', w: h.w ?? 3, factor: rated(map, concept.id, lang, h.t) });
  }
  const seen = new Set();
  const usable = candidates
    .filter((x) => REVEAL[x.type] <= MAX_REVEAL[level])
    .filter((x) => !own.has(norm(x.text)))
    .filter((x) => !seen.has(norm(x.text)) && seen.add(norm(x.text)))
    .map((x) => ({ ...x, score: (x.w / 5) * x.factor }))
    .sort((a, b) => b.score - a.score || cmp(a.text, b.text));
  const clues = usable.slice(0, LIMITS.maxClues);
  while (clues.length > 4 && clues[clues.length - 1].score < LIMITS.floor) clues.pop();
  return {
    label: label.text,
    clues: clues.map((c) => c.text),
    reveal: clues.map((c) => REVEAL[c.type]),
    available: usable.length,
    atNormal: usable.filter((c) => REVEAL[c.type] <= MAX_REVEAL.normal).length,
    similar: similarLabels(concept, lang, own, map),
  };
}

/**
 * The partners of the concept over `similar` links, whichever end it is. Its own choices (links from it) come first,
 * then the concepts that chose it; each group by weight, then label. `own` holds the normalised texts of the concept.
 */
function similarLabels(concept, lang, own, map) {
  const found = [];
  for (const p of map.similar?.get(concept.id) ?? []) {
    if (p.langs && !p.langs.includes(lang)) continue;
    const other = map.byId.get(p.id);
    const label = other && approved(other) && !other.clueOnly ? labelOf(other, lang) : undefined;
    if (label && !own.has(norm(label.text))) found.push({ ...p, text: label.text });
  }
  const seen = new Set();
  return found
    .sort((a, b) => Number(b.chosen) - Number(a.chosen) || b.w - a.w || cmp(a.text, b.text) || cmp(a.id, b.id))
    .filter((p) => !seen.has(norm(p.text)) && seen.add(norm(p.text)))
    .slice(0, MAX_SIMILAR)
    .map((p) => p.text);
}

export function indexMap(map) {
  const outgoing = new Map();
  const similar = new Map();
  const add = (m, key, value) => { if (!m.has(key)) m.set(key, []); m.get(key).push(value); };
  for (const l of map.links.filter(approved)) {
    if (!isSimilar(l)) { add(outgoing, l.from, l); continue; }
    add(similar, l.from, { id: l.to, w: l.w ?? 3, langs: l.langs, chosen: true });
    add(similar, l.to, { id: l.from, w: l.w ?? 3, langs: l.langs, chosen: false });
  }
  return { ...map, outgoing, similar };
}

const pairKey = (a, b) => (cmp(a, b) < 0 ? `${a}|${b}` : `${b}|${a}`);

/** The label and aliases of a concept in a language, normalised. */
const textsOf = (concept, lang) => {
  const l = labelOf(concept, lang);
  return l ? [l.text, ...(l.aliases ?? [])].map(norm) : [];
};

/** Synonyms by a synonym clue (typed link or hint, either way round) or because they are written the same. */
function synonymTexts(a, b) {
  return LANGS.some((lang) => {
    const ta = textsOf(a, lang), tb = textsOf(b, lang);
    const hinted = (from, texts) => (from.hints?.[lang] ?? []).some((h) => h.type === 'synonym' && texts.includes(norm(h.t)));
    return ta.some((t) => tb.includes(t)) || hinted(a, tb) || hinted(b, ta);
  });
}

/**
 * The rules of a `similar` link (spec section 7, mirrored by ConceptSourcesValidationTest). Returns a function
 * (from, to, langs) => why the two concepts cannot be similar words, or null when they can.
 */
export function similarRules(map) {
  const byId = new Map(map.concepts.filter((c) => !c.merged).map((c) => [c.id, c]));
  const synonymLinks = new Set(map.links.filter((l) => l.type === 'synonym').map((l) => pairKey(l.from, l.to)));
  return (from, to, langs) => {
    const a = byId.get(from), b = byId.get(to);
    if (!a || !b) return `unknown concept "${a ? to : from}"`;
    if (from === to) return 'a concept is not similar to itself';
    if (a.clueOnly || b.clueOnly) return 'a clue-only concept is never a secret word';
    const both = (lang) => Boolean(labelOf(a, lang) && labelOf(b, lang));
    if (langs ? !langs.length || !langs.every(both) : !LANGS.some(both)) return 'both concepts need a label in the language of the link';
    if (!a.categories.some((x) => b.categories.includes(x))) return 'similar words must share a category';
    if (synonymLinks.has(pairKey(from, to)) || synonymTexts(a, b)) return 'synonyms cannot be similar words';
    return null;
  };
}

/** The `similar` links of the map that break a rule: [{ link, reason }]. */
export function similarProblems(map) {
  const rules = similarRules(map);
  return map.links.filter(isSimilar).map((link) => ({ link, reason: rules(link.from, link.to, link.langs) })).filter((p) => p.reason);
}

/** Order of links.jsonl: by from, to; a clue link before the similar link of the same pair. */
export const cmpLinks = (a, b) => cmp(a.from, b.from) || cmp(a.to, b.to) || Number(isSimilar(a)) - Number(isSimilar(b));

/**
 * One record per (from, to) among clue links and one among similar links. Used after merging concepts: drops self links
 * and duplicates (the kept record covers the languages of both; a similar link keeps the better weight).
 */
export function dedupeLinks(links) {
  const kept = new Map();
  for (const l of links) {
    if (l.from === l.to) continue;
    const key = `${l.from}>${l.to}>${isSimilar(l) ? SIMILAR : ''}`;
    const first = kept.get(key);
    if (!first) { kept.set(key, l); continue; }
    if (!isSimilar(l)) continue;
    first.w = Math.max(first.w ?? 3, l.w ?? 3);
    if (first.langs && l.langs) first.langs = [...new Set([...first.langs, ...l.langs])].sort(cmp);
    else delete first.langs;
  }
  return [...kept.values()];
}


/** Flat files content: { "category_lang": [ {word, clues, category, conceptId} ] }, entries sorted by word. */
export function compileAll(map, level = 'high') {
  const indexed = indexMap(map);
  const inDeg = inDegrees(map.links);
  const files = {};
  const underfilled = [];
  const weakAtNormal = [];
  for (const concept of map.concepts.filter(approved)) {
    if (concept.clueOnly) continue; // generic topic word: kept as a clue of other concepts, never a secret word
    for (const lang of LANGS) {
      const r = compileConcept(concept, lang, level, indexed, inDeg);
      if (!r) continue;
      if (r.clues.length < LIMITS.minClues) { underfilled.push(`${concept.id} (${lang}): ${r.clues.length}`); continue; }
      if (r.atNormal < LIMITS.minClues) weakAtNormal.push(`${concept.id} (${lang}): ${r.atNormal}`);
      // `reveal` (one digit per clue: 1 weak, 2 medium, 3 strong giveaway) is only written when some clue is not level 1
      const reveal = r.reveal.every((x) => x === 1) ? undefined : r.reveal.join('');
      const difficulty = DIFFICULTIES.includes(concept.difficulty) ? concept.difficulty : undefined;
      const similar = r.similar.length ? r.similar : undefined;
      for (const category of concept.categories) {
        (files[`${category}_${lang}`] ??= []).push({ word: r.label, clues: r.clues, reveal, category, conceptId: concept.id, difficulty, similar });
      }
    }
  }
  for (const list of Object.values(files)) list.sort((a, b) => cmp(a.word, b.word) || cmp(a.conceptId, b.conceptId));
  return { files, underfilled, weakAtNormal };
}

/** Same layout as the hand-written files: CRLF, 2/4 space indent, one entry per line, no BOM. */
export function serialize(entries) {
  const lines = entries.map((e) => `    ${JSON.stringify({ word: e.word, clues: e.clues, ...(e.reveal ? { reveal: e.reveal } : {}), category: e.category, conceptId: e.conceptId, ...(e.difficulty ? { difficulty: e.difficulty } : {}), ...(e.similar ? { similar: e.similar } : {}) })}`);
  return `{\r\n  "words": [\r\n${lines.join(',\r\n')}\r\n  ]\r\n}`;
}
