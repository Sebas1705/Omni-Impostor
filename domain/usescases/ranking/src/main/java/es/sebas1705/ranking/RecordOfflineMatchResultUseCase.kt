package es.sebas1705.ranking

import es.sebas1705.repositories.interfaces.IOfflineRankingRepository
import javax.inject.Inject

class RecordOfflineMatchResultUseCase @Inject constructor(
    private val offlineRankingRepository: IOfflineRankingRepository
) {
    suspend operator fun invoke(
        allPlayerNames: Set<String>,
        civilianWinnerNames: Set<String>,
        impostorWinnerNames: Set<String>,
        // A Jester voted out wins alone: it extends their streak but counts for neither role column.
        jesterWinnerNames: Set<String> = emptySet()
    ) {
        val normalizedAllPlayers = allPlayerNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val normalizedCivilianWinners = civilianWinnerNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val normalizedImpostorWinners = impostorWinnerNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        val normalizedJesterWinners = jesterWinnerNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        normalizedCivilianWinners
            .forEach { offlineRankingRepository.incrementCivilianWins(it) }

        normalizedImpostorWinners
            .forEach { offlineRankingRepository.incrementImpostorWins(it) }

        normalizedJesterWinners
            .forEach { offlineRankingRepository.incrementOtherWin(it) }

        val winners = normalizedCivilianWinners + normalizedImpostorWinners + normalizedJesterWinners
        (normalizedAllPlayers - winners)
            .forEach { offlineRankingRepository.resetCurrentStreak(it) }
    }
}

