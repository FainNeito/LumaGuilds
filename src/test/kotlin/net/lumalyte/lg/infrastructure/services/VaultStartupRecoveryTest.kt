package net.lumalyte.lg.infrastructure.services

import io.mockk.*
import net.lumalyte.lg.application.persistence.*
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.domain.entities.*
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.block.Chest
import org.bukkit.event.server.ServerLoadEvent
import org.bukkit.event.world.WorldLoadEvent
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import java.time.Instant
import java.util.UUID
import kotlin.test.*

class VaultStartupRecoveryTest {
    @Test fun worldsAreDrainedOnlyOnceAfterStartup() {
        val server = MockBukkit.mock()
        try {
            val plugin = MockBukkit.createMockPlugin()
            val ready = server.addSimpleWorld("ready")
            val late = server.addSimpleWorld("late")
            val seen = mutableListOf<String>()
            val jobs = listOf(
                VaultRestoreJob(GuildVaultLocation(ready.uid, 0, 65, 0)) { seen += it.name; true },
                VaultRestoreJob(GuildVaultLocation(late.uid, 1, 65, 0)) { seen += it.name; true },
                VaultRestoreJob(GuildVaultLocation(UUID.randomUUID(), 2, 65, 0)) { fail("missing world") }
            )
            var available = false
            val recovery = VaultStartupRecovery(plugin, jobs) { id ->
                if (id == late.uid && !available) null else server.getWorld(id)
            }
            recovery.register()
            server.pluginManager.callEvent(WorldLoadEvent(ready))
            assertTrue(seen.isEmpty())
            server.pluginManager.callEvent(ServerLoadEvent(ServerLoadEvent.LoadType.STARTUP))
            server.scheduler.performOneTick()
            assertEquals(listOf("ready"), seen)
            assertEquals(2, recovery.pendingCount)
            available = true
            repeat(2) { server.pluginManager.callEvent(WorldLoadEvent(late)) }
            server.pluginManager.callEvent(ServerLoadEvent(ServerLoadEvent.LoadType.RELOAD))
            server.scheduler.performOneTick()
            assertEquals(listOf("ready", "late"), seen)
            assertEquals(1, recovery.pendingCount)
            recovery.close()
            assertEquals(0, recovery.pendingCount)
        } finally { MockBukkit.unmock() }
    }

    @Test fun conflictsAndFailuresDoNotBlockOtherVaults() {
        val server = MockBukkit.mock()
        try {
            val plugin = MockBukkit.createMockPlugin()
            val world = server.addSimpleWorld("vault")
            val place = GuildVaultLocation(world.uid, 0, 64, 0)
            var restored = 0
            val recovery = VaultStartupRecovery(plugin, listOf(
                VaultRestoreJob(place) { fail("main location conflict") },
                VaultRestoreJob(place) { fail("second location conflict") },
                VaultRestoreJob(place.copy(x = 1)) { error("fixture failure") },
                VaultRestoreJob(place.copy(x = 2)) { restored++; true }
            ))
            recovery.register()
            server.scheduler.performOneTick()
            server.pluginManager.callEvent(WorldLoadEvent(world))
            server.scheduler.performOneTick()
            assertEquals(1, restored)
            assertEquals(0, recovery.pendingCount)
            assertEquals(3, recovery.heldCount)
            assertEquals(1, recovery.restoredCount)
            recovery.close()
        } finally { MockBukkit.unmock() }
    }

    @Test fun disableBeforeFirstTickCancelsPendingRecovery() {
        val server = MockBukkit.mock()
        try {
            val plugin = MockBukkit.createMockPlugin()
            val world = server.addSimpleWorld("vault")
            val recovery = VaultStartupRecovery(plugin, listOf(
                VaultRestoreJob(GuildVaultLocation(world.uid, 1, 64, 1)) { fail("disabled") }
            ))
            recovery.register()
            recovery.close()
            server.pluginManager.callEvent(WorldLoadEvent(world))
            server.scheduler.performOneTick()
            assertEquals(0, recovery.pendingCount)
        } finally { MockBukkit.unmock() }
    }

