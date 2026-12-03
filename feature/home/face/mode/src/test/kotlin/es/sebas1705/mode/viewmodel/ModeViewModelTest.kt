package es.sebas1705.mode.viewmodel

import es.sebas1705.game.settings.UpdateGameModeUseCase
import es.sebas1705.game.words.ReadWordPoolUseCase
import es.sebas1705.models.Categories
import es.sebas1705.models.DifficultyPool
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.Modes
import es.sebas1705.models.PlayerRole
import es.sebas1705.models.WordDifficulty
import es.sebas1705.models.WordPool
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.verifyBlocking
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ModeViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val updateGameMode: UpdateGameModeUseCase = mock()
    private val readPool: ReadWordPoolUseCase = mock()
    private var collector: Job? = null

    private val animals = setOf(Categories.ANIMALS)
    private val music = setOf(Categories.MUSIC)
    private val animalsPool = WordPool(all = DifficultyPool(total = 40, byLevel = mapOf(1 to 40)))
    private val musicPool = WordPool(all = DifficultyPool(total = 30, unrated = 30))

    private lateinit var vm: ModeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        vm = ModeViewModel(
            RuntimeEnvironment.getApplication(),
            updateGameMode,
            readPool,
            StandardTestDispatcher(scheduler),
        )
        collector = CoroutineScope(Dispatchers.Unconfined).launch { vm.uiState.collect() }
        scheduler.runCurrent()
    }

    @After
    fun tearDown() {
        collector?.cancel()
        Dispatchers.resetMain()
    }

    private fun send(intent: ModeIntent) {
        vm.eventHandler(intent)
        scheduler.runCurrent()
    }

    private fun givenPools(answer: suspend (Set<Categories>) -> WordPool) {
        readPool.stub { onBlocking { invoke(org.mockito.kotlin.any()) } doSuspendableAnswer { answer(it.getArgument(0)) } }
    }

    @Test
    fun `the words of the selected categories are counted`() {
        givenPools { animalsPool }

        send(ModeIntent.LoadWordPool(animals))

        assertEquals(animalsPool, vm.uiState.value.wordPool)
        assertEquals(animals, vm.uiState.value.poolCategories)
    }

    @Test
    fun `the count of other categories is dropped while the new one is read`() {
        val slow = CompletableDeferred<WordPool>()
        givenPools { if (it == animals) animalsPool else slow.await() }
        send(ModeIntent.LoadWordPool(animals))

        send(ModeIntent.LoadWordPool(music))
        assertNull(vm.uiState.value.wordPool)

        slow.complete(musicPool)
        scheduler.runCurrent()
        assertEquals(musicPool, vm.uiState.value.wordPool)
    }

    @Test
    fun `reading the same categories again keeps the count on screen meanwhile`() {
        var reads = 0
        val slow = CompletableDeferred<WordPool>()
        givenPools { if (reads++ == 0) animalsPool else slow.await() }
        send(ModeIntent.LoadWordPool(animals))

        send(ModeIntent.LoadWordPool(animals))

        assertEquals(animalsPool, vm.uiState.value.wordPool)
    }

    @Test
    fun `a slow count that was superseded never overwrites the newer one`() {
        val slow = CompletableDeferred<WordPool>()
        givenPools { if (it == animals) slow.await() else musicPool }
        send(ModeIntent.LoadWordPool(animals))
        send(ModeIntent.LoadWordPool(music))

        slow.complete(animalsPool)
        scheduler.runCurrent()

        assertEquals(musicPool, vm.uiState.value.wordPool)
    }

    @Test
    fun `a failed count hides the difficulty`() {
        givenPools { error("no words") }

        send(ModeIntent.LoadWordPool(animals))

        assertNull(vm.uiState.value.wordPool)
    }

    @Test
    fun `saving passes the chosen difficulty and impostor kind on`() {
        send(
            ModeIntent.Save(
                mode = Modes.Chaos,
                impostors = 2,
                showImpostorsInResult = false,
                discussionTimerSeconds = 60,
                impostorsKnowEachOther = true,
                showNumOfImpostors = true,
                enabledRoles = setOf(PlayerRole.Jester),
                difficulty = WordDifficulty.Normal,
                impostorKind = ImpostorKind.SimilarWord,
            )
        )

        verifyBlocking(updateGameMode) {
            invoke(
                Modes.Chaos, 2, false, 60, true, true, setOf(PlayerRole.Jester), WordDifficulty.Normal,
                ImpostorKind.SimilarWord
            )
        }
    }
}
