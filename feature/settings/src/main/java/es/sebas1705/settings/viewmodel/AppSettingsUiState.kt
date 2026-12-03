package es.sebas1705.settings.viewmodel

import es.sebas1705.common.mvi.MVIBaseState
import es.sebas1705.models.SettingsModel

data class AppSettingsUiState(
    val settings: SettingsModel? = null,
    /** False while the game setup plays an impostor kind without clues, which hides the impostor help. */
    val clueHelpApplies: Boolean = true,
    val errorMessage: String? = null
) : MVIBaseState


