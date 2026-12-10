# Concept map: detailed design

Status: phases 1 to 3 implemented, with open parts (see sections 12 to 14). Follows `word-model-study.md` (option C). Nothing in the app or the word files changes with this
document. The sizes quoted come from `data/concept-dry-run.md` (script `scripts/word-study/concept-dry-run.mjs`), the rules
can be tried with `scripts/word-study/concept-compile-prototype.mjs` on `concept-map-example/`.

## 1. Decisions this design implements

| Question | Decision |
|---|---|
| Shape of a word | One concept, at most 4 words, articles stay in the label (`The Hobbit`). Aliases go to a separate field, never in parentheses. |
| Model | Concept map: concepts (senses) with category tags, typed weighted links between concepts, plain-text hints as leaves. |
| Languages | **One map.** A concept carries a label per language. **Spanish (`es`) is mandatory**, every other language is optional. Looking for clues is filtered by language. |
| Synonyms as clues | Allowed, gated by a difficulty setting (impostor help). |
| Review | AI proposes, the owner reviews in batches. Proposals never reach the app until approved. |
| English-only words | The AI proposes a Spanish label; the owner reviews it. |

## 2. Entities and files

The two files are bundled into the app as they are (the `data:files` module adds `concepts/` as an assets directory) and
the app compiles the playable words from them on the device (section 6). Phase 1 first shipped generated flat files
(`{category}_{lang}.json`, `words_version.txt`); they were removed once the app read the graph directly.

```
data/files/concepts/
  concepts.jsonl      one concept per line, sorted by id
  links.jsonl         one link per line, sorted by from, to
```

JSON Lines keeps diffs and review batches line based, like the current one-entry-per-line files.

### 2.1 Concept (`concepts.jsonl`)

```json
{"id":"leon","labels":{"es":{"text":"León"},"en":{"text":"Lion","aliases":["Lions"]}},
 "categories":["animals"],
 "hints":{"es":[{"t":"Melena","type":"part","w":4},{"t":"Selva","type":"context"}],
          "en":[{"t":"Mane","type":"part","w":4},{"t":"Jungle","type":"context"}]}}
```

| Field | Type | Rules |
|---|---|---|
| `id` | string | Stable forever. `slug` of the Spanish label (`leon`; of the English one while the concept is `todo`); homonyms add a sense tag: `espacio~universo`, `espacio~casilla`. Pattern `^[a-z0-9]+(-[a-z0-9]+)*(~[a-z0-9]+(-[a-z0-9]+)*)?$`. Labels may change, the id never does (links and ratings point at it). |
| `labels` | map lang to label | `es` required (see `todo`). Other keys are ISO 639-1 codes. A concept without a label in a language is **not a word in that language** and cannot be a clue there. |
| `clueOnly` | bool | `true` for a generic topic word (`Historia`, `Space`): it stays as a clue of other concepts but is never a secret word. |
| `labels.<l>.text` | string | 1 to 4 words, no parentheses, not blank. This is what players see. |
| `labels.<l>.aliases` | string[] | Optional. Never shown. Used only to reject clues that give the word away. |
| `categories` | string[] | At least 1, each an existing category slug. A word belongs to every category where it fits; the first is the primary one. |
| `hints` | map lang to hint[] | Plain-text clues that are not concepts (yet). Per language, because text is language specific. |
| `kind` | `"thing"` (default) or `"topic"` | `topic` marks very general words (`Historia`, `Ciencia`, `Space`) that are labels of a topic more than things; they are valid targets of `broader` links but are reviewed before being a secret word. |
| `translatable` | boolean, default `true` | `false` marks a proper name (Spiderman, The Beatles): a language without its own label uses the text of another one, so no translation is needed; a language may still carry an explicit label (`Los Beatles`). Hints are still per language. |
| `todo` | string[] | Languages still missing while the concept is being completed, e.g. `["es"]` for a migrated English-only word. The release check fails if any concept has `todo`. |
| `status` | `approved` (default) / `proposed` | `proposed` = written by the AI, not reviewed. |
| `difficulty` | `1`, `2` or `3`, optional | How widely the word is known (section 19). One value per concept; absent while unrated. |

Hint: `t` (text, 1 to 3 words), `type` (default `association`), `w` (1 to 5, default 3), `status`.

### 2.2 Link (`links.jsonl`)

```json
{"from":"leon","to":"felino","type":"broader","w":4}
{"from":"casa","to":"hogar","type":"synonym","w":4}
{"from":"hogar","to":"casa","type":"synonym","w":4}
```

| Field | Rules |
|---|---|
| `from`, `to` | Concept ids. No self links. `(from,to)` is unique among clue links and among `similar` links, so a pair may carry one of each. |
| `type` | One of the clue types in 3 (default `association`), or `similar`, which is not a clue (section 20). |
| `w` | Integer 1 to 5, default 3. |
| `langs` | Optional. Restricts the link to some languages (`["en"]`); absent = every language where both concepts have a label. |
| `status` | `approved` (default) or `proposed`. |

