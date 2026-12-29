package net.lumalyte.lg.domain.values

import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.assertNotNull
import org.junit.jupiter.api.Test

class HomeArrivalSoundTest {
    @Test
    fun `home arrival is a teleport shimmer with a quiet harp and chime landing`() {
        assertEquals(listOf(
            SoundCue("entity.enderman.teleport", 0.16f, 1.4f, 0),
            SoundCue("block.amethyst_block.place", 0.27f, 1.2f, 3),
            SoundCue("block.note_block.harp", 0.33f, 0.7937f, 4),
            SoundCue("block.note_block.harp", 0.33f, 1.1892f, 4),
            SoundCue("block.note_block.harp", 0.3f, 1.5874f, 5),
            SoundCue("block.note_block.chime", 0.22f, 0.7937f, 6),
        ), HomeArrivalSound.cues)
    }

    @Test
    fun `staff can audition it`() {
        assertEquals(HomeArrivalSound.cues, assertNotNull(GuildSoundCatalog.find("home-teleport")).cues)
    }
}
