@file:Suppress("TooManyFunctions")

package es.sebas1705.offlinegame.viewmodel

import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import es.sebas1705.analytics.LogGameEndUseCase
import es.sebas1705.common.BuildConfig
import es.sebas1705.common.mvi.MVIBaseViewModel
import es.sebas1705.common.utlis.extensions.types.logD
import es.sebas1705.common.utlis.extensions.types.logI
import es.sebas1705.common.utlis.extensions.types.logW
import es.sebas1705.core.resources.Musics
import es.sebas1705.core.resources.R
import es.sebas1705.core.resources.Sounds
import es.sebas1705.domain.managers.MediaPlayerManager
import es.sebas1705.domain.managers.SoundPoolManager
import es.sebas1705.game.words.SearchWordsUseCase
import es.sebas1705.game.words.SubmitClueRatingsUseCase
import es.sebas1705.models.ClueRating
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.Modes
import es.sebas1705.models.PlayerRole
import es.sebas1705.offlinegame.models.OfflineGameResult
import es.sebas1705.offlinegame.models.OfflineGameStep
import es.sebas1705.offlinegame.models.OfflineWinner
import es.sebas1705.ranking.RecordOfflineMatchResultUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
@Suppress("TooManyFunctions")
class OfflineGameViewModel internal constructor(
    context: Context,
    private val searchWordsUseCase: SearchWordsUseCase,
    private val recordOfflineMatchResultUseCase: RecordOfflineMatchResultUseCase,
    private val submitClueRatingsUseCase: SubmitClueRatingsUseCase,
    private val logGameEndUseCase: LogGameEndUseCase,
    private val mediaPlayerManager: MediaPlayerManager,
    private val soundPoolManager: SoundPoolManager,
    // Background work (word search, ranking and rating writes). Injectable so tests can run it on
    // their own scheduler instead of the real Dispatchers.IO.
    private val ioDispatcher: CoroutineDispatcher,
) : MVIBaseViewModel<OfflineGameState, OfflineGameIntent>(context) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        searchWordsUseCase: SearchWordsUseCase,
        recordOfflineMatchResultUseCase: RecordOfflineMatchResultUseCase,
        submitClueRatingsUseCase: SubmitClueRatingsUseCase,
        logGameEndUseCase: LogGameEndUseCase,
        mediaPlayerManager: MediaPlayerManager,
        soundPoolManager: SoundPoolManager,
    ) : this(
        context,
        searchWordsUseCase,
        recordOfflineMatchResultUseCase,
        submitClueRatingsUseCase,
        logGameEndUseCase,
        mediaPlayerManager,
        soundPoolManager,
        Dispatchers.IO,
    )

    private companion object {
        const val PREVIEW_MAX_ITEMS = 3
        const val MIN_PLAYERS = 3

        // Firestore only completes a commit once the server acknowledges it. Offline the write is
        // queued in the local cache and the task never finishes, so waiting forever would leave the
        // rating screen stuck. After this long we let the player go on; the write stays queued and
        // is sent when the connection returns.
        const val RATINGS_SUBMIT_TIMEOUT_MS = 5_000L
    }

    // Set synchronously on the first submit so a second tap cannot queue a second batch (each batch
    // increments the counters again once it is finally delivered).
    private var ratingsSubmitStarted = false

    override fun initState(): OfflineGameState = OfflineGameState()

    override fun intentHandler(intent: OfflineGameIntent) =
        when (intent) {
            is OfflineGameIntent.Initialize -> initialize(intent)
            OfflineGameIntent.MarkRevealDone -> markRevealDone()
            OfflineGameIntent.NextRevealPlayer -> nextRevealPlayer()
            is OfflineGameIntent.VotePlayer -> votePlayer(intent.playerIndex)
            is OfflineGameIntent.SubmitGuess -> submitGuess(intent.value)
            OfflineGameIntent.GoToRating -> goToRating()
            is OfflineGameIntent.RateClue -> rateClue(intent.clueText, intent.isPositive)
            OfflineGameIntent.SubmitRatings -> submitRatings()
        }

    @Suppress("LongMethod")
    private fun initialize(
        intent: OfflineGameIntent.Initialize
    ) = execute(ioDispatcher) {
        if (_uiState.value.wordEntry != null) {
            logD("initialize skipped reason=already_initialized")
            return@execute
        }
        runCatching { mediaPlayerManager.changeSong(Musics.GAME) }
            .onFailure { logW("audio switch failed: ${it.message}") }
        logI(
            "initialize start playersRaw=${intent.players.size} categories=${intent.categories.size} " +
                "mode=${intent.mode} impostorsRequested=${intent.impostors} difficulty=${intent.difficulty} " +
                "impostorKind=${intent.impostorKind}"
        )
        val players = intent.players
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        logD("initialize sanitizedPlayers=${players.size} preview=${players.preview()}")

        // The setup screen already requires 3 players, but trimming and de-duplicating names can leave fewer.
        if (players.size < MIN_PLAYERS) {
            logW("initialize aborted reason=not_enough_players players=${players.size}")
            updateUi {
                it.copy(
                    isLoading = false,
                    errorMessage = context.getString(R.string.core_resources_game_error_min_players)
                )
            }
            return@execute
        }

        updateUi {
            it.copy(isLoading = true, errorMessage = null)
        }

        val search = searchWordsUseCase(intent.categories, intent.difficulty, intent.impostorKind, players.size)
        val words = search.words
        logD("initialize wordsFound=${words.size} difficulty=${search.difficulty} impostorKind=${search.impostorKind}")
        if (words.isEmpty()) {
            logW("initialize aborted reason=no_words")
            updateUi {
                it.copy(
                    isLoading = false,
                    errorMessage = context.getString(R.string.core_resources_game_error_no_words)
                )
            }
            return@execute
        }

        val selectedWord = words.random()
        val readsClues = search.impostorKind == ImpostorKind.Clue
        // The search only returns words with a similar word for the other kind.
        val similarWord = if (readsClues) null else selectedWord.similar.random()
        val impostorCount = resolveImpostorCount(
            mode = intent.mode,
            requested = intent.impostors,
            playerCount = players.size
        )
        logD(
            "initialize selectedWord='${selectedWord.word}' clues=${selectedWord.clue.size} " +
                "impostorCount=$impostorCount"
        )

        val roles = RoleAssignment.assign(players.size, impostorCount, intent.enabledRoles)
        val detectivePair = RoleAssignment.detectivePair(roles)
        val impostorIndexes = roles.filterValues { it.isImpostorTeam }.keys
        // Only plain impostors read a clue; the Blank impostor gets none, so it must not take one from the draw.
        val clueIndexes = roles.filterValues { it == PlayerRole.Impostor }.keys
        val startingPlayerIndex = players.indices.random()

        logD(
            "initialize setup ready players=${players.size} alive=${players.size} " +
                "roles=${roles.values.groupingBy { it }.eachCount()} impostorIndexes=$impostorIndexes impostorNames=${impostorIndexes.map { players[it] }} " +
                "startingPlayerIndex=$startingPlayerIndex startingPlayer=${players[startingPlayerIndex]}"
        )

        updateUi {
            it.copy(
                isLoading = false,
                errorMessage = null,
                step = OfflineGameStep.Reveal,
                players = players,
                alivePlayerIndexes = players.indices.toSet(),
                roles = roles,
                detectivePair = detectivePair,
                currentRevealIndex = 0,
                revealedCurrentCard = false,
                currentSpeakerIndex = startingPlayerIndex,
                wordEntry = if (readsClues) {
                    selectedWord.copy(clue = ClueArrangement.arrange(selectedWord.clue, clueIndexes))
                } else {
                    selectedWord
                },
                impostorKind = search.impostorKind,
                similarWord = similarWord,
                difficulty = search.difficulty,
                correctVotes = 0,
                incorrectVotes = 0,
                guessFeedback = null,
                result = null,
                discussionTimerSeconds = intent.discussionTimerSeconds,
                // Neither applies when impostors do not know they are impostors.
                impostorsKnowEachOther = intent.impostorsKnowEachOther && readsClues,
                showNumOfImpostors = intent.showNumOfImpostors && readsClues,
            )
        }
        logI("initialize done step=${OfflineGameStep.Reveal}")
    }

    private fun markRevealDone() = updateUi { state ->
        if (state.step != OfflineGameStep.Reveal) {
            logW("markRevealDone ignored reason=invalid_step currentStep=${state.step}")
            state
        } else {
            logD("markRevealDone playerIndex=${state.currentRevealIndex} player=${state.currentPlayerName}")
            state.copy(revealedCurrentCard = true)
        }
    }

    private fun nextRevealPlayer() = execute {
        // The flag is set while the transition is applied, in the same coroutine that starts the
        // timer. Reset on every run because `update` may retry the lambda.
        var startTimer = false
        _uiState.update { state ->
            startTimer = false
            if (state.step != OfflineGameStep.Reveal || !state.revealedCurrentCard) {
                logW(
                    "nextRevealPlayer ignored step=${state.step} " +
                        "revealedCurrentCard=${state.revealedCurrentCard}"
                )
                return@update state
            }

            if (!state.hasMoreRevealPlayers) {
                logI(
                    "nextRevealPlayer transition=Discussion startingSpeakerIndex=${state.currentSpeakerIndex} " +
                        "startingSpeaker=${state.players[state.currentSpeakerIndex]}"
                )
                startTimer = state.discussionTimerSeconds > 0
                return@update state.copy(
                    step = OfflineGameStep.Discussion,
                    timerSecondsLeft = state.discussionTimerSeconds,
                    guessFeedback = context.getString(
                        R.string.core_resources_game_starts_discussion,
                        state.players[state.currentSpeakerIndex]
                    )
                )
            }

            val nextIndex = state.currentRevealIndex + 1
            logD(
                "nextRevealPlayer advance from=${state.currentRevealIndex}:${state.currentPlayerName} " +
                    "to=$nextIndex:${state.players[nextIndex]}"
            )

            state.copy(
                currentRevealIndex = nextIndex,
                revealedCurrentCard = false
            )
        }
        if (startTimer) startDiscussionTimer()
    }

    // Only delays and cheap state updates, so it does not need Dispatchers.IO.
    private fun startDiscussionTimer() = execute {
        logD("startDiscussionTimer started seconds=${_uiState.value.timerSecondsLeft}")
        while (true) {
            delay(1000L)
            val current = _uiState.value
            if (current.step != OfflineGameStep.Discussion || current.timerSecondsLeft <= 0) break
            _uiState.update { it.copy(timerSecondsLeft = (it.timerSecondsLeft - 1).coerceAtLeast(0)) }
        }
        logD("startDiscussionTimer ended")
    }

    // Side effects (sfx, ranking) run after `update` has settled: its lambda may be retried and must stay pure.
    @Suppress("LongMethod")
    private fun votePlayer(
        playerIndex: Int
    ) = execute {
        var sfx: Sounds? = null
        var finished: OfflineGameState? = null
        var votedOutIndex: Int? = null
        _uiState.update { state ->
            sfx = null
            finished = null
            votedOutIndex = null
            logD(
                "votePlayer attempt index=$playerIndex " +
                    "name=${state.players.getOrNull(playerIndex)} step=${state.step} alive=${state.alivePlayerIndexes.size}"
            )
            if (state.step != OfflineGameStep.Discussion || playerIndex !in state.alivePlayerIndexes) {
                logW(
                    "votePlayer ignored reason=${if (state.step != OfflineGameStep.Discussion) "invalid_step" else "player_not_alive"}"
                )
                return@update state
            }

            val isImpostor = state.roleOf(playerIndex).isImpostorTeam
            val newAlive = state.alivePlayerIndexes - playerIndex
            val correctVotes = if (isImpostor) state.correctVotes + 1 else state.correctVotes
            val incorrectVotes = if (isImpostor) state.incorrectVotes else state.incorrectVotes + 1
            val result = buildResultIfFinished(state, newAlive, correctVotes, incorrectVotes, playerIndex)
            val playerName = state.players.getOrElse(playerIndex) { "?" }
            logD(
                "votePlayer processed name=$playerName role=${if (isImpostor) "impostor" else "civilian"} " +
                    "aliveAfter=${newAlive.size} correctVotes=$correctVotes incorrectVotes=$incorrectVotes"
            )

            if (result == null) {
                sfx = Sounds.CLK_CASUAL
                state.copy(
                    alivePlayerIndexes = newAlive,
                    correctVotes = correctVotes,
                    incorrectVotes = incorrectVotes,
                    guessFeedback = voteFeedback(playerName, isImpostor, state.impostorsKnowTheirRole)
                )
            } else {
                logI("votePlayer finished result=${describeResult(result)}")
                sfx = when (result.winner) {
                    OfflineWinner.Civilians,
                    OfflineWinner.Jester -> Sounds.SND_WIN
                    OfflineWinner.Impostors -> Sounds.SND_LOSE
                    OfflineWinner.Tie -> Sounds.SND_BOWING
                }
                state.copy(
                    alivePlayerIndexes = newAlive,
                    correctVotes = correctVotes,
                    incorrectVotes = incorrectVotes,
                    step = OfflineGameStep.Result,
                    result = result,
                    guessFeedback = null
                ).also {
                    finished = it
                    votedOutIndex = playerIndex
                }
            }
        }
        sfx?.let { sound ->
            runCatching { soundPoolManager.play(sound) }
                .onFailure { logW("sfx $sound failed: ${it.message}") }
        }
        finished?.let { done ->
            val winner = requireNotNull(done.result).winner
            logGameEnd(done, winner)
            recordRankingForWinner(done, winner, votedOutIndex)
        }
    }

    private fun submitGuess(
        value: String
    ) = execute {
        var impostorsWon: OfflineGameState? = null
        _uiState.update { state ->
            impostorsWon = null
            logD(
                "submitGuess attempt raw='${value.trim()}' step=${state.step} hasWord=${state.wordEntry != null}"
            )
            // In a Similar Word round nobody knows they are an impostor, so there is no guess to make.
            if (state.step != OfflineGameStep.Discussion || state.wordEntry == null || !state.impostorsKnowTheirRole) {
                logW("submitGuess ignored reason=invalid_state kind=${state.impostorKind}")
                return@update state
            }

            val guess = normalize(value)
            val solution = normalize(state.wordEntry.word)
            if (guess.isBlank()) {
                logW("submitGuess rejected reason=blank_guess")
                return@update state.copy(
                    guessFeedback = context.getString(R.string.core_resources_game_guess_empty)
                )
            }

            if (guess == solution) {
                logI("submitGuess success winner=Impostors guessedWord='${state.wordEntry.word}'")
                state.copy(
                    step = OfflineGameStep.Result,
                    result = OfflineGameResult(
                        winner = OfflineWinner.Impostors,
                        reason = context.getString(R.string.core_resources_game_reason_guess_win),
                        word = state.wordEntry.word,
                        impostorNames = state.impostorPlayerIndexes.map { state.players[it] },
                        correctVotes = state.correctVotes,
                        incorrectVotes = state.incorrectVotes
                    ),
                    guessFeedback = null
                ).also { impostorsWon = it }
            } else {
                logD("submitGuess failed normalizedGuess='$guess' solution='$solution'")
                state.copy(guessFeedback = context.getString(R.string.core_resources_game_guess_wrong))
            }
        }
        impostorsWon?.let { done ->
            runCatching { soundPoolManager.play(Sounds.SND_LOSE) }
                .onFailure { logW("sfx guess-win failed: ${it.message}") }
            logGameEnd(done, OfflineWinner.Impostors)
            recordRankingForWinner(done, OfflineWinner.Impostors, votedOutIndex = null)
        }
    }

    private fun goToRating() = updateUi { state ->
        // Similar Word impostors read no clue, so such a round has no rating step.
        if (state.step != OfflineGameStep.Result || !state.impostorsKnowTheirRole) {
            logW("goToRating ignored currentStep=${state.step} kind=${state.impostorKind}")
            return@updateUi state
        }
        // Only plain impostors read a clue, so only theirs can be rated.
        val clueReaders = state.roles.filterValues { it == PlayerRole.Impostor }.keys
        val impostorClues = clueReaders.map { state.clueOf(it) }.filter { it.isNotEmpty() }.distinct()
        val initialRatings = impostorClues.associateWith { true }
        logD("goToRating impostorClues=$impostorClues")
        ratingsSubmitStarted = false
        state.copy(step = OfflineGameStep.Rating, clueRatings = initialRatings, ratingsSubmitted = false)
    }

    private fun rateClue(clueText: String, isPositive: Boolean) = updateUi { state ->
        state.copy(clueRatings = state.clueRatings + (clueText to isPositive))
    }

    private fun submitRatings(): Job {
        if (ratingsSubmitStarted) {
            logW("submitRatings ignored reason=already_submitted")
            return Job().apply { complete() }
        }
        ratingsSubmitStarted = true
        return execute(ioDispatcher) { doSubmitRatings() }
    }

    private suspend fun doSubmitRatings() {
        val state = _uiState.value
        val word = state.wordEntry?.word.orEmpty()
        val category = state.wordEntry?.category?.name.orEmpty()
        val ratings = state.clueRatings.map { (clue, positive) ->
            ClueRating(word = word, category = category, clue = clue, isPositive = positive)
        }
        logI("submitRatings count=${ratings.size} word='$word'")
        val finished = withTimeoutOrNull(RATINGS_SUBMIT_TIMEOUT_MS) {
            // Not runCatching: it would swallow the timeout's cancellation.
            try {
                submitClueRatingsUseCase(ratings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logW("submitRatings failed: ${e.message}")
                false
            }
        }
        if (finished == null) logW("submitRatings timed out, the write stays queued offline")
        updateUi { it.copy(ratingsSubmitted = true) }
    }

    private fun buildResultIfFinished(
        state: OfflineGameState,
        aliveIndexes: Set<Int>,
        correctVotes: Int,
        incorrectVotes: Int,
        votedOutIndex: Int
    ): OfflineGameResult? {
        val aliveImpostors = aliveIndexes.intersect(state.impostorPlayerIndexes)
        val aliveCivilians = aliveIndexes - state.impostorPlayerIndexes
        val isFinalDuel = aliveCivilians.size == 1 && aliveImpostors.size == 1
        val impostorsForceWin = aliveImpostors.size > aliveCivilians.size
        logD(
            "buildResultIfFinished aliveImpostors=${aliveImpostors.size} aliveCivilians=${aliveCivilians.size} " +
                "isFinalDuel=$isFinalDuel impostorsForceWin=$impostorsForceWin"
        )

        val winnerAndReason = when {
            state.roleOf(votedOutIndex) == PlayerRole.Jester -> {
                OfflineWinner.Jester to context.getString(
                    R.string.core_resources_game_reason_jester_voted,
                    state.players.getOrElse(votedOutIndex) { "?" }
                )
            }

            aliveImpostors.isEmpty() -> {
                OfflineWinner.Civilians to context.getString(
                    R.string.core_resources_game_reason_all_impostors_voted
                )
            }

            aliveCivilians.isEmpty() -> {
                OfflineWinner.Impostors to context.getString(
                    R.string.core_resources_game_reason_no_civilians
                )
            }

            impostorsForceWin -> {
                OfflineWinner.Impostors to context.getString(
                    R.string.core_resources_game_reason_impostors_outnumber
                )
            }

            isFinalDuel -> {
                OfflineWinner.Tie to context.getString(R.string.core_resources_game_reason_tie)
            }

            else -> return null
        }

        val winner = winnerAndReason.first
        val reason = winnerAndReason.second

        return OfflineGameResult(
            winner = winner,
            reason = reason,
            word = state.wordEntry?.word.orEmpty(),
            impostorNames = state.impostorPlayerIndexes.map { state.players[it] },
            impostorWord = state.similarWord,
            correctVotes = correctVotes,
            incorrectVotes = incorrectVotes
        ).also { logI("buildResultIfFinished resolved=${describeResult(it)}") }
    }

    private fun resolveImpostorCount(
        mode: Modes,
        requested: Int,
        playerCount: Int
    ): Int {
        val maxImpostors = (playerCount - 1).coerceAtLeast(1)
        val resolved = when (mode) {
            Modes.Classic -> requested.coerceIn(1, maxImpostors)
            Modes.Chaos -> Random.nextInt(from = 1, until = requested.coerceAtMost(maxImpostors) + 1)
        }
        logD(
            "resolveImpostorCount mode=$mode requested=$requested playerCount=$playerCount " +
                "max=$maxImpostors resolved=$resolved"
        )
        return resolved
    }

    // Only debug builds name the role, and never in a game where impostors do not know it.
    private fun voteFeedback(playerName: String, isImpostor: Boolean, mayName: Boolean): String = context.getString(
        when {
            !BuildConfig.DEBUG || !mayName -> R.string.core_resources_game_vote_reveal_neutral
            isImpostor -> R.string.core_resources_game_vote_reveal_impostor
            else -> R.string.core_resources_game_vote_reveal_civilian
        },
        playerName
    )

    private fun normalize(text: String): String {
        val normalized = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
        return normalized.replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "").lowercase()
    }

    // A round is one vote, so a game won by guessing the word before anybody is voted out has none.
    private fun logGameEnd(state: OfflineGameState, winner: OfflineWinner) {
        runCatching {
            val votes = state.correctVotes + state.incorrectVotes
            logGameEndUseCase(state.difficulty, winner, votes, state.impostorKind)
        }.onFailure { logW("logGameEnd failed: ${it.message}") }
    }

    // The Jester only scores when they themselves were voted out; on every other result they count as a loser.
    private fun recordRankingForWinner(
        state: OfflineGameState,
        winner: OfflineWinner,
        votedOutIndex: Int?
    ) {
        val players = state.players
        val namesOf = { predicate: (PlayerRole) -> Boolean ->
            players.filterIndexed { index, _ -> predicate(state.roleOf(index)) }.toSet()
        }
        val civilianWinnerNames = when (winner) {
            OfflineWinner.Civilians -> namesOf { it.isCivilianSide && it != PlayerRole.Jester }
            else -> emptySet()
        }
        val impostorWinnerNames = when (winner) {
            OfflineWinner.Impostors -> namesOf { it.isImpostorTeam }
            else -> emptySet()
        }
        val jesterWinnerNames = when (winner) {
            OfflineWinner.Jester -> setOfNotNull(votedOutIndex?.let { players.getOrNull(it) })
            else -> emptySet()
        }
        logI(
            "recordRankingForWinner winner=$winner players=${players.size} " +
                "civilianWinners=${civilianWinnerNames.preview()} impostorWinners=${impostorWinnerNames.preview()} " +
                "jesterWinners=${jesterWinnerNames.preview()}"
        )

        execute(ioDispatcher) {
            runCatching {
                recordOfflineMatchResultUseCase(
                    allPlayerNames = players.toSet(),
                    civilianWinnerNames = civilianWinnerNames,
                    impostorWinnerNames = impostorWinnerNames,
                    jesterWinnerNames = jesterWinnerNames
                )
                logD("recordRankingForWinner persisted allPlayers=${players.size}")
            }.onFailure { throwable ->
                logW("recordRankingForWinner failed: ${throwable.message}")
            }
        }
    }


    override fun onCleared() {
        super.onCleared()
        runCatching { mediaPlayerManager.changeSong(Musics.BACKGROUND) }
            .onFailure { logW("audio restore background failed: ${it.message}") }
    }

    private fun describeResult(result: OfflineGameResult): String =
        "winner=${result.winner} word='${result.word}' impostors=${result.impostorNames.preview()} " +
            "votes(correct=${result.correctVotes}, incorrect=${result.incorrectVotes})"

    private fun Iterable<*>.preview(limit: Int = PREVIEW_MAX_ITEMS): String {
        val values = this.toList()
        if (values.isEmpty()) return "[]"
        val head = values.take(limit).joinToString(prefix = "[", postfix = "")
        return if (values.size > limit) "$head, ...] (size=${values.size})" else "$head]"
    }
}


