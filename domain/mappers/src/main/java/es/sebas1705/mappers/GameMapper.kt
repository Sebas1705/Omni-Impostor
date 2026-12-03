package es.sebas1705.mappers

import es.sebas1705.datastore.model.GameData
import es.sebas1705.models.Categories
import es.sebas1705.models.GameModel
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.Modes
import es.sebas1705.models.PlayerRole
import es.sebas1705.models.WordDifficulty

fun GameData.toModel() = GameModel(
    selectedCategories = selectedCategories
        .mapNotNull { categoryName ->
            runCatching { Categories.valueOf(categoryName) }.getOrNull()
        }
        .toSet(),
    players = players,
    mode = runCatching { Modes.valueOf(mode) }.getOrDefault(Modes.Classic),
    impostors = impostors.coerceAtLeast(1),
    showImpostorsInResult = showImpostorsInResult,
    discussionTimerSeconds = discussionTimerSeconds.coerceAtLeast(0),
    impostorsKnowEachOther = impostorsKnowEachOther,
    showNumOfImpostors = showNumOfImpostors,
    enabledRoles = enabledRoles
        .mapNotNull { name -> runCatching { PlayerRole.valueOf(name) }.getOrNull() }
        .filter { it in PlayerRole.specials }
        .toSet(),
    difficulty = runCatching { WordDifficulty.valueOf(difficulty) }.getOrDefault(WordDifficulty.Any),
    impostorKind = runCatching { ImpostorKind.valueOf(impostorKind) }.getOrDefault(ImpostorKind.Clue),
)

fun GameModel.toData() = GameData(
    selectedCategories = selectedCategories.map { it.name },
    players = players,
    mode = mode.name,
    impostors = impostors,
    showImpostorsInResult = showImpostorsInResult,
    discussionTimerSeconds = discussionTimerSeconds,
    impostorsKnowEachOther = impostorsKnowEachOther,
    showNumOfImpostors = showNumOfImpostors,
    enabledRoles = enabledRoles.map { it.name },
    difficulty = difficulty.name,
    impostorKind = impostorKind.name,
)

