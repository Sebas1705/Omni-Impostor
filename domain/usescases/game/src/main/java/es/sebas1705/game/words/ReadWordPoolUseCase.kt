package es.sebas1705.game.words

import es.sebas1705.models.Categories
import es.sebas1705.models.WordDifficulty
import es.sebas1705.models.WordPool
import javax.inject.Inject

/**
 * Counts what the selected categories offer (difficulty levels and words with a similar word), over the same words a
 * round draws from.
 */
class ReadWordPoolUseCase @Inject constructor(
    private val searchWordsUseCase: SearchWordsUseCase
) {
    suspend operator fun invoke(categories: Set<Categories>): WordPool {
        // No category is no game; asking the search for none would count the whole word bank instead.
        if (categories.isEmpty()) return WordPool()
        return WordPool.of(searchWordsUseCase(categories, WordDifficulty.Any).words)
    }
}
