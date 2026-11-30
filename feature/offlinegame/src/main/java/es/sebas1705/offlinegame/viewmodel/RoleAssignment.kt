package es.sebas1705.offlinegame.viewmodel

import es.sebas1705.models.PlayerRole
import kotlin.random.Random

/**
 * Decides who plays which role in a round. Every player index gets exactly one role; the impostors are drawn
 * uniformly among the players.
 */
internal object RoleAssignment {

    /**
     * Returns the role of each player index in `0 until playerCount`. [impostorCount] is clamped to the range that
     * leaves at least one civilian and one impostor.
     */
    fun assign(playerCount: Int, impostorCount: Int, random: Random = Random.Default): Map<Int, PlayerRole> {
        if (playerCount <= 0) return emptyMap()
        val impostors = impostorCount.coerceIn(0, (playerCount - 1).coerceAtLeast(0))
        val impostorIndexes = (0 until playerCount).shuffled(random).take(impostors).toSet()
        return (0 until playerCount).associateWith { index ->
            if (index in impostorIndexes) PlayerRole.Impostor else PlayerRole.Civilian
        }
    }
}
