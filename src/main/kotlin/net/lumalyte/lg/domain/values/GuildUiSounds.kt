package net.lumalyte.lg.domain.values

/**
 * REQ-321: the everyday guild sounds Fain picked on 2026-12-29, layered from vanilla sounds only.
 * Live events and the staff preview both read these lists, so they can't drift apart.
 */
object GuildUiSounds {
    /** Tick of the challenge chime in [QUEST_CHALLENGE]. Java clients play that chime themselves with the toast. */
    const val CHALLENGE_CHIME_TICK = 4L
    const val CHALLENGE_CHIME = "ui.toast.challenge_complete"

    /** The guild gains a level. */
    val LEVEL_UP = listOf(
        SoundCue("entity.experience_orb.pickup", 0.45f, 0.75f, 0),
        SoundCue("entity.experience_orb.pickup", 0.49f, 0.94f, 1),
        SoundCue("entity.experience_orb.pickup", 0.53f, 1.12f, 2),
        SoundCue("entity.player.levelup", 0.82f, 1.0f, 3),
        SoundCue("block.note_block.snare", 0.41f, 1.1f, 3),
        SoundCue("block.note_block.basedrum", 0.66f, 1.0f, 3),
    )

    /** A big quest is completed. The challenge chime lands on [CHALLENGE_CHIME_TICK]. */
    val QUEST_CHALLENGE = listOf(
        SoundCue("block.note_block.trumpet", 0.51f, 0.7071f, 0),
        SoundCue("block.note_block.basedrum", 0.42f, 0.8f, 0),
        SoundCue("block.note_block.snare", 0.23f, 0.9f, 0),
        SoundCue("block.note_block.trumpet", 0.51f, 0.9439f, 2),
        SoundCue("block.note_block.basedrum", 0.51f, 0.8f, 2),
        SoundCue("block.note_block.snare", 0.28f, 0.9f, 2),
        SoundCue("ui.toast.challenge_complete", 0.85f, 1.0f, 4),
        SoundCue("item.mace.smash_air", 0.59f, 1.1f, 4),
        SoundCue("block.note_block.trumpet", 0.42f, 0.9439f, 4),
        SoundCue("block.note_block.trumpet", 0.42f, 1.1892f, 4),
        SoundCue("block.note_block.trumpet", 0.42f, 1.4142f, 4),
        SoundCue("block.note_block.bell", 0.51f, 1.8877f, 4),
        SoundCue("entity.experience_orb.pickup", 0.25f, 1.25f, 7),
    )

    /** A guildmate comes online. */
    val MEMBER_LOGIN = listOf(
        SoundCue("block.note_block.bell", 0.38f, 0.7937f, 0),
        SoundCue("block.copper_bulb.turn_on", 0.64f, 1.4f, 0),
        SoundCue("block.note_block.bell", 0.45f, 1.1892f, 2),
        SoundCue("block.note_block.chime", 0.19f, 0.7937f, 2),
    )

    /** A guild announcement or ping. */
    val ANNOUNCEMENT = listOf(
        SoundCue("block.note_block.bell", 0.8f, 1.1892f, 0),
        SoundCue("block.note_block.bell", 0.9f, 1.5874f, 3),
        SoundCue("block.amethyst_block.chime", 1.0f, 1.2f, 3),
    )

    /** The guild vault opens. */
    val VAULT_OPEN = listOf(
        SoundCue("block.vault.insert_item", 0.74f, 1.0f, 0),
        SoundCue("block.iron_trapdoor.open", 0.74f, 0.8f, 6),
        SoundCue("block.vault.open_shutter", 0.82f, 0.95f, 8),
        SoundCue("block.ender_chest.open", 0.49f, 0.9f, 8),
        SoundCue("item.armor.equip_gold", 0.66f, 1.2f, 12),
        SoundCue("entity.experience_orb.pickup", 0.16f, 1.5f, 14),
    )

