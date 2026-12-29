package net.lumalyte.lg.infrastructure.services

import net.kyori.adventure.key.Key
import net.kyori.adventure.sound.Sound
import net.lumalyte.lg.common.PluginKeys
import net.lumalyte.lg.domain.values.SoundCue
import org.bukkit.entity.Player
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("GuildSoundPlayer")

/**
 * REQ-321: plays a layered guild sound to this player only. [volume] and [pitch] multiply every cue.
 * A sound never breaks the action it belongs to, so failures are contained.
 */
fun Player.playGuildSound(cues: List<SoundCue>, volume: Float = 1f, pitch: Float = 1f) {
    cues.groupBy { it.delayTicks }.forEach { (tick, batch) ->
        val sounds = batch.map { cue ->
            Sound.sound(Key.key(cue.sound), Sound.Source.MASTER, cue.volume * volume, (cue.pitch * pitch).coerceIn(0.5f, 2f))
        }
        runCatching {
            if (tick <= 0) sounds.forEach { playSound(it) }
            else PluginKeys.getPlugin().let { plugin ->
                plugin.server.scheduler.runTaskLater(plugin, Runnable { if (isOnline) sounds.forEach { playSound(it) } }, tick)
            }
        }.onFailure { logger.debug("Could not play a guild sound", it) }
    }
}
