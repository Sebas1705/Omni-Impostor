package es.sebas1705.game.words

import es.sebas1705.couchbase.documents.WordDoc
import es.sebas1705.datastore.model.SettingsData
import es.sebas1705.models.Categories
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.WordDifficulty
import es.sebas1705.models.WordPool
import es.sebas1705.repositories.interfaces.IAppSettingsRepository
import es.sebas1705.repositories.interfaces.IWordRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Similar Word is only played with 4 or more players and at least 20 words that have a similar word; the difficulty is
 * applied on top of those words.
 */
class SimilarWordSearchTest {

    private val words: IWordRepository = mock()
    private val settings: IAppSettingsRepository = mock {
        on { read() } doReturn flowOf(
            SettingsData(
                firstTime = false, musicVolume = 1f, soundVolume = 1f, appContrast = 0,
                defaultSet = true, appLanguage = "es", forceCompactTables = false
            )
        )
    }
    private val search = SearchWordsUseCase(words, settings)
    private val readPool = ReadWordPoolUseCase(search)
    private val animals = setOf(Categories.ANIMALS)

    private fun docs(
        count: Int,
        similar: Boolean,
        level: Int? = null,
        category: String = "animals",
    ): List<WordDoc> = List(count) {
        val id = "$category-$similar-$level-$it"
        WordDoc(
            id = id, word = id, clue = listOf("a", "b", "c"), category = category, conceptId = id,
            difficulty = level, similar = if (similar) listOf("other-$it", "else-$it") else emptyList()
        )
    }

    private suspend fun given(vararg groups: List<WordDoc>) {
        whenever(words.findByCategories(any(), any())).thenReturn(groups.toList().flatten())
    }

    private suspend fun similarSearch(players: Int, difficulty: WordDifficulty = WordDifficulty.Any) =
        search(animals, difficulty, ImpostorKind.SimilarWord, players)

    @Test
    fun `only the words with a similar word are played and keep their similar words`() = runTest {
        given(docs(25, similar = true), docs(40, similar = false))

        val result = similarSearch(players = 4)

        assertEquals(ImpostorKind.SimilarWord, result.impostorKind)
        assertEquals(25, result.words.size)
        assertTrue(result.words.all { it.similar.size == 2 })
    }

    @Test
    fun `clue games play every word`() = runTest {
        given(docs(25, similar = true), docs(40, similar = false))

        val result = search(animals, WordDifficulty.Any, ImpostorKind.Clue, 8)

        assertEquals(ImpostorKind.Clue, result.impostorKind)
        assertEquals(65, result.words.size)
    }

    @Test
    fun `20 words with a similar word are enough and 19 fall back to clues with every word`() = runTest {
        given(docs(20, similar = true), docs(5, similar = false))
        assertEquals(ImpostorKind.SimilarWord, similarSearch(players = 6).impostorKind)

        given(docs(19, similar = true), docs(5, similar = false))
        val tooFew = similarSearch(players = 6)
        assertEquals(ImpostorKind.Clue, tooFew.impostorKind)
        assertEquals(24, tooFew.words.size)
    }

    @Test
    fun `three players fall back to clues`() = runTest {
        given(docs(30, similar = true), docs(5, similar = false))

        val result = similarSearch(players = 3)

        assertEquals(ImpostorKind.Clue, result.impostorKind)
        assertEquals(35, result.words.size)
    }

    @Test
    fun `without data the stored kind has no effect`() = runTest {
        given(docs(80, similar = false))

        val result = similarSearch(players = 8)

        assertEquals(ImpostorKind.Clue, result.impostorKind)
        assertEquals(80, result.words.size)
        assertFalse(readPool(animals).offersSimilarWord)
    }

    @Test
    fun `a concept in two categories counts once towards the minimum`() = runTest {
        val some = docs(19, similar = true)
        given(some, some.map { it.copy(category = "nature_and_weather") })

        val result = search(
            setOf(Categories.ANIMALS, Categories.NATURE_AND_WEATHER),
            WordDifficulty.Any, ImpostorKind.SimilarWord, 5
        )

        assertEquals(ImpostorKind.Clue, result.impostorKind)
        assertEquals(19, result.words.size)
    }

    @Test
    fun `the difficulty is applied to the words with a similar word`() = runTest {
        given(docs(25, similar = true, level = 1), docs(30, similar = true, level = 3), docs(50, similar = false, level = 1))

        val result = similarSearch(players = 5, difficulty = WordDifficulty.Easy)

        assertEquals(ImpostorKind.SimilarWord, result.impostorKind)
        assertEquals(WordDifficulty.Easy, result.difficulty)
        assertEquals(25, result.words.size)
        assertTrue(result.words.all { it.difficulty == 1 && it.similar.isNotEmpty() })
    }

    @Test
    fun `a level with too few similar words gives way to every level and keeps the kind`() = runTest {
        // 60 easy words in all, but only 5 of them have a similar word.
        given(docs(5, similar = true, level = 1), docs(30, similar = true, level = 3), docs(55, similar = false, level = 1))

        val result = similarSearch(players = 5, difficulty = WordDifficulty.Easy)

        assertEquals(ImpostorKind.SimilarWord, result.impostorKind)
        assertEquals(WordDifficulty.Any, result.difficulty)
        assertEquals(35, result.words.size)
        // The same level is fine for a clue game, which draws from every word.
        assertEquals(WordDifficulty.Easy, search(animals, WordDifficulty.Easy).difficulty)
    }

    @Test
    fun `difficulty stays off while any word of the selection is unrated`() = runTest {
        given(docs(30, similar = true, level = 1), docs(1, similar = false, level = null))

        val result = similarSearch(players = 5, difficulty = WordDifficulty.Easy)

        assertEquals(WordDifficulty.Any, result.difficulty)
        assertEquals(30, result.words.size)
    }

    @Test
    fun `the pool counts both kinds`() = runTest {
        given(docs(21, similar = true, level = 2), docs(9, similar = false, level = 3))

        val pool = readPool(animals)

        assertTrue(pool.offersSimilarWord)
        assertEquals(30, pool.poolOf(ImpostorKind.Clue).total)
        assertEquals(21, pool.poolOf(ImpostorKind.SimilarWord).total)
        assertEquals(0, pool.poolOf(ImpostorKind.SimilarWord).count(WordDifficulty.Easy))
    }

    @Test
    fun `an empty pool offers nothing`() {
        val pool = WordPool()

        assertFalse(pool.offersSimilarWord)
        assertFalse(pool.offersDifficulty)
        assertEquals(ImpostorKind.Clue, pool.resolveKind(ImpostorKind.SimilarWord, 10))
    }
}
