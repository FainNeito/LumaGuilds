package net.lumalyte.lg.infrastructure.services

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.application.services.AdminOverrideService
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.domain.entities.RankPermission
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** REQ-313: the disband menus and the command share one owner-only gate. */
class GuildDisbandOwnerOnlyTest {
    private val guild = Guild(id = UUID.randomUUID(), name = "Guild", createdAt = Instant.EPOCH)
    private val owner = Rank(UUID.randomUUID(), guild.id, "Owner", 0, emptySet())
    private val coOwner = Rank(UUID.randomUUID(), guild.id, "Co-Owner", 1, RankPermission.values().toSet())
    private val ownerId = UUID.randomUUID()
    private val coOwnerId = UUID.randomUUID()

    private val guilds = mockk<GuildRepository>(relaxed = true) { every { getById(guild.id) } returns guild }
    private val ranks = mockk<RankRepository> {
        every { getById(owner.id) } returns owner
        every { getById(coOwner.id) } returns coOwner
    }
    private val members = mockk<MemberRepository> {
        every { getByPlayerAndGuild(any(), guild.id) } returns null
        every { getByPlayerAndGuild(ownerId, guild.id) } returns Member(ownerId, guild.id, owner.id, Instant.EPOCH)
        every { getByPlayerAndGuild(coOwnerId, guild.id) } returns Member(coOwnerId, guild.id, coOwner.id, Instant.EPOCH)
    }
    private val overrides = mockk<AdminOverrideService> { every { hasOverride(any()) } returns false }

    private fun service() = GuildServiceBukkit(
        guilds, ranks, members, mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), overrides,
        mockk(relaxed = true), homeAccess = LegacyHomeAccessTestAdapter,
    )

    @Test
    fun `a co-owner with every permission cannot disband the guild`() {
        assertFalse(service().canDisband(coOwnerId, guild.id))
        assertFalse(service().disbandGuild(guild.id, coOwnerId))
        verify(exactly = 0) { guilds.removeWithCreationCooldown(any(), any(), any()) }
    }

    @Test
    fun `the owner and staff with the override can disband, outsiders cannot`() {
        val staff = UUID.randomUUID()
        every { overrides.hasOverride(staff) } returns true
        assertTrue(service().canDisband(ownerId, guild.id))
        assertTrue(service().canDisband(staff, guild.id))
        assertFalse(service().canDisband(UUID.randomUUID(), guild.id))
    }
}
