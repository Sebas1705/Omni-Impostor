package es.sebas1705.mode

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.sebas1705.common.FaceState
import es.sebas1705.mode.design.ModeDesign
import es.sebas1705.mode.viewmodel.ModeIntent
import es.sebas1705.mode.viewmodel.ModeViewModel
import es.sebas1705.models.Modes
import kotlinx.collections.immutable.ImmutableList

@Composable
fun ModeScreen(
    faceState: FaceState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    modeViewModel: ModeViewModel = hiltViewModel()
) {
    val uiState by modeViewModel.uiState.collectAsStateWithLifecycle()
    val categories = remember(faceState.categoriesStates) {
        faceState.categoriesStates.filterValues { it }.keys.toSet()
    }
    LaunchedEffect(categories) {
        modeViewModel.eventHandler(ModeIntent.LoadWordPool(categories))
    }

    ModeDesign(
        modifier = modifier,
        faceState = faceState,
        // A count of other categories, left from an earlier visit, is never shown.
        wordPool = uiState.wordPool.takeIf { uiState.poolCategories == categories },
        onSave = {
                selectedMode, selectedImpostors, selectedShowImpostorsInResult, selectedTimer,
                selectedKnow, selectedShowNumOfImpostors, selectedRoles, selectedDifficulty, selectedImpostorKind ->
            modeViewModel.eventHandler(
                ModeIntent.Save(
                    mode = selectedMode,
                    impostors = selectedImpostors,
                    showImpostorsInResult = selectedShowImpostorsInResult,
                    discussionTimerSeconds = selectedTimer,
                    impostorsKnowEachOther = selectedKnow,
                    showNumOfImpostors = selectedShowNumOfImpostors,
                    enabledRoles = selectedRoles,
                    difficulty = selectedDifficulty,
                    impostorKind = selectedImpostorKind
                )
            )
            onBack()
        },
        onBack = onBack
    )
}

@Composable
fun ModeFullScreenDialog(
    onDismiss: () -> Unit,
    faceState: FaceState,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ModeScreen(
            faceState = faceState,
            modifier = Modifier,
            onBack = onDismiss,
        )
    }
}
