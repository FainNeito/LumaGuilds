package net.lumalyte.lg.infrastructure.web.handlers

import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Current player names for the guild directory. An offline player's name is read from their player file, so
 * names are kept in memory and only a few are read per call: unknown players first, then the oldest names.
 * Not thread safe; the directory calls it while holding its own lock.
 */
internal class MemberNames(private val lookup: (UUID) -> String?) {
    private class Known(val name: String?, val readAt: Instant)

    private val known = HashMap<UUID, Known>()

    fun resolve(ids: Set<UUID>, now: Instant): Map<UUID, String> {
        known.keys.retainAll(ids)
        val stale = now.minus(MAX_AGE)
        ids.filter { id -> known[id]?.readAt?.isAfter(stale) != true }
            .sortedBy { known[it]?.readAt ?: Instant.MIN }
            .take(READS_PER_CALL)
            .forEach { id -> known[id] = Known(read(id) ?: known[id]?.name, now) }
        return known.mapNotNull { (id, entry) -> entry.name?.let { id to it } }.toMap()
    }

    private fun read(id: UUID): String? =
        try {
            lookup(id)?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            net.lumalyte.lg.application.logging.SwallowedErrors.log("MemberNames:read", e)
            null
        }

    companion object {
        const val READS_PER_CALL = 100
        val MAX_AGE: Duration = Duration.ofMinutes(10)
    }
}
