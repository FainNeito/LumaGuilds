package net.lumalyte.lg.application.services

import io.mockk.every
import io.mockk.mockk
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import net.lumalyte.lg.application.persistence.PrestigeCreditLedger
import net.lumalyte.lg.application.persistence.PrestigeHistory
import net.lumalyte.lg.domain.entities.MembershipHistory
import net.lumalyte.lg.domain.rewards.PrestigeRecord
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PrestigeDurableCreditTest {
    private val p = UUID.randomUUID()
    private val g = UUID.randomUUID()
    private val at = Instant.parse("2026-12-27T19:25:41Z")
    private val receipt = PrestigeRecord(UUID.randomUUID(), g, p, 1, "bank-1", at)
    private val members = mockk<MemberRepository>()
    private val stints = mockk<MembershipHistoryRepository>()
    private val history = mockk<PrestigeHistory>()
    private val completed = mutableSetOf<UUID>()
    private val ledger = object : PrestigeCreditLedger {
        override fun delivered(playerId: UUID) = completed.toSet()
        override fun record(playerId: UUID, transactionId: UUID, at: Instant) = completed.add(transactionId)
        override fun forget(transactionIds: Set<UUID>): Int = completed.count { it in transactionIds }.also {
            completed.removeAll(transactionIds)
        }
    }
    private val request = mutableListOf<Triple<UUID, Int, Boolean>>()
    private var future = CompletableFuture<Boolean>()
    private val config = PrestigeMemberCreditSettings(
        enabled = true, minTenure = Duration.ofHours(24),
        commands = listOf("enthusiatags rewards counter {uuid} guild_prestige_{tier} 1"),
        firstReachCommands = listOf("enthusiatags rewards counter {uuid} guild_prestige_first_{tier} 1"),
        durableTags = true,
    )

    private fun seed(joined: Instant, departed: Instant) {
        every { members.getGuildsByPlayer(p) } returns emptySet()
        every { stints.getByPlayer(p) } returns listOf(MembershipHistory(UUID.randomUUID(), p, g, joined, departed))
        every { history.history(g) } returns listOf(receipt)
        every { history.firstToReach(1) } returns receipt
    }
    private fun subject(settings: PrestigeMemberCreditSettings = config) = PrestigeMemberCredits(
        members, history, ledger, { settings },
        membershipHistory = stints,
        durableGateway = PrestigeDurableCreditGateway { player, transaction, tier, first ->
            assertEquals(receipt.transactionId, transaction)
            request += Triple(player, tier, first)
            future
        },
    ) { error("durable mode must never dispatch console commands") }

    @Test fun formerMemberReceivesOneRequestAndOnlyRecordsAfterAcknowledgement() {
        seed(at.minus(Duration.ofHours(24)), at.plusSeconds(1))
        val service = subject()
        service.deliver(p, "Test")
        service.deliver(p, "Test")
        assertEquals(listOf(Triple(p, 1, true)), request)
        assertTrue(completed.isEmpty())
        future.complete(true)
        assertEquals(setOf(receipt.transactionId), completed)
        service.deliver(p, "Test")
        assertEquals(1, request.size)
    }
    @Test fun failureDoesNotSuppressRetryEvenWithAnExistingLegacyRow() {
        seed(at.minus(Duration.ofHours(25)), at.plusSeconds(1))
        completed.add(receipt.transactionId)
        val service = subject()
        service.deliver(p, "Test")
        future.complete(false)
        future = CompletableFuture()
        service.deliver(p, "Test")
        assertEquals(2, request.size)
        future.complete(true)
        service.deliver(p, "Test")
        assertEquals(2, request.size)
    }
    @Test fun insufficientTenureAndDepartureAtEventDoNotQualify() {
        seed(at.minus(Duration.ofHours(24)).plusMillis(1), at.plusSeconds(1))
        subject().deliver(p, "Test")
        seed(at.minus(Duration.ofHours(25)), at)
        subject().deliver(p, "Test")
        assertTrue(request.isEmpty())
        assertTrue(completed.isEmpty())
    }
    @Test fun noncanonicalCustomizationDoesNotSilentlyDispatchOrGrant() {
        seed(at.minus(Duration.ofHours(25)), at.plusSeconds(1))
        subject(config.copy(commands = listOf("say custom"))).deliver(p,"Test")
        assertTrue(request.isEmpty())
        assertTrue(completed.isEmpty())
    }

    private fun staff(service: PrestigeMemberCredits, online: () -> Boolean) = PrestigeStaffService(
        mockk(), mockk(), history, mockk(), ledger, mockk(), null, mockk(),
        creditOnlineMembers = { if (online()) service.deliver(p, "Test") },
        invalidateDurableCredits = service::invalidateDurableCredits,
    )

    @Test fun staffRerunRechecksAcknowledgedCreditsInSameProcess() {
        seed(at.minus(Duration.ofHours(25)), at.plusSeconds(1))
        val service = subject()
        service.deliver(p, "Test")
        future.complete(true)
        assertEquals(setOf(receipt.transactionId), completed)
        future = CompletableFuture()
        assertEquals(listOf(receipt), staff(service) { true }.rerun(g, 1))
        assertEquals(2, request.size)
        assertTrue(completed.isEmpty())
        future.complete(true)
        assertEquals(setOf(receipt.transactionId), completed)
        service.deliver(p, "Test")
        assertEquals(2, request.size)
    }

    @Test fun staffRerunRechecksFormerMemberOnNextJoinButLeavesUnselectedTierAlone() {
        seed(at.minus(Duration.ofHours(25)), at.plusSeconds(1))
        val service = subject()
        service.deliver(p, "Test")
        future.complete(true)
        val staff = staff(service) { false }
        assertEquals(emptyList(), staff.rerun(g, 2))
        service.deliver(p, "Test")
        assertEquals(1, request.size)
        assertEquals(listOf(receipt), staff.rerun(g, 1))
        assertTrue(completed.isEmpty())
        assertEquals(1, request.size)
        future = CompletableFuture()
        service.deliver(p, "Test")
        assertEquals(2, request.size)
        future.complete(true)
        assertEquals(setOf(receipt.transactionId), completed)
    }

    @Test fun staffRerunInvalidatesOnlyTheSelectedAppliedTier() {
        seed(at.minus(Duration.ofHours(25)), at.plusSeconds(1))
        val second = receipt.copy(transactionId = UUID.randomUUID(), tier = 2)
        every { history.history(g) } returns listOf(receipt, second)
        every { history.firstToReach(2) } returns second
        val transactions = mutableListOf<UUID>()
        val service = PrestigeMemberCredits(members, history, ledger, { config },
            membershipHistory = stints,
            durableGateway = PrestigeDurableCreditGateway { _, transaction, _, _ ->
                transactions += transaction
                CompletableFuture.completedFuture(true)
            },
        ) { error("durable mode must never dispatch console commands") }
        service.deliver(p, "Test")
        assertEquals(listOf(receipt.transactionId, second.transactionId), transactions)
        staff(service) { true }.rerun(g, 1)
        assertEquals(listOf(receipt.transactionId, second.transactionId, receipt.transactionId), transactions)
        assertEquals(setOf(receipt.transactionId, second.transactionId), completed)
    }

    @Test fun staffRerunSupersedesPendingAcknowledgementWithoutDroppingNewRequest() {
        seed(at.minus(Duration.ofHours(25)), at.plusSeconds(1))
        val service = subject()
        val old = future
        service.deliver(p, "Test")
        future = CompletableFuture()
        staff(service) { true }.rerun(g, 1)
        assertEquals(2, request.size)
        old.complete(true)
        assertTrue(completed.isEmpty())
        service.deliver(p, "Test")
        assertEquals(2, request.size)
        future.complete(true)
        assertEquals(setOf(receipt.transactionId), completed)
    }

    @Test fun enablingFirstCreditsLaterReassertsTheAdditionalReceipt() {
        seed(at.minus(Duration.ofHours(25)), at.plusSeconds(1))
        var settings = config.copy(firstReachCommands = emptyList())
        val service = PrestigeMemberCredits(members, history, ledger, { settings },
            membershipHistory = stints,
            durableGateway = PrestigeDurableCreditGateway { player, transaction, tier, first ->
                assertEquals(receipt.transactionId, transaction)
                request += Triple(player, tier, first)
                CompletableFuture.completedFuture(true)
            },
        ) { error("durable mode must never dispatch console commands") }
        service.deliver(p, "Test")
        settings = config
        service.deliver(p, "Test")
        service.deliver(p, "Test")
        assertEquals(listOf(Triple(p, 1, false), Triple(p, 1, true)), request)
    }
}
