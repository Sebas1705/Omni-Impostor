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
            seen += RoleAssignment.assign(4, 1, Random(seed)).filterValues { it.isImpostorTeam }.keys
        }
        assertEquals((0 until 4).toSet(), seen)
    }

    @Test
    fun `no players gives no roles`() {
        assertTrue(RoleAssignment.assign(0, 1).isEmpty())
    }
}