    @Test fun primaryRechecksSavedLocationStatusAndOwnershipBeforeWriting() {
        val server = MockBukkit.mock()
        try {
            val plugin = MockBukkit.createMockPlugin()
            val world = server.addSimpleWorld("vault")
            for (x in -1..0) for (z in -1..0) world.loadChunk(x, z)
            val first = Guild(UUID.randomUUID(), "One", createdAt = Instant.now(),
                vaultChestLocation = GuildVaultLocation(world.uid, 0, 64, 0), vaultStatus = VaultStatus.AVAILABLE)
            fun other(x: Int) = first.copy(id = UUID.randomUUID(), name = "G$x", vaultChestLocation = GuildVaultLocation(world.uid, x, 64, 0))
            val moved = other(2)
            val solid = other(4)
            val foreign = other(6)
            val removed = other(8)
            val unavailable = other(10).copy(vaultStatus = VaultStatus.UNAVAILABLE)
            val active = listOf(first, moved, solid, foreign, removed, unavailable).associateBy { it.id }.toMutableMap()
            val guilds = mockk<GuildRepository>()
            every { guilds.getAll() } answers { active.values.toSet() }
            every { guilds.getById(any()) } answers { active[firstArg<UUID>()] }
            val holograms = mockk<VaultHologramService>(relaxed = true)
            val config = mockk<net.lumalyte.lg.application.services.ConfigService> {
                every { loadConfig() } returns net.lumalyte.lg.config.MainConfig(claimsEnabled = false)
            }
            val service = GuildVaultServiceBukkit(plugin, guilds, mockk(), mockk(), config, mockk(),
                holograms, mockk(), null, mockk())
            val jobs = service.startupJobs()
            assertEquals(5, jobs.size)
            active.remove(removed.id)
            active[moved.id] = moved.copy(vaultChestLocation = GuildVaultLocation(world.uid, 12, 64, 0))
            world.getBlockAt(4, 64, 0).type = Material.STONE
            val key = NamespacedKey(plugin, "vault_guild_id")
            val otherOwner = UUID.randomUUID().toString()
            world.getBlockAt(6, 64, 0).apply {
                type = Material.CHEST
                val chest = state as Chest
                chest.persistentDataContainer.set(key, PersistentDataType.STRING, otherOwner)
                assertTrue(chest.update())
            }
            val recovery = VaultStartupRecovery(plugin, jobs)
            recovery.register()
            server.scheduler.performOneTick()
            assertEquals(1, recovery.restoredCount)
            assertEquals(4, recovery.heldCount)
            assertEquals(Material.CHEST, world.getBlockAt(0, 64, 0).type)
            assertEquals(first.id.toString(), (world.getBlockAt(0, 64, 0).state as Chest).persistentDataContainer.get(key, PersistentDataType.STRING))
            assertEquals(otherOwner, (world.getBlockAt(6, 64, 0).state as Chest).persistentDataContainer.get(key, PersistentDataType.STRING))
            assertEquals(Material.STONE, world.getBlockAt(4, 64, 0).type)
            for (x in listOf(2, 8, 10, 12)) assertNotEquals(Material.CHEST, world.getBlockAt(x, 64, 0).type)
            verify(exactly = 1) { holograms.createHologram(any(), first) }
            verify(exactly = 0) { guilds.update(any()) }
        } finally { MockBukkit.unmock() }
    }

    @Test fun absentTerrainChangedClaimAndAdjacentChestStayUntouched() {
        val spot = GuildVaultLocation(UUID.randomUUID(), 5, 65, 5)
        val missing = mockk<org.bukkit.World>()
        every { missing.uid } returns spot.worldId
        every { missing.minHeight } returns -64
        every { missing.maxHeight } returns 320
        every { missing.isChunkLoaded(0, 0) } returns false
        every { missing.isChunkGenerated(0, 0) } returns false
        assertNull(vaultChestForRecovery(missing, spot) { fail("missing terrain") })
        verify(exactly = 0) { missing.getBlockAt(any<Int>(), any<Int>(), any<Int>()) }
        val server = MockBukkit.mock()
        try {
            val world = server.addSimpleWorld("ready")
            world.loadChunk(0, 0)
            val current = spot.copy(worldId = world.uid)
            val block = world.getBlockAt(5, 65, 5)
            block.type = Material.AIR
            assertNull(vaultChestForRecovery(world, current) { false })
            assertEquals(Material.AIR, block.type)
            world.getBlockAt(6, 65, 5).type = Material.CHEST
            assertNull(vaultChestForRecovery(world, current) { true })
            assertEquals(Material.AIR, block.type)
        } finally { MockBukkit.unmock() }
    }

