# Game expansion: difficulty, similar-word mode and special roles — design

Status: decisions taken 2026-11-29, ready to build · Date: 2026-11-29 · Platform: Android (Jetpack Compose) · Target: 1.6.0 (roles, difficulty) and 1.7.0 (similar word)

## Goal

Make a round feel different from game to game without touching the offline, pass-the-phone core:

1. **Word difficulty**: the group chooses how easy or obscure the secret word is.
2. **Similar-word mode** ("Undercover"): the impostor does not get a clue, but a *similar word* and does not know they are the impostor.
3. **Special roles**: Blank impostor, Jester and Detective on top of civilians and impostors.

Non-goals: online play, accounts, new fonts or palette, changes to ranking storage format, a new word source.

## What exists today (checked in code, 2026-11-29)

- A round is built in `OfflineGameViewModel.initialize`: one `WordModel` picked uniformly over concepts, then `impostorIndexes = players.shuffled().take(n)`. Impostors **know** they are impostors and read `clue[playerIndex % size]` (order from `ClueArrangement`). The README sentence "assigned a different word" is out of date: nobody gets a different word today.
- `GameModel` (DataStore, edited in `feature/home/face/mode`) holds `mode` (`Classic` / `Chaos`, which only decide the *number* of impostors), `impostors`, `discussionTimerSeconds`, `impostorsKnowEachOther`, `showNumOfImpostors`, `showImpostorsInResult`. Words compile **in memory on every launch** from `data/files/concepts` (`WordRepository`, `ConceptCompiler`), nothing is stored, so new fields on `WordJson`/`WordDoc`/`WordModel` need **no database migration**.
- The state keeps `impostorPlayerIndexes: Set<Int>`; roles are implied (in the set or not). Winner logic is `buildResultIfFinished` (votes, outnumbering, final duel) and `submitGuess` (an impostor guesses the word). Results are `Civilians`, `Impostors`, `Tie`.

## What the data can and cannot do (measured on `main`, 233f10c + #42)

| Fact | Consequence |
|---|---|
| 8,202 concepts, 6,265 links, **every link has weight 3** | Link weights say nothing about "how close" two words are. |
| Median in-degree is 0, p66 is 0, p90 is 1 (max 88); most clues are text hints, not links | The graph **cannot** tell a well-known word from an obscure one. Difficulty cannot be derived from it. |
| Close pairs the graph can offer today (same-category associations and children of one `broader` parent): **3 % of ES concepts, 4 % of EN** have at least one | A similar-word mode built on existing links would leave 96 % of the words out. |

So both data-driven features need **new reviewed data**, produced with the pipeline that already exists (AI proposes, an independent AI pass checks, the owner reviews, `scripts/words/proposals.mjs apply`; spec sections 8, 15 and 16). Roles need no data at all.

## A. Word difficulty

### Data
- New optional concept field `difficulty`: `1` everyday word almost everyone knows, `2` known but less common, `3` niche or specialised. One value per concept (language independent); the first review is made against a Spanish-speaking audience, the English side is spot-checked (decision 1).
- Proposal kind `difficulty`: `{"id","difficulty","why"}` in batches by category (a category lets the model compare words). Two independent AI passes; where they agree the value is accepted after an owner spot-check of a sample; **where they disagree the owner decides** (same shape as the clue-type review in spec section 16). The disagreement rate is measured after the passes, not assumed.
- `ConceptCompiler` and its Node twin `scripts/words/lib.mjs` emit `difficulty` per word, parity-tested on the shared fixture. `ConceptSourcesValidationTest` checks the value is 1 to 3, and the release check requires it on every concept once the data is complete (like `todo`).
- `compile.mjs` report: distribution per category and language, plus clue count by level, to spot categories with an empty level.

