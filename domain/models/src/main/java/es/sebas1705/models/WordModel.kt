package es.sebas1705.models

/**
 * Base content unit for the Impostor game.
 */
data class WordModel(
    val word: String,
    val clue: List<String>,
    val category: Categories,
    /** Concept the word belongs to; entries of one concept in several categories share it. */
    val conceptId: String? = null,
    /** 1 everyday, 2 less common, 3 niche; null while the word is not rated. */
    val difficulty: Int? = null,
    /** Words of the same family but clearly another thing, best first; empty for most words, see [ImpostorKind]. */
    val similar: List<String> = emptyList(),
)

