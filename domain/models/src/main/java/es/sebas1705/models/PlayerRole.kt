package es.sebas1705.models

/**
 * What a player is in one round. [Civilian] and [Impostor] are always present; the others are optional special roles
 * that the setup screen switches on (see [specials]).
 */
enum class PlayerRole {
    /** Knows the word and wins with the civilians. */
    Civilian,

    /** Gets a clue instead of the word and wins with the impostors. */
    Impostor,

    /** Impostor team member that gets neither the word nor a clue. */
    Blank,

    /** Civilian that wins alone if the group votes them out. */
    Jester,

    /** Civilian that is told two players, one of which is an impostor. */
    Detective;

    /** True for the players that win when the impostors win. */
    val isImpostorTeam: Boolean get() = this == Impostor || this == Blank

    /** True for the roles that play on the civilian side when counting who outnumbers whom. */
    val isCivilianSide: Boolean get() = !isImpostorTeam

    /** True when the player is told the secret word. */
    val knowsWord: Boolean get() = this == Civilian || this == Jester || this == Detective

    companion object {
        /** The roles a game can switch on or off. */
        val specials: List<PlayerRole> = listOf(Blank, Jester, Detective)
    }
}
