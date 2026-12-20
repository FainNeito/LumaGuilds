package net.lumalyte.lg.infrastructure.persistence.guilds

import net.lumalyte.lg.infrastructure.services.GuildBotAccess
import java.sql.Connection
import java.sql.ResultSet
import java.util.UUID

/** Discord server installations are independent of chat consent. Ownership changes revoke both. */
internal class GuildCompanionSQL(private val routes: GuildWebhookRouteRepositorySQL, private val policy: GuildBotAccess) {
    data class Binding(val server: String, val guild: UUID, val owner: UUID, val revision: String, val sync: Boolean)
    data class Stats(val name: String, val level: Int, val xp: Long, val balance: Long)
    data class Rank(val id: String, val name: String)

    private fun <T> Connection.rows(sql: String, vararg args: Any, read: (ResultSet) -> T) =
        prepareStatement(sql).use { s ->
            args.forEachIndexed { i, value -> s.setString(i + 1, value.toString()) }
            s.executeQuery().use { r -> buildList { while (r.next()) add(read(r)) } }
        }

    private fun Connection.change(sql: String, vararg args: Any) = prepareStatement(sql).use { s ->
        args.forEachIndexed { i, value -> s.setString(i + 1, value.toString()) }
        s.executeUpdate() == 1
    }

    fun installed(c: Connection, server: String): Binding? = c.rows(
        "SELECT guild_id, owner_id, revision, sync_roles FROM guild_discord_companion WHERE server_id=?", server,
    ) { Binding(server, UUID.fromString(it.getString(1)), UUID.fromString(it.getString(2)), it.getString(3), it.getInt(4) == 1) }
        .singleOrNull()?.takeIf { policy.allows(it.guild, it.owner) && routes.isOwner(c, it.guild, it.owner) }

    private fun membership(c: Connection, player: UUID) =
        c.rows("SELECT guild_id FROM members WHERE player_id=?", player) { UUID.fromString(it.getString(1)) }.singleOrNull()

    fun owned(c: Connection, player: UUID) = membership(c, player)?.takeIf { policy.allows(it, player) && routes.isOwner(c, it, player) }

    fun access(c: Connection, server: String, player: UUID) =
        installed(c, server)?.takeIf { membership(c, player) == it.guild }

    fun bind(c: Connection, server: String, owner: UUID): Binding? {
        val guild = owned(c, owner) ?: return null
        if (c.rows("SELECT server_id FROM guild_discord_companion WHERE server_id=? OR guild_id=?", server, guild) {
                it.getString(1)
            }.isNotEmpty()) return null
        c.change("INSERT INTO guild_discord_companion (server_id,guild_id,owner_id,revision,sync_roles) VALUES (?,?,?,?,0)",
            server, guild, owner, UUID.randomUUID())
        return access(c, server, owner)
    }

    // Compare-and-swap so old ephemeral panels cannot undo a newer setup decision.
    fun configure(c: Connection, binding: Binding, action: String): Boolean {
        if (installed(c, binding.server) != binding) return false
        val where = " WHERE server_id=? AND revision=?"
        return when (action) {
            "roles" -> c.change("UPDATE guild_discord_companion SET sync_roles=1-sync_roles, revision=?" + where,
                UUID.randomUUID(), binding.server, binding.revision)
            "disconnect" -> c.change("DELETE FROM guild_discord_companion" + where, binding.server, binding.revision)
            else -> false
        }
    }

    fun stats(c: Connection, guild: UUID) = c.rows(
        """SELECT g.name, COALESCE(p.current_level,g.level), COALESCE(p.total_experience,0), COALESCE(v.balance,0)
            FROM guilds g LEFT JOIN guild_progression p ON p.guild_id=g.id
            LEFT JOIN vault_gold v ON v.guild_id=g.id WHERE g.id=?""", guild,
    ) { Stats(it.getString(1), it.getInt(2), it.getLong(3), it.getLong(4)) }.singleOrNull()

    fun members(c: Connection, guild: UUID) = c.rows(
        """SELECT m.player_id, r.id, r.name FROM members m JOIN ranks r ON r.guild_id=m.guild_id AND r.id=m.rank_id
            WHERE m.guild_id=? ORDER BY r.priority,m.joined_at,m.player_id""", guild,
    ) { UUID.fromString(it.getString(1)) to Rank(it.getString(2), it.getString(3)) }.toMap()

