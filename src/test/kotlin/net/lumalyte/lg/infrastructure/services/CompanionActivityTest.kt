package net.lumalyte.lg.infrastructure.services

import kotlin.test.*

class CompanionActivityTest {
    @Test fun denyPublicChannelsAndElevatedBots() {
        assertFalse(CompanionActivity.allowed(true, true, true, false))
        assertFalse(CompanionActivity.allowed(true, false, true, true))
        assertFalse(CompanionActivity.allowed(false, false, true, false))
        assertTrue(CompanionActivity.allowed(true, false, true, false))
    }

    @Test fun brandAndColourAreStrict() {
        assertEquals(0xAA88FF, CompanionActivity.color("#AA88ff"))
        assertNull(CompanionActivity.color("FFFFFF00"))
        assertNull(CompanionActivity.color("#-12345"))
        assertEquals("everyone", CompanionPolicy.label("@everyone"))
    }
}
