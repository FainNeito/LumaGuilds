package net.lumalyte.lg.domain.rewards

import net.lumalyte.lg.domain.values.GuildLevelBoard
import java.time.Instant
import java.util.UUID

/** REQ-275: one guild's place in the Hall: its prestige count and when it reached that count. */
data class HallStanding(val guildId: UUID, val prestige: Int, val reachedAt: Instant)

/** REQ-275: a statue spot placed by staff. Slot 1 holds the top guild. */
data class HallPedestal(val slot: Int, val world: String, val x: Double, val y: Double, val z: Double, val yaw: Float)

/** Current guild data is independent of historical first-to-prestige records. */
data class HallGuild(val name: String, val level: Int)

object HallRanking {
    private data class Candidate(val standing: HallStanding, val guild: HallGuild)

    private val order = GuildLevelBoard.ranking<Candidate>(
        { GuildLevelBoard.score(it.guild.level, it.standing.prestige) },
        { it.guild.name },
        { it.standing.guildId },
    )

    /** Resolve active guilds before limiting slots so deleted guilds cannot leave gaps. */
    fun rank(standings: List<HallStanding>, slots: Int, lookup: (UUID) -> HallGuild?): List<HallStanding> =
        standings.asSequence().filter { it.prestige > 0 }
            .mapNotNull { row -> lookup(row.guildId)?.let { Candidate(row, it) } }
            .sortedWith(order).take(slots.coerceAtLeast(0)).map { it.standing }.toList()

    fun assign(
        pedestals: List<HallPedestal>,
        standings: List<HallStanding>,
        lookup: (UUID) -> HallGuild?,
    ): List<Pair<HallPedestal, HallStanding?>> {
        val ordered = pedestals.sortedBy { it.slot }
        val ranked = rank(standings, ordered.size, lookup)
        return ordered.mapIndexed { index, pedestal -> pedestal to ranked.getOrNull(index) }
    }
}
