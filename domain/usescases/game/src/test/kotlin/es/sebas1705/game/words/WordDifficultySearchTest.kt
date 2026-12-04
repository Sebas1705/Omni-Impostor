package es.sebas1705.game.words

import es.sebas1705.couchbase.documents.WordDoc
import es.sebas1705.datastore.model.SettingsData
import es.sebas1705.models.Categories
import es.sebas1705.models.DifficultyPool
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
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

/**
 * The difficulty is applied after the categories, over distinct concepts. It has no effect while some word of the
 * selection is unrated, and gives way to every word when fewer than 20 would remain.
 */
class WordDifficultySearchTest {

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

    private fun docs(count: Int, level: Int?, category: String = "animals"): List<WordDoc> = List(count) {
        val id = "$category-$level-$it"
        WordDoc(id = id, word = id, clue = listOf("a", "b", "c"), category = category, conceptId = id, difficulty = level)
    }

    private suspend fun given(vararg groups: List<WordDoc>) {
        whenever(words.findByCategories(any(), any())).thenReturn(groups.toList().flatten())
    }

    private suspend fun levelsFound(difficulty: WordDifficulty): Map<Int?, Int> =
        search(animals, difficulty).words.groupingBy { it.difficulty }.eachCount()

    @Test
    fun `each difficulty keeps its levels`() = runTest {
        given(docs(25, 1), docs(30, 2), docs(35, 3))

        assertEquals(mapOf<Int?, Int>(1 to 25), levelsFound(WordDifficulty.Easy))
        assertEquals(mapOf<Int?, Int>(1 to 25, 2 to 30), levelsFound(WordDifficulty.Normal))
        assertEquals(mapOf<Int?, Int>(2 to 30, 3 to 35), levelsFound(WordDifficulty.Hard))
        assertEquals(mapOf<Int?, Int>(1 to 25, 2 to 30, 3 to 35), levelsFound(WordDifficulty.Any))
        assertEquals(WordDifficulty.Hard, search(animals, WordDifficulty.Hard).difficulty)
    }

    @Test
    fun `20 words are enough and 19 fall back to every word`() = runTest {
        given(docs(20, 1), docs(40, 3))
        val enough = search(animals, WordDifficulty.Easy)
        assertEquals(WordDifficulty.Easy, enough.difficulty)
        assertEquals(20, enough.words.size)

        given(docs(19, 1), docs(40, 3))
        val tooFew = search(animals, WordDifficulty.Easy)
        assertEquals(WordDifficulty.Any, tooFew.difficulty)
        assertEquals(59, tooFew.words.size)
    }

    @Test
    fun `a level without any word falls back instead of leaving the round empty`() = runTest {
        given(docs(30, 1))

        val result = search(animals, WordDifficulty.Hard)

        assertEquals(WordDifficulty.Any, result.difficulty)
        assertEquals(30, result.words.size)
    }

    @Test
    fun `a concept repeated in two categories counts once towards the minimum`() = runTest {
        val easy = docs(19, 1)
        given(easy, easy.map { it.copy(category = "nature_and_weather") }, docs(30, 3))

        val result = search(setOf(Categories.ANIMALS, Categories.NATURE_AND_WEATHER), WordDifficulty.Easy)

        assertEquals(WordDifficulty.Any, result.difficulty)
        assertEquals(49, result.words.size)
    }

    @Test
    fun `a single unrated word switches the difficulty off`() = runTest {
        given(docs(50, 1), docs(50, 3), docs(1, null))

        val result = search(animals, WordDifficulty.Easy)

        assertEquals(WordDifficulty.Any, result.difficulty)
        assertEquals(101, result.words.size)
    }

    @Test
    fun `unrated words are all played whatever difficulty is stored`() = runTest {
        given(docs(40, null))

        WordDifficulty.entries.forEach { difficulty ->
            val result = search(animals, difficulty)
            assertEquals("$difficulty", WordDifficulty.Any, result.difficulty)
            assertEquals("$difficulty", 40, result.words.size)
        }
    }

    @Test
    fun `no words give an empty result`() = runTest {
        given()

        assertTrue(search(animals, WordDifficulty.Hard).words.isEmpty())
        assertFalse(readPool(animals).offersDifficulty)
    }

    @Test
    fun `the pool counts the distinct words of each difficulty`() = runTest {
        val easy = docs(5, 1)
        given(easy, easy.map { it.copy(category = "nature_and_weather") }, docs(30, 2), docs(8, 3))

        val pool = readPool(setOf(Categories.ANIMALS, Categories.NATURE_AND_WEATHER)).all

        assertTrue(pool.isRated)
        assertEquals(43, pool.count(WordDifficulty.Any))
        assertEquals(5, pool.count(WordDifficulty.Easy))
        assertEquals(35, pool.count(WordDifficulty.Normal))
        assertEquals(38, pool.count(WordDifficulty.Hard))
        assertTrue(pool.isTooSmall(WordDifficulty.Easy))
        assertFalse(pool.isTooSmall(WordDifficulty.Normal))
    }

    @Test
    fun `without categories nothing is counted`() = runTest {
        assertEquals(WordPool(), readPool(emptySet()))
        verifyNoInteractions(words)
    }

    @Test
    fun `any difficulty is never too small`() {
        val pool = DifficultyPool.of(listOf(1, 2))

        assertFalse(pool.isTooSmall(WordDifficulty.Any))
        assertEquals(WordDifficulty.Any, pool.resolve(WordDifficulty.Any))
    }
}
