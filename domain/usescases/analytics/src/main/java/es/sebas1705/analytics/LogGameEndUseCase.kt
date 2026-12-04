package es.sebas1705.analytics

import android.os.Bundle
import es.sebas1705.analytics.config.EventLog
import es.sebas1705.models.ImpostorKind
import es.sebas1705.models.WordDifficulty
import javax.inject.Inject

/**
 * Logs the end of an offline game, to calibrate the word difficulty levels and the impostor kinds. The parameters are enum names and numbers
 * only, so player names and secret words cannot end up in analytics.
 */
class LogGameEndUseCase @Inject constructor(
    private val logEventUseCase: LogEventUseCase
) {
    /**
     * @param difficulty the difficulty the word was really picked with
     * @param winner the winning side
     * @param rounds how many players were voted out, counting the last vote
     * @param impostorKind the impostor kind really played
     */
    operator fun invoke(difficulty: WordDifficulty, winner: Enum<*>, rounds: Int, impostorKind: ImpostorKind) {
        logEventUseCase(
            EventLog.GameEnd,
            Bundle().apply {
                putString(PARAM_DIFFICULTY, difficulty.name)
                putString(PARAM_WINNER, winner.name)
                putLong(PARAM_ROUNDS, rounds.toLong())
                putString(PARAM_IMPOSTOR_KIND, impostorKind.name)
            }
        )
    }

    internal companion object {
        const val PARAM_DIFFICULTY = "difficulty"
        const val PARAM_WINNER = "winner"
        const val PARAM_ROUNDS = "rounds"
        const val PARAM_IMPOSTOR_KIND = "impostor_kind"
    }
}