    @Test fun generatedButUnreadableChunksAreHeldWithoutImplicitBlockLoads() {
        val spot = GuildVaultLocation(UUID.randomUUID(), 15, 65, 5)
        val world = mockk<org.bukkit.World>()
        every { world.uid } returns spot.worldId
        every { world.minHeight } returns -64
        every { world.maxHeight } returns 320
        every { world.isChunkLoaded(0, 0) } returns false
        every { world.isChunkGenerated(0, 0) } returns true
        every { world.loadChunk(0, 0, false) } returns false
        assertNull(vaultChestForRecovery(world, spot) { fail("unreadable target") })
        verify(exactly = 0) { world.getBlockAt(any<Int>(), any<Int>(), any<Int>()) }

        every { world.isChunkLoaded(0, 0) } returns true
        every { world.isChunkLoaded(1, 0) } returns false
        every { world.isChunkGenerated(1, 0) } returns true
        every { world.loadChunk(1, 0, false) } returns false
        val block = mockk<org.bukkit.block.Block>()
        every { block.type } returns Material.AIR
        every { world.getBlockAt(15, 65, 5) } returns block
        assertNull(vaultChestForRecovery(world, spot) { fail("unreadable neighbor") })
        verify(exactly = 0) { world.getBlockAt(16, 65, 5) }
        verify(exactly = 0) { block.type = any() }
    }

    @Test fun lateWorldIdentityIsCheckedAgainAfterDisappearanceAndDuplicateLoad() {
        val server = MockBukkit.mock()
        try {
            val plugin = MockBukkit.createMockPlugin()
            val expected = server.addSimpleWorld("correct")
            val unrelated = server.addSimpleWorld("other")
            val spot = GuildVaultLocation(expected.uid, 7, 70, 7)
            var visible: org.bukkit.World? = unrelated
            var attempts = 0
            val recovery = VaultStartupRecovery(plugin, listOf(
                VaultRestoreJob(spot) { world ->
                    assertEquals(expected.uid, world.uid)
                    attempts++
                    // Re-entry even during a callback must not re-enqueue the drained job.
                    server.pluginManager.callEvent(WorldLoadEvent(expected))
                    true
                }
            )) { visible }
            recovery.register()
            server.scheduler.performOneTick()
            assertEquals(1, recovery.pendingCount)
            visible = expected
            server.pluginManager.callEvent(WorldLoadEvent(expected))
            visible = null
            server.scheduler.performOneTick()
            assertEquals(0, attempts)
            assertEquals(1, recovery.pendingCount)
            visible = expected
            repeat(2) { server.pluginManager.callEvent(WorldLoadEvent(expected)) }
            server.scheduler.performOneTick()
            server.pluginManager.callEvent(WorldLoadEvent(expected))
            server.scheduler.performOneTick()
            assertEquals(1, attempts)
            assertEquals(0, recovery.pendingCount)
        } finally { MockBukkit.unmock() }
    }

    @Test fun lateCrossGuildPositionCollisionHoldsBothAndDoesNotTouchASiblingWorld() {
        val server = MockBukkit.mock()
        try {
            val plugin = MockBukkit.createMockPlugin()
            val late = server.addSimpleWorld("late")
            val other = server.addSimpleWorld("other")
            val spot = GuildVaultLocation(late.uid, 6, 65, 6)
            val unrelated = spot.copy(worldId = other.uid)
            var lateReady = false
            var current = listOf(spot, unrelated)
            var otherRuns = 0
            val recovery = VaultStartupRecovery(plugin, listOf(
                VaultRestoreJob(spot) { fail("a late cross-guild claim must block restoration") },
                VaultRestoreJob(unrelated) { otherRuns++; true }
            ), currentClaims = { current }) { id ->
                if (id == late.uid && !lateReady) null else server.getWorld(id)
            }
            recovery.register()
            server.scheduler.performOneTick()
            assertEquals(1, otherRuns)
            current = current + spot
            lateReady = true
            server.pluginManager.callEvent(WorldLoadEvent(late))
            server.scheduler.performOneTick()
            assertEquals(1, recovery.heldCount)
            assertEquals(1, recovery.restoredCount)
            assertEquals(1, otherRuns)
        } finally { MockBukkit.unmock() }
    }

