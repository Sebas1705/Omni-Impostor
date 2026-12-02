package es.sebas1705.offlinegame.models

enum class OfflineWinner {
    Civilians,
    Impostors,
    /** The Jester was voted out and wins alone. */
    Jester,
    Tie
}