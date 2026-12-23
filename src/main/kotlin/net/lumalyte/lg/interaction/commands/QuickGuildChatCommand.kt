package net.lumalyte.lg.interaction.commands

import co.aikar.commands.BaseCommand
import co.aikar.commands.annotation.CommandAlias
import co.aikar.commands.annotation.CommandPermission
import co.aikar.commands.annotation.Default
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.PenaltyService
import net.lumalyte.lg.domain.values.ChatChannelIds
import net.lumalyte.lg.infrastructure.services.RoseChatQuickChat
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Quick guild chat: `/gc <message>` sends one message to guild chat without
 * changing the player's current chat channel (which `/g chat` permanently
 * toggles).
 *
 * `/gc` alone toggles the channel.
 */
@CommandAlias("gc")
internal class QuickGuildChatCommand(private val guildCommands: GuildCommand) : BaseCommand(), KoinComponent {
    private val lang: LangService by inject()
    private val guildService: GuildService by inject()
    private val penaltyService: PenaltyService by inject()

    @Default
    @CommandPermission("lumaguilds.guild.chat")
    fun onDefault(player: Player) = guildCommands.onGuildChat(player)

    /** Sends a one-shot message to the RoseChat guild channel via quickChat. */
    @Default
    @CommandPermission("lumaguilds.guild.chat")
    fun onMessage(player: Player, vararg message: String) {
        if (message.isEmpty() || message.all { it.isBlank() }) {
            onDefault(player)
            return
        }
        if (!player.requireGuildMembership(guildService, lang)) return

        val guildId = guildService.getPlayerGuilds(player.uniqueId).firstOrNull()?.id
        if (guildId != null && penaltyService.isGuildMuted(guildId)) {
            player.sendMessage(lang.msg("command.migrated.quick_guild_chat.message.your_guild_is_muted_guild_chat_is"))
            return
        }

        val text = message.joinToString(" ")
        when (RoseChatQuickChat.send(player, ChatChannelIds.GUILD, text)) {
            RoseChatQuickChat.Result.Dispatched -> {} // routed via RoseChat — no echo needed
            RoseChatQuickChat.Result.EmptyMessage ->
                player.sendMessage(lang.msg("command.migrated.quick_ally_chat.message.message_cannot_be_empty"))
            RoseChatQuickChat.Result.ChannelMissing ->
                player.sendMessage(lang.msg("command.migrated.quick_guild_chat.message.guild_channel_is_not_configured_in_rosechat"))
        }
    }
}
