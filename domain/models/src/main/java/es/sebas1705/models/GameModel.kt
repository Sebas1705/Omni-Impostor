package es.sebas1705.models

data class GameModel(
    val selectedCategories: Set<Categories> = emptySet(),
    val players: List<String> = emptyList(),
    val mode: Modes = Modes.Classic,
    val impostors: Int = 1,
    val showImpostorsInResult: Boolean = true,
    val discussionTimerSeconds: Int = 180,
    val impostorsKnowEachOther: Boolean = false,
    val showNumOfImpostors: Boolean = false,
    /** Special roles switched on for the next game (a subset of [PlayerRole.specials]). */
    val enabledRoles: Set<PlayerRole> = emptySet(),
    /** Chosen word difficulty. It has no effect while the words are not rated, see [DifficultyPool]. */
    val difficulty: WordDifficulty = WordDifficulty.Any,
    /** Chosen impostor kind. [ImpostorKind.SimilarWord] has no effect while [WordPool] does not offer it. */
    val impostorKind: ImpostorKind = ImpostorKind.Clue,
)