    fun lifetime(c: Connection, guild: UUID) = c.rows(
        "SELECT player_id FROM members WHERE guild_id=? UNION SELECT player_id FROM membership_history WHERE guild_id=? ORDER BY player_id",
        guild, guild,
    ) { UUID.fromString(it.getString(1)) }.toSet()

    fun departures(c: Connection, guild: UUID, page: List<UUID>): Map<UUID, String> {
        if (page.isEmpty()) return emptyMap()
        val placeholders = page.joinToString(",") { "?" }
        return c.rows(
            """SELECT h.player_id, h.departure_reason FROM membership_history h
                WHERE h.guild_id=? AND h.player_id IN ($placeholders) AND h.departed_at IS NOT NULL
                AND NOT EXISTS (SELECT 1 FROM members m WHERE m.guild_id=h.guild_id AND m.player_id=h.player_id)
                ORDER BY h.departed_at ASC""", guild, *page.toTypedArray(),
        ) {
            UUID.fromString(it.getString(1)) to when (it.getString(2)) {
                "LEFT" -> "Left"
                "KICKED" -> "Kicked"
                "BANNED" -> "Banned"
                "DISBANDED" -> "Disbanded"
                else -> "Former member"
            }
        }.toMap()
    }

    fun currentRank(c: Connection, guild: UUID, player: UUID) = c.rows(
        """SELECT r.id,r.name FROM members m JOIN ranks r ON r.guild_id=m.guild_id AND r.id=m.rank_id
            WHERE m.guild_id=? AND m.player_id=?""", guild, player,
    ) { Rank(it.getString(1), it.getString(2)) }.singleOrNull()

    fun servers(c: Connection) = c.rows(
        "SELECT server_id FROM guild_discord_companion WHERE sync_roles=1 UNION SELECT server_id FROM guild_discord_grants",
    ) { it.getString(1) }

    fun roles(c: Connection, server: String) = c.rows(
        "SELECT rank_id,role_id FROM guild_discord_roles WHERE server_id=?", server,
    ) { it.getString(1) to it.getString(2) }.toMap()

    fun remember(c: Connection, server: String, rank: String, role: String) = c.change(
        "INSERT INTO guild_discord_roles (server_id,rank_id,role_id) VALUES (?,?,?)", server, rank, role,
    )

    fun dropRole(c: Connection, server: String, role: String) = c.change(
        "DELETE FROM guild_discord_roles WHERE server_id=? AND role_id=?", server, role,
    )

    fun grants(c: Connection, server: String) = c.rows(
        "SELECT account_id,role_id FROM guild_discord_grants WHERE server_id=?", server,
    ) { it.getString(1) to it.getString(2) }.toSet()

    fun track(c: Connection, server: String, account: String, role: String) = c.change(
        "INSERT INTO guild_discord_grants (server_id,account_id,role_id) VALUES (?,?,?)", server, account, role,
    )

    fun forget(c: Connection, server: String, account: String, role: String) = c.change(
        "DELETE FROM guild_discord_grants WHERE server_id=? AND account_id=? AND role_id=?", server, account, role,
    )

    companion object {
        fun create(c: Connection) = c.createStatement().use { s ->
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_companion (
                server_id VARCHAR(20) PRIMARY KEY, guild_id VARCHAR(36) NOT NULL UNIQUE, owner_id VARCHAR(36) NOT NULL,
                revision VARCHAR(36) NOT NULL, sync_roles INTEGER NOT NULL)""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_roles (
                server_id VARCHAR(20) NOT NULL, rank_id VARCHAR(36) NOT NULL, role_id VARCHAR(20) NOT NULL UNIQUE,
                PRIMARY KEY(server_id,rank_id))""")
            s.execute("""CREATE TABLE IF NOT EXISTS guild_discord_grants (
                server_id VARCHAR(20) NOT NULL, account_id VARCHAR(20) NOT NULL, role_id VARCHAR(20) NOT NULL,
                PRIMARY KEY(server_id,account_id,role_id))""")
            Unit
        }

        // Preserve the bot's grant ledger for asynchronous revocation after disband/transfer.
        fun clear(c: Connection, guild: UUID) {
            c.prepareStatement("DELETE FROM guild_discord_companion WHERE guild_id=?").use {
                it.setString(1, guild.toString())
                it.executeUpdate()
            }
        }
    }
}
