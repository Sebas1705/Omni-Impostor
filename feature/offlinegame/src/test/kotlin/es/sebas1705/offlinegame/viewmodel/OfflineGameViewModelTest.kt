package es.sebas1705.offlinegame.viewmodel

import android.content.res.Configuration
import es.sebas1705.analytics.LogGameEndUseCase
import es.sebas1705.core.resources.R
import es.sebas1705.core.resources.Sounds
import es.sebas1705.domain.managers.MediaPlayerManager
import es.sebas1705.domain.managers.SoundPoolManager
import es.sebas1705.game.words.SearchWordsUseCase
import es.sebas1705.game.words.SubmitClueRatingsUseCase
import es.sebas1705.game.words.WordSearchResult
import es.sebas1705.models.Categories
import es.sebas1705.models.ClueRating
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.Modes
import es.sebas1705.models.PlayerRole
import es.sebas1705.models.WordDifficulty
import es.sebas1705.models.WordModel
import es.sebas1705.offlinegame.models.OfflineGameStep
import es.sebas1705.offlinegame.models.OfflineWinner
import es.sebas1705.ranking.RecordOfflineMatchResultUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.never
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Main is a [StandardTestDispatcher], like the real Main dispatcher (not immediate): work launched
 * with `execute`/`updateUi` only runs when the test calls [settle]. That is what exposed the
 * discussion-timer race, so these tests must not use an unconfined Main. The view model's IO
 * dispatcher shares the same scheduler, so background work is just as deterministic.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OfflineGameViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val collectors = mutableListOf<Job>()

    private val searchWords: SearchWordsUseCase = mock()
    private val recordMatch: RecordOfflineMatchResultUseCase = mock()
    private val submitRatings: SubmitClueRatingsUseCase = mock()
    private val logGameEnd: LogGameEndUseCase = mock()
    private val mediaPlayer: MediaPlayerManager = mock()
    private val soundPool: SoundPoolManager = mock()

    private val word = WordModel(
        word = "Árbol",
        clue = listOf("hojas", "raíces", "sombra", "madera"),
        category = Categories.ANIMALS,
    )
    private val names = listOf("Ana", "Beto", "Carla", "Dani")

    private lateinit var vm: OfflineGameViewModel

    private val state get() = vm.uiState.value

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        givenSearch(WordSearchResult(listOf(word)))
        submitRatings.stub { onBlocking { invoke(any()) } doReturn true }
        vm = newViewModel()
    }

    @After
    fun tearDown() {
        collectors.forEach { it.cancel() }
        Dispatchers.resetMain()
    }

    // region timer

    @Test
    fun `discussion timer starts counting down once the last reveal is done`() {
        startDiscussion(timerSeconds = 3)

        assertEquals(OfflineGameStep.Discussion, state.step)
        assertEquals(3, state.timerSecondsLeft)

        tick(1_000)
        assertEquals(2, state.timerSecondsLeft)
        tick(2_000)
        assertEquals(0, state.timerSecondsLeft)
        tick(5_000)
        assertEquals(0, state.timerSecondsLeft)
    }

    @Test
    fun `discussion timer does not start when the timer is disabled`() {
        startDiscussion(timerSeconds = 0)

        tick(5_000)

        assertEquals(OfflineGameStep.Discussion, state.step)
        assertEquals(0, state.timerSecondsLeft)
    }

    @Test
    fun `discussion timer stops when the game ends`() {
        startDiscussion(timerSeconds = 30)
        send(OfflineGameIntent.SubmitGuess("arbol"))
        assertEquals(OfflineGameStep.Result, state.step)
        val left = state.timerSecondsLeft

        tick(5_000)

        assertEquals(left, state.timerSecondsLeft)
    }

    // endregion

    // region reveal

    @Test
    fun `reveal walks every player once and then moves to discussion`() {
        init()
        assertEquals(OfflineGameStep.Reveal, state.step)

        names.indices.forEach { index ->
            assertEquals(index, state.currentRevealIndex)
            send(OfflineGameIntent.NextRevealPlayer)
            assertEquals("next before the card is revealed must be ignored", index, state.currentRevealIndex)
            send(OfflineGameIntent.MarkRevealDone)
            send(OfflineGameIntent.NextRevealPlayer)
        }

        assertEquals(OfflineGameStep.Discussion, state.step)
        assertNotNull(state.guessFeedback)
    }

    // endregion

    // region voting

    @Test
    fun `voting out the only impostor makes civilians win and records the ranking once`() {
        startDiscussion()
        val impostor = state.impostorPlayerIndexes.single()

        send(OfflineGameIntent.VotePlayer(impostor))

        val result = requireNotNull(state.result)
        assertEquals(OfflineGameStep.Result, state.step)
        assertEquals(OfflineWinner.Civilians, result.winner)
        assertEquals(1, result.correctVotes)
        assertEquals(0, result.incorrectVotes)
        verify(soundPool).play(Sounds.SND_WIN, 1f)
        verifyBlocking(recordMatch, times(1)) {
            invoke(
                eq(names.toSet()),
                eq(names.filterIndexed { i, _ -> i != impostor }.toSet()),
                eq(emptySet()),
                eq(emptySet()),
            )
        }
    }

    @Test
    fun `voting a civilian keeps playing and does not record the ranking`() {
        startDiscussion()
        val civilian = (state.alivePlayerIndexes - state.impostorPlayerIndexes).first()

        send(OfflineGameIntent.VotePlayer(civilian))

        assertEquals(OfflineGameStep.Discussion, state.step)
        assertFalse(civilian in state.alivePlayerIndexes)
        assertEquals(1, state.incorrectVotes)
        assertNull(state.result)
        verify(soundPool).play(Sounds.CLK_CASUAL, 1f)
        verifyNoInteractions(recordMatch)
    }

    @Test
    fun `final duel between one civilian and one impostor is a tie`() {
        startDiscussion()
        val civilians = (state.alivePlayerIndexes - state.impostorPlayerIndexes).toList()

        send(OfflineGameIntent.VotePlayer(civilians[0]))
        assertEquals(OfflineGameStep.Discussion, state.step)
        send(OfflineGameIntent.VotePlayer(civilians[1]))

        assertEquals(OfflineGameStep.Result, state.step)
        assertEquals(OfflineWinner.Tie, requireNotNull(state.result).winner)
        verify(soundPool).play(Sounds.SND_BOWING, 1f)
        verifyBlocking(recordMatch, times(1)) {
            invoke(eq(names.toSet()), eq(emptySet()), eq(emptySet()), eq(emptySet()))
        }
    }

    @Test
    fun `impostors win when they outnumber the remaining civilians`() {
        startDiscussion(
            players = listOf("A", "B", "C", "D", "E"),
            impostors = 2,
        )
        val civilians = (state.alivePlayerIndexes - state.impostorPlayerIndexes).toList()

        send(OfflineGameIntent.VotePlayer(civilians[0]))
        assertEquals(OfflineGameStep.Discussion, state.step)
        send(OfflineGameIntent.VotePlayer(civilians[1]))

        assertEquals(OfflineWinner.Impostors, requireNotNull(state.result).winner)
        verify(soundPool).play(Sounds.SND_LOSE, 1f)
        val impostorNames = state.impostorPlayerIndexes.map { state.players[it] }.toSet()
        verifyBlocking(recordMatch, times(1)) {
            invoke(eq(setOf("A", "B", "C", "D", "E")), eq(emptySet()), eq(impostorNames), eq(emptySet()))
        }
    }

    @Test
    fun `voting the same player twice or outside the discussion is ignored`() {
        init()
        send(OfflineGameIntent.VotePlayer(0))
        assertEquals("vote during reveal", names.indices.toSet(), state.alivePlayerIndexes)

        startDiscussion()
        val civilian = (state.alivePlayerIndexes - state.impostorPlayerIndexes).first()
        send(OfflineGameIntent.VotePlayer(civilian))
        val afterFirst = state

        send(OfflineGameIntent.VotePlayer(civilian))

        assertEquals(afterFirst.alivePlayerIndexes, state.alivePlayerIndexes)
        assertEquals(afterFirst.incorrectVotes, state.incorrectVotes)
    }

    // endregion

    // region guess

    @Test
    fun `a correct guess ignoring case and accents makes impostors win`() {
        startDiscussion()

        send(OfflineGameIntent.SubmitGuess("  ARBOL "))

        val result = requireNotNull(state.result)
        assertEquals(OfflineGameStep.Result, state.step)
        assertEquals(OfflineWinner.Impostors, result.winner)
        assertEquals("Árbol", result.word)
        verify(soundPool).play(Sounds.SND_LOSE, 1f)
        val impostorNames = state.impostorPlayerIndexes.map { state.players[it] }.toSet()
        verifyBlocking(recordMatch, times(1)) {
            invoke(eq(names.toSet()), eq(emptySet()), eq(impostorNames), eq(emptySet()))
        }
    }

    @Test
    fun `a wrong or blank guess keeps the discussion going with feedback`() {
        startDiscussion()

        send(OfflineGameIntent.SubmitGuess("roble"))
        assertEquals(OfflineGameStep.Discussion, state.step)
        assertEquals(context.getString(R.string.core_resources_game_guess_wrong), state.guessFeedback)

        send(OfflineGameIntent.SubmitGuess("   "))
        assertEquals(OfflineGameStep.Discussion, state.step)
        assertEquals(context.getString(R.string.core_resources_game_guess_empty), state.guessFeedback)
        verifyNoInteractions(recordMatch)
    }

    // endregion

    // region setup

    @Test
    fun `classic mode clamps the requested impostors between 1 and players minus 1`() {
        assertEquals(3, impostorsFor(Modes.Classic, requested = 10, players = names))
        assertEquals(1, impostorsFor(Modes.Classic, requested = 0, players = names))
        assertEquals(2, impostorsFor(Modes.Classic, requested = 2, players = listOf("A", "B", "C", "D", "E")))
    }

    @Test
    fun `chaos mode picks between 1 and the capped requested impostors`() {
        val five = listOf("A", "B", "C", "D", "E")
        val counts = List(25) { impostorsFor(Modes.Chaos, requested = 3, players = five) }
        assertTrue("counts=$counts", counts.all { it in 1..3 })

        val capped = List(25) { impostorsFor(Modes.Chaos, requested = 10, players = names) }
        assertTrue("capped=$capped", capped.all { it in 1..3 })
    }

    @Test
    fun `duplicated names that leave fewer than 3 players are rejected`() {
        send(initialize(listOf("Ana", " Ana ", "Ana", "Beto")))
        awaitUntil { it.errorMessage != null }

        assertEquals(context.getString(R.string.core_resources_game_error_min_players), state.errorMessage)
        assertNull(state.wordEntry)
        assertFalse(state.isLoading)
        verifyNoInteractions(searchWords)
    }

    @Test
    fun `names are trimmed and de-duplicated before the game starts`() {
        send(initialize(listOf(" Ana", "Beto ", "Ana", "Carla", "  ")))
        awaitUntil { it.wordEntry != null }

        assertEquals(listOf("Ana", "Beto", "Carla"), state.players)
    }

    @Test
    fun `no words available shows an error and does not start`() {
        givenSearch(WordSearchResult())

        send(initialize(names))
        awaitUntil { it.errorMessage != null }

        assertEquals(context.getString(R.string.core_resources_game_error_no_words), state.errorMessage)
        assertNull(state.wordEntry)
    }

    @Test
    fun `initialize twice keeps the first game`() {
        init()
        val first = state

        send(initialize(listOf("X", "Y", "Z")))

        assertEquals(first.players, state.players)
        assertEquals(first.impostorPlayerIndexes, state.impostorPlayerIndexes)
    }

    // endregion

    // region rating

    @Test
    fun `ratings start positive for every impostor clue and are submitted once`() {
        startDiscussion()
        send(OfflineGameIntent.SubmitGuess("arbol"))
        send(OfflineGameIntent.GoToRating)

        val arranged = state.wordEntry!!.clue
        val impostorClues = state.impostorPlayerIndexes.map { arranged[it % arranged.size] }
        assertEquals(OfflineGameStep.Rating, state.step)
        assertEquals(impostorClues.associateWith { true }, state.clueRatings)

        val disliked = impostorClues.first()
        send(OfflineGameIntent.RateClue(disliked, isPositive = false))
        send(OfflineGameIntent.SubmitRatings)
        awaitUntil { it.ratingsSubmitted }

        val expected = impostorClues.map {
            ClueRating(word = "Árbol", category = "ANIMALS", clue = it, isPositive = it != disliked)
        }
        verifyBlocking(submitRatings, times(1)) { invoke(eq(expected)) }
    }

    @Test
    fun `a submit that never finishes offline lets the player go on and is not queued twice`() {
        submitRatings.stub { onBlocking { invoke(any()) } doSuspendableAnswer { awaitCancellation() } }
        startDiscussion()
        send(OfflineGameIntent.SubmitGuess("arbol"))
        send(OfflineGameIntent.GoToRating)

        send(OfflineGameIntent.SubmitRatings)
        assertFalse(state.ratingsSubmitted)
        // A second tap while the first batch is still pending must not queue another one.
        send(OfflineGameIntent.SubmitRatings)

        tick(10_000)

        assertTrue(state.ratingsSubmitted)
        verifyBlocking(submitRatings, times(1)) { invoke(any()) }
    }

    @Test
    fun `going to rating before the game is over is ignored`() {
        startDiscussion()

        send(OfflineGameIntent.GoToRating)

        assertEquals(OfflineGameStep.Discussion, state.step)
        assertTrue(state.clueRatings.isEmpty())
    }

    // endregion

    // region language

    @Test
    fun `texts built by the view model follow the app language and not the system one`() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale("es"))
        try {
            startDiscussion()

            val speaker = state.players[state.currentSpeakerIndex]
            val spanish = context.createConfigurationContext(
                Configuration(context.resources.configuration).apply { setLocale(Locale("es")) }
            )
            val expected = spanish.getString(R.string.core_resources_game_starts_discussion, speaker)
            assertEquals(expected, state.guessFeedback)
            // The system (application) context stays in English, so the test proves the language is really switched.
            assertNotEquals(
                context.getString(R.string.core_resources_game_starts_discussion, speaker),
                state.guessFeedback
            )
        } finally {
            Locale.setDefault(previous)
        }
    }

    // endregion

    // region special roles

    private val sixPlayers = listOf("Ana", "Beto", "Carla", "Dani", "Eva", "Fran")

    private fun indexOf(role: PlayerRole) = state.roles.entries.single { it.value == role }.key

    @Test
    fun `no special role is dealt unless it is switched on`() {
        startDiscussion(players = sixPlayers, impostors = 2)

        assertTrue(state.roles.values.all { it == PlayerRole.Civilian || it == PlayerRole.Impostor })
        assertNull(state.detectivePair)
    }

    @Test
    fun `enabled roles are dealt once each and the impostor count stays the same`() {
        startDiscussion(players = sixPlayers, impostors = 2, enabledRoles = PlayerRole.specials.toSet())

        PlayerRole.specials.forEach { role ->
            assertEquals("$role", 1, state.roles.values.count { it == role })
        }
        assertEquals(2, state.impostorPlayerIndexes.size)
    }

    @Test
    fun `the detective is told a pair with exactly one impostor and never themselves`() {
        repeat(20) {
            vm = newViewModel()
            init(players = sixPlayers, enabledRoles = setOf(PlayerRole.Detective))
            val detective = indexOf(PlayerRole.Detective)
            val (a, b) = requireNotNull(state.detectivePair)

            assertTrue(detective != a && detective != b)
            assertEquals(1, listOf(a, b).count { state.roleOf(it).isImpostorTeam })
        }
    }

    @Test
    fun `voting out the jester ends the game at once and only the jester scores`() {
        startDiscussion(players = sixPlayers, enabledRoles = setOf(PlayerRole.Jester))
        val jester = indexOf(PlayerRole.Jester)

        send(OfflineGameIntent.VotePlayer(jester))

        val result = requireNotNull(state.result)
        assertEquals(OfflineGameStep.Result, state.step)
        assertEquals(OfflineWinner.Jester, result.winner)
        assertEquals(0, result.correctVotes)
        assertEquals(1, result.incorrectVotes)
        verify(soundPool).play(Sounds.SND_WIN, 1f)
        verifyBlocking(recordMatch, times(1)) {
            invoke(eq(sixPlayers.toSet()), eq(emptySet()), eq(emptySet()), eq(setOf(sixPlayers[jester])))
        }
    }

    @Test
    fun `the jester does not win when the civilians do`() {
        startDiscussion(players = sixPlayers, enabledRoles = setOf(PlayerRole.Jester))
        val jester = indexOf(PlayerRole.Jester)
        val impostor = state.impostorPlayerIndexes.single()

        send(OfflineGameIntent.VotePlayer(impostor))

        assertEquals(OfflineWinner.Civilians, requireNotNull(state.result).winner)
        val winners = sixPlayers.filterIndexed { i, _ -> i != impostor && i != jester }.toSet()
        verifyBlocking(recordMatch, times(1)) {
            invoke(eq(sixPlayers.toSet()), eq(winners), eq(emptySet()), eq(emptySet()))
        }
    }

    @Test
    fun `the jester counts as a civilian when the impostors outnumber the group`() {
        startDiscussion(players = sixPlayers, impostors = 2, enabledRoles = setOf(PlayerRole.Jester))
        val civilians = state.roles.filterValues { it == PlayerRole.Civilian }.keys.toList()

        // 6 players: 2 impostors, the jester and 3 civilians. Removing 2 civilians leaves 2 impostors against 2.
        send(OfflineGameIntent.VotePlayer(civilians[0]))
        send(OfflineGameIntent.VotePlayer(civilians[1]))
        assertEquals(OfflineGameStep.Discussion, state.step)

        send(OfflineGameIntent.VotePlayer(civilians[2]))
        assertEquals(OfflineWinner.Impostors, requireNotNull(state.result).winner)
    }

    @Test
    fun `the blank impostor counts as an impostor when voted`() {
        startDiscussion(players = sixPlayers, impostors = 2, enabledRoles = setOf(PlayerRole.Blank))
        val blank = indexOf(PlayerRole.Blank)
        val impostor = indexOf(PlayerRole.Impostor)

        send(OfflineGameIntent.VotePlayer(blank))
        assertEquals(1, state.correctVotes)
        assertEquals(OfflineGameStep.Discussion, state.step)

        send(OfflineGameIntent.VotePlayer(impostor))
        assertEquals(OfflineWinner.Civilians, requireNotNull(state.result).winner)
    }

    @Test
    fun `impostor winners include the blank impostor`() {
        startDiscussion(players = sixPlayers, impostors = 2, enabledRoles = setOf(PlayerRole.Blank))
        val impostors = state.impostorPlayerIndexes

        send(OfflineGameIntent.SubmitGuess("arbol"))

        verifyBlocking(recordMatch, times(1)) {
            invoke(
                eq(sixPlayers.toSet()),
                eq(emptySet()),
                eq(sixPlayers.filterIndexed { i, _ -> i in impostors }.toSet()),
                eq(emptySet()),
            )
        }
    }

    @Test
    fun `only plain impostors have a clue to rate`() {
        startDiscussion(players = sixPlayers, impostors = 2, enabledRoles = setOf(PlayerRole.Blank))
        send(OfflineGameIntent.SubmitGuess("arbol"))
        send(OfflineGameIntent.GoToRating)

        val arranged = state.wordEntry!!.clue
        val expected = arranged[indexOf(PlayerRole.Impostor) % arranged.size]
        assertEquals(mapOf(expected to true), state.clueRatings)
    }

    // endregion

    // region difficulty and analytics

    @Test
    fun `the word is searched with the chosen difficulty`() {
        givenSearch(WordSearchResult(listOf(word), WordDifficulty.Hard))

        send(initialize(names, difficulty = WordDifficulty.Hard))
        awaitUntil { it.wordEntry != null }

        verifyBlocking(searchWords) {
            invoke(eq(setOf(Categories.ANIMALS)), eq(WordDifficulty.Hard), eq(ImpostorKind.Clue), eq(4))
        }
        assertEquals(WordDifficulty.Hard, state.difficulty)
    }

    @Test
    fun `the end of a game is logged once with the difficulty really played and the votes held`() {
        // The search fell back: the event must not credit the word to the level that was asked for.
        givenSearch(WordSearchResult(listOf(word), WordDifficulty.Any))
        send(initialize(names, difficulty = WordDifficulty.Easy))
        awaitUntil { it.wordEntry != null }
        repeat(names.size) {
            send(OfflineGameIntent.MarkRevealDone)
            send(OfflineGameIntent.NextRevealPlayer)
        }
        val civilian = (state.alivePlayerIndexes - state.impostorPlayerIndexes).first()
        send(OfflineGameIntent.VotePlayer(civilian))
        verifyNoInteractions(logGameEnd)

        val impostor = state.impostorPlayerIndexes.single()
        send(OfflineGameIntent.VotePlayer(impostor))
        send(OfflineGameIntent.VotePlayer(impostor))

        verify(logGameEnd, times(1)).invoke(WordDifficulty.Any, OfflineWinner.Civilians, 2, ImpostorKind.Clue)
    }

    @Test
    fun `a game won by guessing the word is logged with the votes held before it`() {
        givenSearch(WordSearchResult(listOf(word), WordDifficulty.Normal))
        startDiscussion()

        send(OfflineGameIntent.SubmitGuess("arbol"))
        send(OfflineGameIntent.SubmitGuess("arbol"))

        verify(logGameEnd, times(1)).invoke(WordDifficulty.Normal, OfflineWinner.Impostors, 0, ImpostorKind.Clue)
    }

    @Test
    fun `a failing analytics call does not stop the result or the ranking`() {
        whenever(logGameEnd.invoke(any(), any(), any(), any())).thenThrow(IllegalStateException("no analytics"))
        startDiscussion()

        send(OfflineGameIntent.SubmitGuess("arbol"))

        assertEquals(OfflineGameStep.Result, state.step)
        verifyBlocking(recordMatch, times(1)) { invoke(any(), any(), any(), any()) }
    }

    @Test
    fun `a game that never starts is not logged`() {
        givenSearch(WordSearchResult())

        send(initialize(names))
        awaitUntil { it.errorMessage != null }

        verify(logGameEnd, never()).invoke(any(), any(), any(), any())
    }

    // endregion

    // region similar word

    private val similarWords = listOf("Arbusto", "Planta")

    /** A Similar Word round; the search is what decides the kind, so it is told to return it. */
    private fun startSimilar(
        players: List<String> = names,
        impostors: Int = 1,
        enabledRoles: Set<PlayerRole> = emptySet(),
        discussion: Boolean = true,
    ) {
        givenSearch(
            WordSearchResult(listOf(word.copy(similar = similarWords)), impostorKind = ImpostorKind.SimilarWord)
        )
        send(
            initialize(
                players, impostors = impostors, enabledRoles = enabledRoles,
                impostorKind = ImpostorKind.SimilarWord, tellImpostors = true
            )
        )
        awaitUntil { it.wordEntry != null }
        if (!discussion) return
        repeat(players.size) {
            send(OfflineGameIntent.MarkRevealDone)
            send(OfflineGameIntent.NextRevealPlayer)
        }
        assertEquals(OfflineGameStep.Discussion, state.step)
    }

    @Test
    fun `the search is asked for the chosen kind with the number of distinct players`() {
        send(initialize(listOf("Ana", "Ana ", "Beto", "Carla", "Dani"), impostorKind = ImpostorKind.SimilarWord))

        verifyBlocking(searchWords) {
            invoke(eq(setOf(Categories.ANIMALS)), eq(WordDifficulty.Any), eq(ImpostorKind.SimilarWord), eq(4))
        }
    }

    @Test
    fun `a search that falls back to clues plays an ordinary clue game`() {
        send(initialize(names, impostorKind = ImpostorKind.SimilarWord, tellImpostors = true))
        awaitUntil { it.wordEntry != null }

        assertEquals(ImpostorKind.Clue, state.impostorKind)
        assertNull(state.similarWord)
        assertTrue(state.impostorsKnowEachOther)
        assertTrue(state.showNumOfImpostors)
    }

    @Test
    fun `one of the similar words is picked at the start and civilians keep the word`() {
        val picked = mutableSetOf<String>()
        repeat(40) {
            vm = newViewModel()
            startSimilar(discussion = false)
            val similar = requireNotNull(state.similarWord)
            picked += similar
            assertTrue(similar in similarWords)
            names.indices.forEach { player ->
                val expected = if (player in state.impostorPlayerIndexes) similar else "Árbol"
                assertEquals(expected, state.cardOf(player).secret)
            }
        }
        assertEquals(similarWords.toSet(), picked)
    }

    @Test
    fun `civilians and impostors get the same face`() {
        startSimilar(players = sixPlayers, impostors = 2, discussion = false)

        assertEquals(2, state.impostorPlayerIndexes.size)
        sixPlayers.indices.forEach { assertEquals(RevealFace.SharedWord, state.cardOf(it).face) }
    }

    @Test
    fun `settings that would tell impostors apart are switched off`() {
        startSimilar(discussion = false)

        assertFalse(state.impostorsKnowEachOther)
        assertFalse(state.showNumOfImpostors)
        assertFalse(state.impostorsKnowTheirRole)
    }

    @Test
    fun `special roles are dealt as usual and the blank impostor gets no word`() {
        startSimilar(players = sixPlayers, impostors = 2, enabledRoles = PlayerRole.specials.toSet(), discussion = false)

        PlayerRole.specials.forEach { assertEquals("$it", 1, state.roles.values.count { role -> role == it }) }
        assertEquals(2, state.impostorPlayerIndexes.size)
        assertEquals(RevealCardData(RevealFace.Blank, ""), state.cardOf(indexOf(PlayerRole.Blank)))
        assertEquals(RevealCardData(RevealFace.Jester, "Árbol"), state.cardOf(indexOf(PlayerRole.Jester)))
        assertEquals(RevealCardData(RevealFace.Detective, "Árbol"), state.cardOf(indexOf(PlayerRole.Detective)))
        assertEquals(
            RevealCardData(RevealFace.SharedWord, requireNotNull(state.similarWord)),
            state.cardOf(indexOf(PlayerRole.Impostor))
        )
        val (a, b) = requireNotNull(state.detectivePair)
        assertEquals(1, listOf(a, b).count { state.roleOf(it).isImpostorTeam })
    }

    @Test
    fun `vote feedback never names the role`() {
        startSimilar(players = sixPlayers, impostors = 2)
        val civilian = (state.alivePlayerIndexes - state.impostorPlayerIndexes).first()
        val impostor = state.impostorPlayerIndexes.first()

        send(OfflineGameIntent.VotePlayer(civilian))
        assertEquals(neutralFeedback(civilian), state.guessFeedback)
        send(OfflineGameIntent.VotePlayer(impostor))
        assertEquals(neutralFeedback(impostor), state.guessFeedback)
    }

    private fun neutralFeedback(player: Int) =
        context.getString(R.string.core_resources_game_vote_reveal_neutral, state.players[player])

    @Test
    fun `nobody can guess the word, not even correctly`() {
        startSimilar()
        val before = state

        send(OfflineGameIntent.SubmitGuess("arbol"))
        send(OfflineGameIntent.SubmitGuess("arbusto"))
        send(OfflineGameIntent.SubmitGuess(""))

        assertEquals(before.copy(timerSecondsLeft = state.timerSecondsLeft), state)
        assertEquals(OfflineGameStep.Discussion, state.step)
        verifyNoInteractions(recordMatch)
        verifyNoInteractions(logGameEnd)
    }

    @Test
    fun `civilians win by voting out the impostor, the result shows both words and they score`() {
        startSimilar()
        val impostor = state.impostorPlayerIndexes.single()

        send(OfflineGameIntent.VotePlayer(impostor))

        val result = requireNotNull(state.result)
        assertEquals(OfflineWinner.Civilians, result.winner)
        assertEquals("Árbol", result.word)
        assertEquals(state.similarWord, result.impostorWord)
        verifyBlocking(recordMatch, times(1)) {
            invoke(
                eq(names.toSet()),
                eq(names.filterIndexed { i, _ -> i != impostor }.toSet()),
                eq(emptySet()),
                eq(emptySet()),
            )
        }
        verify(logGameEnd).invoke(WordDifficulty.Any, OfflineWinner.Civilians, 1, ImpostorKind.SimilarWord)
    }

    @Test
    fun `four players end in a tie when one civilian and the impostor remain`() {
        startSimilar()
        val civilians = (state.alivePlayerIndexes - state.impostorPlayerIndexes).toList()

        send(OfflineGameIntent.VotePlayer(civilians[0]))
        send(OfflineGameIntent.VotePlayer(civilians[1]))

        val result = requireNotNull(state.result)
        assertEquals(OfflineWinner.Tie, result.winner)
        assertEquals(state.similarWord, result.impostorWord)
        verifyBlocking(recordMatch) { invoke(eq(names.toSet()), eq(emptySet()), eq(emptySet()), eq(emptySet())) }
    }

    @Test
    fun `impostors who never knew win and score when they outnumber the civilians`() {
        startSimilar(players = sixPlayers, impostors = 2, enabledRoles = setOf(PlayerRole.Blank))
        val civilians = (state.alivePlayerIndexes - state.impostorPlayerIndexes).toList()

        civilians.take(3).forEach { send(OfflineGameIntent.VotePlayer(it)) }

        assertEquals(OfflineWinner.Impostors, requireNotNull(state.result).winner)
        val impostorNames = state.impostorPlayerIndexes.map { sixPlayers[it] }.toSet()
        verifyBlocking(recordMatch) {
            invoke(eq(sixPlayers.toSet()), eq(emptySet()), eq(impostorNames), eq(emptySet()))
        }
    }

    @Test
    fun `voting out the jester still wins the game for the jester alone`() {
        startSimilar(players = sixPlayers, enabledRoles = setOf(PlayerRole.Jester))
        val jester = indexOf(PlayerRole.Jester)

        send(OfflineGameIntent.VotePlayer(jester))

        val result = requireNotNull(state.result)
        assertEquals(OfflineWinner.Jester, result.winner)
        assertEquals(state.similarWord, result.impostorWord)
        verifyBlocking(recordMatch) {
            invoke(eq(sixPlayers.toSet()), eq(emptySet()), eq(emptySet()), eq(setOf(sixPlayers[jester])))
        }
    }

    @Test
    fun `there is no rating step`() {
        startSimilar()
        send(OfflineGameIntent.VotePlayer(state.impostorPlayerIndexes.single()))

        send(OfflineGameIntent.GoToRating)

        assertEquals(OfflineGameStep.Result, state.step)
        assertTrue(state.clueRatings.isEmpty())
        verifyNoInteractions(submitRatings)
    }

    @Test
    fun `a clue game has no impostor word`() {
        startDiscussion()

        send(OfflineGameIntent.VotePlayer(state.impostorPlayerIndexes.single()))

        assertNull(requireNotNull(state.result).impostorWord)
    }

    // endregion

    // region helpers

    private fun givenSearch(result: WordSearchResult) {
        searchWords.stub { onBlocking { invoke(any(), any(), any(), any()) } doReturn result }
    }

    private val context get() = RuntimeEnvironment.getApplication()

    private fun newViewModel(): OfflineGameViewModel = OfflineGameViewModel(
        context = context,
        searchWordsUseCase = searchWords,
        recordOfflineMatchResultUseCase = recordMatch,
        submitClueRatingsUseCase = submitRatings,
        logGameEndUseCase = logGameEnd,
        mediaPlayerManager = mediaPlayer,
        soundPoolManager = soundPool,
        ioDispatcher = StandardTestDispatcher(scheduler),
    ).also { created ->
        // uiState is a WhileSubscribed stateIn: without a subscriber `.value` never moves.
        collectors += CoroutineScope(Dispatchers.Unconfined).launch { created.uiState.collect() }
        settle()
    }

    private fun initialize(
        players: List<String>,
        mode: Modes = Modes.Classic,
        impostors: Int = 1,
        timerSeconds: Int = 3,
        enabledRoles: Set<PlayerRole> = emptySet(),
        difficulty: WordDifficulty = WordDifficulty.Any,
        impostorKind: ImpostorKind = ImpostorKind.Clue,
        tellImpostors: Boolean = false,
    ) = OfflineGameIntent.Initialize(
        players = players,
        categories = setOf(Categories.ANIMALS),
        mode = mode,
        impostors = impostors,
        discussionTimerSeconds = timerSeconds,
        impostorsKnowEachOther = tellImpostors,
        showNumOfImpostors = tellImpostors,
        enabledRoles = enabledRoles,
        difficulty = difficulty,
        impostorKind = impostorKind,
    )

    private fun init(
        players: List<String> = names,
        impostors: Int = 1,
        timerSeconds: Int = 3,
        enabledRoles: Set<PlayerRole> = emptySet(),
    ) {
        send(initialize(players, impostors = impostors, timerSeconds = timerSeconds, enabledRoles = enabledRoles))
        awaitUntil { it.wordEntry != null }
    }

    private fun startDiscussion(
        players: List<String> = names,
        impostors: Int = 1,
        timerSeconds: Int = 3,
        enabledRoles: Set<PlayerRole> = emptySet(),
    ) {
        init(players, impostors, timerSeconds, enabledRoles)
        repeat(players.size) {
            send(OfflineGameIntent.MarkRevealDone)
            send(OfflineGameIntent.NextRevealPlayer)
        }
        assertEquals(OfflineGameStep.Discussion, state.step)
    }

    private fun impostorsFor(mode: Modes, requested: Int, players: List<String>): Int {
        vm = newViewModel()
        send(initialize(players, mode = mode, impostors = requested))
        awaitUntil { it.wordEntry != null }
        return state.impostorPlayerIndexes.size
    }

    private fun send(intent: OfflineGameIntent) {
        vm.eventHandler(intent)
        settle()
    }

    private fun settle() = scheduler.runCurrent()

    private fun tick(millis: Long) {
        scheduler.advanceTimeBy(millis)
        settle()
    }

    /**
     * Background work runs on a [StandardTestDispatcher] sharing [scheduler] with Main, so a single
     * [settle] runs it deterministically: no real threads, no sleeping, no wall-clock deadlines.
     */
    private fun awaitUntil(condition: (OfflineGameState) -> Boolean) {
        settle()
        check(condition(state)) { "State did not reach the expected condition, last=$state" }
    }

    // endregion
}
