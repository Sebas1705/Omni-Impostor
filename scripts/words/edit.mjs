#!/usr/bin/env node
/**
 * Small corrections of the concept map without editing JSON by hand. Each command changes
 * data/files/concepts/{concepts,links}.jsonl; afterwards run `node scripts/words/compile.mjs`.
 *
 *   node scripts/words/edit.mjs show <id>
 *   node scripts/words/edit.mjs label <id> <lang> <text>               set or change the label of a language
 *   node scripts/words/edit.mjs categories <id> <cat1,cat2,...>        replace the categories
 *   node scripts/words/edit.mjs translatable <id> <true|false>         proper name flag
 *   node scripts/words/edit.mjs difficulty <id> <1|2|3|none>           how widely the word is known
 *   node scripts/words/edit.mjs add-hint <id> <lang> <text> [type]      add a text clue
 *   node scripts/words/edit.mjs remove-hint <id> <lang> <text>          remove a text clue
 *   node scripts/words/edit.mjs type <id> <lang> <clue> <type>          type a clue (hint or link): association|synonym|broader|contrast|part|context
 *   node scripts/words/edit.mjs link <from> <to> [type]                 add a link (the label of <to> becomes a clue of <from>)
 *   node scripts/words/edit.mjs link <from> <to> similar                add a similar word (symmetric, never a clue)
 *   node scripts/words/edit.mjs unlink <from> <to>                      remove the clue link from <from> to <to>
 *   node scripts/words/edit.mjs unlink <a> <b> similar                  the two are no longer similar words (both ways)
 *   node scripts/words/edit.mjs delete <id>                             delete a concept and every link that touches it
 *
 * A command that would break a similar link (no shared category, synonyms, a missing label) is refused: unlink it first.
 * `merge` drops the similar links the merged concept can no longer keep and says so.
 *
 * <id> is the id shown in docs/word-map/index.html. Quote texts that contain spaces.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import {
  DIFFICULTIES, MAX_SIMILAR, REVEAL, SIMILAR, cmp, cmpLinks, conceptsDir, dedupeLinks, isSimilar, labelOf, loadMap, norm,
  similarProblems, similarRules, tokens,
} from './lib.mjs';

export function run(argv, dir = conceptsDir) {
  const [cmd, id, ...a] = argv;
  const map = loadMap(dir);
  const c = map.byId.get(id);
  const need = (cond, msg) => { if (!cond) throw new Error(msg); };
  const cleanText = (t, max = 3) => { need(t && t.trim() && tokens(t).length <= max && !/[()「」|;]/.test(t), `"${t}" must be 1 to ${max} words without parentheses`); return t.trim(); };
  const isType = (t) => t in REVEAL;
  if (cmd !== 'link' && cmd !== 'unlink' && cmd !== 'add') need(c, `unknown concept "${id}"`);
  let message = 'ok';
  const brokenBefore = new Set(similarProblems(map).map((p) => p.link));
  switch (cmd) {
    case 'show':
      return JSON.stringify({
        concept: c,
        linksOut: map.links.filter((l) => l.from === id),
        linksIn: map.links.filter((l) => l.to === id && !isSimilar(l)).map((l) => l.from),
        similar: [...new Set(map.links.filter((l) => isSimilar(l) && (l.from === id || l.to === id)).map((l) => (l.from === id ? l.to : l.from)))].sort(cmp),
      }, null, 1);
    case 'label': {
      const [lang, text] = a;
      const clean = cleanText(text, 4);
      const clash = map.concepts.find((o) => o !== c && [o.labels[lang]?.text, ...(o.labels[lang]?.aliases ?? [])].some((x) => x && norm(x) === norm(clean)));
      need(!clash, `"${clean}" (${lang}) already belongs to ${clash?.id}: merge the two or tag both ids with a sense (rename)`);
      c.labels[lang] = { ...(c.labels[lang] ?? {}), text: clean };
      if (c.todo) { c.todo = c.todo.filter((l) => l !== lang); if (!c.todo.length) delete c.todo; }
      break;
    }
    case 'categories': c.categories = [...new Set(a[0].split(',').map((x) => x.trim()).filter(Boolean))].sort(cmp); need(c.categories.length, 'at least one category'); break;
    case 'translatable': c.translatable = a[0] === 'false' ? false : undefined; if (c.translatable === undefined) delete c.translatable; break;
    case 'difficulty': {
      const [value] = a;
      if (value === 'none') { delete c.difficulty; break; }
      need(DIFFICULTIES.includes(Number(value)), 'difficulty must be 1, 2, 3 or none');
      c.difficulty = Number(value);
      break;
    }
    case 'add-hint': {
      const [lang, text, type = 'association'] = a;
      need(isType(type), `unknown type ${type}`);
      c.hints ??= {};
      c.hints[lang] ??= [];
      need(!c.hints[lang].some((h) => norm(h.t) === norm(text)), 'that clue already exists');
      c.hints[lang].push(type === 'association' ? { t: cleanText(text) } : { t: cleanText(text), type });
      break;
    }
    case 'remove-hint': {
      const [lang, text] = a;
      const before = c.hints?.[lang]?.length ?? 0;
      need(before, `no ${lang} hints`);
      c.hints[lang] = c.hints[lang].filter((h) => norm(h.t) !== norm(text));
      need(c.hints[lang].length < before, 'no such hint (a clue that is a link is removed with unlink)');
      break;
    }
    case 'type': {
      const [lang, clue, type] = a;
      need(isType(type), `unknown type ${type}`);
      const hint = (c.hints?.[lang] ?? []).find((h) => norm(h.t) === norm(clue));
      if (hint) { if (type === 'association') delete hint.type; else hint.type = type; break; }
      const link = map.links.find((l) => l.from === id && !isSimilar(l) && (!l.langs || l.langs.includes(lang)) && norm(labelOf(map.byId.get(l.to), lang)?.text ?? '') === norm(clue));
      need(link, `"${clue}" is not a ${lang} clue of ${id}`);
      link.type = type;
      break;
    }
    case 'link': {
      const [to, type = 'association'] = a;
      need(map.byId.get(id) && map.byId.get(to) && id !== to, 'both concepts must exist and differ');
      need(isType(type) || type === SIMILAR, `unknown type ${type}`);
      need(!map.links.some((l) => l.from === id && l.to === to && isSimilar(l) === (type === SIMILAR)), 'that link already exists');
      if (type !== SIMILAR) { map.links.push({ from: id, to, type, w: 3 }); break; }
      const reason = similarRules(map)(id, to);
      need(!reason, reason);
      const chosen = map.links.filter((l) => l.from === id && isSimilar(l)).length;
      need(chosen < MAX_SIMILAR, `${id} already has ${MAX_SIMILAR} similar words: unlink one first`);
      map.links.push({ from: id, to, type, w: 5 - chosen }); // best first: a later choice ranks lower
      break;
    }
    case 'unlink': {
      const [to, type] = a;
      need(type === undefined || type === SIMILAR, 'usage: unlink <from> <to> [similar]');
      const between = (l) => (l.from === id && l.to === to) || (l.from === to && l.to === id);
      const gone = type === SIMILAR ? (l) => isSimilar(l) && between(l) : (l) => !isSimilar(l) && l.from === id && l.to === to;
      const n = map.links.length;
      const hasSimilar = map.links.some((l) => isSimilar(l) && between(l));
      map.links = map.links.filter((l) => !gone(l));
      need(map.links.length < n, hasSimilar ? `no such clue link (they are similar words: unlink ${id} ${to} similar)` : 'no such link');
      break;
    }
    case 'delete': {
      map.concepts = map.concepts.filter((x) => x.id !== id);
      const n = map.links.length;
      map.links = map.links.filter((l) => l.from !== id && l.to !== id);
      message = `deleted ${id} and ${n - map.links.length} link(s)`;
      break;
    }
    case 'clue-only': c.clueOnly = a[0] === 'true' ? true : undefined; if (c.clueOnly === undefined) delete c.clueOnly; break;
    case 'rename': {
      const [newId] = a;
      need(newId && !map.byId.has(newId), `id "${newId}" is missing or already used`);
      c.id = newId;
      for (const l of map.links) { if (l.from === id) l.from = newId; if (l.to === id) l.to = newId; }
      message = `renamed ${id} to ${newId}`;
      break;
    }
    case 'merge': {
      const [dropId] = a;
      const d = map.byId.get(dropId);
      need(d && dropId !== id, 'both concepts must exist and differ');
      c.categories = [...new Set([...c.categories, ...d.categories])].sort(cmp);
      c.difficulty ??= d.difficulty;
      for (const [lang, l] of Object.entries(d.labels)) {
        if (!c.labels[lang]) { c.labels[lang] = l; continue; }
        const have = new Set([c.labels[lang].text, ...(c.labels[lang].aliases ?? [])].map(norm));
        const extra = [l.text, ...(l.aliases ?? [])].filter((t) => !have.has(norm(t)));
        if (extra.length) c.labels[lang].aliases = [...(c.labels[lang].aliases ?? []), ...extra];
      }
      for (const [lang, hs] of Object.entries(d.hints ?? {})) {
        c.hints ??= {};
        c.hints[lang] ??= [];
        for (const h of hs) if (!c.hints[lang].some((x) => norm(x.t) === norm(h.t))) c.hints[lang].push(h);
      }
      map.links = dedupeLinks(map.links.map((l) => ({ ...l, from: l.from === dropId ? id : l.from, to: l.to === dropId ? id : l.to })));
      map.concepts = map.concepts.filter((x) => x.id !== dropId);
      message = `merged ${dropId} into ${id}`;
      const broken = similarProblems(map).filter((p) => p.link.from === id || p.link.to === id);
      if (broken.length) {
        const gone = new Set(broken.map((p) => p.link));
        map.links = map.links.filter((l) => !gone.has(l));
        message += `; dropped ${broken.length} similar link(s): ${broken.map((p) => `${p.link.from} ~ ${p.link.to} (${p.reason})`).join(', ')}`;
      }
      break;
    }
    case 'add': {
      const spec = JSON.parse(a[0]);
      need(id && !map.byId.has(id), `id "${id}" is missing or already used`);
      need(spec.labels?.es || spec.labels?.en, 'a label is required');
      need(spec.categories?.length, 'at least one category');
      const labels = {};
      for (const [lang, t] of Object.entries(spec.labels)) {
        const text = cleanText(typeof t === 'string' ? t : t.text, 4);
        for (const o of map.concepts) {
          const ol = o.labels[lang];
          need(!ol || ![ol.text, ...(ol.aliases ?? [])].some((x) => norm(x) === norm(text)) || spec.allowHomonym, `"${text}" (${lang}) already exists as ${o.id}`);
        }
        labels[lang] = { text };
      }
      const hints = {};
      for (const [lang, list] of Object.entries(spec.hints ?? {})) {
        const lab = labels[lang]?.text ?? labels.es?.text ?? labels.en?.text;
        hints[lang] = [];
        for (const h of list) {
          const o = typeof h === 'string' ? { t: h } : h;
          o.t = cleanText(o.t);
          need(norm(o.t) !== norm(lab) && !norm(lab).split(' ').includes(norm(o.t)) && !norm(o.t).split(' ').includes(norm(lab)), `clue "${o.t}" gives the word away (${lab})`);
          need(!o.type || isType(o.type), `unknown type ${o.type}`);
          if (!hints[lang].some((x) => norm(x.t) === norm(o.t))) hints[lang].push(o);
        }
        need(hints[lang].length >= 3, `${lang}: at least 3 clues`);
      }
      need(labels.es || spec.translatable === false, 'Spanish label is required');
      const nc = { id, labels, categories: [...new Set(spec.categories)].sort(cmp), hints };
      if (spec.translatable === false) nc.translatable = false;
      if (spec.difficulty !== undefined) {
        need(DIFFICULTIES.includes(spec.difficulty), 'difficulty must be 1, 2 or 3');
        nc.difficulty = spec.difficulty;
      }
      map.concepts.push(nc);
      message = `added ${id}`;
      break;
    }
    default: throw new Error('usage: edit.mjs show|label|categories|translatable|difficulty|add-hint|remove-hint|type|link|unlink|delete|merge|rename|clue-only|add <id> ...');
  }
  if (cmd !== 'merge') {
    const broken = similarProblems(map).filter((p) => !brokenBefore.has(p.link));
    need(!broken.length, `this would break similar words, unlink them first: ${broken.map((p) => `${p.link.from} ~ ${p.link.to} (${p.reason})`).join(', ')}`);
  }
  const line = (o) => JSON.stringify(o);
  writeFileSync(join(dir, 'concepts.jsonl'), [...map.concepts].sort((x, y) => cmp(x.id, y.id)).map(line).join('\n') + '\n');
  writeFileSync(join(dir, 'links.jsonl'), [...map.links].sort(cmpLinks).map(line).join('\n') + '\n');
  return `${message}. Now run: node scripts/words/compile.mjs`;
}

if (process.argv[1] && import.meta.url.endsWith(process.argv[1].replace(/\\/g, '/').split('/').pop())) {
  try { console.log(run(process.argv.slice(2))); } catch (e) { console.error(e.message); process.exit(1); }
}
