package es.sebas1705.common

import es.sebas1705.common.mvi.MVIBaseState
import es.sebas1705.models.Categories
import es.sebas1705.models.Modes
import es.sebas1705.models.PlayerRole
import es.sebas1705.models.WordDifficulty
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf

data class FaceState(
    val categoriesStates: ImmutableMap<Categories, Boolean> = persistentMapOf(),
    val users: ImmutableList<String> = persistentListOf(),
    val mode: Modes = Modes.Classic,
    val impostors: Int = 1,
    val showImpostorsInResult: Boolean = true,
    val discussionTimerSeconds: Int = 180,
    val impostorsKnowEachOther: Boolean = false,
    val showNumOfImpostors: Boolean = false,
    val enabledRoles: Set<PlayerRole> = emptySet(),
    val difficulty: WordDifficulty = WordDifficulty.Any,
    val errorMessage: String? = null
) : MVIBaseState