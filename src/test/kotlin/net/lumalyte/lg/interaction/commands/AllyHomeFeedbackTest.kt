package net.lumalyte.lg.interaction.commands

import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AllyHomeFeedbackTest {
    @Test
    fun `setallyhome distinguishes rank and missing reward before saving`() {
        val command = Files.readString(Path.of("src/main/kotlin/net/lumalyte/lg/interaction/commands/GuildCommand.kt"))
            .substringAfter("fun onSetAllyHome(").substringBefore("@Subcommand")
        val checks = listOf("allyHomeSlotArg(", "RankPermission.MANAGE_HOME",
            "menu.ally_home_access.permission_denied", "return", "PerkType.ALLY_HOME_ACCESS",
            "menu.allied_homes.locked.feedback_v2", "return", "guildService.setAllyHome(",
            "command.migrated.guild.setallyhome.save_failed")
        var start = 0
        for (check in checks) {
            val index = command.indexOf(check, start)
            assertTrue(index >= 0, "Missing or misplaced command step $check")
            start = index + check.length
        }
    }
}