## 3. Link semantics

**A link `from -> to` means: "the label of `to` is a good clue for `from`".** Direction is part of the meaning, so reverse
links are never implied. This is the fix for the study's finding that reversing links is right about half of the time
(`python -> snake` good, `donkey -> strength` bad): a reciprocal pair is two explicit links, like `casa <-> hogar`.

| Type | Meaning | Example | Reveal |
|---|---|---|---:|
| `association` | Loosely related (default, what all migrated clues start as) | `playa -> sombrilla` | 1 |
| `context` | Where, when or what for | `leon -> selva` | 1 |
| `part` | Part, feature or typical attribute | `leon -> melena` | 2 |
| `broader` | `to` is a more general kind of `from` | `leon -> felino` | 2 |
| `contrast` | Opposite or foil | `frio -> calor` | 2 |
| `synonym` | Same or near-same meaning | `casa -> hogar` | 3 |

There is one more link type, `similar`, which is **not** a clue and has none of the properties above: it says that two
concepts are similar words and is symmetric (section 20).

`reveal` is how much a clue tells the impostor. It drives the **impostor help** setting:

| Help level | Clues allowed |
|---|---|
| `low` | reveal 1 |
| `normal` (default) | reveal 1 to 2 |
| `high` | reveal 1 to 3 (synonyms too) |

Weight `w` says how good a clue is within its type (1 weak, 5 excellent). The score used to rank clues is
`w / 5 * hubFactor * ratingFactor`:

- `hubFactor = min(1, sqrt(8 / inDegree))` where `inDegree` is the number of clue links pointing at the target concept
  (`similar` links do not count). A concept
  used as a clue by 100 others (`store`, `history`) gets about 0.28, so it stops being a "good" clue. Text hints are not
  hubs (factor 1).
- `ratingFactor` is 1 until the ratings calibration (phase 3) fills it from `clue_ratings`.

### Several languages, one map

Links connect concepts, not strings, so one link serves every language. With two concepts `casa` (es *Casa*, en *House*) and
`hogar` (es *Hogar*, en *Home*), the single pair `casa <-> hogar` (synonym) is the synonym link of *casa/hogar* **and** of
*house/home*. Two words of one language that mean the same are two concepts joined by a `synonym` link, not one concept
with two labels (`aliases` only hold spellings the player should not be given as clues).

Language filtering: for language `L`, a clue from a link is offered only when the target has a label in `L` (and the link is
not restricted away from `L`). A concept with no English label is not a word in English and never appears as an English clue
(in the example, `tablero` has no `en` label, so `espacio~casilla -> tablero` is silently unusable in English; the compiler
reports it).

## 4. Hubs

The dry run found that, once a clue that is a word is turned into a link, hub concepts (10 or more incoming links) are only
109 EN / 117 ES and make up about 15 % of the clue slots. The hub factor only *reorders* a concept's clues. Because the app
gives an impostor `clue[playerIndex % size]`, reordering alone changes nothing; the policy is therefore:

1. Rank by score, keep at most 8.
2. While more than 4 clues remain, drop the ones scoring under 0.2 (a hub used as weak association).
3. Never go below 3. A concept that cannot reach 3 usable clues is reported and not emitted for that language/help level.

A later phase can make the runtime pick clues by weight instead of by index; the data does not need to change for that.

## 5. Categories

- `categories` is a set on the concept. Duplicated entries of one sense collapse into one concept; **homonyms stay separate
  concepts** with their own id and categories (`espacio~universo` in space and nature, `espacio~casilla` in board games).
- `adult_18_plus` stays a normal category tag in phases 1 and 2. The study suggested treating it as a content rating
  instead; that needs UI work and is an open question (section 10).
- Category candidates suggested by the graph (136 EN / 145 ES, about half right) enter as `proposed` and are reviewed.

## 6. Compiler: concept map to playable words

The app compiles on the device with `ConceptCompiler` (`data:files`), per language and category, the first time a game
asks for them; the result is kept in memory. `scripts/words/lib.mjs` (`compileAll`) is the Node twin used for reports and
tests, and `node scripts/words/compile.mjs` reports what would not play well. Both are checked against one shared fixture
(`scripts/words/fixtures/graph`, expected lists rewritten with `compile.mjs --golden`).

For each concept `C`, language `L` that `C` labels, and level `normal`:

1. Candidates: links from `C` whose target has an `L` label and that are `approved` and not restricted away from `L`, plus
   the approved `L` hints of `C`.
2. Keep those whose reveal is allowed at the level; drop any whose normalised text equals the label or an alias of `C` in `L`
   (a clue must not give the word away) and duplicates by normalised text.
