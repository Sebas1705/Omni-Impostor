package es.sebas1705.mode.viewmodel

import es.sebas1705.common.mvi.MVIBaseState
import es.sebas1705.models.Categories
import es.sebas1705.models.WordPool

data class ModeState(
    /** What the words of [poolCategories] offer; null until they have been counted. */
    val wordPool: WordPool? = null,
    val poolCategories: Set<Categories> = emptySet(),
) : MVIBaseState
