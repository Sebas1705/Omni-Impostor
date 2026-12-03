package es.sebas1705.mode.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import es.sebas1705.common.utlis.UiModePreviews
import es.sebas1705.core.resources.R
import es.sebas1705.models.DifficultyPool
import es.sebas1705.models.WordDifficulty
import es.sebas1705.ui.components.AppCard
import es.sebas1705.ui.theme.AppDimens
import es.sebas1705.ui.theme.AppTheme

private fun difficultyTitle(difficulty: WordDifficulty): Int = when (difficulty) {
    WordDifficulty.Any -> R.string.core_resources_game_mode_difficulty_any
    WordDifficulty.Easy -> R.string.core_resources_game_mode_difficulty_easy
    WordDifficulty.Normal -> R.string.core_resources_game_mode_difficulty_normal
    WordDifficulty.Hard -> R.string.core_resources_game_mode_difficulty_hard
}

/** The difficulty saved under [name], [WordDifficulty.Any] for an unknown one. */
internal fun difficultyOf(name: String): WordDifficulty =
    WordDifficulty.entries.firstOrNull { it.name == name } ?: WordDifficulty.Any

/** One chip per difficulty, the words the chosen one offers and a warning when a round would not use it. */
@Composable
internal fun DifficultyCard(
    selected: WordDifficulty,
    pool: DifficultyPool,
    onSelect: (WordDifficulty) -> Unit,
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        title = stringResource(R.string.core_resources_game_mode_difficulty),
        icon = Icons.Outlined.Speed
    ) {
        Text(
            text = stringResource(R.string.core_resources_game_mode_difficulty_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.spacing.sm)
        ) {
            WordDifficulty.entries.forEach { difficulty ->
                FilterChip(
                    selected = difficulty == selected,
                    onClick = { onSelect(difficulty) },
                    label = { Text(stringResource(difficultyTitle(difficulty))) }
                )
            }
        }
        Text(
            text = stringResource(R.string.core_resources_game_mode_difficulty_words, pool.count(selected)),
            style = MaterialTheme.typography.bodyMedium
        )
        if (pool.isTooSmall(selected)) {
            Text(
                text = stringResource(R.string.core_resources_game_mode_difficulty_too_few, DifficultyPool.MIN_WORDS),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

private val previewPool = DifficultyPool(total = 240, byLevel = mapOf(1 to 12, 2 to 160, 3 to 68))

@UiModePreviews
@Composable
private fun DifficultyCardPreview() {
    AppTheme {
        DifficultyCard(selected = WordDifficulty.Hard, pool = previewPool, onSelect = {})
    }
}

@UiModePreviews
@Composable
private fun DifficultyCardTooFewWordsPreview() {
    AppTheme {
        DifficultyCard(selected = WordDifficulty.Easy, pool = previewPool, onSelect = {})
    }
}