3. Score, rank, cap (section 4).
4. Emit one flat entry `{word, clues, category}` for every category of `C`, plus the new field `conceptId`.

`similar` links take no part in these steps: they are never candidates and do not count towards `inDegree`. They only
fill the `similar` list of the entry (section 20).

Why a field per entry and one entry per category: existing ratings use the key `category_word_clue`, which therefore keeps
working for every migrated word and clue text; the extra field is ignored by today's parser (`ignoreUnknownKeys`).

**The app change in phase 1:** the round word is `words.random()` over entries, which counts a multi-category concept once
per selected category. `SearchWordsUseCase` now returns one entry per distinct `conceptId` (entries without one are never
merged), so the pick is uniform over concepts; `WordJson`, `WordDoc` and `WordModel` carry the nullable `conceptId`.

**Impostor help in the app (phase 2):** the compiler emits all clues up to level `high` and a parallel array `reveal`
(`"clues":["Jardín","Hogar"],"reveal":[1,3]`); the app filters by the setting. Old builds ignore `reveal`.

## 7. Validation (CI: `ConceptSourcesValidationTest`, `CompiledWordsValidationTest`)

On the source files: unique ids and id pattern; links reference existing concepts; no self or duplicate links; `es` label
present unless `todo` or `translatable: false`; label text 1 to 4 words and hint text 1 to 3 words, not blank, no parentheses, no separators (`「」|;`); categories exist
and are non-empty; weights 1 to 5; known link types; two concepts with the same label in a language must differ by a sense
tag; `difficulty`, when present, is 1, 2 or 3; every `(concept, language)` compiles to at least 3 clues at `normal`; `proposed` records are never compiled.
A `similar` link joins two different concepts that are not `clueOnly`, share a category, are both labelled in each
language of its `langs` (without `langs`, in at least one language) and are not synonyms: no `synonym` link between them
in either direction, no `synonym` hint of one that names the other, and no label or alias in common in a language.
`similar` is never the type of a hint (`SimilarLinkRules`, `SimilarLinkRulesTest`; `similarRules` in `lib.mjs`).
Release check: no `todo`. `CompiledWordsValidationTest` compiles the real map with the Kotlin compiler and checks the shape
of the words, and `ConceptCompilerParityTest` keeps the Kotlin and Node compilers equal, so both layers are covered.

## 8. Review workflow

1. A generator (AI-assisted, run by the owner or a session) writes proposal records into `data/files/concepts/proposals/`:
   Spanish labels (with translated clues) for English-only words, clue types, later category candidates, reverse-link
   suggestions and homonym disambiguation. Proposals live in their own files, so `concepts.jsonl` and `links.jsonl` only hold
   approved data (phase 2 therefore did not need the `status` field in the sources).
2. Records are grouped in batches of about 50 in one file per kind (`proposals/<kind>-<n>.jsonl`) with the evidence next to
   each (neighbours, source entries).
3. The owner accepts, edits or rejects each line. A small tool applies the decisions (`status` removed or the record
   deleted) and re-runs the validator.
4. Only `approved` data is compiled. Reverse-link suggestions follow the direction rule: `synonym` reverse always proposed,
   `association` reverse proposed for review, `broader` reverse never (specific to general is the good direction).

## 9. Migration (phase 1) and what the dry run measured

Algorithm: group entries per language by normalised word; entries that share at least one clue are one sense (merge, union of
clues), the rest are homonyms with separate ids; a clue that equals a single concept's label becomes a link (migrated links get
`langs: [<their language>]` so nothing is silently extended across languages), otherwise a hint; link type
`association`, `w` 3; everything migrated is `approved` because it is shipped data. Then pair English and Spanish concepts.

| Measure (dry run on v1.4.1 lists) | EN | ES |
|---|---:|---:|
| Entries today | 3,464 | 3,122 |
| Concepts after merging same-sense duplicates | 3,143 | 2,839 |
| of which homonyms | 60 | 62 |
| Links to a single concept / text-only hints | 4,661 / 10,714 | 4,374 / 9,659 |
| Clues pointing at a homonym (need disambiguation) | 126 | 154 |
| Pairs that are already reciprocal | 255 | 246 |

Pairing the languages: 721 EN concepts have an identical Spanish label and a shared category (auto-pair, which covers many
proper names), 11 need a look, and **2,411 English-only concepts need a proposed Spanish label** reviewed by the owner, about
48 batches of 50. The merged map would have about 5,250 concepts. Until an English-only concept is completed it carries
`todo: ["es"]`, keeps its English label, and compiles for English exactly as today.

Safety nets: the dry run proves no clue is lost (31,471 clues checked, 0 lost) and the migration must keep that check as a
test; the compiled flat files are diffed against the current ones and every difference is explained by the merge or by
phase 0 cleanups; word and clue text of unmerged entries stays identical so `clue_ratings` still match; the app is tested on
both emulators (es and en, upgrade from the current release thanks to the versioned import).

