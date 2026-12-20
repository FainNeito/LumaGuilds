package net.lumalyte.lg.infrastructure.services

import dev.rosewood.rosechat.RoseChat
import dev.rosewood.rosechat.api.RoseChatAPI
import dev.rosewood.rosechat.message.RosePlayer
import github.scarsz.discordsrv.DiscordSRV
import github.scarsz.discordsrv.api.Subscribe
import github.scarsz.discordsrv.api.events.DiscordGuildMessageReceivedEvent
import github.scarsz.discordsrv.dependencies.jda.api.Permission
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageType
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import net.lumalyte.lg.application.persistence.ChatSettingsRepository
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.domain.values.ChatChannelIds
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildInboxSQL
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import org.json.JSONObject
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.Connection
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Loaded only with DiscordSRV installed. No Discord event, token or chat history is persisted. */
internal class DiscordSrvGuildInbox(
    private val plugin: Plugin,
    private val rose: RoseChat,
    private val inbox: GuildInboxSQL,
    private val connection: () -> Connection,
    private val members: MemberService,
    private val settings: ChatSettingsRepository,
    private val active: () -> Boolean,
) : GuildInboxProvider {
    private val worker = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(32),
        { task -> Thread(task, "LumaGuilds Discord inbox").apply { isDaemon = true } })
    private val filter = GuildInboxFilter()
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
        .followRedirects(HttpClient.Redirect.NEVER).build()
    @Volatile private var channels = emptyMap<String, String>()

    override fun start() {
        DiscordSRV.api.subscribe(this)
        submit { connection().use(::refresh) }
    }

    // Setup runs on a separate worker. Invalidate pending callbacks immediately on revocation.
    @Synchronized
    override fun refresh(connection: Connection) {
        channels = emptyMap()
        if (!worker.isShutdown) channels = inbox.channels(connection)
    }

    private fun submit(task: () -> Unit) {
        try {
            worker.execute {
                try {
                    if (!worker.isShutdown) task()
                } catch (_: Exception) {
                    // Provider and HTTP exceptions may contain private data. Fail closed.
                }
            }
        } catch (_: RejectedExecutionException) {
            // Shed load instead of blocking Discord or the Minecraft tick.
        }
    }

    private fun safe(channel: TextChannel): Boolean {
        val srv = DiscordSRV.getPlugin()
        return DiscordSRV.isReady && srv.isEnabled && srv.jda.getTextChannelById(channel.id) === channel &&
            srv.consoleChannel?.id != channel.id &&
            srv.getDestinationGameChannelNameForTextChannel(channel) == null &&
            channel.guild.selfMember.hasPermission(channel, Permission.VIEW_CHANNEL)
    }

    // Resolve only the existing validated Discord endpoint. Never accept a user-supplied channel ID.
    override fun verify(owner: UUID, destination: GuildWebhookDestination): String? = runCatching {
        if (!DiscordSRV.isReady || worker.isShutdown) return null
        val srv = DiscordSRV.getPlugin()
        val account = srv.accountLinkManager.getDiscordId(owner) ?: return null
        val request = HttpRequest.newBuilder(destination.uri).timeout(Duration.ofSeconds(4)).GET().build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) return null
        val hook = JSONObject(response.body())
        val channel = srv.jda.getTextChannelById(hook.getString("channel_id")) ?: return null
        if (!safe(channel) || hook.getString("guild_id") != channel.guild.id) return null
        val admin = channel.guild.retrieveMemberById(account).submit().get(4, TimeUnit.SECONDS)
        channel.id.takeIf { admin.hasPermission(channel, Permission.MANAGE_CHANNEL) &&
            srv.accountLinkManager.getUuid(account) == owner }
    }.getOrNull()

    @Subscribe
    fun receive(event: DiscordGuildMessageReceivedEvent) {
        val channel = event.channel
        val generation = channels[channel.id] ?: return
        if (worker.isShutdown || !safe(channel)) return
        val message = event.message
        if (message.type != MessageType.DEFAULT && message.type != MessageType.INLINE_REPLY) return
        val author = event.author
        val now = System.currentTimeMillis()
        if (now - message.timeCreated.toInstant().toEpochMilli() !in -2000L..10000L) return
        val text = filter.accept(message.id, author.id, author.isBot || author.isSystem,
            message.isWebhookMessage, message.contentRaw, now) ?: return
        val account = author.id
        submit { relay(channel, generation, account, text, now) }
    }

    private fun relay(channel: TextChannel, generation: String, account: String, text: String, received: Long) {
        val links = DiscordSRV.getPlugin().accountLinkManager
        val sender = links.getUuid(account) ?: return
        fun current() = !worker.isShutdown && System.currentTimeMillis() - received < 10000 &&
            channels[channel.id] == generation && safe(channel)
        if (!current() || links.getDiscordId(sender) != account) return
        val admitted = connection().use { inbox.admit(it, channel.id, sender) } ?: return
        if (admitted.generation != generation) return
        val guild = admitted.member.source
        val approved = Bukkit.getScheduler().callSyncMethod(plugin, Callable {
            if (!current() || !active() || !members.isPlayerInGuild(sender, guild)) return@Callable null
            val player = Bukkit.getOfflinePlayer(sender)
            val name = player.name ?: return@Callable null
            if (player.isBanned || player.player?.hasPermission("lumaguilds.guild.chat") == false) return@Callable null
            val check = rose.staffService.allowDiscordPreflight(RosePlayer(player), ChatChannelIds.GUILD, text)
            name to check
        }).get(2, TimeUnit.SECONDS) ?: return
        if (!approved.second.toCompletableFuture().get(4, TimeUnit.SECONDS)) return
        if (!current() || links.getUuid(account) != sender || links.getDiscordId(sender) != account ||
            connection().use { inbox.admit(it, channel.id, sender) } != admitted
        ) return
        Bukkit.getScheduler().runTask(plugin, Runnable {
            if (!current() || !active() || !members.isPlayerInGuild(sender, guild)) return@Runnable
            val api = RoseChatAPI.getInstance()
            if (api.getPlayerData(sender).isMuted) return@Runnable
            val line = Component.text("[Guild] ", TextColor.color(0xFFCF1F))
                .append(Component.text("[Discord] ", TextColor.color(0x98AAFF)))
                .append(Component.text(approved.first + ": " + text, TextColor.color(0xFFF6E0)))
            // Literal, recipient-only delivery. Never publish to a public channel or the outbound echo.
            for (member in members.getGuildMembers(guild)) {
                val target = Bukkit.getPlayer(member.playerId) ?: continue
                if (!settings.getVisibilitySettings(target.uniqueId).guildChatVisible) continue
                val data = api.getPlayerData(target.uniqueId)
                if (!data.isChannelHidden(ChatChannelIds.GUILD) && sender !in data.ignoringPlayers) target.sendMessage(line)
            }
        })
    }

    override fun close() {
        worker.shutdownNow()
        channels = emptyMap()
        DiscordSRV.api.unsubscribe(this)
    }
}
