package net.lumalyte.lg.interaction.menus.guild

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.infrastructure.placeholders.PrestigePlaceholder
import net.lumalyte.lg.infrastructure.services.NexoEmojiService
import net.lumalyte.lg.utils.ColorCodeUtils
import org.koin.core.context.GlobalContext

/** Resolve only the badges on the current page. The numeric tier remains readable without a pack. */
internal class LeaderboardBadges(
    private val badges: List<String>,
    private val font: (Char) -> String?,
) {
    private fun icon(tier: Int, java: Boolean): Component? {
        val raw = PrestigePlaceholder.badge(tier, badges).takeIf { it.isNotBlank() } ?: return null
        val text = ColorCodeUtils.toMiniMessage(raw)
        val styled = if (java) PrestigePlaceholder.withFonts(text, font) else text
        return MiniMessage.miniMessage().deserialize("<!italic><white>$styled</white>")
    }

    fun javaName(name: Component, tier: Int): Component =
        icon(tier, true)?.let { name.append(Component.space()).append(it) } ?: name

    fun bedrockName(name: String, tier: Int): String =
        icon(tier, false)?.let { name + " " + PlainTextComponentSerializer.plainText().serialize(it) } ?: name

    companion object {
        fun forPage(snapshot: GuildLeaderboardSnapshot): LeaderboardBadges {
            val services = GlobalContext.getOrNull()
            val badges = if (snapshot.rows.none { it.prestige > 0 }) emptyList() else runCatching {
                services?.getOrNull<ConfigService>()?.loadConfig()?.progression?.prestige?.badges
            }.getOrNull().orEmpty()
            val nexo by lazy { services?.getOrNull<NexoEmojiService>() }
            return LeaderboardBadges(badges) { c -> runCatching { nexo?.glyphFont(c) }.getOrNull() }
        }
    }
}
