package net.lumalyte.lg.domain.rewards

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals

/** REQ-251: frame characters match the pack's prestige_rankup_v1 font. */
class PrestigeRankUpTest {
    @Test
    fun `tier and frame map to the pack characters`() {
        assertEquals('', PrestigeRankUp.char(1, 0))
        assertEquals('', PrestigeRankUp.char(3, 63))
        assertEquals('', PrestigeRankUp.char(6, 0))
        assertThrows<IllegalArgumentException> { PrestigeRankUp.char(7, 0) }
        assertThrows<IllegalArgumentException> { PrestigeRankUp.char(1, 64) }
    }

    @Test
    fun `members' sound follows the animation`() {
        for (tier in 1..6) {
            val cues = PrestigeRankUp.memberCues(tier)
            assertEquals(cues.sortedBy { it.tick }, cues)
            assertEquals(16, cues.single { it.sound == "ui.toast.challenge_complete" }.tick, "tier $tier")
            val shatter = cues.filter { it.sound == "block.amethyst_cluster.break" }.map { it.tick }
            assertEquals(if (tier == 1) emptyList() else listOf(11), shatter, "tier $tier")
        }
    }
}
