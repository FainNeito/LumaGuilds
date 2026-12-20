# Enthusia Guild Companion

## Phase 1

The dedicated guild bot supplies private, linked-account views and optional
Minecraft-to-Discord rank sync. The existing DiscordSRV application stays private.
Keep the bot credentials and gateway settings in [guild chat setup](discord-guild-inbox.md).
Discord guild installation must support bot and application commands. The bot
registers global commands on its own application. Allow time for propagation.

### Restricted rollout

At startup the plugin reads `plugins/LumaGuilds/guild-bot-access.txt`.
Use one `guild=<Minecraft guild UUID>` or `owner=<Minecraft player UUID>`
per line. Either match permits the guild, subject to existing ownership,
membership and Discord checks. A file containing only `all` allows a public
rollout. Missing, empty or invalid files deny bot access for every guild.

This controls in-game invites, pairing, views, role sync and Discord-to-game
delivery, including existing pairings. Existing one-way webhook delivery
remains available. Discord installation alone confers no guild access.
Changes take effect on the next normal startup.

### Connect a guild

1. Use /link on SMP. The Minecraft owner opens /g webhook and chooses Invite Bot.
2. Install the dedicated bot without Administrator. Restrict its channel access.
3. As the linked guild owner with Manage Server, run /guild setup. Confirm the
   guild name with Connect guild. Each Discord server pairs to one Minecraft
   guild and vice versa. No chat or role grants are enabled by pairing.
4. Optionally grant the bot Manage Roles. Keep its highest role below staff
   and privileged roles, above its cosmetic roles. The owner also needs Manage
   Roles to enable sync. Use Enable role sync and Refresh to check progress.
5. For chat, separately connect a private webhook and enable two-way delivery
   in Minecraft. Disconnecting the companion does not change that consent.

### Member commands

- /guild info shows guild level, total XP, vault gold, member and visible online counts.
- /online excludes hidden staff and vanished players.
- /roster lists current names and ranks. Only the Minecraft owner can open Lifetime.
  It includes recorded former members and their latest departure category.
  Rejoining restores the current rank. Removal notes stay in game.

Replies are ephemeral. Each click rechecks the account link, server and guild.
A missing name uses a short identifier. Historical records are limited to data
already captured by the Minecraft roster.

### Operations

Every pass removes obsolete tracked grants first and checks up to 25 linked
accounts per server in rotation. Passes run 60 seconds after the last finishes.
A setup change also requests reconciliation. The bot creates zero-permission
roles keyed by Minecraft rank ID. Never repurpose them for moderation or grants.
It ignores unrelated roles and refuses roles with channel overrides.
Changing rank, leaving, unlinking, disabling sync, transferring ownership or
disbanding causes tracked grants to be reconciled. Keep the bot installed
with Manage Roles until assignments are removed. Empty role definitions remain.
A removed bot cannot clean up Discord assignments. Remove those manually if
necessary. Permissions and Discord outages can delay cleanup.

### Acceptance checks

Use two isolated test servers and two linked guilds. Verify private setup,
denied cross-guild requests and stale buttons, current and lifetime pagination,
hidden presence, level and balance parity, role promotion and revocation after
unlink and restart. Test permission loss and recovery, owner transfer, disband
and disconnect. Existing webhook messages should continue exactly once.
