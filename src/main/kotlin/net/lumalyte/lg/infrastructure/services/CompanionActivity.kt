package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.services.GuildNotices
import org.bukkit.Bukkit
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.util.UUID

internal object CompanionActivity {
    val topics = setOf("members", "bank", "progress", "koth", "invites", "applications", "dashboard")
    fun allowed(sameServer: Boolean, public: Boolean, canPost: Boolean, admin: Boolean) =
        sameServer && !public && canPost && !admin

    fun color(raw: String) = raw.removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }?.toInt(16)
}

// Optional dependency. Read the same cached total as /koth stats, even with no online members.
internal class CompanionKoth(private val plugin: Plugin) : Listener {
    private fun provider() = Bukkit.getPluginManager().getPlugin("EnthusiaKOTH")?.takeIf { it.isEnabled }
    fun wins(guild: UUID): Int? = runCatching {
        val koth = provider() ?: return null
        val services = koth.javaClass.getMethod("getServices").invoke(koth)
        val stats = services.javaClass.getMethod("getStatsRepository").invoke(services)
        stats.javaClass.getMethod("totalWins", String::class.java).invoke(stats, "guild:$guild") as Int
    }.getOrNull()

    fun start() {
        val koth = provider() ?: return
        runCatching {
            val type = koth.javaClass.classLoader.loadClass("net.badgersmc.ek.api.KothLifecycleEvent").asSubclass(Event::class.java)
            Bukkit.getPluginManager().registerEvent(type, this, EventPriority.MONITOR, { _, event ->
                if (type.isInstance(event)) runCatching { observe(event) }
            }, plugin)
        }.onFailure { plugin.logger.warning("Guild bot KOTH events unavailable.") }
    }

    private fun observe(event: Event) {
        fun Any.read(key: String) = javaClass.getMethod("get$key").invoke(this)
        val snapshot = event.read("Snapshot") ?: return
        if (snapshot.read("PrivateTest") != false) return
        val arena = CompanionPolicy.label(snapshot.read("ArenaId").toString())
        when (event.read("Lifecycle").toString()) {
            "STARTED" -> GuildNotices.send(null, "koth", "KOTH started at $arena.")
            "COMPLETED" -> {
                val winner = snapshot.read("Winner") ?: return
                if (winner.read("Mode") == "GUILD")
                    GuildNotices.send(winner.read("Id") as UUID, "koth", "Your guild won KOTH at $arena!")
            }
        }
    }

    fun close() = HandlerList.unregisterAll(this)
}
