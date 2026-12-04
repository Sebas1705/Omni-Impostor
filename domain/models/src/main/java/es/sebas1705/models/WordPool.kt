package es.sebas1705.models

/**
 * What the words of a selection of categories allow: which difficulty levels and whether [ImpostorKind.SimilarWord] can
 * be played. The setup screen and the round both ask this class, so what the player is shown and what is played cannot
 * differ.
 *
 * @property all every distinct word of the selection, the pool of [ImpostorKind.Clue]
 * @property similar the words that have at least one similar word, the pool of [ImpostorKind.SimilarWord]
 */
data class WordPool(
    val all: DifficultyPool = DifficultyPool(),
    val similar: DifficultyPool = DifficultyPool(),
) {
    /**
     * Similar Word is only offered when enough words have a similar word. Below that the setting stays hidden and has no
     * effect, whatever is stored.
     */
    val offersSimilarWord: Boolean get() = similar.total >= MIN_SIMILAR_WORDS

    /** Difficulty is only offered when every word of the selection is rated, see [DifficultyPool.isRated]. */
    val offersDifficulty: Boolean get() = all.isRated

    /** The kind a round of [playerCount] players really plays when [requested] is chosen. */
    fun resolveKind(requested: ImpostorKind, playerCount: Int): ImpostorKind = when {
        requested != ImpostorKind.SimilarWord -> requested
        offersSimilarWord && playerCount >= requested.minPlayers -> requested
        else -> ImpostorKind.Clue
    }

    /** The words a round of [kind] draws from. */
    fun poolOf(kind: ImpostorKind): DifficultyPool = if (kind == ImpostorKind.SimilarWord) similar else all

    /**
     * The difficulty a round of [kind] really plays when [requested] is chosen. The kind comes first: a level that
     * leaves too few words with a similar word falls back to every difficulty, never to another kind.
     */
    fun resolveDifficulty(requested: WordDifficulty, kind: ImpostorKind): WordDifficulty =
        if (offersDifficulty) poolOf(kind).resolve(requested) else WordDifficulty.Any

    companion object {
        /** Fewer words with a similar word than this and the mode is not offered; the same bar as a difficulty level. */
        const val MIN_SIMILAR_WORDS = DifficultyPool.MIN_WORDS

        /** The pool of a list of distinct words. */
        fun of(words: List<WordModel>): WordPool = WordPool(
            all = DifficultyPool.of(words.map { it.difficulty }),
            similar = DifficultyPool.of(words.filter { it.similar.isNotEmpty() }.map { it.difficulty }),
        )
    }
}
