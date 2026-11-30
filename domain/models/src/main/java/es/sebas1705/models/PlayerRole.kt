package es.sebas1705.models

/**
 * What a player is in one round. A round gives every player exactly one role. More roles (Blank, Jester, Detective)
 * are added by the game expansion design (`docs/designs/2026-11-29-game-expansion-design.md`).
 */
enum class PlayerRole {
    Civilian,
    Impostor;

    /** True for every role that plays for the impostor team. */
    val isImpostorTeam: Boolean get() = this == Impostor
}
