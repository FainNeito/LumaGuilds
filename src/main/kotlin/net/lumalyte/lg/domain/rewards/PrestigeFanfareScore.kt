package net.lumalyte.lg.domain.rewards

/** Who a fanfare is for: the prestiging guild's members, or everyone else online. */
enum class FanfareAudience { MEMBERS, SERVER }

/** One vanilla sound at [tick] (20 per second) after the fanfare starts. */
data class FanfareCue(val tick: Int, val sound: String, val volume: Float, val pitch: Float)

/**
 * REQ-322: the prestige sounds Fain picked on 2026-12-29, built only from vanilla sounds. Prestige I is the
 * bell climb into the challenge chime, Prestige VI the end portal opening, and II to V add layers in between.
 * Notes are in F major, the key of the challenge chime at pitch 1.
 *
 * [rankUp] is timed to the rank-up animation (REQ-251): the badge shatters on [SHATTER_TICK] and the hit
 * lands on [HIT_TICK] with the new badge.
 */
object PrestigeFanfareScore {
    const val HIT_TICK = 16

    /** Tick the previous badge shatters (tiers II to VI; Prestige I starts from a spark). */
    const val SHATTER_TICK = 11

    const val SHATTER = "block.amethyst_cluster.break"
    private const val SERVER_VOLUME = 0.3f

