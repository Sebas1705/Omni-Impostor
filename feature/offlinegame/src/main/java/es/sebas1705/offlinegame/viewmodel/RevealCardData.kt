package es.sebas1705.offlinegame.viewmodel

import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.PlayerRole

/**
 * What the back of a card presents its owner as. The screen draws a card (title, colour, icon, extra line) from its
 * face alone and never from the role, so two players with the same face cannot be told apart.
 */
internal enum class RevealFace {
    Civilian,
    Impostor,
    Blank,
    Jester,
    Detective,

    /** "Your word": civilians and impostors of an [ImpostorKind.SimilarWord] round. */
    SharedWord,
}

/**
 * @property face how the card looks
 * @property secret the word or clue written on it; empty for the Blank impostor
 */
internal data class RevealCardData(val face: RevealFace, val secret: String)

internal fun revealFaceOf(role: PlayerRole, kind: ImpostorKind): RevealFace = when (role) {
    PlayerRole.Civilian ->
        if (kind == ImpostorKind.SimilarWord) RevealFace.SharedWord else RevealFace.Civilian

    PlayerRole.Impostor ->
        if (kind == ImpostorKind.SimilarWord) RevealFace.SharedWord else RevealFace.Impostor

    PlayerRole.Blank -> RevealFace.Blank
    PlayerRole.Jester -> RevealFace.Jester
    PlayerRole.Detective -> RevealFace.Detective
}

/** The card of [playerIndex] in this round. */
internal fun OfflineGameState.cardOf(playerIndex: Int): RevealCardData {
    val role = roleOf(playerIndex)
    val secret = when (role) {
        PlayerRole.Blank -> ""
        PlayerRole.Impostor -> when (impostorKind) {
            ImpostorKind.SimilarWord -> similarWord.orEmpty()
            ImpostorKind.Clue -> clueOf(playerIndex)
        }

        PlayerRole.Civilian, PlayerRole.Jester, PlayerRole.Detective -> wordEntry?.word.orEmpty()
    }
    return RevealCardData(revealFaceOf(role, impostorKind), secret)
}

/** The clue [playerIndex] reads as an impostor, from the arranged clues of the word. */
internal fun OfflineGameState.clueOf(playerIndex: Int): String {
    val clues = wordEntry?.clue.orEmpty()
    return clues.getOrNull(playerIndex % clues.size.coerceAtLeast(1)).orEmpty()
}
