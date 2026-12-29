package net.lumalyte.lg.domain.values

import net.lumalyte.lg.domain.rewards.PrestigeRankUp
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** REQ-254: the preview catalog covers every guild sound and mirrors the live definitions. */
class GuildSoundCatalogTest {
    @Test
    fun `ids are unique, typeable and every entry has valid sounds`() {
        assertEquals(GuildSoundCatalog.ids.size, GuildSoundCatalog.ids.toSet().size)
        GuildSoundCatalog.entries.forEach { entry ->
            assertTrue(entry.id.matches(Regex("[a-z0-9-]+")), entry.id)
            assertTrue(entry.cues.isNotEmpty(), entry.id)
            entry.cues.forEach { cue ->
                assertTrue(cue.sound.matches(Regex("[a-z_]+(\\.[a-z0-9_]+)+")), "${entry.id}: ${cue.sound}")
                assertTrue(cue.volume in 0.01f..1f && cue.pitch in 0.5f..2f, "${entry.id}: ${cue.sound}")
            }
        }
    }

    @Test
    fun `war moments and every prestige tier are covered from the live definitions`() {
        GuildMoment.entries.forEach { moment ->
            assertTrue(GuildSoundCatalog.entries.any { it.cues == moment.cues }, moment.name)
        }
        for (tier in 1..6) {
            val rankUp = assertNotNull(GuildSoundCatalog.find("rankup-$tier"))
            assertEquals(PrestigeRankUp.memberCues(tier).map { it.sound to it.tick.toLong() }, rankUp.cues.map { it.sound to it.delayTicks })
            assertNotNull(GuildSoundCatalog.find("prestige-$tier"))
            assertNotNull(GuildSoundCatalog.find("PRESTIGE-$tier-SERVER"))
        }
    }

    @Test
    fun `everyday previews play exactly what players hear`() {
        mapOf(
            "level-up" to GuildUiSounds.LEVEL_UP, "quest-challenge" to GuildUiSounds.QUEST_CHALLENGE,
            "member-login" to GuildUiSounds.MEMBER_LOGIN, "announcement" to GuildUiSounds.ANNOUNCEMENT,
            "vault-open" to GuildUiSounds.VAULT_OPEN, "bank-coins" to GuildUiSounds.BANK_COINS,
            "guild-left" to GuildUiSounds.GUILD_LEFT, "guild-disband" to GuildUiSounds.GUILD_DISBANDED,
            "ally-removed" to GuildUiSounds.ALLIANCE_ENDED, "menu-click" to GuildUiSounds.MENU_CLICK,
            "menu-confirm" to GuildUiSounds.MENU_CONFIRM, "menu-success" to GuildUiSounds.MENU_SUCCESS,
            "menu-denied" to GuildUiSounds.MENU_DENIED,
        ).forEach { (id, cues) -> assertEquals(cues, assertNotNull(GuildSoundCatalog.find(id)).cues, id) }
    }

    @Test
    fun `sounds Fain turned down stay out`() {
        fun sounds(cues: List<SoundCue>) = cues.map { it.sound }
        val guitar = "block.note_block.guitar"
        assertTrue(GuildSoundCatalog.entries.none { guitar in sounds(it.cues) })
        assertTrue(sounds(GuildUiSounds.GUILD_LEFT).none { it.startsWith("block.note_block") })
        assertTrue(sounds(GuildUiSounds.ANNOUNCEMENT).none { "trumpet" in it })
    }

    @Test
    fun `the challenge chime sits on its tick`() {
        val chime = GuildUiSounds.QUEST_CHALLENGE.single { it.sound == GuildUiSounds.CHALLENGE_CHIME }
        assertEquals(GuildUiSounds.CHALLENGE_CHIME_TICK, chime.delayTicks)
        assertEquals(1f, chime.pitch, "the client's own chime plays at pitch 1")
    }

    @Test
    fun `length leaves room for delayed cues`() {
        val victory = assertNotNull(GuildSoundCatalog.find("war-victory"))
        assertEquals(18 + 30, victory.lengthTicks)
        assertEquals(1 + 30, assertNotNull(GuildSoundCatalog.find("menu-click")).lengthTicks)
    }
}
