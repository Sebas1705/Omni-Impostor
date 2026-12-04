package es.sebas1705.game.words

import es.sebas1705.common.utlis.extensions.types.logD
import es.sebas1705.common.utlis.extensions.types.logW
import es.sebas1705.models.Categories
import es.sebas1705.models.ClueHelp
import es.sebas1705.models.DifficultyPool
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.WordDifficulty
import es.sebas1705.models.WordModel
import es.sebas1705.models.WordPool
import es.sebas1705.repositories.interfaces.IAppSettingsRepository
import es.sebas1705.repositories.interfaces.IWordRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * The words of a search and what they were really picked with: [WordDifficulty.Any] and [ImpostorKind.Clue] after a
 * fallback.
 */
data class WordSearchResult(
    val words: List<WordModel> = emptyList(),
    val difficulty: WordDifficulty = WordDifficulty.Any,
    val impostorKind: ImpostorKind = ImpostorKind.Clue,
)

/**
 * Reads the game words of some categories in the language selected in app settings, narrowed to an impostor kind and a
 * difficulty.
 */
class SearchWordsUseCase @Inject constructor(
    private val gameWordRepository: IWordRepository,
    private val settingsRepository: IAppSettingsRepository
) {
    companion object {
        /** Fewer clues than this at the chosen help level and the impostor gets all of them instead. */
        internal const val MIN_CLUES = 3

        /**
         * Keeps the clues whose reveal level (one digit per clue) the [help] level allows. Entries without reveal data
         * keep every clue, and so do entries that would be left with fewer than [MIN_CLUES].
         */
        internal fun selectClues(clues: List<String>, reveal: String?, help: ClueHelp): List<String> {
            if (reveal == null || reveal.length != clues.size) return clues
            val allowed = clues.filterIndexed { i, _ -> (reveal[i].digitToIntOrNull() ?: 1) <= help.maxReveal }
            return if (allowed.size >= MIN_CLUES) allowed else clues
        }
    }

    private fun Categories.toStorageKey(): String = name.lowercase()

    private fun String.toCategoryEnumOrNull(): Categories? = runCatching {
        Categories.valueOf(trim().uppercase())
    }.getOrNull()

    /**
     * The distinct words a round of [playerCount] players draws from [categories].
     *
     * First the [impostorKind] is resolved: [ImpostorKind.SimilarWord] keeps only the words with a similar word, and
     * gives way to [ImpostorKind.Clue] with too few players or too few such words. Then the [difficulty] is applied to
     * what is left; when the words are not fully rated, or fewer than [DifficultyPool.MIN_WORDS] remain, every level is
     * returned.
     */
    suspend operator fun invoke(
        categories: Set<Categories>,
        difficulty: WordDifficulty,
        impostorKind: ImpostorKind = ImpostorKind.Clue,
        playerCount: Int = 0,
    ): WordSearchResult {
        val words = findWords(categories)
        val pool = WordPool.of(words)
        val kind = pool.resolveKind(impostorKind, playerCount)
        if (kind != impostorKind) {
            logW(
                "SearchWordsUseCase falls back from $impostorKind to $kind: players=$playerCount " +
                    "minimumPlayers=${impostorKind.minPlayers} similarWords=${pool.similar.total} " +
                    "minimumWords=${WordPool.MIN_SIMILAR_WORDS}"
            )
        }
        val applied = pool.resolveDifficulty(difficulty, kind)
        if (applied != difficulty) {
            logW(
                "SearchWordsUseCase falls back from $difficulty to $applied: rated=${pool.offersDifficulty} " +
                    "words=${pool.poolOf(kind).count(difficulty)} unrated=${pool.all.unrated} " +
                    "total=${pool.poolOf(kind).total} minimum=${DifficultyPool.MIN_WORDS}"
            )
        }
        val candidates = if (kind == ImpostorKind.SimilarWord) words.filter { it.similar.isNotEmpty() } else words
        return WordSearchResult(candidates.filter { applied.accepts(it.difficulty) }, applied, kind)
    }

    private suspend fun findWords(categories: Set<Categories>): List<WordModel> {
        val settings = withTimeoutOrNull(5_000L) { settingsRepository.read().first() }
            ?: return emptyList()
        val categoryFilters = categories
            .flatMap { category ->
                // Keep compatibility with legacy docs stored with enum-name categories.
                listOf(category.toStorageKey(), category.name)
            }
            .toSet()

        logD("Invoke SearchWordsUseCase with categories: $categories, resolved filters: $categoryFilters, language: ${settings.appLanguage}")

        return gameWordRepository
            .findByCategories(
                languageCode = settings.appLanguage,
                categories = categoryFilters
            )
            .mapNotNull { document ->
                val category = document.category.toCategoryEnumOrNull() ?: return@mapNotNull null
                WordModel(
                    word = document.word,
                    clue = selectClues(document.clue, document.reveal, ClueHelp.fromValue(settings.clueHelp)),
                    category = category,
                    conceptId = document.conceptId,
                    difficulty = document.difficulty,
                    similar = document.similar
                )
            }
            // A concept in several selected categories is one word: pick uniformly over concepts, not entries.
            .distinctBy { it.conceptId ?: "${it.category}:${it.word}" }
    }
}

