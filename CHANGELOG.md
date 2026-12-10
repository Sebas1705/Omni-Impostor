# Changelog

All notable changes to Omni-Impostor are documented here.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [v1.6.0] - 2026-12-10

### Added (word difficulty)
- The game setup offers a word difficulty: Any, Easy, Normal or Hard. The words of every category are rated. If fewer than 20 words of the selected categories match the level, every word is used.

### Added (special roles)
- Three optional roles, each at most once per round: Blank impostor (no word and no clue; 2 or more impostors), Jester (plays as a civilian but wins only if voted out; 5 or more players) and Detective (told two players, one of them an impostor; 5 or more players).

### Added (similar word mode, not offered yet)
- The code of an impostor kind where impostors get a word of the same family. It stays hidden until similar words are added to the word map.

### Fixed (app language)
- The language chosen in the app survives rotating the device, other configuration changes and restarting the app. It used to fall back to the system language after a rotation until the setting was changed again.

### Fixed (offline role reveal)
- The revealed card no longer stays shifted up: on tablets in landscape its icon and role title ended up behind the top bar. The card now only lifts while it is dragged, with the swipe distance measured in dp instead of raw pixels, and the face is centred in the card.
- On short cards with a large font (a phone in landscape) the face drops the decorative icon and, if it still does not fit, scrolls and shows an arrow.

<!-- Release notes generated using configuration in .github/release.yml at v1.6.0 -->

## What's Changed
### Features
* feat(offlinegame): add Blank, Jester and Detective roles by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/45
* feat(words): rate the difficulty of four categories by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/52
* feat(words): rate the difficulty of five more categories by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/53
* feat(words): rate the difficulty of five more categories by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/54
* feat(words): rate the difficulty of five more categories by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/55
* feat(words): rate the difficulty of five more categories by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/56
* feat(words): rate the difficulty of five more categories by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/57
* feat(words): rate the difficulty of the last fifteen categories by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/58
### Documentation
* docs(words): mark the label and clue type proposals as applied by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/42
* docs(design): difficulty, similar-word mode and special roles by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/43
### Bug fixes
* Add English privacy policy, fix offline rating submit, update version defaults by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/24
* fix(app): keep the chosen language across configuration changes by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/46
* fix(offlinegame): keep the revealed role card below the top bar by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/47


**Full Changelog**: https://github.com/Sebas1705/Omni-Impostor/compare/v1.5.0...v1.6.0
## [v1.5.0] - 2026-11-29

### Changed (concept graph at runtime)
- The app now reads the concept map directly (`concepts.jsonl` and `links.jsonl` are bundled as they are) and compiles the playable words on the device, per language and category, the first time a game needs them. The pre-generated word lists, `words_version.txt` and the copy of the words stored in the database are gone: editing a concept is enough, nothing needs regenerating. Words an earlier version stored on the device are deleted on the first launch.
- A unit test suite keeps the Kotlin compiler equal to the Node one (`ConceptCompilerParityTest` against a shared fixture) and checks the shape of the compiled words (`CompiledWordsValidationTest`): at most 4 words, at least 3 distinct clues, no clue equal to the word, no stray separators, no duplicates in a category.

### Changed (Spanish professions)
- Spanish professions list cleaned: social network roles moved to the social media category, hard-to-guess ones removed, crime roles moved to the +18 category.

### Added (clue types)
- About 2,500 clues are now typed as synonym, more general category or opposite, so the "Impostor help" setting changes which clue the impostor gets: low and normal hide synonyms, low also hides the more general categories.

### Added (more Spanish words)
- About 1,150 words that only existed in English are now also available in Spanish, and about 1,260 English synonyms were folded into the Spanish word they translate to (one word, one concept). Proper names are flagged as not translatable.

### Fixed (database)
- Replacing the stored words when the bundled lists change really deletes the old ones now (`deleteAll` and `deleteByParam` never purged anything).

### Added (clue quality)
- The clue an impostor gets is now a weighted draw over the word's ranked clues (best ranked clues are likelier, every impostor still gets a different one) instead of always the first ones. Player ratings can feed the ranking: `scripts/words/ratings.mjs` imports the `clue_ratings` counters and `compile.mjs` lowers the weight of clues players dislike.

