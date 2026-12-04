package es.sebas1705.mappers

import es.sebas1705.datastore.model.GameData
import es.sebas1705.models.Categories
import es.sebas1705.models.GameModel
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.Modes
import es.sebas1705.models.WordDifficulty
import org.junit.Assert.assertEquals
import org.junit.Test

class GameTestMappers {

    @Test
    fun `GameData to GameModel conversion`() {
        val gameData = GameData(
            selectedCategories = listOf(Categories.ANIMALS.name),
            players = listOf("Ana", "Luis"),
            mode = Modes.Chaos.name,
            impostors = 2,
            showImpostorsInResult = false
        )

        val gameModel = gameData.toModel()

        assertEquals(setOf(Categories.ANIMALS), gameModel.selectedCategories)
        assertEquals(listOf("Ana", "Luis"), gameModel.players)
        assertEquals(Modes.Chaos, gameModel.mode)
        assertEquals(2, gameModel.impostors)
        assertEquals(false, gameModel.showImpostorsInResult)
    }

    @Test
    fun `GameModel to GameData conversion`() {
        val gameModel = GameModel(
            selectedCategories = setOf(Categories.SCIENCE_CHEMISTRY),
            players = listOf("Nora", "Pablo"),
            mode = Modes.Chaos,
            impostors = 3,
            showImpostorsInResult = false
        )

        val gameData = gameModel.toData()

        assertEquals(listOf(Categories.SCIENCE_CHEMISTRY.name), gameData.selectedCategories)
        assertEquals(listOf("Nora", "Pablo"), gameData.players)
        assertEquals(Modes.Chaos.name, gameData.mode)
        assertEquals(3, gameData.impostors)
        assertEquals(false, gameData.showImpostorsInResult)
    }

    @Test
    fun `a stored difficulty is read and written back`() {
        WordDifficulty.entries.forEach { difficulty ->
            assertEquals(difficulty, GameData(difficulty = difficulty.name).toModel().difficulty)
            assertEquals(difficulty.name, GameModel(difficulty = difficulty).toData().difficulty)
        }
    }

    @Test
    fun `a missing or unknown difficulty is read as any`() {
        assertEquals(WordDifficulty.Any, GameData(difficulty = "").toModel().difficulty)
        assertEquals(WordDifficulty.Any, GameData(difficulty = "Impossible").toModel().difficulty)
        assertEquals(WordDifficulty.Any, GameData().toModel().difficulty)
    }

    @Test
    fun `a stored impostor kind is read and written back`() {
        ImpostorKind.entries.forEach { kind ->
            assertEquals(kind, GameData(impostorKind = kind.name).toModel().impostorKind)
            assertEquals(kind.name, GameModel(impostorKind = kind).toData().impostorKind)
        }
    }

    @Test
    fun `a missing or unknown impostor kind is read as clue`() {
        assertEquals(ImpostorKind.Clue, GameData(impostorKind = "").toModel().impostorKind)
        assertEquals(ImpostorKind.Clue, GameData(impostorKind = "Telepathy").toModel().impostorKind)
        assertEquals(ImpostorKind.Clue, GameData().toModel().impostorKind)
    }
}
