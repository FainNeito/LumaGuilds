package net.lumalyte.lg.infrastructure.services

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.badgersmc.nexus.i18n.LangService
import net.kyori.adventure.sound.Sound
import net.kyori.adventure.text.Component
import net.lumalyte.lg.application.persistence.QuestCompletionNotificationRepository
import net.lumalyte.lg.application.persistence.QuestRepository
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.entities.GuildQuestProgress
import net.lumalyte.lg.domain.entities.Member
import net.lumalyte.lg.domain.entities.QuestCompletionNotification
import net.lumalyte.lg.domain.entities.QuestDefinition
import net.lumalyte.lg.domain.entities.QuestRewardTier
import net.lumalyte.lg.domain.entities.QuestTarget
import net.lumalyte.lg.domain.entities.WeeklyQuestSet
import net.lumalyte.lg.domain.values.GuildUiSounds
import net.lumalyte.lg.domain.values.QuestAction
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeoutException
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QuestCompletionNotifierBukkitTest {
    @Test
    fun `offline guild members receive persisted quest toast on next join`() {
        val memberService = mockk<MemberService>()
        val lang = mockk<LangService>()
        val toastSender = mockk<ToastSender>()
        val questRepository = mockk<QuestRepository>()
        val notificationRepository = InMemoryQuestCompletionNotifications()
        val icon = mockk<ItemStack>()
        val guildId = UUID.randomUUID()
        val onlineId = UUID.randomUUID()
        val offlineId = UUID.randomUUID()
        val rankId = UUID.randomUUID()
        val quest = quest()
        val week = WeeklyQuestSet(
            "2026-09-21",
            Instant.parse("2026-09-21T00:00:00Z"),
            Instant.parse("2026-09-28T00:00:00Z"),
            listOf(quest),
        )
        val progress = GuildQuestProgress(
            week.weekId,
            quest.id,
            guildId,
            currentCount = quest.targetCount,
            claimed = true,
            completedAt = Instant.parse("2026-09-24T12:00:00Z"),
            rewardDelivered = true,
        )

        every { memberService.getGuildMembers(guildId) } returns setOf(
            Member(onlineId, guildId, rankId, Instant.EPOCH),
            Member(offlineId, guildId, rankId, Instant.EPOCH),
        )
        every { questRepository.getQuestSet(week.weekId) } returns week
        every { lang.msg("notification.quest.complete.toast.title") } returns
            Component.text("QUEST COMPLETE!")
        every {
            lang.msg("notification.quest.complete.toast.description", *anyVararg())
        } returns Component.text("Quest complete")
        every {
            lang.msg("notification.quest.complete.toast.fallback", *anyVararg())
        } returns Component.text("Quest complete")
        every {
            toastSender.show(any(), any(), any(), any(), icon, ToastFrame.TASK)
        } returns true

        val online = mockk<Player> {
            every { uniqueId } returns onlineId
            every { isOnline } returns true
        }
        var offlineNow = false
        val offline = mockk<Player> {
            every { uniqueId } returns offlineId
            every { isOnline } answers { offlineNow }
        }

        val players = mapOf(onlineId to online, offlineId to offline)
        val service = QuestCompletionNotifierBukkit(
            memberService = memberService,
            lang = lang,
            toastSender = toastSender,
            notifications = notificationRepository,
            quests = questRepository,
            nowMillis = { 1234L },
            playerLookup = players::get,
            iconFactory = { icon },
        )

        service.onCompleted(guildId, quest, progress)

        assertEquals(0, notificationRepository.getPending(onlineId).size)
        assertEquals(1, notificationRepository.getPending(offlineId).size)
        verify(exactly = 1) {
            toastSender.show(online, any(), any(), any(), icon, ToastFrame.TASK)
        }

        offlineNow = true
        service.deliverUnread(offlineId)

        assertEquals(0, notificationRepository.getPending(offlineId).size)
        verify(exactly = 1) {
            toastSender.show(offline, any(), any(), any(), icon, ToastFrame.TASK)
        }
    }

    @Test
    fun `main thread timeout leaves completion notification pending`() {
        val memberService = mockk<MemberService>()
        val notificationRepository = InMemoryQuestCompletionNotifications()
        val questRepository = mockk<QuestRepository>()
        val guildId = UUID.randomUUID()
        val playerId = UUID.randomUUID()
        val rankId = UUID.randomUUID()
        val quest = quest()
        val week = WeeklyQuestSet(
            "2026-09-21",
            Instant.parse("2026-09-21T00:00:00Z"),
            Instant.parse("2026-09-28T00:00:00Z"),
            listOf(quest),
        )
        val progress = GuildQuestProgress(
            week.weekId,
            quest.id,
            guildId,
            currentCount = quest.targetCount,
            claimed = true,
            completedAt = Instant.parse("2026-09-24T12:00:00Z"),
            rewardDelivered = true,
        )
        every { memberService.getGuildMembers(guildId) } returns setOf(
            Member(playerId, guildId, rankId, Instant.EPOCH)
        )
        every { questRepository.getQuestSet(week.weekId) } returns week

        val service = QuestCompletionNotifierBukkit(
            memberService = memberService,
            lang = mockk(relaxed = true),
            toastSender = mockk(relaxed = true),
            notifications = notificationRepository,
            quests = questRepository,
            onMainThread = { throw TimeoutException("main thread did not respond") },
        )

        service.onCompleted(guildId, quest, progress)

        assertEquals(1, notificationRepository.getPending(playerId).size)
    }

    @Test
    fun `a big quest leads into the toast and never doubles the client's chime`() {
        assertEquals(emptyList(), chimesAfterBigQuest(toastShown = true))
    }

    @Test
    fun `a player without toasts still hears the chime`() {
        assertEquals(listOf("minecraft:ui.toast.challenge_complete"), chimesAfterBigQuest(toastShown = false))
    }

    private fun chimesAfterBigQuest(toastShown: Boolean): List<String> {
        val playerId = UUID.randomUUID()
        val guildId = UUID.randomUUID()
        val quest = quest().copy(tier = QuestRewardTier.HEADLINE)
        val week = WeeklyQuestSet("2026-09-21", Instant.parse("2026-09-21T00:00:00Z"),
            Instant.parse("2026-09-28T00:00:00Z"), listOf(quest))
        val played = mutableListOf<String>()
        val player = mockk<Player>(relaxed = true) {
            every { uniqueId } returns playerId
            every { isOnline } returns true
            every { playSound(any<Sound>()) } answers { played += firstArg<Sound>().name().asString() }
        }
        val toastSender = mockk<ToastSender> {
            every { show(any(), any(), any(), any(), any(), ToastFrame.CHALLENGE) } returns toastShown
        }
        val pending = mutableListOf<Pair<Long, () -> Unit>>()
        val service = QuestCompletionNotifierBukkit(
            memberService = mockk { every { getGuildMembers(guildId) } returns
                setOf(Member(playerId, guildId, UUID.randomUUID(), Instant.EPOCH)) },
            lang = mockk { every { msg(any(), *anyVararg()) } returns Component.text("text") },
            toastSender = toastSender,
            notifications = InMemoryQuestCompletionNotifications(),
            quests = mockk { every { getQuestSet(week.weekId) } returns week },
            playerLookup = { player },
            iconFactory = { mockk() },
            later = { ticks, task -> pending += ticks to task },
        )
        service.onCompleted(guildId, quest, GuildQuestProgress(week.weekId, quest.id, guildId,
            currentCount = quest.targetCount, claimed = true, completedAt = Instant.parse("2026-09-24T12:00:00Z"),
            rewardDelivered = true))

        assertTrue(played.isNotEmpty(), "the lead-in starts at once")
        verify(exactly = 0) { toastSender.show(any(), any(), any(), any(), any(), any()) }
        val (ticks, showToast) = pending.single()
        assertEquals(GuildUiSounds.CHALLENGE_CHIME_TICK, ticks)
        showToast()
        verify(exactly = 1) { toastSender.show(player, any(), any(), any(), any(), ToastFrame.CHALLENGE) }
        return played.filter { "challenge_complete" in it }
    }

    private fun quest() = QuestDefinition(
        id = "fish-weekly",
        action = QuestAction.FISH,
        target = QuestTarget(
            id = "minecraft:item/any",
            allowedActions = setOf(QuestAction.FISH),
            minimumAmount = 1,
            maximumAmount = 500,
        ),
        targetCount = 100,
        tier = QuestRewardTier.COMMON,
        experienceReward = 5_000,
        leaderboard = true,
        leaderboardPayouts = mapOf(1 to 5_000),
    )
}

private class InMemoryQuestCompletionNotifications :
    QuestCompletionNotificationRepository {
    private val values = linkedMapOf<UUID, QuestCompletionNotification>()

    override fun add(notification: QuestCompletionNotification): Boolean =
        values.putIfAbsent(notification.id, notification) == null

    override fun getPending(playerId: UUID): List<QuestCompletionNotification> =
        values.values
            .filter { it.playerId == playerId && it.deliveredAt == null }
            .sortedBy { it.createdAt }

    override fun markDelivered(notificationId: UUID, deliveredAt: Long): Boolean {
        val current = values[notificationId] ?: return false
        if (current.deliveredAt != null) return false
        values[notificationId] = current.copy(deliveredAt = deliveredAt)
        return true
    }
}
