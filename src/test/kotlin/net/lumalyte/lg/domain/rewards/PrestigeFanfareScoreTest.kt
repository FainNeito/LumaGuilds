package net.lumalyte.lg.domain.rewards

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** REQ-322: the prestige sounds, growing from Prestige I to VI. */
class PrestigeFanfareScoreTest {
    private val bell = "block.note_block.bell"
    private val chime = "ui.toast.challenge_complete"

    private fun members(tier: Int) = PrestigeFanfareScore.cues(tier, FanfareAudience.MEMBERS)

    @Test
    fun `prestige one climbs three bells into the challenge chime`() {
        val cues = members(1)
        val bells = cues.filter { it.sound == bell }
        assertEquals(listOf(0, 3, 6, 9), bells.map { it.tick })
        assertEquals(bells.map { it.pitch }.sorted(), bells.map { it.pitch })
        assertEquals(FanfareCue(9, chime, 1f, 1f), cues.single { it.sound == chime })
    }

    @Test
    fun `prestige six opens the end portal and no other tier does`() {
        val portal = "block.end_portal.spawn"
        assertEquals(listOf(6), (1..6).filter { tier -> members(tier).any { it.sound == portal } })
    }

    @Test
    fun `tiers one to five each add layers and every tier sounds different`() {
        val layers = (1..5).map { PrestigeFanfareScore.rankUp(it).size }
        assertTrue(layers.zipWithNext().all { (a, b) -> b > a }, layers.toString())
        assertEquals(6, (1..6).map(::members).distinct().size)
    }

    @Test
    fun `without the animation it starts at once and nothing shatters`() {
        for (tier in 1..6) {
            assertEquals(0, members(tier).first().tick)
            assertTrue(members(tier).none { it.sound == PrestigeFanfareScore.SHATTER })
        }
    }

    @Test
    fun `everyone else hears the same fanfare quietly`() {
        for (tier in 1..6) {
            val server = PrestigeFanfareScore.cues(tier, FanfareAudience.SERVER)
            assertEquals(members(tier).map { Triple(it.tick, it.sound, it.pitch) }, server.map { Triple(it.tick, it.sound, it.pitch) })
            assertTrue(server.all { it.volume <= 0.3f })
        }
    }

    @Test
    fun `volumes and pitches are ones the client accepts`() {
        for (tier in 1..6) for (audience in FanfareAudience.entries) {
            PrestigeFanfareScore.cues(tier, audience).forEach { cue ->
                assertTrue(cue.volume in 0.05f..1f && cue.pitch in 0.5f..2f, cue.toString())
            }
        }
        assertThrows<IllegalArgumentException> { members(0) }
        assertThrows<IllegalArgumentException> { members(7) }
    }
}
