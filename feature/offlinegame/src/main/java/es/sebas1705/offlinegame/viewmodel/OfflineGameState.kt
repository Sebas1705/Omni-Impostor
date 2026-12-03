package es.sebas1705.offlinegame.viewmodel

import es.sebas1705.common.mvi.MVIBaseState
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.PlayerRole
import es.sebas1705.models.WordDifficulty
import es.sebas1705.models.WordModel
import es.sebas1705.offlinegame.models.OfflineGameResult
import es.sebas1705.offlinegame.models.OfflineGameStep

data class OfflineGameState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val step: OfflineGameStep = OfflineGameStep.Reveal,
    val players: List<String> = emptyList(),
    val alivePlayerIndexes: Set<Int> = emptySet(),
    /** Role of every player index of this round. */
    val roles: Map<Int, PlayerRole> = emptyMap(),
    /** The two players the Detective is told about (one is an impostor); null without a Detective. */
    val detectivePair: Pair<Int, Int>? = null,
    val currentRevealIndex: Int = 0,
    val revealedCurrentCard: Boolean = false,
    val currentSpeakerIndex: Int = 0,
    val wordEntry: WordModel? = null,
    /** Difficulty the word was picked with: [WordDifficulty.Any] when the chosen one could not be used. */
    val difficulty: WordDifficulty = WordDifficulty.Any,
    /** Impostor kind of this round: [ImpostorKind.Clue] when the chosen one could not be used. */
    val impostorKind: ImpostorKind = ImpostorKind.Clue,
    /** The word the impostors get in [ImpostorKind.SimilarWord]; null otherwise. */
    val similarWord: String? = null,
    val correctVotes: Int = 0,
    val incorrectVotes: Int = 0,
    val guessFeedback: String? = null,
    val result: OfflineGameResult? = null,
    val discussionTimerSeconds: Int = 180,
    val timerSecondsLeft: Int = 0,
    val impostorsKnowEachOther: Boolean = false,
    val showNumOfImpostors: Boolean = false,
    // clue text → thumbs up; only populated for impostors' clues
    val clueRatings: Map<String, Boolean> = emptyMap(),
    val ratingsSubmitted: Boolean = false,
) : MVIBaseState {
    /** Players on the impostor team, derived from [roles]. */
    val impostorPlayerIndexes: Set<Int>
        get() = roles.filterValues { it.isImpostorTeam }.keys

    fun roleOf(playerIndex: Int): PlayerRole = roles[playerIndex] ?: PlayerRole.Civilian

    /**
     * True when impostors know what they are: they read clues, may know each other, may guess the word and their clues
     * can be rated. While false, nothing before the result may tell an impostor from a civilian.
     */
    val impostorsKnowTheirRole: Boolean
        get() = impostorKind == ImpostorKind.Clue

    val hasMoreRevealPlayers: Boolean
        get() = currentRevealIndex < players.lastIndex

    val currentPlayerName: String
        get() = players.getOrElse(currentRevealIndex) { "Unknown" }
}


