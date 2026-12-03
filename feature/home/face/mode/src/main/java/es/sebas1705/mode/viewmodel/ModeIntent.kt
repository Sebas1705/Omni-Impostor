package es.sebas1705.mode.viewmodel

import es.sebas1705.common.mvi.MVIBaseIntent
import es.sebas1705.models.Categories
import es.sebas1705.models.Modes
import es.sebas1705.models.PlayerRole
import es.sebas1705.models.WordDifficulty

sealed interface ModeIntent : MVIBaseIntent {
    /** Counts the words of [categories] per difficulty. */
    data class LoadWordPool(val categories: Set<Categories>) : ModeIntent

    data class Save(
        val mode: Modes,
        val impostors: Int,
        val showImpostorsInResult: Boolean,
        val discussionTimerSeconds: Int,
        val impostorsKnowEachOther: Boolean,
        val showNumOfImpostors: Boolean,
        val enabledRoles: Set<PlayerRole>,
        val difficulty: WordDifficulty,
    ) : ModeIntent
}

