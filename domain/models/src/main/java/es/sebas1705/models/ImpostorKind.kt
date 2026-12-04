package es.sebas1705.models

/**
 * What the impostors of a round are given. It is independent of [Modes], which only decides how many there are.
 *
 * @property minPlayers fewer players than this and the kind cannot be played
 */
enum class ImpostorKind(val minPlayers: Int) {
    /** Impostors know what they are and get a clue about the secret word. */
    Clue(minPlayers = 3),

    /**
     * Impostors get a word of the same family as the secret one and are not told that they are impostors. With three
     * players and one unaware impostor the round would be a coin flip.
     */
    SimilarWord(minPlayers = 4),
}
