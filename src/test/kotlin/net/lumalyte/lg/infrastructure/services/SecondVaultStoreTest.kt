package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.persistence.SecondVaultRepository
import net.lumalyte.lg.application.persistence.SecondVaultSpot
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** REQ-318: failed second vault saves lose nothing. */
class SecondVaultStoreTest {
    @TempDir
    lateinit var folder: Path

    private val guild = UUID.randomUUID()
    private val old = mapOf(0 to "old")
    private val new = mapOf(0 to "old", 5 to "new")

    private class FakeRepository : SecondVaultRepository {
        val stored = ConcurrentHashMap<UUID, Map<Int, String>>()
        @Volatile var broken = false
        @Volatile var gate: CountDownLatch? = null

        override fun items(guildId: UUID): Map<Int, String> = stored[guildId].orEmpty()
        override fun saveItems(guildId: UUID, items: Map<Int, String>) {
            gate?.await()
            check(!broken) { "synthetic failure" }
            stored[guildId] = items
        }
        override fun deleteAll(guildId: UUID) { stored -= guildId }
        override fun spots(): Map<UUID, SecondVaultSpot> = emptyMap()
        override fun place(guildId: UUID, spot: SecondVaultSpot, at: Instant) = true
        override fun removeSpot(guildId: UUID) = Unit
    }

    private val repository = FakeRepository().also { it.stored[guild] = old }

    private fun store() = SecondVaultStore(repository, closeTimeoutMs = 300, retryPauseMs = 20) { folder.resolve("recovery") }

    @Test
    fun `a failed save is read back and retried`() {
        val store = store()
        repository.broken = true
        assertFalse(store.save(guild, new).get())
        assertEquals(old, repository.items(guild))
        assertEquals(new, store.items(guild))

        repository.broken = false
        store.retryFailed()
        store.close()
        assertEquals(new, repository.items(guild))
        assertFalse(Files.exists(folder.resolve("recovery")))
    }

    @Test
    fun `reading during a slow save gives the newest contents`() {
        val store = store()
        val gate = CountDownLatch(1)
        repository.gate = gate
        val saving = store.save(guild, new)
        assertEquals(new, store.items(guild))
        gate.countDown()
        assertTrue(saving.get())
        assertEquals(new, store.items(guild))
    }

    @Test
    fun `an older failed save does not replace a newer one`() {
        val store = store()
        repository.broken = true
        store.save(guild, mapOf(1 to "older")).get()
        repository.broken = false
        store.save(guild, new).get()
        store.retryFailed()
        store.close()
        assertEquals(new, repository.items(guild))
    }

    @Test
    fun `contents unsaved at shutdown are restored by the next start`() {
        repository.broken = true
        store().apply { save(guild, new) }.close()
        assertEquals(old, repository.items(guild))

        // The database is still down at the next start: the file has to survive that too.
        store().apply { recover(); assertEquals(new, items(guild)) }.close()

        repository.broken = false
        store().apply { recover(); assertEquals(new, items(guild)) }.close()
        assertEquals(new, repository.items(guild))
        assertEquals(0, Files.list(folder.resolve("recovery")).use { it.count() })
    }

    @Test
    fun `a stuck database does not hold up shutdown and loses nothing`() {
        val store = store()
        val gate = CountDownLatch(1)
        repository.gate = gate
        store.save(guild, new)
        store.close()
        assertTrue(Files.exists(folder.resolve("recovery/$guild.properties")))
        gate.countDown()
    }

    @Test
    fun `items stay stored when they can't be cleared`() {
        val store = store()
        repository.broken = true
        assertFalse(store.replaceNow(guild, emptyMap()))
        assertEquals(old, store.items(guild))

        repository.broken = false
        store.retryFailed()
        assertTrue(store.replaceNow(guild, emptyMap()))
        assertEquals(emptyMap(), store.items(guild))
    }

    @Test
    fun `a deleted guild leaves nothing to retry`() {
        val store = store()
        repository.broken = true
        store.save(guild, new).get()
        repository.broken = false
        store.delete(guild)
        store.retryFailed()
        store.close()
        assertEquals(emptyMap(), repository.items(guild))
        assertFalse(Files.exists(folder.resolve("recovery/$guild.properties")))
    }
}