    /** Gold moves in or out of the guild bank. */
    val BANK_COINS = listOf(
        SoundCue("item.armor.equip_gold", 0.9f, 1.7f, 0),
        SoundCue("block.chain.place", 0.7f, 1.9f, 0),
        SoundCue("entity.item.pickup", 0.6f, 1.3f, 0),
        SoundCue("block.chain.place", 0.6f, 1.7f, 2),
        SoundCue("entity.experience_orb.pickup", 0.18f, 1.7f, 3),
    )

    /** You leave your guild. */
    val GUILD_LEFT = listOf(
        SoundCue("item.bundle.drop_contents", 1.0f, 0.9f, 0),
        SoundCue("block.copper_door.close", 1.0f, 0.75f, 6),
        SoundCue("block.wooden_button.click_off", 1.0f, 0.8f, 6),
    )

    /** The owner disbands the guild. */
    val GUILD_DISBANDED = listOf(
        SoundCue("block.vault.break", 0.58f, 0.6f, 0),
        SoundCue("entity.wither.break_block", 0.41f, 0.7f, 0),
        SoundCue("block.glass.break", 0.41f, 0.8f, 1),
        SoundCue("item.mace.smash_ground_heavy", 0.58f, 0.65f, 1),
        SoundCue("block.decorated_pot.shatter", 0.46f, 0.7f, 5),
        SoundCue("block.note_block.trumpet_oxidized", 0.38f, 0.9439f, 8),
        SoundCue("block.note_block.trumpet_oxidized", 0.38f, 0.7937f, 8),
        SoundCue("block.note_block.trumpet_oxidized", 0.35f, 0.7937f, 13),
        SoundCue("block.note_block.trumpet_oxidized", 0.35f, 0.5946f, 13),
        SoundCue("block.bell.use", 0.52f, 0.6f, 18),
        SoundCue("block.note_block.basedrum", 0.58f, 0.5f, 18),
        SoundCue("block.conduit.deactivate", 0.35f, 0.75f, 18),
    )

    /** You end an alliance. */
    val ALLIANCE_ENDED = listOf(
        SoundCue("block.chain.break", 0.97f, 0.8f, 0),
        SoundCue("item.shield.break", 0.87f, 0.75f, 0),
        SoundCue("block.chain.break", 0.78f, 0.6f, 5),
        SoundCue("block.heavy_core.break", 0.97f, 0.7f, 9),
        SoundCue("block.iron_door.close", 0.68f, 0.7f, 9),
    )

    /** Most menu buttons. */
    val MENU_CLICK = listOf(
        SoundCue("ui.button.click", 0.7f, 1.25f, 0),
        SoundCue("block.note_block.hat", 0.25f, 1.4f, 1),
    )

    /** A menu action succeeds. */
    val MENU_CONFIRM = listOf(
        SoundCue("ui.button.click", 0.5f, 1.4f, 0),
        SoundCue("block.note_block.bell", 0.7f, 1.1892f, 1),
        SoundCue("block.note_block.bell", 0.8f, 1.5874f, 3),
        SoundCue("entity.experience_orb.pickup", 0.15f, 1.5f, 3),
    )

    /** Creating a guild, accepting an invite and similar. */
    val MENU_SUCCESS = listOf(
        SoundCue("entity.player.levelup", 0.68f, 1.12f, 0),
        SoundCue("entity.firework_rocket.blast", 0.34f, 1.4f, 0),
        SoundCue("block.note_block.harp", 0.51f, 0.9439f, 0),
        SoundCue("block.note_block.harp", 0.51f, 1.1892f, 1),
        SoundCue("block.note_block.harp", 0.51f, 1.4142f, 2),
        SoundCue("block.note_block.harp", 0.51f, 1.8877f, 3),
        SoundCue("block.note_block.bell", 0.59f, 1.8877f, 4),
    )

    /** An action is refused. */
    val MENU_DENIED = listOf(
        SoundCue("block.decorated_pot.insert_fail", 0.9f, 1.1f, 0),
        SoundCue("block.decorated_pot.insert_fail", 0.9f, 0.85f, 3),
    )
}
