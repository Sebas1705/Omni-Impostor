package es.sebas1705.offlinegame.viewmodel

import es.sebas1705.models.Categories
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.PlayerRole
import es.sebas1705.models.WordModel
import org.junit.Assert.assertEquals
import org.junit.Test

class RevealCardDataTest {

    private val state = OfflineGameState(
        players = listOf("A", "B", "C", "D", "E"),
        roles = mapOf(
            0 to PlayerRole.Civilian,
            1 to PlayerRole.Impostor,
            2 to PlayerRole.Blank,
            3 to PlayerRole.Jester,
            4 to PlayerRole.Detective,
        ),
        wordEntry = WordModel(word = "Tiger", clue = listOf("stripes", "jungle"), category = Categories.ANIMALS),
    )

    @Test
    fun `in a clue game every role has its own face`() {
        assertEquals(
            listOf(
                RevealCardData(RevealFace.Civilian, "Tiger"),
                RevealCardData(RevealFace.Impostor, "jungle"),
                RevealCardData(RevealFace.Blank, ""),
                RevealCardData(RevealFace.Jester, "Tiger"),
                RevealCardData(RevealFace.Detective, "Tiger"),
            ),
            state.players.indices.map { state.cardOf(it) }
        )
    }

    @Test
    fun `in a similar word game only the word differs between civilians and impostors`() {
        val similar = state.copy(impostorKind = ImpostorKind.SimilarWord, similarWord = "Lion")

        assertEquals(
            listOf(
                RevealCardData(RevealFace.SharedWord, "Tiger"),
                RevealCardData(RevealFace.SharedWord, "Lion"),
                RevealCardData(RevealFace.Blank, ""),
                RevealCardData(RevealFace.Jester, "Tiger"),
                RevealCardData(RevealFace.Detective, "Tiger"),
            ),
            similar.players.indices.map { similar.cardOf(it) }
        )
    }

    @Test
    fun `only the similar word kind shares a face`() {
        PlayerRole.entries.forEach { role ->
            assertEquals("$role", false, revealFaceOf(role, ImpostorKind.Clue) == RevealFace.SharedWord)
        }
    }

    @Test
    fun `a word without clues gives an impostor an empty clue instead of failing`() {
        val noClues = state.copy(wordEntry = state.wordEntry?.copy(clue = emptyList()))

        assertEquals("", noClues.cardOf(1).secret)
    }
}
