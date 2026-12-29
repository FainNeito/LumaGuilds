package net.lumalyte.lg.infrastructure.services

import io.mockk.every
import io.mockk.mockk
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.services.VaultResult
import net.lumalyte.lg.domain.entities.Guild
import net.lumalyte.lg.domain.entities.GuildVaultLocation
import net.lumalyte.lg.domain.entities.VaultStatus
import org.bukkit.Material
import org.bukkit.block.Block
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.world.WorldMock
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** REQ-319: a removed vault gives its old spot back. */
class GuildVaultOldSpotTest {
    private lateinit var world: WorldMock
    private lateinit var block: Block
    private lateinit var stored: Guild
    private lateinit var service: GuildVaultServiceBukkit

    @BeforeEach
    fun setUp() {
        world = MockBukkit.mock().addSimpleWorld("vault")
        block = world.getBlockAt(0, 64, 0)
        block.type = Material.CHEST
        stored = Guild(UUID.randomUUID(), "Vault", createdAt = Instant.now(),
            vaultChestLocation = GuildVaultLocation(world.uid, 0, 64, 0), vaultStatus = VaultStatus.AVAILABLE)
        val guilds = mockk<GuildRepository> {
            every { getAll() } answers { setOf(stored) }
            every { getById(stored.id) } answers { stored }
            every { update(any()) } answers { stored = firstArg(); true }
        }
        service = GuildVaultServiceBukkit(MockBukkit.createMockPlugin(), guilds, mockk(relaxed = true), mockk(), mockk(),
            mockk(relaxed = true), mockk(relaxed = true), mockk(), null, mockk())
    }

    @AfterEach
    fun tearDown() = MockBukkit.unmock()

    private fun removeVaultAndPlaceNormalChest() {
        assertIs<VaultResult.Success<Guild>>(service.removeVaultChest(stored, dropItems = false))
        assertEquals(Material.AIR, block.type)
        block.type = Material.CHEST
    }

    @Test
    fun `a chest at the spot of a removed vault is an ordinary chest`() {
        assertEquals(stored.id, service.getGuildForVaultChest(block.location)?.id)
        removeVaultAndPlaceNormalChest()
        assertNull(service.getGuildForVaultChest(block.location))
        assertNull(service.getGuildForVaultChest(block.location), "a repeated lookup must not remember the old vault")
    }

    @Test
    fun `a vault moved elsewhere leaves its old spot`() {
        assertEquals(stored.id, service.getGuildForVaultChest(block.location)?.id)
        stored = stored.copy(vaultChestLocation = GuildVaultLocation(world.uid, 9, 64, 9))
        assertNull(service.getGuildForVaultChest(block.location))
        assertEquals(stored.id, service.getGuildForVaultChest(world.getBlockAt(9, 64, 9).location)?.id)
    }

    @Test
    fun `removing again or disbanding keeps the ordinary chest`() {
        removeVaultAndPlaceNormalChest()
        service.removeVaultChest(stored, dropItems = false)
        assertEquals(Material.CHEST, block.type)
        service.prepareDisband(stored)()
        assertEquals(Material.CHEST, block.type)
    }
}
