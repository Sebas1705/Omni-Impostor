package es.sebas1705.mode.design

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.MutableState
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.WordPool

/** The kind a round would play with the kind saved under [selected]. */
internal fun activeKindOf(pool: WordPool?, selected: String, playerCount: Int): ImpostorKind =
    pool?.resolveKind(impostorKindOf(selected), playerCount) ?: ImpostorKind.Clue

/**
 * A kind the visible card shows as unavailable is not saved, like a role that is switched off for the group. While the
 * card is hidden the stored choice is saved back untouched.
 */
internal fun kindToSave(pool: WordPool?, selected: String, playerCount: Int): ImpostorKind =
    if (pool?.offersSimilarWord == true) activeKindOf(pool, selected, playerCount) else impostorKindOf(selected)

/** The setup cards that only show when the words of the selected categories have the data they need. */
internal fun LazyListScope.wordPoolCards(
    pool: WordPool?,
    playerCount: Int,
    difficulty: MutableState<String>,
    impostorKind: MutableState<String>,
    onSelected: () -> Unit,
) {
    if (pool?.offersDifficulty == true) {
        item(contentType = "difficulty") {
            DifficultyCard(
                selected = difficultyOf(difficulty.value),
                pool = pool.poolOf(activeKindOf(pool, impostorKind.value, playerCount)),
                onSelect = {
                    onSelected()
                    difficulty.value = it.name
                }
            )
        }
    }
    if (pool?.offersSimilarWord == true) {
        item(contentType = "impostor_kind") {
            ImpostorKindCard(
                selected = activeKindOf(pool, impostorKind.value, playerCount),
                playerCount = playerCount,
                similarWords = pool.similar.total,
                onSelect = {
                    onSelected()
                    impostorKind.value = it.name
                }
            )
        }
    }
}
