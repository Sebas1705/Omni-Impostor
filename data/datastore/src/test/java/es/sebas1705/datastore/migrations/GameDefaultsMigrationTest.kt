package es.sebas1705.datastore.migrations

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import es.sebas1705.datastore.GamePreferences
import es.sebas1705.datastore.datasources.GamePreferencesDataSource
import es.sebas1705.datastore.serializers.GameSerializer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The game setup defaults are written by a DataStore migration before the first read, filling only
 * the fields that are still empty, and never again once `default_set` is true.
 */
class GameDefaultsMigrationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `first launch writes the defaults`() = runBlocking {
        val written = GameDefaultsMigration.migrate(GamePreferences.getDefaultInstance())

        assertTrue(written.defaultSet)
        assertEquals(GameDefaultsMigration.DEFAULT_PLAYERS, written.playersList)
        assertEquals(GameDefaultsMigration.DEFAULT_MODE, written.mode)
        assertEquals(GameDefaultsMigration.DEFAULT_IMPOSTORS, written.impostors)
        assertEquals(GameDefaultsMigration.DEFAULT_SHOW_IMPOSTORS_IN_RESULT, written.showImpostorsInResult)
        assertEquals(GameDefaultsMigration.DEFAULT_DISCUSSION_TIMER_SECONDS, written.discussionTimerSeconds)
        assertEquals(GameDefaultsMigration.DEFAULT_DIFFICULTY, written.difficulty)
        assertEquals(GameDefaultsMigration.DEFAULT_IMPOSTOR_KIND, written.impostorKind)
    }

    @Test
    fun `fields already set are kept when the defaults are written`() {
        val partial = GamePreferences.newBuilder()
            .addAllPlayers(listOf("Ana", "Luis", "Eva"))
            .setMode("Custom")
            .setImpostors(2)
            .setDiscussionTimerSeconds(60)
            .build()

        val written = GameDefaultsMigration.withDefaults(partial)

        assertTrue(written.defaultSet)
        assertEquals(listOf("Ana", "Luis", "Eva"), written.playersList)
        assertEquals("Custom", written.mode)
        assertEquals(2, written.impostors)
        assertEquals(60, written.discussionTimerSeconds)
    }

    @Test
    fun `migration only runs while the defaults are missing`() = runBlocking {
        val stored = GameDefaultsMigration.withDefaults(GamePreferences.getDefaultInstance())
            .toBuilder().clearPlayers().setShowImpostorsInResult(false).build()

        assertFalse(GameDefaultsMigration.shouldMigrate(stored))
        assertEquals(stored, GameDefaultsMigration.withDefaults(stored))
    }

    @Test
    fun `very first read of a fresh store already sees the defaults`() = runBlocking {
        withStore(File(tmp.root, "game.pb")) { store ->
            val first = store.data.first()
            assertTrue(first.defaultSet)
            assertEquals(GameDefaultsMigration.DEFAULT_PLAYERS, first.playersList)
        }
    }

    @Test
    fun `opening an existing store keeps the user's values`() = runBlocking {
        val file = File(tmp.root, "game.pb")
        // What a previous launch left on disk: defaults written, then changed by the user.
        val stored = GameDefaultsMigration.withDefaults(GamePreferences.getDefaultInstance())
            .toBuilder().clearPlayers().addPlayers("Solo").build()
        file.outputStream().use { stored.writeTo(it) }

        withStore(file) { store ->
            assertEquals(listOf("Solo"), store.data.first().playersList)
        }
    }

    @Test
    fun `a setup stored before the difficulty setting keeps every value and plays any difficulty`() = runBlocking {
        val file = File(tmp.root, "game.pb")
        // What 1.5.0 left on disk: every field of that version, no difficulty.
        val stored = GamePreferences.newBuilder()
            .setDefaultSet(true)
            .addAllSelectedCategories(listOf("ANIMALS", "SPORTS"))
            .addAllPlayers(listOf("Ana", "Luis", "Eva", "Dani", "Fran"))
            .setMode("Chaos")
            .setImpostors(2)
            .setShowImpostorsInResult(false)
            .setDiscussionTimerSeconds(90)
            .setImpostorsKnowEachOther(true)
            .setShowNumOfImpostors(true)
            .build()
        file.outputStream().use { stored.writeTo(it) }

        withStore(file) { store ->
            val dataSource = GamePreferencesDataSource(store)
            val read = dataSource.getGameData().first()

            assertEquals(stored, store.data.first())
            assertEquals("", read.difficulty)
            assertEquals(listOf("Ana", "Luis", "Eva", "Dani", "Fran"), read.players)
            assertEquals(listOf("ANIMALS", "SPORTS"), read.selectedCategories)
            assertEquals("Chaos", read.mode)
            assertEquals(2, read.impostors)
            assertEquals(90, read.discussionTimerSeconds)
        }
    }

    @Test
    fun `the difficulty is saved with the mode and kept when other parts of the setup change`() = runBlocking {
        // In memory: on Windows DataStore cannot replace a file that already exists from a unit test.
        val dataSource = GamePreferencesDataSource(InMemoryStore(GamePreferences.getDefaultInstance()))

        dataSource.saveMode(
            mode = "Classic", impostors = 1, showImpostorsInResult = true, discussionTimerSeconds = 60,
            impostorsKnowEachOther = false, showNumOfImpostors = false, enabledRoles = emptyList(),
            difficulty = "Hard", impostorKind = "SimilarWord"
        )
        assertEquals("Hard", dataSource.getGameData().first().difficulty)

        dataSource.savePlayers(listOf("Solo"))
        dataSource.saveSelectedCategories(listOf("ANIMALS"))
        assertEquals("Hard", dataSource.getGameData().first().difficulty)

        dataSource.saveGameData(dataSource.getGameData().first().copy(difficulty = "Easy"))
        assertEquals("Easy", dataSource.getGameData().first().difficulty)
    }

    @Test
    fun `a setup stored before the impostor kind keeps every value and plays with clues`() = runBlocking {
        val file = File(tmp.root, "game.pb")
        // What a version with difficulty but without impostor kinds left on disk.
        val stored = GamePreferences.newBuilder()
            .setDefaultSet(true)
            .addAllSelectedCategories(listOf("ANIMALS"))
            .addAllPlayers(listOf("Ana", "Luis", "Eva", "Dani"))
            .setMode("Classic")
            .setImpostors(1)
            .setDiscussionTimerSeconds(120)
            .setImpostorsKnowEachOther(true)
            .addAllEnabledRoles(listOf("Jester"))
            .setDifficulty("Hard")
            .build()
        file.outputStream().use { stored.writeTo(it) }

        withStore(file) { store ->
            val read = GamePreferencesDataSource(store).getGameData().first()

            assertEquals(stored, store.data.first())
            assertEquals("", read.impostorKind)
            assertEquals("Hard", read.difficulty)
            assertEquals(listOf("Jester"), read.enabledRoles)
            assertTrue(read.impostorsKnowEachOther)
        }
    }

    @Test
    fun `the impostor kind is saved with the mode and kept when other parts of the setup change`() = runBlocking {
        val dataSource = GamePreferencesDataSource(InMemoryStore(GamePreferences.getDefaultInstance()))

        dataSource.saveMode(
            mode = "Classic", impostors = 1, showImpostorsInResult = true, discussionTimerSeconds = 60,
            impostorsKnowEachOther = true, showNumOfImpostors = true, enabledRoles = emptyList(),
            difficulty = "Any", impostorKind = "SimilarWord"
        )
        dataSource.savePlayers(listOf("Solo"))
        dataSource.saveSelectedCategories(listOf("ANIMALS"))
        assertEquals("SimilarWord", dataSource.getGameData().first().impostorKind)

        dataSource.saveGameData(dataSource.getGameData().first().copy(impostorKind = "Clue"))
        assertEquals("Clue", dataSource.getGameData().first().impostorKind)
    }

    private class InMemoryStore(initial: GamePreferences) : DataStore<GamePreferences> {
        override val data = MutableStateFlow(initial)

        override suspend fun updateData(transform: suspend (t: GamePreferences) -> GamePreferences): GamePreferences =
            transform(data.value).also { data.value = it }
    }

    private suspend fun withStore(file: File, block: suspend (DataStore<GamePreferences>) -> Unit) {
        val job = SupervisorJob()
        try {
            block(
                DataStoreFactory.create(
                    serializer = GameSerializer(),
                    migrations = listOf(GameDefaultsMigration),
                    scope = CoroutineScope(Dispatchers.IO + job),
                    produceFile = { file }
                )
            )
        } finally {
            job.cancelAndJoin()
        }
    }
}
