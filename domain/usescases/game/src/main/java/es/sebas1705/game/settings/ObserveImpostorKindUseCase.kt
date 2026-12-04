package es.sebas1705.game.settings

import es.sebas1705.game.words.ReadWordPoolUseCase
import es.sebas1705.models.ImpostorKind
import es.sebas1705.repositories.interfaces.IAppSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * The impostor kind the stored game setup would really play, for the screens that hide what does not apply to it. The
 * words are only counted when something else than [ImpostorKind.Clue] is stored.
 */
class ObserveImpostorKindUseCase @Inject constructor(
    private val readGameUseCase: ReadGameUseCase,
    private val settingsRepository: IAppSettingsRepository,
    private val readWordPoolUseCase: ReadWordPoolUseCase,
) {
    operator fun invoke(): Flow<ImpostorKind> {
        // The words, and so what they offer, depend on the app language.
        val language = settingsRepository.read().map { it.appLanguage }.distinctUntilChanged()
        return combine(readGameUseCase(), language) { game, _ -> game }
            .map { game ->
                if (game.impostorKind == ImpostorKind.Clue) {
                    ImpostorKind.Clue
                } else {
                    readWordPoolUseCase(game.selectedCategories).resolveKind(game.impostorKind, game.players.size)
                }
            }
            .distinctUntilChanged()
    }
}
