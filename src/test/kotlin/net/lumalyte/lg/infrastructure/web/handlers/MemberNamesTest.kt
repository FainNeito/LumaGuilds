package net.lumalyte.lg.infrastructure.web.handlers

import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals

class MemberNamesTest {
    private val start = Instant.parse("2026-12-28T00:00:00Z")
    private val later = start.plus(MemberNames.MAX_AGE).plusSeconds(1)

    @Test
    fun `reads a limited number of names per call until everyone is known`() {
        var reads = 0
        val names = MemberNames { reads++; "Player" }
        val ids = (1..250).map { UUID.randomUUID() }.toSet()
        assertEquals(listOf(100, 200, 250, 250), (0L..3L).map { names.resolve(ids, start.plusSeconds(it)).size })
        assertEquals(250, reads)
    }

    @Test
    fun `picks up a name change and keeps the old name when a later read fails`() {
        val id = UUID.randomUUID()
        var current: () -> String? = { "Before" }
        val names = MemberNames { current() }
        assertEquals("Before", names.resolve(setOf(id), start)[id])
        current = { "After" }
        assertEquals("Before", names.resolve(setOf(id), start.plusSeconds(30))[id])
        assertEquals("After", names.resolve(setOf(id), later)[id])
        current = { error("unreadable") }
        assertEquals("After", names.resolve(setOf(id), later.plus(MemberNames.MAX_AGE).plusSeconds(1))[id])
    }

    @Test
    fun `new members are read before old names are refreshed and former members are forgotten`() {
        val old = (1..100).map { UUID.randomUUID() }.toSet()
        val fresh = UUID.randomUUID()
        val read = mutableListOf<UUID>()
        val names = MemberNames { read += it; "Player" }
        names.resolve(old, start)
        read.clear()
        assertEquals(101, names.resolve(old + fresh, later).size)
        assertEquals(fresh, read.first())
        assertEquals(setOf(fresh), names.resolve(setOf(fresh), later).keys)
    }
}
