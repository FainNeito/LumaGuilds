package net.lumalyte.lg.infrastructure.listeners

import org.bukkit.ExplosionResult
import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VaultExplosionTest {
    @Test fun windTriggersDoNotDestroyVaults() {
        assertFalse(destroysVault(ExplosionResult.TRIGGER_BLOCK))
    }

    @Test fun preservedBlocksKeepVaults() {
        assertFalse(destroysVault(ExplosionResult.KEEP))
    }

    @Test fun destructiveExplosionsRetainExistingPolicy() {
        assertTrue(destroysVault(ExplosionResult.DESTROY))
        assertTrue(destroysVault(ExplosionResult.DESTROY_WITH_DECAY))
    }
}
