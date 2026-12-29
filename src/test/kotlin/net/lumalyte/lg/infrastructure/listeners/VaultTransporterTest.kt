package net.lumalyte.lg.infrastructure.listeners

import io.mockk.every
import io.mockk.mockk
import io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildVaultService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.infrastructure.services.SecondVaultService
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.block.Block
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** REQ-320: copper golems leave both kinds of vault chest alone and may use every other chest. */
internal class VaultTransporterTest {
    private val config = mockk<ConfigService> { every { loadConfig() } returns MainConfig() }
    private val vault = mockk<GuildVaultService>()
    private val second = mockk<SecondVaultService>()
    private val spot = mockk<Location>()
    private val chest = mockk<Block> {
        every { type } returns Material.CHEST
        every { location } returns spot
    }

    private fun allowed(mainVault: Boolean, secondVault: Boolean): Boolean {
        every { vault.getGuildForVaultChest(spot) } returns if (mainVault) mockk() else null
        every { second.guildAt(spot) } returns if (secondVault) UUID.randomUUID() else null
        val listener = VaultProtectionListener(VaultProtectionListenerDependencies(
            vaultService = lazyOf(vault), secondVault = lazyOf(second), guildService = lazy { mockk() },
            guildRepository = lazy { mockk() }, rankService = lazy { mockk() }, memberService = lazy { mockk() },
            configService = lazyOf(config), hologramService = lazy { mockk() }, lang = lazy { mockk() },
        ))
        return ItemTransportingEntityValidateTargetEvent(mockk(), chest).also(listener::onTransporterTarget).isAllowed
    }

    @Test
    fun `only vault chests are refused`() {
        assertFalse(allowed(mainVault = true, secondVault = false))
        assertFalse(allowed(mainVault = false, secondVault = true))
        assertTrue(allowed(mainVault = false, secondVault = false))
    }
}
