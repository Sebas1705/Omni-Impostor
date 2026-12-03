# Flow Catalog

Reference list of implemented flows, where they start, and where data/state lives.

## Flow 1: Authentication Boot + Login

- Entry: `feature/main/.../MainViewModel.kt` and `feature/login/.../LoginViewModel.kt`
- Domain: `domain/usescases/authentication/...`
- Data:
  - `data/authentication/...`
  - `data/repositories/.../AuthenticationRepository.kt`

Replication notes:

1. Splash checks persisted/remote auth state through domain use cases.
2. Login screen triggers Google sign-in use case and updates UI state via MVI intents.
3. Avoid calling Firebase SDK directly from feature modules.
4. `isEmailVerified` is a cached value: use `RefreshEmailVerifiedUseCase` to know the current state.
5. Never delete an account outside the confirmed flow in `feature/home/profile` (see `docs/cloud.md`).

## Flow 2: Settings Read/Write + Localization

- Entry: `feature/settings/.../AppSettingsViewModel.kt`
- Domain: `domain/usescases/settings/...`
- Data:
  - `data/datastore/.../SettingsPreferencesDataSource.kt`
  - `data/repositories/.../AppAppSettingsRepository.kt`

Replication notes:

1. Keep first-run language bootstrap in datastore defaults.
2. Expose one `ReadSettingsUseCase` flow and small focused update use cases.
3. Apply locale in app shell (`feature/main/.../AppNav.kt`), not per-screen: it hands the stored language to
   `AppCompatDelegate.setApplicationLocales` whenever the applied locales differ. This needs `MainActivity` to be an
   `AppCompatActivity` and `autoStoreLocales` in the app manifest (restores the language below API 33).
4. Keep table density override (`forceCompactTables`) in settings and provide it from app shell via CompositionLocal.

## Flow 3: Game Setup Persistence (Players/Categories/Mode)

- Entry: `feature/home/face/.../FaceViewModel.kt` + mode/categories dialogs
- Domain: `domain/usescases/game/...`
- Data:
  - `data/datastore/.../GamePreferencesDataSource.kt`
  - `data/repositories/.../GameSettingsRepository.kt`

Replication notes:

1. Keep setup state in datastore so dialogs and face screen stay synchronized.
2. Use one read use case plus focused update use cases to avoid large mutation APIs.
3. Keep enum/string mapping in mappers, not in feature layer.
4. A new setting needs a field in `GamePreferences.proto`, a default in `GameDefaultsMigration` and a fallback in
   `GameMapper` for stores written before it existed (`difficulty` reads as `Any` there).
5. Word difficulty (`WordDifficulty`: Any, Easy 1, Normal 1-2, Hard 2-3) is chosen in the Mode setup. The card counts
   the words with `ReadWordPoolUseCase` and is only shown when every word of the selected categories is rated.
6. Impostor kind (`ImpostorKind`: Clue, SimilarWord) is chosen in the Mode setup and stored as `impostor_kind`. The
   selector is only shown when at least 20 words of the selected categories have a similar word (`WordPool`), and
   Similar Word needs 4 players. While it is shown, the switches it replaces (know each other, number of impostors) are
   hidden for Similar Word; their stored values are kept. `ObserveImpostorKindUseCase` gives the kind the next round will
   really use, for the home summary and to hide the impostor help setting.

## Flow 4: Opendb Trivia Fetch

- Entry: feature that requests trivia questions (if enabled)
- Domain: `domain/usescases/opendb/.../GetTriviaTenQuestionsUseCase.kt`
- Data:
  - `data/retrofit/.../OpendbApiDataSource.kt`
  - `data/repositories/.../OpendbRepository.kt`

Replication notes:

1. Keep DTO handling in data layer.
2. Domain use case should expose only the operation contract.
3. Debug/release networking differences stay in retrofit variant modules.

## Flow 5: Analytics Event + User Property Logging

- Entry: any ViewModel intent side effect
- Domain: `domain/usescases/analytics/...`
- Data:
  - `data/analytics/...`
  - `data/repositories/.../AnalyticsRepository.kt`

Replication notes:

1. Keep event names/properties centralized in analytics config.
2. Fire analytics from ViewModel side effects, not composables.
3. Avoid blocking UI work with analytics dispatch.
4. `game_end` (`LogGameEndUseCase`, sent by `OfflineGameViewModel` when a round reaches its result) carries
   `difficulty` and `impostor_kind` (the ones really played), `winner` and `rounds` (votes held). Enum names and numbers
   only: never player names or words.

## Flow 6: Default Words Load (concept map assets -> in-memory words)

- Entry:
  - `feature/debug/...` manual trigger
  - startup paths via ensure/import use cases
- Domain:
  - `domain/usescases/game/.../ImportDefaultGameWordsUseCase.kt`
  - `domain/usescases/game/.../SearchGameWordsUseCase.kt`
- Data:
  - `data/files/.../WordFileDataSource.kt` (reads `concepts.jsonl` and `links.jsonl`)
  - `data/files/.../graph/ConceptCompiler.kt` (compiles a language and categories into words)
  - `data/repositories/.../WordRepository.kt` (keeps the map and the compiled categories in memory)

Replication notes:

1. Read the map through `:data:files`, not hardcoded in domain/feature. Nothing is stored in the database; the
   Couchbase word collections only exist to delete what older versions saved.
2. Compile lazily per language and category and cache the result; a game only pays for the categories picked.
3. Keep the stats query path (`findByCategories` with no categories) rare: it compiles every category.
4. `similar` links of the map are not clues: they only fill `WordJson.similar` (spec section 20), which travels through
   `WordDoc` and `WordModel` to the Similar Word mode.

