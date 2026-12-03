package es.sebas1705.game.words

import es.sebas1705.models.Categories
import es.sebas1705.models.DifficultyPool
import es.sebas1705.models.WordDifficulty
import javax.inject.Inject

/**
 * Counts the words each difficulty offers for the selected categories, over the same words a round draws from.
 */
class ReadDifficultyPoolUseCase @Inject constructor(
    private val searchWordsUseCase: SearchWordsUseCase
) {
    suspend operator fun invoke(categories: Set<Categories>): DifficultyPool {
        // No category is no game; asking the search for none would count the whole word bank instead.
        if (categories.isEmpty()) return DifficultyPool()
        val words = searchWordsUseCase(categories, WordDifficulty.Any).words
        return DifficultyPool.of(words.map { it.difficulty })
    }
}
