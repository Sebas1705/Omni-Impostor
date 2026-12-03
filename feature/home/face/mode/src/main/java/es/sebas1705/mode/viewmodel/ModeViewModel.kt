package es.sebas1705.mode.viewmodel

import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import es.sebas1705.common.mvi.MVIBaseViewModel
import es.sebas1705.common.utlis.extensions.types.logW
import es.sebas1705.game.settings.UpdateGameModeUseCase
import es.sebas1705.game.words.ReadDifficultyPoolUseCase
import es.sebas1705.models.Categories
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@HiltViewModel
class ModeViewModel internal constructor(
    context: Context,
    private val updateGameModeUseCase: UpdateGameModeUseCase,
    private val readDifficultyPoolUseCase: ReadDifficultyPoolUseCase,
    // Injectable so tests can run the background work on their own scheduler.
    private val ioDispatcher: CoroutineDispatcher,
) : MVIBaseViewModel<ModeState, ModeIntent>(context) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        updateGameModeUseCase: UpdateGameModeUseCase,
        readDifficultyPoolUseCase: ReadDifficultyPoolUseCase,
    ) : this(context, updateGameModeUseCase, readDifficultyPoolUseCase, Dispatchers.IO)

    private var poolJob: Job? = null

    override fun initState(): ModeState = ModeState()

    override fun intentHandler(intent: ModeIntent) =
        when (intent) {
            is ModeIntent.LoadWordPool -> loadWordPool(intent.categories)
            is ModeIntent.Save -> save(intent)
        }

    // Counted again every time the screen opens, because the language may have changed. The previous count stays
    // meanwhile (a rotation must not make the control blink) unless it belongs to other categories.
    private fun loadWordPool(categories: Set<Categories>): Job {
        poolJob?.cancel()
        _uiState.update {
            if (it.poolCategories == categories) it else ModeState(poolCategories = categories)
        }
        return execute(ioDispatcher) {
            try {
                val pool = readDifficultyPoolUseCase(categories)
                _uiState.update { it.copy(wordPool = pool) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logW("loadWordPool failed: ${e.message}")
                _uiState.update { it.copy(wordPool = null) }
            }
        }.also { poolJob = it }
    }

    private fun save(
        intent: ModeIntent.Save
    ) = execute(ioDispatcher) {
        runCatching {
            updateGameModeUseCase(
                intent.mode,
                intent.impostors,
                intent.showImpostorsInResult,
                intent.discussionTimerSeconds,
                intent.impostorsKnowEachOther,
                intent.showNumOfImpostors,
                intent.enabledRoles,
                intent.difficulty
            )
        }.onFailure { logW("save failed: ${it.message}") }
    }
}