## 10. Open questions

1. `adult_18_plus`: keep as a category, or turn it into an audience attribute combined with normal categories?
2. `kind: "topic"` concepts (`Historia`, `Space`): keep them as selectable secret words, or only as clue targets?
3. Do links migrated from one language get extended to the others (`langs` removed) automatically after review, or one by one?
4. Third language: the schema allows it; adding one only means adding labels and hints. Not planned.
5. Where do the AI proposals run (owner machine, CI with a secret in Doppler)? The proposals contain no personal data.

## 11. Phases

| Phase | Work | App change |
|---|---|---|
| 1 | Migration script, `concepts/` source files, compiler, validator, uniform concept sampling, `conceptId` field | one line (sampling) |
| 2 | Link types and weights proposed and reviewed, ES labels for English-only words, impostor help setting with `reveal` | setting + clue filter |
| 3 | Ratings calibration (`ratingFactor` from `clue_ratings`, Wilson lower bound), runtime weighted clue pick, optional "similar word" modes | optional |

Limits: the dry-run figures use the v1.4.1 lists and string matching without lemmas; the hub constants (`8`, `0.2`) and the
reveal values per type are starting points to calibrate with reviewed data and ratings.

## 12. Phase 1 as built

| Piece | Where |
|---|---|
| Shared rules (ranking, caps, serialization) | `scripts/words/lib.mjs` |
| Report, fixture `--golden` / `--check` for CI | `scripts/words/compile.mjs` |
| Compiler on the device (port of `compileAll`) | `ConceptCompiler.kt` (data:files) |
| Kotlin equals Node on the shared fixture | `ConceptCompilerParityTest` |
| The one-off migration and the list comparison script | removed once the app read the graph |
| Source validator | `ConceptSourcesValidationTest` (data:files) |
| Uniform sampling test | `SearchWordsUseCaseTest` (domain:usescases:game) |
| CI | job `word_lists` in `validate.yml` |

Differences from the design found while building it:

- The clue cap is 8, not 6: with 6, merging duplicate entries dropped about 520 clues per language; with 8 only the hub
  floor drops anything (about 160 EN / 170 ES clues, mostly `alcohol`, `water`, `glass`). They stay in the sources as links or
  hints, so raising a weight brings them back.
- Several English senses of one word that all match the same Spanish sense are merged into one concept (a brand listed in
  two categories with different clues, for example `Puma`); otherwise the compiled list had the word twice.
- A clue with a parenthetical (`Hierbas (Anís)`) is split into two clues.

Result on the v1.4.1 lists after the phase 0 cleanup: 5,256 concepts (719 paired EN/ES, 2,116 Spanish only, 2,421 English
only with `todo: ["es"]`), 8,970 links, 20,736 hints, 0 clues lost (31,609 checked). Compared with the lists before, 594 EN
and 592 ES entries changed (merged duplicates and extra categories after pairing), 21 EN and 25 ES entries were added (a
paired word gained the categories of its other-language side), none removed.

## 13. Phase 2 as built

| Piece | Where |
|---|---|
| `reveal` digit per clue in the compiled lists (only written when some clue is not level 1) | `scripts/words/lib.mjs`, `WordJson`, `WordDoc` |
| Impostor help setting (low / normal / high), stored in DataStore | `ClueHelp`, Settings > Gameplay |
| Clue filter by help level (falls back to all clues when fewer than 3 remain) | `SearchWordsUseCase.selectClues` + `SelectCluesTest` |
| Proposal pipeline: export, check, review, apply | `scripts/words/proposals.mjs` |

When phase 2 was built the AI proposals (`data/files/concepts/proposals/`) were still waiting for review, so every clue was level 1
and the help setting had no visible effect. **That is no longer the case:** the owner reviewed and applied them (Spanish labels in
section 15, clue types in sections 16 and 17) and the proposal files were deleted. The rest of this section is the state at the
time of phase 2, kept as history; the figures below were superseded by the sections above.

What the proposals contained (written by sonnet subagents, validated by `proposals.mjs check`):

- **Spanish labels** for the 2,421 English-only concepts, with their clues translated. Applying all of them would give 1,170 new
  Spanish concepts and merge another 1,251 into Spanish-only concepts that already exist (the same word seen from both
  lists), leaving no `todo`. `check` flags 33 labels that cannot be applied blindly: the translation is already the label of
  another concept (e.g. `Fuerza`, `Batería`, `Mercurio`: homonyms that need a sense tag or a merge by hand) or two English words
  translate to the same Spanish one (`burger`/`hamburger`). The agents worked around some clashes with forced labels
  (`Energía física`, `Batería musical`, `Médico urólogo`); those are better fixed by merging. Labels over 3 words were shortened
  (`Estatua Libertad`, `Día del Planeta`).
