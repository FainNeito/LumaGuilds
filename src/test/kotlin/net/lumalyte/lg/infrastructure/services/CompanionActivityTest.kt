package net.lumalyte.lg.infrastructure.services

import kotlin.test.*

class CompanionActivityTest {
    @Test fun denyPublicChannelsAndElevatedBots() {
        assertFalse(CompanionActivity.allowed(true, true, true, false))
        assertFalse(CompanionActivity.allowed(true, false, true, true))
        assertFalse(CompanionActivity.allowed(false, false, true, false))
        assertTrue(CompanionActivity.allowed(true, false, true, false))
    }

    @Test fun onlyPublicStartsAndGuildWinnersAreAnnounced() {
        val guild = java.util.UUID.randomUUID()
        fun notice(phase: String, mode: String? = "GUILD", privateTest: Boolean = false) =
            CompanionActivity.kothTarget(privateTest, phase, mode, guild, "@Winter")
        assertNull(notice("STARTED", privateTest = true))
        assertNull(notice("COMPLETED", privateTest = true))
        assertNull(notice("COMPLETED", "SOLO"))
        assertNull(notice("CANCELLED"))
        assertNull(CompanionActivity.kothTarget(false, "COMPLETED", "GUILD", null, "Winter"))
        assertEquals(guild, assertNotNull(notice("COMPLETED")).first)
        assertEquals(null to "KOTH started at Winter.", notice("STARTED"))
    }

    @Test fun brandAndColourAreStrict() {
        assertEquals(0xAA88FF, CompanionActivity.color("#AA88ff"))
        assertNull(CompanionActivity.color("FFFFFF00"))
        assertNull(CompanionActivity.color("#-12345"))
        assertEquals("everyone", CompanionPolicy.label("@everyone"))
    }
}