## Flow 7: Debug Diagnostics Console (Data/Quality/Performance/Device/History)

- Entry: `feature/debug/.../DebugToolsScreen.kt`
- ViewModel: `feature/debug/.../viewmodel/DebugToolsViewModel.kt`
- Domain:
  - `domain/usescases/game/.../words/GetWordsDbStatsUseCase.kt`
  - `domain/usescases/game/.../debug/GetDeviceDebugMetricsUseCase.kt`
  - `domain/usescases/game/.../debug/GetPerformanceDebugMetricsUseCase.kt`
  - `domain/usescases/game/.../debug/SaveDebugSnapshotUseCase.kt`
  - `domain/usescases/game/.../debug/ReadDebugSnapshotsUseCase.kt`
- Data:
  - `data/repositories/.../WordRepository.kt`
  - `data/repositories/.../DebugSnapshotRepository.kt`
  - `data/couchbase/.../DebugSnapshotDoc.kt`
  - `data/couchbase/.../DebugSnapshotCBDataSource.kt`

Replication notes:

1. Group metrics by tab to keep diagnostics scannable (data, quality, performance, device, history).
2. Record historical snapshots on each successful refresh for trend comparison.
3. Keep debug-only UI/actions in debug feature module.

## Flow 8: Language-aware Word Retrieval

- Entry: game runtime requests (`SearchGameWordsUseCase`)
- Domain:
  - `domain/usescases/game/.../SearchGameWordsUseCase.kt`
  - `domain/usescases/settings/.../ReadSettingsUseCase.kt`
- Data:
  - `data/repositories/.../IWordRepository.kt`
  - `data/repositories/.../WordRepository.kt`

Replication notes:

1. Words are compiled per language (`es`, `en`) from the concept map; an unknown language falls back to `es`.
2. Resolve active language from settings preference before querying words.
3. Clues are a ranked list of 3 to 8 items with an optional `reveal` digit per clue.
4. Keep category mapping resilient when converting compiled words into domain models.
5. `SearchWordsUseCase` applies the difficulty after the categories, over distinct concepts. `DifficultyPool.resolve`
   gives `Any` (and the case is logged) while some word of the selection is unrated, or when fewer than 20 words would
   remain; the setup screen uses the same class, so a stored choice never acts while its control is hidden.
6. The impostor kind is resolved first (`WordPool.resolveKind`: enough words with a similar word and 4 or more players,
   otherwise Clue, logged). Similar Word only draws words with a similar word, and the difficulty minimum is then counted
   over those words.

## Flow 9: Offline Round Runtime (Reveal -> Discussion -> Result)

- Entry: `feature/home/face/nav/.../design/HomeDesign.kt`
- Runtime dialog: `feature/home/face/nav/.../offline/OfflineGameScreen.kt`
- ViewModel: `feature/home/face/nav/.../offline/viewmodel/OfflineGameViewModel.kt`
- Domain:
  - `domain/usescases/game/.../SearchGameWordsUseCase.kt`

Replication notes:

1. Start the offline round from Face setup only after players/categories are configured.
2. Resolve one random word from selected categories before reveal phase starts.
3. Keep per-player reveal state isolated from discussion/voting state.
4. End round when all impostors are voted out, impostors force win, tie condition is met, or impostors guess the word.
5. Optional special roles (`PlayerRole.specials`: Blank, Jester, Detective) are chosen in the Mode setup, persisted in `GamePreferences.proto` (`enabled_roles`) and dealt by `RoleAssignment.assign`; Blank needs 2+ impostors, Jester and Detective need 5+ players, and at least two plain civilians always remain.
6. Voting out the Jester ends the round at once (`OfflineWinner.Jester`); only the Jester scores, and only their streak grows.
7. Similar Word rounds pick one similar word at start. Civilians and plain impostors must not be told apart before the
   result: the reveal card is built from `RevealCardData` (`RevealFace.SharedWord` for both, only the text differs), vote
   feedback never names the role, there is no word guess, no know-each-other or impostor count, and debug role labels are
   off. Blank, Jester and Detective keep their own cards. The result shows both words and there is no clue rating step.
   Anything new on the reveal, discussion or hand-off screens has to keep this.

## Flow 10: Offline Ranking Collection

- Entry: `feature/home/ranking/.../RankingScreen.kt`
- ViewModel: `feature/home/ranking/.../viewmodel/RankingViewModel.kt`
- Runtime writer:
  - `feature/home/face/nav/.../offline/viewmodel/OfflineGameViewModel.kt`
- Domain:
  - `domain/usescases/ranking/.../ReadOfflineRankingUseCase.kt`
  - `domain/usescases/ranking/.../RecordOfflineMatchResultUseCase.kt`
- Data persistence:
  - `data/couchbase/.../OfflineRankingEntryDoc.kt`
  - `data/couchbase/.../OfflineRankingEntryCBDataSource.kt`
  - `data/repositories/.../IOfflineRankingRepository.kt`
  - `data/repositories/.../OfflineRankingRepository.kt`

Replication notes:

1. Persist offline ranking by player with independent counters for civilian/impostor wins plus streak metrics (`currentStreak`, `bestStreak`).
2. Update ranking counters only when a round reaches final result.
3. Reset streak for non-winner players when a round result is recorded (including tie rounds).
4. Render offline ranking as a table sorted by total wins.
5. Persist user-selected table sort (column + direction) per screen using ViewModel `SavedStateHandle`.