### Added (impostor help)
- New setting "Impostor help" (low, normal, high) in Settings > Gameplay: it decides how much the clue given to the impostor may give the word away. Every clue now carries a reveal level (1 weak, 2 medium, 3 strong, such as a synonym); high allows all of them, normal hides the strongest, low only the weakest. A word with fewer than 3 clues at the chosen level gives all of its clues instead.

### Changed
- The words now come from a concept map (`data/files/concepts`): a word that fits several categories is one concept instead of several copies, and the game picks the round word uniformly over concepts, so it is no longer twice as likely when two of its categories are selected. Words and clues stay the same for players apart from merged duplicates; the new `conceptId` field is ignored by older builds.

### Fixed
- Word lists: 78 clues that gave the secret word away to the impostor were removed, 7 glued clues were split, 4 duplicate words were merged, aliases were moved out of parentheses and about 85 entries with too few clues got new ones. Existing installs receive them with the next update, since the app compiles the words from the concept map.
- Submitting clue ratings while offline no longer leaves the rating screen waiting forever, and tapping Submit twice no longer queues the ratings twice.
- The privacy policy now has an English version and uses the app name Omni-Impostor.

<!-- Release notes generated using configuration in .github/release.yml at v1.5.0 -->

## What's Changed
### Features
* ci: run heavy Android jobs on the PC runner when it is free by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/29
* feat(words): generate the word lists from a concept map (phase 1) by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/27
* feat(words): impostor help setting and review proposals (phase 2) by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/28
* feat(words): rating calibration and weighted clue draw (phase 3) by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/30
* chore(words): remove the unused words-version setting by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/41
### Documentation
* docs(words): word collection study and concept map design by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/26
* docs(words): migration report, word map viewer and correction tool by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/31
* feat(words): audit pass over the concept map and about 900 new words by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/32
* feat(words): English labels and clues for the Spanish-only concepts by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/33
* fix(words): fold Whiteboard Marker into Marker, name the footballer Football Player by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/34
* feat(words): 4-word labels, clue-only topic words and a second round of new words by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/35
* feat(words): third round of 651 new words by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/36
* feat(words): fourth round of 640 new words by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/37
* feat(words): fifth round of 650 new words by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/38
* feat(words): sixth round of 720 new words by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/39
* feat(words): compile the concept map on the device by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/40
### Bug fixes
* fix(words): clean the word lists, validate them and replace stored words when they change by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/25


**Full Changelog**: https://github.com/Sebas1705/Omni-Impostor/compare/v1.4.1...v1.5.0
## [v1.4.1] - 2026-11-01

### Fixed
- The Play tab (and Profile and Ranking) no longer stays on an endless spinner after updating from an older version. The loading flag was switched on from `onInit()`, which 1.4.0 posts to the main thread; with the saved game setup already cached, the first load finished before it ran and the spinner was then turned back on for good. It is now set in the constructor.

<!-- Release notes generated using configuration in .github/release.yml at v1.4.1 -->

## What's Changed
### Bug fixes
* fix: stop the Play tab spinning forever after an update by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/23


**Full Changelog**: https://github.com/Sebas1705/Omni-Impostor/compare/v1.4.0...v1.4.1
## [v1.4.0] - 2026-11-01

