package es.sebas1705.models

/**
 * How obscure the secret word of a round may be. Words are rated 1 (everyday), 2 (less common) or 3 (niche); each
 * setting draws from the [levels] it names. [Any] has none: it takes every word, rated or not.
 */
enum class WordDifficulty(val levels: Set<Int>) {
    Any(emptySet()),
    Easy(setOf(1)),
    Normal(setOf(1, 2)),
    Hard(setOf(2, 3));

    fun accepts(level: Int?): Boolean = levels.isEmpty() || level in levels
}