- **Clue types**: 4,327 concept/language lines with 8,663 typed clues (2,667 broader, 2,598 part, 2,172 context, 1,194
  synonym, 32 contrast). This is far more than the conservative pass asked for; `context` and `part` are the weakest signals and the
  first to prune, `synonym` and `broader` are what the help level really needs. Note the reveal table makes `part` level 2, so
  `low` hides parts.

Checked at the time by applying the proposals in a scratch copy and reverting: the clue types alone compile, pass every validator and
change the lists only by adding `reveal`; the labels alone fail `ConceptSourcesValidationTest` (35 same-label concepts) and
the word validator, now `CompiledWordsValidationTest` (21 duplicate words), which is exactly what the 33 flagged labels would cause.

Tested on the emulator (Spanish, debug build with the clue type proposals applied in a scratch copy): the Settings > Gameplay chips render and persist, and
over 30 games the number of clues given matched the expected count for each word at low, normal and high (including the
fallback to all clues when fewer than 3 would remain).

## 14. Phase 3 as built

| Piece | Where |
|---|---|
| `ratingFactor` from player ratings (lower bound of the Wilson interval of the share of positive votes, neutral below 5 votes, floor 0.25) | `scripts/words/lib.mjs` |
| Download, import and report of `clue_ratings` | `scripts/words/ratings.mjs` (`ratings.jsonl` is the aggregated result) |
| Weighted clue draw at game start | `ClueArrangement` + `ClueArrangementTest` (feature:offlinegame) |
| Tooling tests, run in CI | `node --test scripts/words/words.test.mjs` |

- **Ratings.** The app only records a rating when the player finishes the rating screen, and ratings start positive (a player taps a
  clue to dislike it). A low factor is therefore a strong signal and a high one a weak one, which is why the factor floor is
  0.25 and the neutral zone starts at 5 votes. A clue that falls under the compile floor is dropped while 4 or more remain, so
  a disliked clue stops shipping instead of only moving down. `ratings.jsonl` does not exist yet: fetching the collection needs
  the owner's own Google credentials (the rules deny client reads), so that step is the owner's. The import maps a rating to a
  concept by word, category and clue text, and reports the documents that no longer match.
- **Weighted draw.** The clues of a word come ranked best first from the compiler. At game start the positions the impostors
  map to (`player % size`) are filled by a draw with weight `0.75^rank` without replacement; the rest keep their order. The
  screens and the rating still read `clue[player % size]`, so nothing else changed. Two impostors that share a position still
  share a clue, as before.
- **Not built:** the optional "similar word" impostor mode (the impostor receives a related concept instead of a clue). The
  product decisions were taken later (game expansion design, part B) and the existing links turned out to cover too few
  words, so it needs its own reviewed data (section 20). The mode was built afterwards and waits for that data.

## 15. Spanish labels reviewed and applied

The owner reviewed the Spanish label proposals together with the assistant and approved applying them, with these decisions:

- English words that mean the same in Spanish are **one concept**: the first English word keeps the label, the others become
  aliases of it and their clues are merged (equipaje = baggage + luggage; hamburguesa, fetiche, libertad, sartén, sirena,
  chincheta, tranvía, velocidad, reloj, Gorra Gatsby, satisfacción). Words that only look alike stay separate with their own label
  (spirit → Destilado, magician → Ilusionista, binder → Archivador, smoothie → Smoothie, the two learning platforms).
- `translatable: false` for proper names (see section 2.1). Proposals whose Spanish text equals the English one set it
  automatically; the label is then not stored twice.
- Left English-only for now: `hat` (Spanish `Sombrero` already exists with its own English label) and the second
  `Spiderman`. The typo `The Beetles` was folded into `The Beatles`.
- Applying labels renames ids that became homonyms to `<id>~<first category>` (23 ids) and links follow.

Result: 1,154 new Spanish concepts and 1,263 English words folded into existing Spanish ones, no concept left without Spanish
except the two above. Spanish went from 3,144 to 4,407 words (3,989 concepts), English from 3,484 to 3,531 entries (3,125
concepts). `proposals.mjs` gained `merge <from> <into>` and `prune`; the clue-type proposals were pruned of 1,909 typed clues
that no longer exist (6,754 remain; they were reviewed in section 16, and the new Spanish concepts were typed in section 17).
Checked on the emulator: upgrade from the previous build re-imports 7,938 words and a Spanish game with all categories sees
3,989 concepts.

## 16. Clue types reviewed and applied

Decisions taken with the owner: only the types that really give the word away are applied (**synonym, broader, contrast**); the
weaker `part` and `context` proposals (3,661 clues) were discarded, so those clues stay plain associations. The 3,093 remaining
proposals went through an independent second pass (four sonnet reviewers, strict, "when in doubt drop"): 2,535 kept, 527 dropped
(genres taken for categories such as `Katy Perry -> Pop`, brands taken for stores, derived forms of the same word such as
`Velocidad -> Rápido`), 31 retyped (mostly synonym to broader, e.g. `Gmail -> Email`).

