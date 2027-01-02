package net.lumalyte.lg.domain.rewards

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class HallRankingTest {
    private fun standing(prestige: Int, at: Long) = HallStanding(UUID.randomUUID(), prestige, Instant.ofEpochSecond(at))

    @Test
    fun `level board breaks ties by name and updates when a guild levels up`() {
        val vibe = standing(1, 1)
        val enthusiast = standing(1, 2)
        val top = standing(2, 3)
        val missing = standing(4, 4)
        val rows = listOf(missing, vibe, standing(0, 0), enthusiast, top)
        val live = mutableMapOf(
            vibe.guildId to HallGuild("Vibe", 18),
            enthusiast.guildId to HallGuild("enthusiast", 18),
            top.guildId to HallGuild("Top", 1),
        )
        val slots = (1..2).map { HallPedestal(it, "world", 0.0, 64.0, 0.0, 0f) }
        assertEquals(listOf(top, enthusiast), HallRanking.assign(slots, rows, live::get).map { it.second })
        live[vibe.guildId] = HallGuild("Vibe", 19)
        assertEquals(listOf(top, vibe, enthusiast), HallRanking.rank(rows, 6, live::get))
        assertEquals(emptyList<HallStanding>(), HallRanking.rank(rows, -1, live::get))
    }

    @Test
    fun `REQ-275 pedestals fill in slot order and spare pedestals stay empty`() {
        val a = standing(2, 1)
        val b = standing(1, 1)
        val pedestals = listOf(3, 1, 2).map { HallPedestal(it, "world", 0.0, 64.0, 0.0, 0f) }
        val assigned = HallRanking.assign(pedestals, listOf(b, a, standing(0, 1))) { HallGuild("Guild", 1) }
        assertEquals(listOf(1, 2, 3), assigned.map { it.first.slot })
        assertEquals(a, assigned[0].second)
        assertEquals(b, assigned[1].second)
        assertNull(assigned[2].second)
    }
}
