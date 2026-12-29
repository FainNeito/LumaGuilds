package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.persistence.SecondVaultRepository
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * REQ-318: writes second vault items without losing a change when a write fails. The newest contents
 * stay in memory until the database has them, reads prefer that copy, and whatever is still unwritten
 * at shutdown goes to a recovery file that the next start writes to the database.
 */
class SecondVaultStore(
    private val repository: SecondVaultRepository,
    private val closeTimeoutMs: Long = 10_000,
    private val retryPauseMs: Long = 1_000,
    private val recoveryFolder: () -> Path,
) {
    private val logger = LoggerFactory.getLogger(SecondVaultStore::class.java)
    /** Contents the database does not have yet. */
    private val unwritten = ConcurrentHashMap<UUID, Map<Int, String>>()
    private val failed = ConcurrentHashMap.newKeySet<UUID>()
    /** One writer thread keeps saves in order, so an older snapshot never lands after a newer one. */
    private val writer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "LumaGuilds-SecondVault").apply { isDaemon = true }
    }

    /** The newest contents, written or not. */
    fun items(guildId: UUID): Map<Int, String> = unwritten[guildId] ?: repository.items(guildId)

    /** Queues a write. The result is false when it failed; the contents are then kept for [retryFailed]. */
    fun save(guildId: UUID, items: Map<Int, String>): Future<Boolean> {
        unwritten[guildId] = items
        return writer.submit(Callable { write(guildId, items) })
    }

    fun retryFailed() {
        failed.toList().forEach { guildId ->
            failed -= guildId
            unwritten[guildId]?.let { save(guildId, it) }
        }
    }

    /** Waits until [remaining] is all the database holds. When that fails, the old contents stay stored. */
    fun replaceNow(guildId: UUID, remaining: Map<Int, String>): Boolean {
        val before = items(guildId)
        if (save(guildId, remaining).get()) return true
        unwritten[guildId] = before
        return false
    }

    /** Forgets everything about a disbanded guild. */
    fun delete(guildId: UUID) {
        unwritten -= guildId
        writer.submit {
            failed -= guildId
            repository.deleteAll(guildId)
            Files.deleteIfExists(recoveryFile(guildId))
        }.get()
    }

    /** Takes over what the last shutdown could not write. */
    fun recover() {
        val folder = recoveryFolder()
        if (!Files.isDirectory(folder)) return
        val files = runCatching { Files.newDirectoryStream(folder, "*$RECOVERY_SUFFIX").use { it.toList() } }
            .onFailure { logger.error("Could not list second vault recovery files in {}", folder, it) }
            .getOrDefault(emptyList())
        files.forEach { file ->
            runCatching {
                val guildId = UUID.fromString(file.fileName.toString().removeSuffix(RECOVERY_SUFFIX))
                val stored = Properties().also { Files.newInputStream(file).use(it::load) }
                save(guildId, stored.stringPropertyNames().associate { it.toInt() to stored.getProperty(it) })
                logger.warn("Recovering second vault items of guild {} that the last shutdown could not save", guildId)
            }.onFailure { logger.error("Could not read second vault recovery file {}", file, it) }
        }
    }

    /** Finishes the queued writes, retries failed ones, and puts the rest into recovery files. */
    fun close() {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(closeTimeoutMs)
        var finished = awaitQueue(deadline)
        repeat(CLOSE_RETRIES) {
            if (!finished || unwritten.isEmpty()) return@repeat
            Thread.sleep(retryPauseMs)
            retryFailed()
            finished = awaitQueue(deadline)
        }
        writer.shutdown()
        unwritten.forEach(::writeRecoveryFile)
    }

    private fun awaitQueue(deadline: Long): Boolean = try {
        writer.submit {}.get((deadline - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS)
        true
    } catch (_: TimeoutException) {
        false
    }

    private fun write(guildId: UUID, items: Map<Int, String>): Boolean = runCatching {
        repository.saveItems(guildId, items)
        // Only the newest contents settle the vault; an older snapshot leaves the newer one waiting.
        if (unwritten.remove(guildId, items)) Files.deleteIfExists(recoveryFile(guildId))
    }.onFailure {
        logger.error("Could not save second vault items for guild {}; will retry", guildId, it)
        failed += guildId
    }.isSuccess

    private fun writeRecoveryFile(guildId: UUID, items: Map<Int, String>) {
        runCatching {
            val file = recoveryFile(guildId)
            Files.createDirectories(file.parent)
            val part = file.resolveSibling("$guildId.part")
            val stored = Properties().also { items.forEach { (slot, data) -> it.setProperty(slot.toString(), data) } }
            Files.newOutputStream(part).use { stored.store(it, "Unsaved second vault items. Read at the next start.") }
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING)
            logger.error("Second vault items of guild {} could not be saved and were written to {}", guildId, file)
        }.onFailure { logger.error("Lost the latest second vault changes of guild {}", guildId, it) }
    }

    private fun recoveryFile(guildId: UUID): Path = recoveryFolder().resolve("$guildId$RECOVERY_SUFFIX")

    private companion object {
        const val RECOVERY_SUFFIX = ".properties"
        const val CLOSE_RETRIES = 3
    }
}
