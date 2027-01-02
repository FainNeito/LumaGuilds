package net.lumalyte.lg.application.services

import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import net.lumalyte.lg.application.persistence.PrestigeCreditLedger
import net.lumalyte.lg.application.persistence.PrestigeHistory
import net.lumalyte.lg.domain.rewards.PrestigeRecord
import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.slf4j.LoggerFactory

/** Operator settings for REQ-154. Disabled unless configured. */
data class PrestigeMemberCreditSettings(
    val enabled: Boolean = false,
    val minTenure: Duration = Duration.ofHours(24),
    val commands: List<String> = emptyList(),
    val firstReachCommands: List<String> = emptyList(),
    val durableTags: Boolean = false,
)

/** Runs one console command; the platform adapter owns threading. */
fun interface PrestigeCreditDispatcher {
    fun dispatch(command: String)
}

/** Acknowledges only a committed idempotent Tags eligibility receipt. */
fun interface PrestigeDurableCreditGateway {
    fun accept(playerId: UUID, transactionId: UUID, tier: Int, first: Boolean): CompletableFuture<Boolean>
}

/**
 * Credits online guild members for their guild's applied prestiges (REQ-154).
 * Eligibility is re-derived from prestige history and membership on every call,
 * and the ledger is written only after a prestige's commands all dispatched.
 */
class PrestigeMemberCredits(
    private val members: MemberRepository,
    private val history: PrestigeHistory,
    private val ledger: PrestigeCreditLedger,
    private val settings: () -> PrestigeMemberCreditSettings,
    private val clock: () -> Instant = Instant::now,
    private val membershipHistory: MembershipHistoryRepository? = null,
    private val durableGateway: PrestigeDurableCreditGateway? = null,
    private val completeOnMain: (Runnable) -> Unit = { it.run() },
    private val dispatcher: PrestigeCreditDispatcher,
) {
    private val logger = LoggerFactory.getLogger(PrestigeMemberCredits::class.java)
    private data class DurableKey(val playerId: UUID, val transactionId: UUID, val first: Boolean)
    private val pending = ConcurrentHashMap<DurableKey, Any>()
    private val verified = ConcurrentHashMap.newKeySet<DurableKey>()

    companion object {
        private const val STANDARD = "enthusiatags rewards counter {uuid} guild_prestige_{tier} 1"
        private const val FIRST = "enthusiatags rewards counter {uuid} guild_prestige_first_{tier} 1"
    }

    /** Staff reruns revoke only the selected in-process acknowledgements; stale callbacks cannot re-verify them. */
    fun invalidateDurableCredits(transactionIds: Set<UUID>) {
        verified.removeIf { it.transactionId in transactionIds }
        pending.keys.removeIf { it.transactionId in transactionIds }
    }

    /** Credit one online player for everything they are owed. */
    fun deliver(playerId: UUID, playerName: String) {
        val current = settings()
        if (!current.enabled) return
        if (current.durableTags) {
            deliverDurable(playerId, current)
            return
        }
        val delivered = ledger.delivered(playerId)
        for (guildId in members.getGuildsByPlayer(playerId)) {
            val member = members.getByPlayerAndGuild(playerId, guildId) ?: continue
            val earliest = member.joinedAt.plus(current.minTenure)
            val owed = history.history(guildId).filter { it.transactionId !in delivered && !it.appliedAt.isBefore(earliest) }
            for (record in owed) credit(playerId, playerName, record, current)
        }
    }

    // Opt-in only: preserve existing custom command and current-member semantics when disabled.
    // When enabled, historical tenure is the evidence, rather than membership today.
    private fun deliverDurable(playerId: UUID, current: PrestigeMemberCreditSettings) {
        val gateway = durableGateway ?: return
        val histories = membershipHistory ?: return
        if (current.commands != listOf(STANDARD) ||
            (current.firstReachCommands.isNotEmpty() && current.firstReachCommands != listOf(FIRST))) {
            logger.warn("Durable Tags prestige mode requires the canonical counter commands; no command was dispatched")
            return
        }
        val stints = histories.getByPlayer(playerId)
        val memberGuilds = members.getGuildsByPlayer(playerId)
        val guildIds = memberGuilds + stints.map { it.guildId }
        for (guildId in guildIds) {
            val member = if (guildId in memberGuilds) members.getByPlayerAndGuild(playerId, guildId) else null
            val guildStints = stints.filter { it.guildId == guildId }
            for (record in history.history(guildId)) {
                val at = record.appliedAt
                val historical = guildStints.any { stint ->
                    !at.isBefore(stint.joinedAt.plus(current.minTenure)) &&
                        (stint.departedAt == null || at.isBefore(stint.departedAt))
                }
                val currentStint = member != null && !at.isBefore(member.joinedAt.plus(current.minTenure))
                if (!historical && !currentStint) continue
                val first = current.firstReachCommands.isNotEmpty() &&
                    history.firstToReach(record.tier)?.transactionId == record.transactionId
                val pair = DurableKey(playerId, record.transactionId, first)
                // The legacy ledger is NOT proof that a Tags credit survived. Reassert idempotently
                // once per process even when an old ledger entry is present. Include the first flag
                // so enabling first-reach credits later can still ensure that additional receipt.
                val attempt = Any()
                if (pair in verified || pending.putIfAbsent(pair, attempt) != null) continue
                val future = try {
                    gateway.accept(playerId, record.transactionId, record.tier, first)
                } catch (error: Exception) {
                    pending.remove(pair, attempt)
                    logger.warn("Durable prestige receipt request failed; will retry on join", error)
                    continue
                }
                future.whenComplete { ok, error ->
                    try {
                        completeOnMain(Runnable {
                            if (pending[pair] !== attempt) return@Runnable
                            try {
                                if (error == null && ok == true) {
                                    ledger.record(playerId, record.transactionId, clock())
                                    verified.add(pair)
                                } else {
                                    logger.warn("Durable prestige credit was not acknowledged; will retry on join", error)
                                }
                            } catch (failure: Exception) {
                                logger.warn("Durable prestige ledger write failed; will retry idempotently", failure)
                            } finally {
                                pending.remove(pair, attempt)
                            }
                        })
                    } catch (failure: RuntimeException) {
                        pending.remove(pair, attempt)
                        logger.warn("Could not schedule prestige receipt verification; will retry on join", failure)
                    }
                }
            }
        }
    }

    /** After a guild prestiges, credit every member who is online now; [nameOf] returns null when offline. */
    fun deliverToOnlineMembers(guildId: UUID, nameOf: (UUID) -> String?) {
        if (!settings().enabled) return
        for (member in members.getByGuild(guildId)) {
            val name = nameOf(member.playerId) ?: continue
            deliver(member.playerId, name)
        }
    }

    private fun credit(playerId: UUID, playerName: String, record: PrestigeRecord, current: PrestigeMemberCreditSettings) {
        val first = history.firstToReach(record.tier)?.transactionId == record.transactionId
        val commands = current.commands + if (first) current.firstReachCommands else emptyList()
        try {
            for (command in commands) {
                dispatcher.dispatch(
                    command.replace("{uuid}", playerId.toString())
                        .replace("{player}", playerName)
                        .replace("{tier}", record.tier.toString())
                )
            }
        } catch (error: Exception) {
            logger.warn("Prestige credit for $playerId and ${record.transactionId} failed; it will retry on their next join", error)
            return
        }
        ledger.record(playerId, record.transactionId, clock())
    }
}
