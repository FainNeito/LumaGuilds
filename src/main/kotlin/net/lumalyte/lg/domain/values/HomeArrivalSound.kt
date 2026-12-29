package net.lumalyte.lg.domain.values

/**
 * REQ-281, REQ-321: a quiet teleport shimmer with a harp and chime landing. Played to a player when a
 * guild-home or allied-home teleport lands.
 */
object HomeArrivalSound {
    val cues: List<SoundCue> = listOf(
        SoundCue("entity.enderman.teleport", 0.16f, 1.4f, 0),
        SoundCue("block.amethyst_block.place", 0.27f, 1.2f, 3),
        SoundCue("block.note_block.harp", 0.33f, 0.7937f, 4),
        SoundCue("block.note_block.harp", 0.33f, 1.1892f, 4),
        SoundCue("block.note_block.harp", 0.3f, 1.5874f, 5),
        SoundCue("block.note_block.chime", 0.22f, 0.7937f, 6),
    )
}
