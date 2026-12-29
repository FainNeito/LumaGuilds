package net.lumalyte.lg.domain.rewards

/**
 * REQ-251/252: timing of the prestige rank-up animation, which plays one resource-pack frame per tick.
 * Frames come from the Enthusia pack (docs/prestige-rankup.md in the pack repo): tier N, frame F is
 * character `U+E000 + N*0x100 + F` in the font [FONT].
 */
object PrestigeRankUp {
    const val FONT = "lumaguilds:prestige_rankup_v1"
    const val CONTRACT_ID = "guild_prestige_rankup_v1"
    const val CONTRACT_FONT = "lumaguilds:prestige_rankup_contract"
    const val FRAMES = 64

    fun char(tier: Int, frame: Int): Char {
        require(tier in 1..6) { "Prestige tier must be 1 to 6" }
        require(frame in 0 until FRAMES) { "Frame must be 0 to ${FRAMES - 1}" }
        return (0xE000 + tier * 0x100 + frame).toChar()
    }

    /** First frame that shows the guild name under the title, once "PRESTIGE N" has wiped in. */
    fun subtitleFrame(tier: Int): Int = if (tier == 1) 26 else 36

    /** The members' sound, timed to the animation. */
    fun memberCues(tier: Int): List<FanfareCue> = PrestigeFanfareScore.rankUp(tier)
}
