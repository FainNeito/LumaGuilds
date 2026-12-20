package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.Rank
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull


class RankMigrationSQLTest : RewardSqlTestFixture() {
    @Test
    fun `stale second member rolls back the first and a current snapshot commits both caches`() {
        val storage = openStorage()
        migrateProductionSchema(storage)
        val ranks = RankRepositorySQLite(storage)
        val members = MemberRepositorySQLite(storage)
        val guild = UUID.randomUUID()
        GuildRepositorySQLite(storage).add(Guild(guild, "Team", createdAt = Instant.now()))
        val old = Rank(UUID.randomUUID(), guild, "Old", 1, emptySet())
        val next = Rank(UUID.randomUUID(), guild, "Next", 2, emptySet())
        ranks.add(old)
        ranks.add(next)
        val a = Member(UUID.randomUUID(), guild, old.id, Instant.now())
        val b = Member(UUID.randomUUID(), guild, old.id, Instant.now())
        members.add(a)
        members.add(b)
        kotlin.test.assertFalse(ranks.migrateAndRemove(old, next, members, linkedSetOf(a, b.copy(joinedAt = Instant.EPOCH))))
        kotlin.test.assertFalse(ranks.migrateAndRemove(old, next, members, setOf(a)))
        assertEquals(setOf(a, b), members.getByRank(guild, old.id))
        assertEquals(setOf(a, b), MemberRepositorySQLite(storage).getByRank(guild, old.id))
        kotlin.test.assertTrue(ranks.migrateAndRemove(old, next, members, setOf(a, b)))
        assertNull(ranks.getById(old.id))
        assertNull(RankRepositorySQLite(storage).getById(old.id))
        assertEquals(2, members.getByRank(guild, next.id).size)
        assertEquals(2, MemberRepositorySQLite(storage).getByRank(guild, next.id).size)
    }
}
