package es.sebas1705.models

/**
 * The words a selection of categories offers at each difficulty, and the rules that follow from it. The setup screen
 * and the round both ask this class, so what the player is shown and what is played cannot differ.
 *
 * @property total distinct words of the selection
 * @property unrated words without a difficulty level
 * @property byLevel words per level
 */
data class DifficultyPool(
    val total: Int = 0,
    val unrated: Int = 0,
    val byLevel: Map<Int, Int> = emptyMap(),
) {
    /**
     * Difficulty is only offered when every word of the selection is rated. With ratings missing, a level would silently
     * leave those words (maybe whole categories) out of the game, so the setting stays hidden and has no effect.
     */
    val isRated: Boolean get() = total > 0 && unrated == 0

    /** Words a round at [difficulty] can draw from, before any fallback. */
    fun count(difficulty: WordDifficulty): Int =
        if (difficulty == WordDifficulty.Any) total else difficulty.levels.sumOf { byLevel[it] ?: 0 }

    /** True when [difficulty] leaves too few words and a round would use every word instead. */
    fun isTooSmall(difficulty: WordDifficulty): Boolean =
        difficulty != WordDifficulty.Any && count(difficulty) < MIN_WORDS

    /** The difficulty a round really plays when [requested] is chosen. */
    fun resolve(requested: WordDifficulty): WordDifficulty =
        if (!isRated || isTooSmall(requested)) WordDifficulty.Any else requested

    companion object {
        /** Fewer words than this at the chosen difficulty and the round uses every word instead. */
        const val MIN_WORDS = 20

        /** The pool of a list of distinct words, given the level of each one (null while unrated). */
        fun of(levels: List<Int?>): DifficultyPool = DifficultyPool(
            total = levels.size,
            unrated = levels.count { it == null },
            byLevel = levels.filterNotNull().groupingBy { it }.eachCount(),
        )
    }
}
