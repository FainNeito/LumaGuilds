package net.lumalyte.lg.interaction.commands

import co.aikar.commands.BaseCommand
import co.aikar.commands.annotation.CommandAlias
import co.aikar.commands.annotation.CommandPermission
import co.aikar.commands.annotation.Default
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.domain.values.ChatChannelIds
import net.lumalyte.lg.infrastructure.services.RoseChatQuickChat
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Quick ally chat: `/gac <message>` sends one message to ally chat without
 * changing the player's current chat channel (which `/g allychat` permanently
 * toggles).
 *
 * `/gac` alone toggles the channel.
 */
@CommandAlias("gac")
internal class QuickAllyChatCommand(private val guildCommands: GuildCommand) : BaseCommand(), KoinComponent {
    private val lang: LangService by inject()
    private val guildService: GuildService by inject()

    @Default
    @CommandPermission("lumaguilds.guild.chat")
    fun onDefault(player: Player) = guildCommands.onAllyChat(player)

    /** Sends a one-shot message to the RoseChat guild-ally channel via quickChat. */
    @Default
    @CommandPermission("lumaguilds.guild.chat")
    fun onMessage(player: Player, vararg message: String) {
        if (message.isEmpty() || message.all { it.isBlank() }) {
            onDefault(player)
            return
        }
        if (!player.requireGuildMembership(guildService, lang)) return

        val text = message.joinToString(" ")
        when (RoseChatQuickChat.send(player, ChatChannelIds.ALLY, text)) {
            RoseChatQuickChat.Result.Dispatched -> {} // routed via RoseChat — no echo needed
            RoseChatQuickChat.Result.EmptyMessage ->
                player.sendMessage(lang.msg("command.migrated.quick_ally_chat.message.message_cannot_be_empty"))
            RoseChatQuickChat.Result.ChannelMissing ->
                player.sendMessage(lang.msg("command.migrated.quick_ally_chat.message.ally_channel_is_not_configured_in_rosechat"))
        }
    }
}