Applied: 2,566 typed clues (1,933 broader, 618 synonym, 15 contrast) = 723 links and 1,843 hints. The compiled lists now carry a
`reveal` string on 2,561 entries (clue levels: 10,048 weak, 2,314 medium, 709 strong). 62 entries have fewer than 3 clues at
level normal and fall back to all their clues. Tested on the emulator in Spanish: at low and normal the number of clues given
matched the expected count for every word played. The impostor help setting now has a visible effect.

The new Spanish concepts were typed afterwards, see section 17.

## 17. Clue types of the new Spanish concepts

The 2,464 concept/language pairs that the label merge had created or changed (1,195 Spanish, 1,269 English) went through the same
two passes: four strict typing agents (779 typed clues) and two independent reviewers (7 dropped, 7 retyped, because the first pass
already used the strict definitions). Applied: 772 typed clues (540 broader, 227 synonym, 5 contrast) = 121 links and 651 hints; the
compiled lists were regenerated (78 entries have fewer than 3 clues at level normal and fall back to all of them). Validators and
tooling tests pass, and on the emulator the clues given at low help matched the expected count for every word played.

## 18. Phase 0 clues and professions_es reviewed

- The 87 entries with clues proposed in phase 0 (`phase0-review.md`) were reviewed with the owner and accepted as they are.
- `professions_es` had 28 entries that were not professions. Decided with the owner: Blogger, Podcaster and Youtuber also join
  `social_media_and_streamers`; TikToker, Instagrammer, Redditor and Troll de internet move there; eight hard-to-guess ones
  were deleted (Facebooker, Snapchatter, Twittero, Pinterest user, Tumblr user, Stack Overflow user, GitHub contributor, LinkedIn
  influencer); seven crime roles (Cibercriminal, Corrupto, Extorsionista, Lavador de dinero, Narcotraficante, Secuestrador,
  Terrorista internacional) move to `adult_18_plus`; Mercenario, Espía cibernético, Hacker, Influencer, Streamer and Vlogger stay.
  `professions_es` now has 152 words, `social_media_and_streamers_es` 87 and `adult_18_plus_es` 138.
- The generic clue `Expansión` was removed from the 14 Spanish video game entries that had it (links to the concept `expansion`); it stays on Big Bang, Energía Oscura, Gigante Roja and Adquisición, where it means something. Their clue order changed slightly because the concept has fewer incoming links now.

## 19. Word difficulty

Design: [game expansion](../../designs/2026-11-29-game-expansion-design.md), part A. The graph cannot tell a well-known word
from an obscure one (every link has the same weight and most concepts have no incoming link), so difficulty is reviewed data.

| Level | Meaning |
|---|---|
| 1 | Everyday word that almost everyone knows. |
| 2 | Known, but less common. |
| 3 | Niche or specialised. |

One value per concept, whatever the language: it is judged for a Spanish-speaking audience and spot-checked in English.
A word is rated in its primary (first) category, next to its neighbours. Clue-only concepts are never secret words and are
not rated. Both compilers emit `difficulty` on the words of a rated concept and drop any other value.

Review flow:

1. `node scripts/words/proposals.mjs export difficulty <inDir>` writes the unrated concepts, one category per batch
   (`difficulty-<category>-NNN.in.jsonl`).
2. Two independent AI passes answer each batch with `{"id","difficulty","why"}` lines, each pass in its own folder, in files
   with the same name without `.in`.
3. `proposals.mjs compare <passA> <passB> <outDir>` writes `difficulty-agreed.jsonl` and `difficulty-disputed.jsonl` and
   prints the disagreement rate.
4. The owner spot-checks the agreed values (`proposals.mjs sample <outDir>/difficulty-agreed.jsonl 100`) and writes a
   `difficulty` on every disputed line (`proposals.mjs review` shows both answers). A line without one cannot be applied.
5. `proposals.mjs apply <outDir>/difficulty-agreed.jsonl <outDir>/difficulty-disputed.jsonl`, then
   `node scripts/words/compile.mjs`, which reports words and average clues per level in every list.

Later corrections use `edit.mjs difficulty <id> <1|2|3|none>`. Every concept has been rated since batch 7, and CI requires it
with `compile.mjs --require-difficulty`, so a new playable concept needs its level in the same change.

In the game the difficulty setting is offered, and applied, only when every word of the selected categories (in the
current language) has a level; with any of them unrated it stays hidden and every word is played. With fewer than 20
words at the chosen level the round also uses every word, and the setup screen says so.

## 20. Similar words

Design: [game expansion](../../designs/2026-11-29-game-expansion-design.md), part B. In the similar-word mode the
impostor receives a word of the same family instead of a clue. The existing links cover only a few percent of the words,
so this is reviewed data of its own. The pipeline, both compilers and the game mode exist; **no similar link has been
added yet**, so the mode stays hidden. It appears for a category selection once at least 20 of its words have a similar
word, and only those words are played in it.