### Game
- `WordDifficulty { Any, Easy, Normal, Hard }` in `models`, stored in `GameModel` and DataStore (default `Any` = today's behaviour; add it in `GameDefaultsMigration` and `GameMapper`).
- Mapping: `Easy` = level 1, `Normal` = levels 1 and 2, `Hard` = levels 2 and 3, `Any` = all.
- `SearchWordsUseCase` filters on the level **after** the category filter. If the selection leaves fewer than 20 concepts the setup screen warns (shows the real count) and the round falls back to `Any` instead of failing; the case is logged.
- Setup UI: a chip row in the mode screen (`ModeDesign`) with the number of words available for the current categories.
- Visibility (as built): the control is shown, and the filter applied, only when every word of the selected categories
  is rated. With a partly rated selection a level would silently drop the unrated words.

### Calibration after release
Firebase Analytics event on game end with `difficulty`, `winner`, `rounds` (enums and numbers only, no names or words). Use it to move words between levels; ratings feed the same loop later.

## B. Similar-word mode

### Rules
- New setting `ImpostorKind { Clue, SimilarWord }`. It is **not** a value of `Modes`, because `Modes` only chooses the impostor count.
- In `SimilarWord` everyone sees the same kind of card ("Your word"). Civilians get the word, impostors get a **similar word** and do not know they are impostors. A "Clue" impostor with a similar word shown would be just a stronger clue, which `ClueHelp.High` already covers, so the unaware variant is the one that adds a new game.
- Rules that change: `impostorsKnowEachOther`, `showNumOfImpostors` and the clue-help setting do not apply and are hidden. The "impostor guesses the word" action is removed (nobody knows they are one); votes decide, as in `buildResultIfFinished`. The result screen shows both words.
- Minimum 4 players (3 players with 1 unaware impostor is a coin flip; decision 2).
- Interaction with roles: a Blank impostor gets no word and knows it (the classic "Mr. White"); Jester and Detective work as in section C.

### As built
- The selector is shown only when at least 20 distinct words of the selected categories have a similar word (the same
  minimum as difficulty). While it is hidden, a stored `SimilarWord` is kept but the round plays `Clue`. While it is shown
  with fewer than 4 players, `SimilarWord` is disabled with the reason; a round that ends up with fewer than 4 distinct
  names falls back to `Clue`.
- The kind is resolved before the difficulty, whose fallback is counted over the words the kind can use. The difficulty
  control still needs the whole selection rated.
- Vote feedback never says whether the voted player was an impostor, and debug role labels are off in this mode.
- Whether the impostors are named on the result screen still follows that setting; both words are always shown.
- The rules for the number of impostors are the same as with clues.

### Data
- New link type `similar`: symmetric, same category, "same family but clearly a different thing" (tiger/lion, tea/coffee, guitar/violin). Synonyms are **excluded**: descriptions of a synonym are indistinguishable, so nobody could ever be caught.
- Proposal kind `similar`: for each concept up to 3 target ids chosen **from the concepts of its categories** (the model sees the real ids, so it cannot invent words). Same two-pass plus owner review. Coverage is a measured acceptance criterion: report the percentage of concepts with at least one similar word per language; only those concepts are eligible in this mode.
- The compiler must **never use `similar` links as clues** (it would give the word away); the validator gets a test for that. Source validator: known link type, no self link, both ends label in the language.
- `WordJson`, `WordDoc`, `WordModel` gain `similar: List<String>` (labels, at most 3, best first). The round picks one at random at start.

### Ratings
Impostor clue ratings do not apply. First release skips the rating step in this mode. A later PR can rate the pair ("too different" / "too alike"), which needs a new Firestore collection and **rules change = production write: ask the owner first**.

## C. Special roles

### Roles and rules
`PlayerRole { Civilian, Impostor, Blank, Jester, Detective }`.

| Role | Gets | Wins when | Notes |
|---|---|---|---|
| Blank | No word and no clue, knows they are an impostor | The impostors win | Counts as an impostor in every count (`showNumOfImpostors`, `impostorsKnowEachOther`). Only with 2 or more impostors. |
| Jester | The word like a civilian | They are voted out (any round): the game ends at once, Jester wins alone | Counts as a civilian for outnumbering. New `OfflineWinner.Jester`. They know their role and try to look suspicious. |
| Detective | The word, plus one extra line: "One of these two is an impostor: A, B" | The civilians win | The pair holds exactly one impostor and one other player (never the Detective). Shown only on their card. |

Each role is optional (switches in setup) and appears at most once per round.

### Assignment
Pure function `assignRoles(playerCount, impostors, enabled, random): Map<Int, PlayerRole>`, unit tested as properties:
- Jester and Detective need 5 or more players; Blank needs 2 or more impostors.
- Special roles never take the last two plain civilians.
- Impostor count is unchanged by the Blank role (it is one of them).

### Code changes
- State: replace the stored `impostorPlayerIndexes` by `roles: Map<Int, PlayerRole>` and keep `impostorPlayerIndexes` as a derived property, so the 29 existing references (code and tests) stay valid. Persisted/rotation behaviour must be re-checked because the state is rebuilt from it.
- `RevealComponents`: the `isImpostor: Boolean` parameter becomes a role (label, icon and container colour per role, contrast checked against `ContrastTest`).
- `buildResultIfFinished`: add the Jester branch before the others; `recordRankingForWinner` needs a rule for the Jester winner. Today it passes only two winner sets (civilians, impostors) to `recordOfflineMatchResultUseCase` and a `Tie` gives nobody a win, so a Jester win needs a third set or a mapping onto the existing ones (decision 3: only the Jester scores).
- Rating step only lists impostors that actually received a clue.

## D. How the three combine

| | Clue impostor | Similar word | Blank | Jester | Detective | Difficulty |
|---|---|---|---|---|---|---|
| Clue impostor | n/a | exclusive | ok | ok | ok | ok |
| Similar word | exclusive | n/a | ok (no word) | ok | ok | ok |

## E. Shared changes
- `GameModel`: `difficulty`, `impostorKind`, `enabledRoles` (+ DataStore defaults and migration so existing installs keep today's game).
- Setup screen: three sections (difficulty chips, impostor kind, role switches) with rules disabled and explained when not available (players count, impostors count).
- Strings: `core_resources_*` keys in es and en for roles, reasons, help texts and the new results. Previews with `@UiModePreviews`.
- Docs: README feature table and the module/flow docs in `docs/ai/FLOW_CATALOG.md` in the same PRs; spec gets sections for `difficulty` and `similar`.

## F. Delivery plan (one PR each, each leaves the app shippable)

| # | PR | Needs owner |
|---|---|---|
| 1 | Roles refactor with **no behaviour change** (`roles` map, role-based reveal card), tests | review |
| 2 | Special roles: Blank, Jester, Detective, setup switches, result and ranking | decision 3 |
| 3 | Difficulty pipeline: field, proposals export/check/apply, compiler + parity, validator, report | none |
| 4 | Difficulty data: two AI passes, owner review of disagreements and a sample, apply | **review** |
| 5 | Difficulty in the game: setting, filter, setup UI, analytics event | none |
| 6 | Similar pipeline: link type, proposals, compiler (never a clue), validator, coverage report | none |
| 7 | Similar data: two AI passes, owner review, apply | **review** |
| 8 | Similar-word mode in the game | decision 2 |

**1.6.0** = PRs 1 to 5 (roles do not wait for data; difficulty ships once its data is reviewed, otherwise the setting stays hidden). **1.7.0** = PRs 6 to 8. Release flow as in 1.5.0: tag, internal track, then production; every tag, promotion and Firestore rules change is asked first.

## G. Testing
- Unit: `assignRoles` properties, every result branch (Jester, Blank, Detective pair), `SearchWordsUseCase` difficulty filter and fallback, DataStore migration from a 1.5.0 `GameModel`, compiler parity (Kotlin = Node) with the new fields, validators (`similar` never a clue).
- ViewModel tests extended for each role and for both impostor kinds.
- Emulator: full games in Spanish and English with each role, both impostor kinds, a 4-player and an 8-player group, rotation and process death during reveal and discussion, phone and tablet/foldable sizes, light/dark and the 3 contrast levels. A physical device before the release (still pending from 1.5.0).
- Not testable here: the real balance of the unaware-impostor mode. It needs playtests with groups; the analytics event helps afterwards.

## H. Risks
- **Review cost:** about 8,200 concepts per data kind. Mitigated by two AI passes and reviewing only disagreements plus a sample; the real figure is known after pass two and may force splitting the review by category.
- **Unaware impostor balance** (small groups, very close pairs): minimum players, no synonyms, playtest before 1.7.0.
- **Role complexity** in the setup screen: roles are off by default; explanations live next to each switch.
- **Ratings migration:** existing `clue_ratings` keys (`category_word_clue`) are untouched.

## Decisions (owner, 2026-11-29)

1. **Difficulty:** one value per concept, judged for a Spanish-speaking audience and spot-checked in English.
2. **Similar-word mode:** the impostor does not know they are one; minimum 4 players.
3. **Jester win in the ranking:** only the Jester scores a win; everyone else scores nothing (like a tie). This needs a third winner group in `recordOfflineMatchResultUseCase`.
4. **Special roles:** off by default, switched on in setup.
5. **Spanish names:** "Palabra parecida", "Bufón", "Detective", "Impostor en blanco" (English: Similar Word, Jester, Detective, Blank Impostor).
