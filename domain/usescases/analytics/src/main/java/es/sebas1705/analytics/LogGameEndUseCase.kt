package es.sebas1705.analytics

import android.os.Bundle
import es.sebas1705.analytics.config.EventLog
import es.sebas1705.models.WordDifficulty
import javax.inject.Inject

/**
 * Logs the end of an offline game, to calibrate the word difficulty levels. The parameters are enum names and numbers
 * only, so player names and secret words cannot end up in analytics.
 */
class LogGameEndUseCase @Inject constructor(
    private val logEventUseCase: LogEventUseCase
) {
    /**
     * @param difficulty the difficulty the word was really picked with
     * @param winner the winning side
     * @param rounds how many players were voted out, counting the last vote
     */
    operator fun invoke(difficulty: WordDifficulty, winner: Enum<*>, rounds: Int) {
        logEventUseCase(
            EventLog.GameEnd,
            Bundle().apply {
                putString(PARAM_DIFFICULTY, difficulty.name)
                putString(PARAM_WINNER, winner.name)
                putLong(PARAM_ROUNDS, rounds.toLong())
            }
        )
    }

    internal companion object {
        const val PARAM_DIFFICULTY = "difficulty"
        const val PARAM_WINNER = "winner"
        const val PARAM_ROUNDS = "rounds"
    }
}
