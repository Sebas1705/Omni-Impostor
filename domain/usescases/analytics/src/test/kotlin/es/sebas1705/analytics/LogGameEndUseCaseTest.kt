package es.sebas1705.analytics

import android.os.Bundle
import es.sebas1705.analytics.config.EventLog
import es.sebas1705.models.WordDifficulty
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LogGameEndUseCaseTest {

    private enum class Winner { Civilians }

    private val logEvent: LogEventUseCase = mock()

    @Test
    fun `the event carries the difficulty, the winner and the rounds and nothing else`() {
        LogGameEndUseCase(logEvent)(WordDifficulty.Hard, Winner.Civilians, 3)

        val bundle = argumentCaptor<Bundle>()
        verify(logEvent).invoke(eq(EventLog.GameEnd), bundle.capture())
        val sent = bundle.firstValue
        assertEquals(setOf("difficulty", "winner", "rounds"), sent.keySet())
        assertEquals("Hard", sent.getString("difficulty"))
        assertEquals("Civilians", sent.getString("winner"))
        assertEquals(3L, sent.getLong("rounds"))
        assertEquals("game_end", EventLog.GameEnd.tag)
    }
}