    @Test fun secondVaultRecoversOnceAfterWorldReturnsWithoutReadingOrSavingItems() {
        val server = MockBukkit.mock()
        var second: SecondVaultService? = null
        try {
            val plugin = MockBukkit.createMockPlugin()
            val world = server.addSimpleWorld("late")
            world.loadChunk(0, 0)
            val active = Guild(UUID.randomUUID(), "Second", createdAt = Instant.now())
            val old = UUID.randomUUID()
            val blocked = UUID.randomUUID()
            val colliding = UUID.randomUUID()
            val next = UUID.randomUUID()
            val repository = mockk<SecondVaultRepository>(relaxed = true)
            every { repository.spots() } returns mapOf(
                active.id to SecondVaultSpot(world.uid, 2, 65, 4),
                old to SecondVaultSpot(world.uid, 4, 65, 4),
                blocked to SecondVaultSpot(world.uid, 6, 65, 4),
                colliding to SecondVaultSpot(world.uid, 8, 65, 4),
                next to SecondVaultSpot(world.uid, 10, 65, 4),
            )
            val guilds = mockk<GuildService>()
            every { guilds.getGuild(any()) } answers { active.copy(id = firstArg()) }
            val lang = mockk<net.badgersmc.nexus.i18n.LangService>()
            every { lang.msg(any(), *anyVararg()) } returns net.kyori.adventure.text.Component.text("Second vault")
            val perks = mockk<net.lumalyte.lg.application.services.GuildPrestigePerks>()
            every { perks.secondVault(any()) } returns true
            val holograms = mockk<VaultHologramService>(relaxed = true)
            val primary = mockk<net.lumalyte.lg.application.services.GuildVaultService> {
                every { isValidVaultLocation(any(), any()) } returns net.lumalyte.lg.application.services.VaultResult.Success(true)
            }
            val service = SecondVaultService(plugin, repository, guilds, mockk(), primary, perks, holograms, lang)
            second = service
            service.start()
            service.start()
            var ready = false
            val jobs = service.startupJobs() + VaultRestoreJob(GuildVaultLocation(world.uid, 8, 65, 4)) {
                fail("primary and secondary guilds may not claim the same block")
            }
            val recovery = VaultStartupRecovery(plugin, jobs) { if (ready) world else null }
            recovery.register()
            server.scheduler.performOneTick()
            assertEquals(6, recovery.pendingCount)
            service.remove(old, dropItems = false, clearBlock = false)
            world.getBlockAt(6, 65, 4).type = Material.STONE
            world.getBlockAt(10, 65, 4).type = Material.CHEST
            val nonempty = world.getBlockAt(10, 65, 4).state as Chest
            nonempty.blockInventory.setItem(0, org.bukkit.inventory.ItemStack(Material.DIAMOND))
            ready = true
            repeat(2) { server.pluginManager.callEvent(WorldLoadEvent(world)) }
            server.scheduler.performOneTick()
            assertEquals(1, recovery.restoredCount)
            assertEquals(5, recovery.heldCount)
            assertEquals(Material.CHEST, world.getBlockAt(2, 65, 4).type)
            assertNotEquals(Material.CHEST, world.getBlockAt(4, 65, 4).type)
            assertEquals(Material.STONE, world.getBlockAt(6, 65, 4).type)
            assertNotEquals(Material.CHEST, world.getBlockAt(8, 65, 4).type)
            assertEquals(Material.DIAMOND, nonempty.blockInventory.getItem(0)?.type)
            verify(exactly = 1) { repository.spots() }
            verify(exactly = 0) { repository.items(any()) }
            verify(exactly = 0) { repository.saveItems(any(), any()) }
            verify(exactly = 1) { holograms.createHologram(any(), any<net.kyori.adventure.text.Component>()) }
        } finally {
            second?.stop()
            MockBukkit.unmock()
        }
    }
}