    private val RANK_UPS: List<List<FanfareCue>> = listOf(
        // I: the bell climb onto the challenge chime with a firework
        listOf(
            FanfareCue(7, "block.note_block.bell", 0.7f, 0.9439f),
            FanfareCue(7, "block.note_block.pling", 0.5f, 0.9439f),
            FanfareCue(10, "block.note_block.bell", 0.7f, 1.1892f),
            FanfareCue(10, "block.note_block.pling", 0.5f, 1.1892f),
            FanfareCue(13, "block.note_block.bell", 0.75f, 1.4142f),
            FanfareCue(13, "block.note_block.pling", 0.5f, 1.4142f),
            FanfareCue(16, "ui.toast.challenge_complete", 1.0f, 1.0f),
            FanfareCue(16, "entity.firework_rocket.blast", 0.7f, 1.0f),
            FanfareCue(16, "block.note_block.bell", 0.7f, 1.8877f),
            FanfareCue(16, "block.note_block.trumpet", 0.4f, 0.9439f),
            FanfareCue(16, "block.note_block.trumpet", 0.4f, 1.1892f),
            FanfareCue(16, "block.note_block.trumpet", 0.4f, 1.4142f),
        ),
        // II: adds the shattering badge and a bigger chord
        listOf(
            FanfareCue(7, "block.note_block.bell", 0.7f, 0.9439f),
            FanfareCue(7, "block.note_block.pling", 0.5f, 0.9439f),
            FanfareCue(10, "block.note_block.bell", 0.7f, 1.1892f),
            FanfareCue(10, "block.note_block.pling", 0.5f, 1.1892f),
            FanfareCue(11, "block.amethyst_cluster.break", 0.8f, 1.15f),
            FanfareCue(13, "block.note_block.bell", 0.75f, 1.4142f),
            FanfareCue(13, "block.note_block.pling", 0.5f, 1.4142f),
            FanfareCue(16, "ui.toast.challenge_complete", 1.0f, 1.0f),
            FanfareCue(16, "block.note_block.bell", 0.7f, 1.8877f),
            FanfareCue(16, "block.note_block.trumpet", 0.42f, 0.9439f),
            FanfareCue(16, "block.note_block.trumpet", 0.42f, 1.1892f),
            FanfareCue(16, "block.note_block.trumpet", 0.42f, 1.4142f),
            FanfareCue(16, "entity.firework_rocket.blast", 0.8f, 0.95f),
            FanfareCue(22, "block.amethyst_block.chime", 0.8f, 1.0f),
        ),
        // III: a large firework, then bells echo the climb
        listOf(
            FanfareCue(7, "block.note_block.bell", 0.67f, 0.9439f),
            FanfareCue(7, "block.note_block.pling", 0.48f, 0.9439f),
            FanfareCue(10, "block.note_block.bell", 0.67f, 1.1892f),
            FanfareCue(10, "block.note_block.pling", 0.48f, 1.1892f),
            FanfareCue(11, "block.amethyst_cluster.break", 0.86f, 1.1f),
            FanfareCue(13, "block.note_block.bell", 0.72f, 1.4142f),
            FanfareCue(13, "block.note_block.pling", 0.48f, 1.4142f),
            FanfareCue(16, "ui.toast.challenge_complete", 0.96f, 1.0f),
            FanfareCue(16, "block.note_block.bell", 0.67f, 1.8877f),
            FanfareCue(16, "block.note_block.trumpet", 0.43f, 0.9439f),
            FanfareCue(16, "block.note_block.trumpet", 0.43f, 1.1892f),
            FanfareCue(16, "block.note_block.trumpet", 0.43f, 1.4142f),
            FanfareCue(16, "entity.firework_rocket.large_blast", 0.67f, 1.0f),
            FanfareCue(20, "block.note_block.bell", 0.48f, 1.4142f),
            FanfareCue(22, "block.note_block.bell", 0.53f, 1.8877f),
            FanfareCue(22, "block.amethyst_block.chime", 0.86f, 1.0f),
        ),
        // IV: a trident rush into the hit, trailing sparkles
        listOf(
            FanfareCue(7, "block.note_block.bell", 0.59f, 0.9439f),
            FanfareCue(7, "block.note_block.pling", 0.42f, 0.9439f),
            FanfareCue(9, "item.trident.riptide_1", 0.44f, 1.1f),
            FanfareCue(10, "block.note_block.bell", 0.59f, 1.1892f),
            FanfareCue(10, "block.note_block.pling", 0.42f, 1.1892f),
            FanfareCue(11, "block.amethyst_cluster.break", 0.88f, 1.0f),
            FanfareCue(13, "block.note_block.bell", 0.63f, 1.4142f),
            FanfareCue(13, "block.note_block.pling", 0.42f, 1.4142f),
            FanfareCue(16, "ui.toast.challenge_complete", 0.88f, 1.0f),
            FanfareCue(16, "block.note_block.bell", 0.62f, 1.8877f),
            FanfareCue(16, "block.note_block.trumpet", 0.42f, 0.9439f),
            FanfareCue(16, "block.note_block.trumpet", 0.42f, 1.1892f),
            FanfareCue(16, "block.note_block.trumpet", 0.42f, 1.4142f),
            FanfareCue(16, "entity.firework_rocket.large_blast", 0.75f, 0.9f),
            FanfareCue(16, "block.note_block.trumpet", 0.35f, 1.8877f),
            FanfareCue(20, "block.note_block.bell", 0.48f, 1.4142f),
            FanfareCue(22, "block.note_block.bell", 0.53f, 1.8877f),
            FanfareCue(22, "block.amethyst_block.chime", 0.88f, 1.0f),
            FanfareCue(26, "entity.firework_rocket.twinkle", 0.44f, 1.1f),
        ),
        // V: a charging anchor builds into a heavier hit
        listOf(
            FanfareCue(4, "block.respawn_anchor.charge", 0.36f, 1.3f),
            FanfareCue(7, "block.note_block.bell", 0.45f, 0.9439f),
            FanfareCue(7, "block.note_block.pling", 0.32f, 0.9439f),
            FanfareCue(9, "item.trident.riptide_3", 0.43f, 1.2f),
            FanfareCue(10, "block.note_block.bell", 0.45f, 1.1892f),
            FanfareCue(10, "block.note_block.pling", 0.32f, 1.1892f),
            FanfareCue(11, "block.amethyst_cluster.break", 0.72f, 0.95f),
            FanfareCue(13, "block.note_block.bell", 0.49f, 1.4142f),
            FanfareCue(13, "block.note_block.pling", 0.32f, 1.4142f),
            FanfareCue(16, "ui.toast.challenge_complete", 0.72f, 1.0f),
            FanfareCue(16, "block.note_block.bell", 0.5f, 1.8877f),
            FanfareCue(16, "block.note_block.trumpet", 0.36f, 0.9439f),
            FanfareCue(16, "block.note_block.trumpet", 0.36f, 1.1892f),
            FanfareCue(16, "block.note_block.trumpet", 0.36f, 1.4142f),
            FanfareCue(16, "entity.firework_rocket.large_blast", 0.72f, 0.8f),
            FanfareCue(16, "item.mace.smash_air", 0.5f, 0.9f),
            FanfareCue(16, "block.note_block.trumpet", 0.32f, 1.8877f),
            FanfareCue(20, "block.note_block.bell", 0.43f, 1.4142f),
            FanfareCue(22, "block.note_block.bell", 0.47f, 1.8877f),
            FanfareCue(22, "block.amethyst_block.chime", 0.72f, 1.0f),
            FanfareCue(26, "entity.firework_rocket.twinkle", 0.43f, 1.0f),
            FanfareCue(30, "entity.firework_rocket.blast", 0.25f, 1.1f),
        ),
        // VI: a trident rush into the end portal opening
        listOf(
            FanfareCue(4, "block.respawn_anchor.charge", 0.31f, 1.2f),
            FanfareCue(9, "item.trident.riptide_3", 0.36f, 1.0f),
            FanfareCue(11, "block.amethyst_cluster.break", 0.52f, 0.9f),
            FanfareCue(14, "block.end_portal.spawn", 0.47f, 1.06f),
            FanfareCue(16, "entity.firework_rocket.large_blast", 0.42f, 0.8f),
            FanfareCue(16, "ui.toast.challenge_complete", 0.42f, 1.0f),
            FanfareCue(16, "block.note_block.trumpet", 0.26f, 0.9439f),
            FanfareCue(16, "block.note_block.trumpet", 0.26f, 1.4142f),
            FanfareCue(16, "block.note_block.trumpet", 0.26f, 1.8877f),
            FanfareCue(20, "block.note_block.bell", 0.31f, 1.4142f),
            FanfareCue(22, "block.note_block.bell", 0.31f, 1.8877f),
            FanfareCue(22, "block.amethyst_block.chime", 0.52f, 1.0f),
            FanfareCue(26, "entity.firework_rocket.twinkle", 0.26f, 1.0f),
        ),
    )

    /** What a member hears with the rank-up animation. */
    fun rankUp(tier: Int): List<FanfareCue> {
        require(tier in 1..6) { "Prestige tier must be 1 to 6" }
        return RANK_UPS[tier - 1]
    }

    /** The same sound without the animation: no badge shatters, and it starts right away. */
    fun cues(tier: Int, audience: FanfareAudience): List<FanfareCue> {
        val heard = rankUp(tier).filter { it.sound != SHATTER }
        val start = heard.minOf { it.tick }
        val scale = if (audience == FanfareAudience.SERVER) SERVER_VOLUME else 1f
        return heard.map { it.copy(tick = it.tick - start, volume = it.volume * scale) }
    }
}