### Added
- Delete account in the Profile screen (es and en): confirmed, asks for the password or the Google account again when Firebase requires a recent sign-in, and is hidden for guests. Public page in docs/account-deletion.html for Google Play's data deletion section; the privacy policy now covers accounts and deletion.
- Google Play automation, off until the repository variable `PLAY_TRACK` is set: a `v*` tag uploads the AAB, R8 mapping and release notes (en and es, all 10 listing locales, within Play's 500 characters) to that track as a draft, and `play-promote.yml` promotes between tracks and changes the rollout share. Setup in docs/play-release.md.

### Fixed
- Email verification now works inside the session: the app reloads the user from the server before checking, instead of reading a cached value that said "not verified" after the link was clicked. The splash does the same, with a 3 s limit.
- The verification panel's Cancel no longer deletes the account, which could already be verified. It signs out and is now labelled "Back to login".
- Recreating the Activity (for example rotating the device) on the verification panel no longer signs the user out behind the panel, which left every check and resend failing.

### Changed
- Tags no longer need a version bump: release builds take `versionName` from the tag and `versionCode` from `git rev-list --count HEAD`. `app/build.gradle.kts` only keeps the defaults of local builds.
- The release moves the entries under `Unreleased` into the new version section instead of dropping them.
- `release.yml` and `build-release-apk.yml` build the commit of the tag even when run by hand (they built `main`).
- `scripts/new-release.ps1` and `scripts/release-tag.ps1` take `-Version 1.4.0` and create semantic tags (they created `vYYYY.MM.patch`).

<!-- Release notes generated using configuration in .github/release.yml at v1.4.0 -->

## What's Changed
### Features
* ci: upload tagged releases to Google Play by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/21
### Bug fixes
* fix: make email verification work, keep Cancel safe, add account deletion by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/22


**Full Changelog**: https://github.com/Sebas1705/Omni-Impostor/compare/v1.3.0...v1.4.0
## [v1.3.0] - 2026-10-30

<!-- Release notes generated using configuration in .github/release.yml at v1.3.0 -->

## What's Changed
### Features
* Prepare release 1.3.0 by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/20
### Documentation
* docs: add app screenshots to README by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/16
### Bug fixes
* fix: keep personal data out of release logs; DataStore defaults via migrations by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/18
* fix: run onInit after construction, make coverage real, deflake offline game test by @Sebas1705 in https://github.com/Sebas1705/Omni-Impostor/pull/19

## New Contributors
* @Sebas1705 made their first contribution in https://github.com/Sebas1705/Omni-Impostor/pull/1

**Full Changelog**: https://github.com/Sebas1705/Omni-Impostor/compare/v1.2.0...v1.3.0
## [1.3.0] - 2026-10-30

### Security
- Release builds strip `Log.v`/`Log.d`/`Log.i` with an R8 `-assumenosideeffects` rule (warnings and errors are kept).
- Logs no longer contain personal data: the password-reset log no longer prints the email, MVI intent logs no longer dump the intent payload (credentials typed on the login screen), analytics logs print the bundle key count instead of its values and no longer print user-property values, and the (disabled) FCM service no longer logs the registration token.

### Added
- Intermediate builds: every push to develop builds the Dev release APK and distributes it to testers with Firebase App Distribution (distribute.yml; setup in docs/firebase-distribution.md).
- Unit tests for `OfflineGameViewModel` (reveal, timer, voting, guess, setup, rating).
- Unit tests guarding WCAG AA contrast of every color scheme and one distinct icon per category.
- `jacocoMergedReport` merges every module's unit-test coverage into `build/reports/jacoco/merged`, and the validate workflow posts the total line coverage in the job summary.

### Changed
- Visual refresh of the whole app (same palette and fonts): home/setup, categories, players and mode screens; reveal, discussion, result and rating screens; ranking and profile; settings, login and splash. Shared spacing/elevation tokens and base components (`AppCard`, `SectionHeader`, `StatusChip`, `PrimaryActionButton`) in `core/ui`.
- Discussion timer shows urgency in the last 30 s and 10 s and a clear "time is up" state; the result screen highlights the winner.
- Medium-contrast light theme: darker secondary/tertiary containers so their text meets WCAG AA.
- Each word category now has its own, more fitting icon.

### Fixed
- `coverageUnitTestAll` never ran any test (locally or in CI): the per-module `jacocoTestReport` looked up `testDebugUnitTest` before Android had created it, so every report was skipped with no execution data.
- `MVIBaseViewModel.onInit()` ran inside the base constructor, before the subclass's injected dependencies were assigned (Profile, Face and Ranking ViewModels override it). The hook is now posted to the main dispatcher and runs once the ViewModel is fully constructed.
- `OfflineGameViewModelTest` no longer busy-waits on the real `Dispatchers.IO` with `Thread.sleep`: the ViewModel takes its IO dispatcher as a constructor parameter and the test runs it on the shared test scheduler, so it is deterministic.
- Settings and game-setup defaults are now written by DataStore migrations before the first read. They were written fire-and-forget from the data sources' `init` on a detached `Dispatchers.IO` scope, so the first read could see uninitialised values (0 volume, empty language, no players) and failures were silently swallowed.
- Texts built outside the UI (e.g. "Player3 starts the discussion.", login and profile messages) now follow the language chosen in the app instead of the system language.
- Bottom navigation labels (Play, Ranking, Profile) are now translated; they were hardcoded in English.
- Offline game: the discussion timer never started counting down (state read before the update ran); vote and guess side effects (sound, ranking) now run outside the state update.
- Offline game: names that collapse below 3 players after trimming/de-duplicating are rejected instead of starting a degenerate game.

### Removed
- Online game mode leftovers: mode selector and "coming soon" text on the setup screen, Online tabs in Ranking and Profile, the unused `:data:realtime` module and the Firebase Realtime Database dependency, plus their strings and docs. The offline game is unchanged.

## [v1.2.0] - 2026-06-30

### Added
- Minimum of 3 players to start a game, and a role visual indicator in the reveal screen (from tester feedback).
- Post-game clue rating: players can rate the impostors' clues, stored anonymously in Firestore (`clue_ratings`).
- Categories screen keeps a draft selection until you save it.

### Fixed
- Bottom navigation labels (Play, Ranking, Profile) are now translated; they were hardcoded in English.
- Game state is no longer lost on configuration changes (rotation, language, theme).
- Reveal card snaps back to its color and rotation when moving to the next player.
- Couchbase word documents: removed the `relatedWords` field and fixed default parameters when reading documents.
- Firestore security rules allow authenticated writes to `clue_ratings`.

### Changed
- Gradle wrapper upgraded from 8.11.1 to 9.6.1; the release workflow now builds an AAB attached to the GitHub Release.

**Full Changelog**: https://github.com/Sebas1705/Omni-Impostor/compare/v1.1.3...v1.2.0
## [1.1.3] - 2026-06-28

### Added
- CI/CD pipeline: GitHub Actions workflow produces signed AAB (`bundleProRelease`) for Play Store.
- Doppler integration: secrets centralised — single `DOPPLER_TOKEN` replaces 6 individual GitHub secrets.
- `scripts/setup-secrets.sh` and `scripts/setup-secrets.ps1` for one-command local secret bootstrap.
- `doppler.yaml` for automatic project/config selection after cloning.
- `gradle.properties` and `gradle-wrapper.properties` committed to repo.

### Fixed
- Bottom navigation labels (Play, Ranking, Profile) are now translated; they were hardcoded in English.
- Google sign-in (Credential Manager): pass `Activity` context through all layers for Android ≤ 13.
- Google sign-in fallback: add `GetSignInWithGoogleOption` so sign-in works on all devices.
- Rotation: `showPassPhoneOverlay` uses `rememberSaveable` — no longer dismissed on screen rotation.
- Game setup: guard start button when `impostors ≥ players` to prevent instant-win state.
- Game setup: `showNumOfImpostors` copied from intent; Chaos mode impostor count capped at `maxImpostors`.

### Changed
- Project renamed from `ImpostorAndroidGame` to **Omni-Impostor** across all documentation and CI.

## [1.1.1] - 2026-05-20

### Fixed
- Bottom navigation labels (Play, Ranking, Profile) are now translated; they were hardcoded in English.
- Word collections: separate EN/ES lists so the language setting is respected during gameplay.
- Music: pause background music when app goes to background.

## [1.0.0] - 2026-05-17

### Added
- Initial Play Store release.
- Offline multiplayer party game: secret word assignment, discussion phase, impostor voting.
- Game modes: Classic, Chaos, Timed.
- Firebase Auth (Google sign-in + anonymous), Firestore, Realtime Database.
- Ranking, profile, and settings screens.
- Material Design 3 with light/dark mode and three contrast levels.
- Multi-module Clean Architecture: `app / core / data / domain / feature`.
