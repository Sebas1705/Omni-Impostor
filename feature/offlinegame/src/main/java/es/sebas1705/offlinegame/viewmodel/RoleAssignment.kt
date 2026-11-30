package es.sebas1705.offlinegame.viewmodel

import es.sebas1705.models.PlayerRole
import kotlin.random.Random

/**
 * Decides who plays which role in a round. Every player index gets exactly one role; the impostors are drawn
 * uniformly among the players, then the enabled special roles are placed when the group is big enough for them.
 */
internal object RoleAssignment {

    /** Jester and Detective only appear with at least this many players. */
    const val MIN_PLAYERS_FOR_CIVILIAN_SPECIALS = 5

    /** Special roles never take the last two plain civilians, so a vote always has someone to protect. */
    private const val MIN_PLAIN_CIVILIANS = 2

    /** The Blank role replaces one impostor, so it needs a second one that keeps the clue. */
    private const val MIN_IMPOSTORS_FOR_BLANK = 2

    /**
     * Returns the role of each player index in `0 until playerCount`. [impostorCount] is clamped to the range that
     * leaves at least one civilian and one impostor. [enabled] lists the special roles to try; each one appears at
     * most once and only if the rules above allow it.
     */
    fun assign(
        playerCount: Int,
        impostorCount: Int,
        enabled: Set<PlayerRole> = emptySet(),
        random: Random = Random.Default,
    ): Map<Int, PlayerRole> {
        if (playerCount <= 0) return emptyMap()
        val impostors = impostorCount.coerceIn(0, (playerCount - 1).coerceAtLeast(0))
        val order = (0 until playerCount).shuffled(random)
        val roles = HashMap<Int, PlayerRole>()
        order.forEachIndexed { position, player ->
            roles[player] = if (position < impostors) PlayerRole.Impostor else PlayerRole.Civilian
        }

        val impostorSlots = order.take(impostors)
        val civilianSlots = order.drop(impostors).toMutableList()

        if (PlayerRole.Blank in enabled && impostors >= MIN_IMPOSTORS_FOR_BLANK) {
            roles[impostorSlots.first()] = PlayerRole.Blank
        }
        if (playerCount >= MIN_PLAYERS_FOR_CIVILIAN_SPECIALS) {
            val civilianSpecials = listOf(PlayerRole.Jester, PlayerRole.Detective)
                .filter { it in enabled }
                .shuffled(random)
            for (special in civilianSpecials) {
                if (civilianSlots.size <= MIN_PLAIN_CIVILIANS) break
                roles[civilianSlots.removeAt(0)] = special
            }
        }
        return roles
    }

    /**
     * The two players the Detective is told about: one impostor-team player and one player from the civilian side
     * (never the Detective), in random order. Null when [roles] has no Detective or no valid pair.
     */
    fun detectivePair(roles: Map<Int, PlayerRole>, random: Random = Random.Default): Pair<Int, Int>? {
        val detective = roles.entries.firstOrNull { it.value == PlayerRole.Detective }?.key
        val impostor = roles.filterValues { it.isImpostorTeam }.keys.randomOrNull(random)
        val other = roles.filter { (index, role) -> role.isCivilianSide && index != detective }
            .keys.randomOrNull(random)
        return if (detective == null || impostor == null || other == null) {
            null
        } else if (random.nextBoolean()) {
            impostor to other
        } else {
            other to impostor
        }
    }
}
