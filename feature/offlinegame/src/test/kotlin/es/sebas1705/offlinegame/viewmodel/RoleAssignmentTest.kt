package es.sebas1705.offlinegame.viewmodel

import es.sebas1705.models.PlayerRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RoleAssignmentTest {

    @Test
    fun `every player gets exactly one role`() {
        repeat(50) { seed ->
            val roles = RoleAssignment.assign(playerCount = 7, impostorCount = 2, random = Random(seed))
            assertEquals((0 until 7).toSet(), roles.keys)
        }
    }

    @Test
    fun `the requested number of impostors is assigned`() {
        repeat(50) { seed ->
            val roles = RoleAssignment.assign(playerCount = 6, impostorCount = 2, random = Random(seed))
            assertEquals(2, roles.values.count { it == PlayerRole.Impostor })
            assertEquals(4, roles.values.count { it == PlayerRole.Civilian })
        }
    }

    @Test
    fun `at least one civilian always remains`() {
        val roles = RoleAssignment.assign(playerCount = 3, impostorCount = 9, random = Random(1))
        assertEquals(2, roles.values.count { it == PlayerRole.Impostor })
        assertEquals(1, roles.values.count { it == PlayerRole.Civilian })
    }

    @Test
    fun `impostors are drawn from every position over many rounds`() {
        val seen = mutableSetOf<Int>()
        repeat(200) { seed ->
            seen += RoleAssignment.assign(4, 1, random = Random(seed)).filterValues { it.isImpostorTeam }.keys
        }
        assertEquals((0 until 4).toSet(), seen)
    }

    @Test
    fun `no players gives no roles`() {
        assertTrue(RoleAssignment.assign(0, 1).isEmpty())
    }

    private val allSpecials = PlayerRole.specials.toSet()

    private fun Map<Int, PlayerRole>.count(role: PlayerRole) = values.count { it == role }

    @Test
    fun `without enabled roles no special role appears`() {
        repeat(50) { seed ->
            val roles = RoleAssignment.assign(8, 2, emptySet(), Random(seed))
            assertTrue(roles.values.all { it == PlayerRole.Civilian || it == PlayerRole.Impostor })
        }
    }

    @Test
    fun `each special role appears at most once`() {
        repeat(100) { seed ->
            val roles = RoleAssignment.assign(10, 3, allSpecials, Random(seed))
            PlayerRole.specials.forEach { assertTrue("$it twice", roles.count(it) <= 1) }
        }
    }

    @Test
    fun `all specials appear with a big group and two impostors`() {
        repeat(50) { seed ->
            val roles = RoleAssignment.assign(8, 2, allSpecials, Random(seed))
            PlayerRole.specials.forEach { assertEquals("$it", 1, roles.count(it)) }
        }
    }

    @Test
    fun `the blank role counts as one of the impostors and needs two of them`() {
        repeat(50) { seed ->
            val two = RoleAssignment.assign(6, 2, setOf(PlayerRole.Blank), Random(seed))
            assertEquals(1, two.count(PlayerRole.Blank))
            assertEquals(1, two.count(PlayerRole.Impostor))
            assertEquals(2, two.values.count { it.isImpostorTeam })

            val one = RoleAssignment.assign(6, 1, setOf(PlayerRole.Blank), Random(seed))
            assertEquals(0, one.count(PlayerRole.Blank))
            assertEquals(1, one.count(PlayerRole.Impostor))
        }
    }

    @Test
    fun `jester and detective need five players`() {
        repeat(30) { seed ->
            val small = RoleAssignment.assign(4, 1, allSpecials, Random(seed))
            assertEquals(0, small.count(PlayerRole.Jester))
            assertEquals(0, small.count(PlayerRole.Detective))
            val enough = RoleAssignment.assign(5, 1, allSpecials, Random(seed))
            assertEquals(1, enough.count(PlayerRole.Jester))
            assertEquals(1, enough.count(PlayerRole.Detective))
        }
    }

    @Test
    fun `at least two plain civilians always remain`() {
        for (players in 3..10) for (impostors in 1 until players) repeat(20) { seed ->
            val roles = RoleAssignment.assign(players, impostors, allSpecials, Random(seed))
            assertTrue(
                "players=$players impostors=$impostors",
                roles.count(PlayerRole.Civilian) >= minOf(2, players - impostors)
            )
            assertEquals(players, roles.size)
        }
    }

    @Test
    fun `only one civilian special fits when the group has two plain civilians to keep`() {
        repeat(50) { seed ->
            val roles = RoleAssignment.assign(5, 2, allSpecials - PlayerRole.Blank, Random(seed))
            assertEquals(1, roles.count(PlayerRole.Jester) + roles.count(PlayerRole.Detective))
            assertEquals(2, roles.count(PlayerRole.Civilian))
        }
    }

    @Test
    fun `detective pair holds one impostor and one other player but never the detective`() {
        repeat(200) { seed ->
            val random = Random(seed)
            val roles = RoleAssignment.assign(8, 2, allSpecials, random)
            val detective = roles.entries.first { it.value == PlayerRole.Detective }.key
            val (a, b) = requireNotNull(RoleAssignment.detectivePair(roles, random))
            assertTrue(a != b)
            assertTrue(detective != a && detective != b)
            assertEquals(1, listOf(a, b).count { roles.getValue(it).isImpostorTeam })
        }
    }

    @Test
    fun `no detective means no pair`() {
        val roles = RoleAssignment.assign(6, 1, setOf(PlayerRole.Jester), Random(3))
        assertEquals(null, RoleAssignment.detectivePair(roles, Random(3)))
    }
}