A similar word is *of the same family but clearly a different thing*: tiger and lion, tea and coffee, guitar and violin.
Synonyms are excluded, since nobody could be caught describing one.

### 20.1 Data and compiled words

```json
{"from":"leon","to":"tigre","type":"similar","w":5}
```

- The relation is symmetric: one link makes each concept a similar word of the other. The direction records who chose:
  `from` listed `to`. When both chose each other there are two links, each with the weight of its own side.
- `w` keeps the order of the choices (5 first, then 4, then 3). `langs` and `status` work as in other links.
- A `similar` link is never a clue and never changes the in-degree (hub factor) of a clue. A pair may also have a clue
  link, which keeps working as before.
- Each compiled word carries `similar`: the labels, in the language, of **at most 3** similar words, best first: the ones
  the concept chose, then the ones that chose it, each group by weight and then label. Targets that are not `approved`,
  are `clueOnly`, have no label in the language or are written like the word itself are left out. The field is omitted
  when empty (`WordJson.similar` is then an empty list).
- `node scripts/words/compile.mjs` reports the percentage of playable concepts with at least one similar word per
  language. Only those words are eligible for the mode.

### 20.2 Review flow

1. `node scripts/words/proposals.mjs export similar <inDir> [size]` writes, one category per batch, the words that have not
   chosen yet (`similar-<category>-NNN.in.jsonl`) and next to each batch `similar-<category>-NNN.candidates.jsonl` with the
   real ids of the concepts of the categories involved. `exclude` on a word lists the candidates it cannot take (synonyms,
   no shared language).
2. Two independent AI passes answer each batch with `{"id","similar":["<id>",...],"why"}` lines: up to 3 ids from the
   candidates, best first, `[]` when nothing fits. Each pass uses its own folder, in files with the same name without
   `.in`. `proposals.mjs check <files>` rejects invented ids and anything that breaks section 7.
3. `proposals.mjs compare <passA> <passB> <outDir>` compares **pairs**: a pair found by both passes is agreed even when
   each listed it under the other word. Only words answered by both passes are compared. It writes `similar-agreed.jsonl`
   and `similar-disputed.jsonl` and prints the disagreement rate.
4. The owner spot-checks the agreed rows (`proposals.mjs sample <outDir>/similar-agreed.jsonl 100`) and decides every
   disputed row (`proposals.mjs review` shows who proposed what): add `"similar":[...]` with the candidates to accept, at
   most `free` of them, or `[]`. A row without it cannot be applied.
5. `proposals.mjs apply <outDir>/similar-agreed.jsonl <outDir>/similar-disputed.jsonl` (agreed first, so those rank first;
   not in the same run as label proposals), then `node scripts/words/compile.mjs`.

A word answered with `[]` leaves no mark, so a later export offers it again.

### 20.3 Corrections

`edit.mjs link <from> <to> similar` adds one (refused when it breaks a rule or `<from>` already chose 3) and
`edit.mjs unlink <a> <b> similar` removes the relation in both directions; `unlink` without the type only removes a clue
link. `rename` and `delete` carry or remove the links. A command that would invalidate a similar link (categories,
clue-only, a synonym type, a label) is refused until it is unlinked. Merging concepts, and applying label or clue type
proposals, drop the similar links that stop being valid and list them.

## 21. Difficulty batch 1 reviewed and applied

Animals, food and drinks, home and furniture and professions: 947 concepts, including those of other primary categories
that also belong to one of the four, so each of the four lists is fully rated in both languages. Two independent AI passes
agreed on 860 and disagreed on 87 (9.2 %, only one by two levels). The owner accepted a suggested value for every
disputed concept without changing any, and the agreed values as proposed.

| List (es and en) | Level 1 | Level 2 | Level 3 |
|---|---|---|---|
| `animals` | 141 | 33 | 25 |
| `food_and_drinks` | 149 | 56 | 43 |
| `home_and_furniture` | 212 | 37 | 8 |
| `professions` | 186 | 50 | 7 |

Applying also gave `metamorphosis` its sense tag (`metamorphosis~science-biology`): its Spanish label matches that of the
book *La Metamorfosis*. 7248 concepts are still unrated.

## 22. Difficulty batch 2 reviewed and applied

Movies and series, music, nature and weather, sports and transport: 1021 more concepts, chosen as in batch 1 so that each
of the five lists is fully rated in both languages. Two independent AI passes agreed on 906 and disagreed on 115
(11.3 %). The owner accepted a suggested value for every disputed concept without changing any, and the agreed values as
proposed.

| List (es and en) | Level 1 | Level 2 | Level 3 |
|---|---|---|---|
| `movies_and_series` | 100 | 68 | 5 |
| `music` | 115 | 88 | 36 |
| `nature_and_weather` | 139 | 45 | 30 |
| `sports` | 113 | 57 | 31 |
| `transport` | 138 | 52 | 12 |

