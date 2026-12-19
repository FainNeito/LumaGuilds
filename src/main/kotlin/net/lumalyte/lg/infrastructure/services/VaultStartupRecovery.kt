package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.domain.entities.GuildVaultLocation
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.Chest
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.server.ServerLoadEvent
import org.bukkit.event.world.WorldLoadEvent
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.logging.Level

/** Never generate missing terrain or merge a restored vault with a neighboring chest. */
internal fun vaultChestForRecovery(
    world: World,
    spot: GuildVaultLocation,
    validLocation: () -> Boolean,
): Chest? {
    if (world.uid != spot.worldId || spot.y !in world.minHeight until world.maxHeight) return null
    // Block reads can implicitly load chunks. Resolve them first without generating terrain.
    fun existingChunkReady(x: Int, z: Int): Boolean? {
        val chunkX = x shr 4
        val chunkZ = z shr 4
        if (world.isChunkLoaded(chunkX, chunkZ)) return true
        if (!world.isChunkGenerated(chunkX, chunkZ)) return null
        return world.loadChunk(chunkX, chunkZ, false)
    }
    if (existingChunkReady(spot.x, spot.z) != true) return null
    val block = world.getBlockAt(spot.x, spot.y, spot.z)
    if (block.type != Material.CHEST && !block.type.isAir) return null
    for ((dx, dz) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
        val x = spot.x + dx
        val z = spot.z + dz
        when (existingChunkReady(x, z)) {
            true -> if (world.getBlockAt(x, spot.y, z).type == Material.CHEST) return null
            false -> return null // Generated neighbor could not be inspected safely.
            null -> Unit // No generated terrain, hence no neighboring chest.
        }
    }
    // The same active-land-claim rule as a normal placement, after chunk resolution.
    if (!validLocation()) return null
    if (block.type.isAir) block.type = Material.CHEST
    return block.state as? Chest
}

/** Saved coordinates only: never pin a World, block state or inventory while waiting for a late world. */
internal class VaultRestoreJob(val spot: GuildVaultLocation, val restore: (World) -> Boolean)

/**
 * STARTUP plugins can run before even the default world exists. On the main thread, drain each
 * ready world's snapshot once. Missing worlds stay pending until their own load, not on a timer.
 * Pop a group before touching blocks: chunk loads and duplicate callbacks must not re-enter it.
 */
internal class VaultStartupRecovery(
    private val plugin: Plugin,
    jobs: Collection<VaultRestoreJob>,
    private val currentClaims: () -> List<GuildVaultLocation> = { jobs.map { it.spot } },
    private val lookup: (UUID) -> World? = { plugin.server.getWorld(it) },
) : Listener, AutoCloseable {
    private val pending = jobs.groupBy { it.spot.worldId }.toMutableMap()
    private var started = false
    private var closed = false
    private val queued = mutableSetOf<UUID>()
    internal val pendingCount get() = pending.values.sumOf { it.size }
    internal var restoredCount = 0
        private set
    internal var heldCount = 0
        private set

    fun register() {
        if (closed || started) return
        plugin.server.pluginManager.registerEvents(this, plugin)
        // Also covers a deliberate hot enable after the server-load event has already passed.
        plugin.server.scheduler.runTask(plugin, Runnable { begin() })
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onServerLoad(event: ServerLoadEvent) = begin()

    private fun begin() {
        if (closed || started || !plugin.isEnabled) return
        started = true
        pending.keys.toList().forEach(::drain)
        report()
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onWorldLoad(event: WorldLoadEvent) {
        val id = event.world.uid
        if (!started || closed || id !in pending || !queued.add(id)) return
        plugin.server.scheduler.runTask(plugin, Runnable {
            queued.remove(id)
            if (!closed && plugin.isEnabled) {
                drain(id)
                report()
            }
        })
    }

    private fun drain(id: UUID) {
        val world = lookup(id)?.takeIf { it.uid == id } ?: return
        val jobs = pending.remove(id) ?: return
        val occupied = try {
            currentClaims().groupingBy { it }.eachCount()
        } catch (e: Exception) {
            heldCount += jobs.size
            plugin.logger.log(Level.WARNING, "Vault world held: ownership recheck unavailable", e)
            return
        }
        for ((spot, claims) in jobs.groupBy { it.spot }) {
            // Check the original and current primary/secondary indexes across all guilds.
            if (claims.size != 1 || occupied[spot] != 1) {
                heldCount += claims.size
                continue
            }
            try {
                if (claims.single().restore(world)) restoredCount++ else heldCount++
            } catch (e: Exception) {
                heldCount++
                plugin.logger.log(Level.WARNING, "One vault restoration was held; no automatic replay", e)
            }
        }
    }

    private fun report() {
        val detail = "Vault startup: restored=$restoredCount, held=$heldCount, pending=$pendingCount"
        if (heldCount > 0 || pending.isNotEmpty()) plugin.logger.warning(detail) else plugin.logger.info(detail)
        if (pending.isEmpty()) close()
    }

    override fun close() {
        if (closed) return
        closed = true
        HandlerList.unregisterAll(this)
        pending.clear()
        queued.clear()
    }
}
