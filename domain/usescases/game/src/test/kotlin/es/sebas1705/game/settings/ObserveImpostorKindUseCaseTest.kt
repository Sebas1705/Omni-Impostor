package es.sebas1705.game.settings

import es.sebas1705.datastore.model.SettingsData
import es.sebas1705.game.words.ReadWordPoolUseCase
import es.sebas1705.models.Categories
import es.sebas1705.models.DifficultyPool
import es.sebas1705.models.GameModel
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.WordPool
import es.sebas1705.repositories.interfaces.IAppSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class ObserveImpostorKindUseCaseTest {

    private val game = MutableStateFlow(GameModel())
    private val readGame: ReadGameUseCase = mock { on { invoke() } doReturn game }
    private val settings: IAppSettingsRepository = mock {
        on { read() } doReturn MutableStateFlow(
            SettingsData(
                firstTime = false, musicVolume = 1f, soundVolume = 1f, appContrast = 0,
                defaultSet = true, appLanguage = "es", forceCompactTables = false
            )
        )
    }
    private val readPool: ReadWordPoolUseCase = mock()
    private val observe = ObserveImpostorKindUseCase(readGame, settings, readPool)

    private val stored = GameModel(
        selectedCategories = setOf(Categories.ANIMALS),
        players = listOf("A", "B", "C", "D"),
        impostorKind = ImpostorKind.SimilarWord,
    )

    @Test
    fun `a clue setup is clue without counting any word`() = runTest {
        assertEquals(ImpostorKind.Clue, observe().first())
        verifyNoInteractions(readPool)
    }

    @Test
    fun `a stored similar word is played with enough words and players`() = runTest {
        game.value = stored
        whenever(readPool.invoke(any())).thenReturn(WordPool(similar = DifficultyPool(total = 20)))

        assertEquals(ImpostorKind.SimilarWord, observe().first())

        game.value = stored.copy(players = listOf("A", "B", "C"))
        assertEquals(ImpostorKind.Clue, observe().first())
    }

    @Test
    fun `a stored similar word has no effect without enough words`() = runTest {
        game.value = stored
        whenever(readPool.invoke(any())).thenReturn(WordPool(similar = DifficultyPool(total = 19)))

        assertEquals(ImpostorKind.Clue, observe().first())
    }
}