6227 concepts are still unrated.

## 23. Difficulty batch 3 reviewed and applied

Brands, celebrities, cities and landmarks, geography and video games: 899 more concepts, chosen as in the earlier batches
so that each of the five lists is fully rated in both languages. Two independent AI passes agreed on 766 and disagreed on
133 (14.8 %). The owner accepted a suggested value for every disputed concept without changing any, and the agreed values
as proposed.

| List (es and en) | Level 1 | Level 2 | Level 3 |
|---|---|---|---|
| `brands` | 127 | 39 | 6 |
| `celebrities` | 119 | 52 | 10 |
| `cities_and_landmarks` | 113 | 42 | 14 |
| `geography` | 146 | 74 | 16 |
| `video_games` | 26 | 64 | 81 |

5328 concepts are still unrated.

## 24. Difficulty batch 4 reviewed and applied

Apps and platforms, internet and memes, social media and streamers, superheroes and comics, and technology: 943 more
concepts, chosen as in the earlier batches so that each of the five lists is fully rated in both languages. Two independent
AI passes agreed on 816 and disagreed on 127 (13.5 %). The owner accepted a suggested value for every disputed concept
without changing any, and the agreed values as proposed.

| List (es and en) | Level 1 | Level 2 | Level 3 |
|---|---|---|---|
| `apps_and_platforms` | 76 | 51 | 49 |
| `internet_and_memes` | 41 | 46 | 68 |
| `social_media_and_streamers` | 92 | 44 | 43 |
| `superheroes_and_comics` | 111 | 89 | 49 |
| `technology` | 121 | 67 | 35 |

4385 concepts are still unrated.

## 25. Difficulty batch 5 reviewed and applied

Anime, art and design, books and literature, history, and mythology and fantasy: 981 more concepts, chosen as in the
earlier batches so that each of the five lists is fully rated in both languages. Two independent AI passes agreed on 845 and
disagreed on 136 (13.9 %), one of them by two levels. The owner accepted a suggested value for every disputed concept
without changing any, and the agreed values as proposed.

| List (es and en) | Level 1 | Level 2 | Level 3 |
|---|---|---|---|
| `anime` | 26 | 56 | 100 |
| `art_and_design` | 67 | 67 | 21 |
| `books_and_literature` | 97 | 70 | 8 |
| `history` | 147 | 103 | 29 |
| `mythology_and_fantasy` | 103 | 78 | 65 |

3404 concepts are still unrated.

## 26. Difficulty batch 6 reviewed and applied

Board games and tabletop, fashion and clothing, health and medicine, kitchen and cookware, and stores and retail: 950 more
concepts, chosen as in the earlier batches so that each of the five lists is fully rated in both languages. Two independent
AI passes agreed on 804 and disagreed on 146 (15.4 %). The owner accepted a suggested value for every disputed concept
without changing any, and the agreed values as proposed.

| List (es and en) | Level 1 | Level 2 | Level 3 |
|---|---|---|---|
| `board_games_and_tabletop` | 73 | 38 | 59 |
| `fashion_and_clothing` | 124 | 51 | 15 |
| `health_and_medicine` | 162 | 65 | 9 |
| `kitchen_and_cookware` | 106 | 58 | 27 |
| `stores_and_retail` | 113 | 68 | 52 |

2454 concepts are still unrated.

## 27. Difficulty batch 7 reviewed and applied

The last 15 categories, 2454 concepts, so every list is now fully rated in both languages. Two independent AI passes, each
split in three groups, agreed on 1983 and disagreed on 471 (19.2 %), always by one level. The owner accepted a suggested
value for every disputed concept without changing any, and the agreed values as proposed.

| List (es) | Level 1 | Level 2 | Level 3 |
|---|---|---|---|
| `adult_18_plus` | 124 | 66 | 31 |
| `business_and_finance` | 105 | 41 | 17 |
| `cars_and_motorsport` | 100 | 64 | 18 |
| `culture_and_traditions` | 79 | 53 | 22 |
| `emotions_and_feelings` | 96 | 64 | 11 |
| `holidays_and_celebrations` | 119 | 35 | 21 |
| `office_and_stationery` | 105 | 56 | 9 |
| `politics_and_law` | 99 | 52 | 21 |
| `school_and_education` | 150 | 36 | 8 |
| `science_biology` | 91 | 63 | 33 |
| `science_chemistry` | 63 | 71 | 69 |
| `science_physics` | 49 | 87 | 57 |
| `space_and_astronomy` | 65 | 61 | 63 |
| `travel_and_tourism` | 123 | 32 | 9 |
| `values_and_ethics` | 104 | 56 | 8 |

No concept is unrated: `compile.mjs --require-difficulty` passes.
