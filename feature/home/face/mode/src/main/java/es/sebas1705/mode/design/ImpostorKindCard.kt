package es.sebas1705.mode.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QuestionMark
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import es.sebas1705.common.utlis.UiModePreviews
import es.sebas1705.core.resources.R
import es.sebas1705.models.ImpostorKind
import es.sebas1705.ui.components.AppCard
import es.sebas1705.ui.theme.AppDimens
import es.sebas1705.ui.theme.AppTheme

private fun kindTitle(kind: ImpostorKind): Int = when (kind) {
    ImpostorKind.Clue -> R.string.core_resources_game_mode_impostor_kind_clue
    ImpostorKind.SimilarWord -> R.string.core_resources_game_mode_impostor_kind_similar
}

private fun kindDescription(kind: ImpostorKind): Int = when (kind) {
    ImpostorKind.Clue -> R.string.core_resources_game_mode_impostor_kind_clue_desc
    ImpostorKind.SimilarWord -> R.string.core_resources_game_mode_impostor_kind_similar_desc
}

/** The impostor kind saved under [name], [ImpostorKind.Clue] for an unknown one. */
internal fun impostorKindOf(name: String): ImpostorKind =
    ImpostorKind.entries.firstOrNull { it.name == name } ?: ImpostorKind.Clue

/**
 * One chip per impostor kind and what the chosen one means. A kind the group is too small for is disabled and
 * explained.
 */
@Composable
internal fun ImpostorKindCard(
    selected: ImpostorKind,
    playerCount: Int,
    similarWords: Int,
    onSelect: (ImpostorKind) -> Unit,
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        title = stringResource(R.string.core_resources_game_mode_impostor_kind),
        icon = Icons.Outlined.QuestionMark
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.spacing.sm)
        ) {
            ImpostorKind.entries.forEach { kind ->
                FilterChip(
                    selected = kind == selected,
                    enabled = playerCount >= kind.minPlayers || kind == ImpostorKind.Clue,
                    onClick = { onSelect(kind) },
                    label = { Text(stringResource(kindTitle(kind))) }
                )
            }
        }
        Text(
            text = stringResource(kindDescription(selected)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.core_resources_game_mode_impostor_kind_words, similarWords),
            style = MaterialTheme.typography.bodyMedium
        )
        if (playerCount < ImpostorKind.SimilarWord.minPlayers) {
            Text(
                text = stringResource(
                    R.string.core_resources_game_mode_impostor_kind_needs_players,
                    ImpostorKind.SimilarWord.minPlayers
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@UiModePreviews
@Composable
private fun ImpostorKindCardPreview() {
    AppTheme {
        ImpostorKindCard(selected = ImpostorKind.SimilarWord, playerCount = 6, similarWords = 48, onSelect = {})
    }
}

@UiModePreviews
@Composable
private fun ImpostorKindCardTooFewPlayersPreview() {
    AppTheme {
        ImpostorKindCard(selected = ImpostorKind.Clue, playerCount = 3, similarWords = 48, onSelect = {})
    }
}
