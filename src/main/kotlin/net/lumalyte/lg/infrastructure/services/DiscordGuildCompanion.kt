package net.lumalyte.lg.infrastructure.services

import github.scarsz.discordsrv.DiscordSRV
import github.scarsz.discordsrv.dependencies.jda.api.JDA
import github.scarsz.discordsrv.dependencies.jda.api.Permission
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild
import github.scarsz.discordsrv.dependencies.jda.api.events.guild.GuildLeaveEvent
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.ButtonClickEvent
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.SlashCommandEvent
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter
import github.scarsz.discordsrv.dependencies.jda.api.interactions.Interaction
import github.scarsz.discordsrv.dependencies.jda.api.interactions.InteractionHook
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.build.CommandData
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.build.SubcommandData
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.ActionRow
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.Button
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildCompanionSQL.Binding
import net.lumalyte.lg.infrastructure.services.CompanionPolicy.label
import net.lumalyte.lg.utils.GuildPlayerPresence
import net.lumalyte.lg.utils.RankNameContent
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin
import java.sql.Connection
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal class DiscordGuildCompanion(
    private val plugin: Plugin,
    private val session: JDA,
    private val db: GuildCompanionSQL,
    private val connect: () -> Connection,
) : ListenerAdapter(), AutoCloseable {
    private val queue = ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(32),
        { task -> Thread(task, "Guild companion commands").apply { isDaemon = true } })
    private val sync = DiscordGuildRoles(session, db, connect, ::ready)
    private data class Panel(val text: String, val buttons: List<Button> = emptyList())

    private fun ready() = !queue.isShutdown && session.status == JDA.Status.CONNECTED && DiscordSRV.isReady &&
        DiscordSRV.getPlugin().isEnabled && session.selfUser.id != DiscordSRV.getPlugin().jda.selfUser.id

    fun start() {
        session.addEventListener(this)
        val commands = listOf(
            CommandData("guild", "Enthusia guild companion").addSubcommands(
                SubcommandData("setup", "Connect your guild and manage rank synchronization"),
                SubcommandData("info", "View guild level, XP, balance and membership"),
            ),
            CommandData("online", "View online guild members"),
            CommandData("roster", "Browse the guild roster"),
        )
        commands.forEach { command ->
            session.upsertCommand(command).queue({}, { plugin.logger.warning("Guild bot command registration failed.") })
        }
        sync.start()
    }

    override fun onSlashCommand(event: SlashCommandEvent) {
        val action = when (event.name) {
            "guild" -> event.subcommandName ?: return
            "roster", "online" -> event.name
            else -> return
        }
        event.deferReply(true).queue({ dispatch(event, it, action) }, {})
    }

    override fun onButtonClick(event: ButtonClickEvent) {
        if (!event.componentId.startsWith("lgc:")) return
        event.deferEdit().queue({ dispatch(event, it, event.componentId.removePrefix("lgc:")) }, {})
    }

    override fun onGuildLeave(event: GuildLeaveEvent) {
        // An uninstall revokes this server's pairing. Keep outstanding grants for cleanup if it returns.
        if (!queue.isShutdown) queue.execute {
            connect().use { c -> db.installed(c, event.guild.id)?.let { db.configure(c, it, "disconnect") } }
        }
    }

    private fun dispatch(event: Interaction, hook: InteractionHook, request: String) {
        fun reply(panel: Panel) {
            val rows = if (panel.buttons.isEmpty()) emptyList() else listOf(ActionRow.of(panel.buttons))
            hook.editOriginal(panel.text).setActionRows(rows).queue({}, {})
        }
        try {
            queue.execute {
                val panel = runCatching { render(event, request) }.getOrElse {
                    Panel("Guild data is temporarily unavailable. Try again shortly.")
                }
                if (!queue.isShutdown) reply(panel)
            }
        } catch (_: RejectedExecutionException) {
            reply(Panel("Guild companion is busy. Try again shortly."))
        }
    }

    private fun linked(account: String): UUID? {
        val links = DiscordSRV.getPlugin().accountLinkManager
        return links.getUuid(account)?.takeIf { links.getDiscordId(it) == account }
    }

    private fun render(event: Interaction, request: String): Panel {
        val server = event.guild ?: return Panel("Use this in your guild's Discord server.")
        if (!ready() || session.isUnavailable(server.idLong) || server.selfMember.hasPermission(Permission.ADMINISTRATOR)) {
            return Panel("Check bot connectivity and remove Administrator from the guild bot.")
        }
        val player = linked(event.user.id) ?: return Panel("Use /link on SMP first.")
        val action = request.substringBefore(':')
        val argument = request.substringAfter(':', "")
        val binding = connect().use { db.access(it, server.id, player) }
        if (action in setOf("setup", "pair", "roles", "disconnect", "confirm")) {
            val manager = server.retrieveMemberById(event.user.id, true).complete()
            val canManage = manager.hasPermission(Permission.MANAGE_SERVER)
            val canSync = manager.hasPermission(Permission.MANAGE_ROLES)
            if (!canManage || linked(event.user.id) != player) return Panel("The linked guild owner needs Manage Server.")
            if (binding == null) {
                if (action == "setup") {
                    val owned = connect().use { c -> db.owned(c, player)?.let { db.stats(c, it) to it } }
                        ?: return Panel("Only the linked Minecraft guild owner can pair a server.")
                    return Panel("Connect **" + label(owned.first?.name.orEmpty()) +
                        "** here? Linked members can view the roster, online list and guild statistics. Chat stays separate.",
                        listOf(Button.primary("lgc:pair:" + owned.second, "Connect guild")))
                }
                val paired = if (action == "pair") connect().use { c ->
                    if (db.owned(c, player)?.toString() == argument) db.bind(c, server.id, player) else null
                } else null
                return paired?.let { setup(server, it) } ?: Panel("Already paired or expired. Check /guild setup.")
            }
            if (!CompanionPolicy.canEdit(binding.owner == player, canManage, canSync, action == "roles" && !binding.sync))
                return Panel("Only the guild owner can manage setup. Enabling sync also requires Manage Roles.")
            if (action == "setup") return setup(server, binding)
            if (argument != binding.revision) return Panel("Setup changed. Reopen /guild setup.")
            if (action == "confirm") return Panel("Disconnect the companion and remove synced assignments? Chat stays separate.",
                listOf(Button.danger("lgc:disconnect:" + argument, "Disconnect"), Button.secondary("lgc:setup", "Cancel")))
            if (action == "roles" && !binding.sync && !server.selfMember.hasPermission(Permission.MANAGE_ROLES))
                return Panel("Grant the bot Manage Roles without Administrator, then reopen /guild setup.")
            if (!connect().use { db.configure(it, binding, action) }) return Panel("Reopen /guild setup.")
            sync.request()
            return connect().use { db.access(it, server.id, player) }?.let { setup(server, it) }
                ?: Panel("Companion disconnected. Leave the bot installed until role cleanup finishes.")
        }
        if (binding == null) return Panel("The guild owner can connect this server with /guild setup. Membership is required.")
        val result = view(binding, player, action, argument.toIntOrNull() ?: 0)
        if (!ready() || linked(event.user.id) != player || connect().use { db.access(it, server.id, player) } != binding)
            return Panel("Guild access changed. Try again.")
        return result
    }

    private fun setup(server: Guild, b: Binding): Panel {
        val name = connect().use { db.stats(it, b.guild) }?.name.orEmpty()
        val status = if (b.sync) "On" else "Off"
        val permission = if (server.selfMember.hasPermission(Permission.MANAGE_ROLES)) "Granted" else "Missing"
        return Panel("**Enthusia • " + label(name) + "**\nRank sync • $status   |   Manage Roles • $permission\n" +
            "Sync creates cosmetic roles for linked members. Keep them below the bot and free of permissions. " +
            "Keep the bot installed during cleanup.\n" + sync.status(server.id) +
            "\nUse /g webhook on SMP to set up chat separately.",
            listOf(Button.primary("lgc:roles:" + b.revision, if (b.sync) "Disable role sync" else "Enable role sync"),
                Button.secondary("lgc:setup", "Refresh"), Button.secondary("lgc:info", "Guild info"),
                Button.danger("lgc:confirm:" + b.revision, "Disconnect")))
    }

    private fun <T> onServer(task: () -> T): T =
        Bukkit.getScheduler().callSyncMethod(plugin, Callable { task() }).get(3, TimeUnit.SECONDS)

    private fun view(b: Binding, player: UUID, action: String, requested: Int): Panel {
        val owner = b.owner == player
        if (action == "lifetime" && !owner) return Panel("Lifetime history is owner-only.")
        val current = connect().use { db.members(it, b.guild) }
        if (player !in current) return Panel("Membership required.")
        val online = onServer { current.keys.filter { GuildPlayerPresence.visible(Bukkit.getPlayer(it)) } }
        val nav = mutableListOf(Button.secondary("lgc:roster", "Roster"), Button.secondary("lgc:online", "Online"))
        if (owner) nav.add(Button.secondary("lgc:lifetime", "Lifetime"))
        if (action == "info") {
            val stats = connect().use { db.stats(it, b.guild) } ?: return Panel("Guild unavailable.")
            return Panel("**" + label(stats.name) + "**\nLevel " + stats.level + " • " + stats.xp +
                " XP\nVault • " + stats.balance + " gold\nMembers • " + current.size + "   Online • " + online.size, nav)
        }
        val ids = when (action) {
            "online" -> online
            "lifetime" -> connect().use { db.lifetime(it, b.guild) }.toList()
            "roster" -> current.keys.toList()
            else -> return Panel("Unknown view.")
        }
        val page = CompanionPolicy.page(requested, ids.size)
        val last = CompanionPolicy.page(Int.MAX_VALUE, ids.size)
        val visible = ids.drop(page * CompanionPolicy.SIZE).take(CompanionPolicy.SIZE)
        val departures = if (action == "lifetime") connect().use { db.departures(it, b.guild, visible) } else emptyMap()
        val lines = onServer {
            visible.map { id ->
                val name = Bukkit.getOfflinePlayer(id).name ?: "Unknown-" + id.toString().take(8)
                val rank = current[id]?.let { label(RankNameContent.plain(it.name)) } ?: departures[id] ?: "Former member"
                "`" + label(name) + "` • " + rank
            }
        }
        if (page > 0) nav.add(Button.primary("lgc:$action:" + (page - 1), "Previous"))
        if (page < last) nav.add(Button.primary("lgc:$action:" + (page + 1), "Next"))
        val heading = action.replaceFirstChar { it.uppercaseChar() }
        return Panel("**$heading • " + ids.size + "**   Page " + (page + 1) + "/" + (last + 1) +
            "\n" + lines.joinToString("\n").ifEmpty { "No members online." }, nav)
    }

    override fun close() {
        queue.shutdownNow()
        sync.close()
        session.removeEventListener(this)
    }
}
