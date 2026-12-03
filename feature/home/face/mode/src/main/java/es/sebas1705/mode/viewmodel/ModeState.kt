package es.sebas1705.mode.viewmodel

import es.sebas1705.common.mvi.MVIBaseState
import es.sebas1705.models.Categories
import es.sebas1705.models.DifficultyPool

data class ModeState(
    /** Words per difficulty of [poolCategories]; null until they have been counted. */
    val wordPool: DifficultyPool? = null,
    val poolCategories: Set<Categories> = emptySet(),
) : MVIBaseState
