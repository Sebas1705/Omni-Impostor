package es.sebas1705.mode.viewmodel

import es.sebas1705.common.mvi.MVIBaseIntent
import es.sebas1705.models.Modes
import es.sebas1705.models.PlayerRole

sealed interface ModeIntent : MVIBaseIntent {
    data class Save(
        val mode: Modes,
        val impostors: Int,
        val showImpostorsInResult: Boolean,
        val discussionTimerSeconds: Int,
        val impostorsKnowEachOther: Boolean,
        val showNumOfImpostors: Boolean,
        val enabledRoles: Set<PlayerRole>,
    ) : ModeIntent
}

