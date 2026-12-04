package es.sebas1705.settings.viewmodel

import es.sebas1705.game.settings.ObserveImpostorKindUseCase
import es.sebas1705.models.ImpostorKind
import es.sebas1705.settings.ReadSettingsUseCase
import es.sebas1705.settings.UpdateSettingsUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppSettingsViewModelImpostorKindTest {

    private val kind = MutableStateFlow(ImpostorKind.Clue)
    private val readSettings: ReadSettingsUseCase = mock()
    private val updateSettings: UpdateSettingsUseCase = mock()
    private val observeKind: ObserveImpostorKindUseCase = mock()
    private var collector: Job? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        whenever(readSettings.invoke()).thenReturn(emptyFlow())
        whenever(observeKind.invoke()).thenReturn(kind)
    }

    @After
    fun tearDown() {
        collector?.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `the impostor help is hidden while the game setup plays similar words`() {
        val vm = AppSettingsViewModel(RuntimeEnvironment.getApplication(), readSettings, updateSettings, observeKind)
        collector = CoroutineScope(Dispatchers.Unconfined).launch { vm.uiState.collect() }
        assertTrue(vm.uiState.value.clueHelpApplies)

        vm.eventHandler(AppSettingsIntent.ObserveSettings)
        kind.value = ImpostorKind.SimilarWord
        await { !vm.uiState.value.clueHelpApplies }

        kind.value = ImpostorKind.Clue
        await { vm.uiState.value.clueHelpApplies }
    }

    // The view model collects on Dispatchers.IO, so the state arrives from another thread.
    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(STEP_MS)
        assertTrue(condition())
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val STEP_MS = 10L
    }
}
