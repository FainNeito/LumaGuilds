package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.domain.entities.Rank
import net.lumalyte.lg.domain.entities.RankPermission
import io.mockk.*
import java.time.Instant
import net.lumalyte.lg.application.persistence.RankRepository
import net.lumalyte.lg.application.services.GuildRecruitmentService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.recruitment.GuildApplication
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL.Binding
import java.util.UUID
import kotlin.test.*

class CompanionManagementTest {
    private val guild = UUID.randomUUID()
    private val ranks = (0..4).map { Rank(UUID.randomUUID(), guild, "Rank$it", it) }

    @Test fun rankChangesRespectOwnerAndHierarchy() {
        val officer = ranks[1].copy(permissions = setOf(RankPermission.MANAGE_MEMBERS))
        assertFalse(CompanionManagement.permits(ranks[1], RankPermission.MANAGE_MEMBERS))
        assertTrue(CompanionManagement.permits(officer, RankPermission.MANAGE_MEMBERS))
        assertTrue(CompanionManagement.permits(ranks[0], RankPermission.VIEW_AUDIT_LOGS))
        assertFails { CompanionManagement.destination("promote", officer, ranks[2], ranks) }
        assertFails { CompanionManagement.destination("demote", officer, ranks[0], ranks) }
        assertFails { CompanionManagement.destination("kick", officer, ranks[1], ranks) }
        assertFails { CompanionManagement.destination("demote", officer, ranks[4], ranks) }
        assertEquals(ranks[2], CompanionManagement.destination("promote", officer, ranks[3], ranks))
        assertEquals(ranks[4], CompanionManagement.destination("demote", officer, ranks[3], ranks))
        assertNull(CompanionManagement.destination("kick", officer, ranks[2], ranks))
    }

    @Test fun rejoiningInvalidatesApprovalAndForeignApplicationsCannotBeDecided() {
        val members = mockk<MemberService>()
        val repository = mockk<RankRepository>()
        val recruitment = mockk<GuildRecruitmentService>()
        val services = CompanionServices(members, repository, recruitment)
        val actor = UUID.randomUUID()
        val target = UUID.randomUUID()
        val binding = Binding("1", guild, actor, "rev", false)
        val member = Member(target, guild, ranks[3].id, Instant.EPOCH)
        every { members.getMember(actor, guild) } returns Member(actor, guild, ranks[0].id, Instant.EPOCH)
        every { members.getMember(target, guild) } returns member
        every { repository.getByGuild(guild) } returns ranks.toSet()
        ranks.forEach { every { repository.getById(it.id) } returns it }
        val approval = services.preview(binding, actor, target, "kick")
        every { members.getMember(target, guild) } returns member.copy(joinedAt = Instant.EPOCH.plusSeconds(10))
        assertFalse(services.apply(binding, actor, approval))
        verify(exactly = 0) { members.removeMember(any(), any(), any()) }
        val app = GuildApplication(UUID.randomUUID(), UUID.randomUUID(), target, "Test", Instant.EPOCH, Instant.MAX)
        every { recruitment.inbox(actor, guild) } returns listOf(app)
        assertFalse(services.decide(binding, actor, app.id, true))
        verify(exactly = 0) { recruitment.review(any(), any(), any(), any()) }
        val local = app.copy(guildId = guild)
        every { recruitment.inbox(actor, guild) } returns listOf(local)
        every { recruitment.review(actor, local.id, true, "") } returns local
        assertTrue(services.decide(binding, actor, local.id, true))
        verify(exactly = 1) { recruitment.review(actor, local.id, true, "") }
    }

    @Test fun timesAreStrictUtcAndBounded() {
        assertEquals(3600L, CompanionManagement.eventTime("1970-01-01 01:00", 0))
        assertFails { CompanionManagement.eventTime("2026-02-31 01:00", 0) }
        assertFails { CompanionManagement.eventTime("1970-01-01 01:00", 3600) }
        assertFails { CompanionManagement.eventTime("1972-01-01 01:00", 0) }
    }
}
