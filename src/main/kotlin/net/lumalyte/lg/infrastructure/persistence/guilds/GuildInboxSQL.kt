package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.infrastructure.services.GuildWebhookStream
import net.lumalyte.lg.infrastructure.persistence.guilds.GuildWebhookRouteRepositorySQL.RouteStamp
import net.lumalyte.lg.infrastructure.services.GuildBotAccess
import java.sql.Connection
import java.util.UUID

/** A binding is consent to one channel for exactly one encrypted route revision. */
internal class GuildInboxSQL(private val routes: GuildWebhookRouteRepositorySQL, private val policy: GuildBotAccess) {
    val companionStore = GuildCompanionSQL(routes, policy)
    private val audience = GuildWebhookAudienceSQL()
    data class Admission(val route: RouteStamp, val generation: String, val member: GuildWebhookAudienceSQL.Audience)

    fun channels(c: Connection): Map<String, String> = c.createStatement().use { s ->
        s.executeQuery("SELECT channel_id, generation FROM guild_discord_inbox").use { rows ->
            buildMap { while (rows.next()) put(rows.getString(1), rows.getString(2)) }
        }
    }

    fun status(c: Connection, stamp: RouteStamp): String? = c.prepareStatement(
        "SELECT channel_id FROM guild_discord_inbox WHERE guild_id = ? AND revision = ?",
    ).use { s ->
        s.setString(1, stamp.scope.guild.toString())
        s.setString(2, stamp.revision)
        s.executeQuery().use { if (it.next()) it.getString(1) else null }
    }

    fun enable(c: Connection, stamp: RouteStamp, channel: String): Boolean {
        val guild = stamp.scope.guild
        if (!policy.allows(guild, stamp.scope.owner) || stamp.scope.stream != GuildWebhookStream.GUILD_CHAT ||
            !channel.matches(Regex("[0-9]{17,20}")) || routes.findStamp(c, guild, stamp.scope.stream) != stamp
        ) return false
        if (status(c, stamp) == channel) return true
        if (channel in channels(c)) return false
        clear(c, guild)
        return c.prepareStatement(
            "INSERT INTO guild_discord_inbox (guild_id, revision, channel_id, generation) VALUES (?, ?, ?, ?)",
        ).use { s ->
            s.setString(1, guild.toString())
            s.setString(2, stamp.revision)
            s.setString(3, channel)
            s.setString(4, UUID.randomUUID().toString())
            s.executeUpdate() == 1
        }
    }

    fun disable(c: Connection, stamp: RouteStamp) {
        c.prepareStatement("DELETE FROM guild_discord_inbox WHERE guild_id = ? AND revision = ?").use { s ->
            s.setString(1, stamp.scope.guild.toString())
            s.setString(2, stamp.revision)
            s.executeUpdate()
        }
    }

    fun admit(c: Connection, channel: String, player: UUID): Admission? {
        val member = audience.capture(c, player, GuildWebhookStream.GUILD_CHAT) ?: return null
        val stamp = routes.findStamp(c, member.source, GuildWebhookStream.GUILD_CHAT) ?: return null
        if (!policy.allows(stamp.scope.guild, stamp.scope.owner)) return null
        return c.prepareStatement(
            "SELECT generation FROM guild_discord_inbox WHERE channel_id = ? AND guild_id = ? AND revision = ?",
        ).use { s ->
            s.setString(1, channel)
            s.setString(2, member.source.toString())
            s.setString(3, stamp.revision)
            s.executeQuery().use { if (it.next()) Admission(stamp, it.getString(1), member) else null }
        }
    }

    companion object {
        fun create(c: Connection) {
            c.createStatement().use {
                it.execute("CREATE TABLE IF NOT EXISTS guild_discord_inbox (" +
                    "guild_id VARCHAR(36) PRIMARY KEY, revision VARCHAR(64) NOT NULL, " +
                    "channel_id VARCHAR(20) NOT NULL UNIQUE, generation VARCHAR(36) NOT NULL)")
            }
        }

        fun clear(c: Connection, guild: UUID) {
            c.prepareStatement("DELETE FROM guild_discord_inbox WHERE guild_id = ?").use {
                it.setString(1, guild.toString())
                it.executeUpdate()
            }
        }
    }
}
