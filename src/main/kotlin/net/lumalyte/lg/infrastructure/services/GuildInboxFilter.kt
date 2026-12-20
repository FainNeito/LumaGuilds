package net.lumalyte.lg.infrastructure.services

import java.util.UUID

/** Runs on the Discord callback thread before scheduling any player or SQL lookup. */
internal class GuildInboxFilter {
    private val seen = linkedMapOf<String, Long>()
    private val last = linkedMapOf<String, Long>()
    private val unsafe = Regex("[\\p{Cc}\\p{Cf}\\p{Co}\\p{Zl}\\p{Zp}\\u00A7]")

    @Synchronized
    fun accept(id: String, author: String, bot: Boolean, webhook: Boolean, raw: String, now: Long): String? {
        if (bot || webhook || raw.length !in 1..256 || unsafe.containsMatchIn(raw)) return null
        val text = raw.trim()
        if (text.isEmpty() || text.startsWith('/') || text.startsWith('!')) return null
        seen.entries.removeIf { now - it.value > 30000 }
        last.entries.removeIf { now - it.value >= 1500 }
        if (seen.size >= 1024 || seen.putIfAbsent(id, now) != null || last.putIfAbsent(author, now) != null) return null
        return text
    }
}

internal interface GuildInboxProvider : AutoCloseable {
    fun start()
    fun verify(owner: UUID, destination: GuildWebhookDestination): String?
    fun refresh(connection: java.sql.Connection)
}
