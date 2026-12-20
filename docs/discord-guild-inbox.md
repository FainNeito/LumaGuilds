# Discord guild chat

## Scope and setup

Only ordinary guild chat accepts replies. Existing channels remain outbound only.
No new credentials are stored. SMP uses its DiscordSRV bot, account links and
the current encrypted guild webhook. No separate bot process is needed.

1. The network operator must permit server installation of the DiscordSRV bot
   and enable [Message Content](https://docs.discord.com/developers/events/gateway#message-content-intent).
   Check multi-server DiscordSRV settings before distributing the bot invite.
   Keep the main network guild configured. Do not grant Administrator.
2. A server administrator installs the bot in the guild's Discord server.
   Give it View Channel in a dedicated private text channel. Do not map the
   channel to DiscordSRV game chat or the console. Tell participants that
   ordinary text from linked guild members will be visible in Minecraft.
3. The Minecraft guild owner uses `/link` and must have Manage Channels there.
   Connect the guild chat webhook via `/g webhook guild connect` in the private
   form. Keep the URL secret. Enable inbound with `/g webhook guild twoway`.
   Check the channel ID in `/g webhook`. Never move a connected webhook in
   Discord without first turning off inbound. Reconnect after moving.
4. Each sender uses `/link` on SMP once. Post ordinary messages in that
   channel even while offline in Minecraft. Only online guild members with
   guild chat visible who have not ignored the sender receive the message.
   The prefix identifies Discord and the linked Minecraft name.

One line up to 256 UTF-16 units, one message per sender per 1.5 seconds.
No files, edits, commands beginning with slash or !, bot messages, webhook
echoes, chat replay or cross-guild broadcasts. Outages and slow checks drop
messages. Discord handles server-side filtering. The inbound bridge checks
guild and RoseChat mutes plus the Staff Discord preflight, then delivers
literal components. It does not simulate player chat or run public chat filters.

## Review and recovery

The bot resolves the stored webhook through Discord's HTTPS endpoint only at
setup. The binding stores a channel ID, encrypted route revision and random
generation. The listener filters unrelated channels before resolving links.
The worker verifies membership and consent before and after moderation.
Replacement, disconnect, disband and ownership transfer invalidate the route.

Run `/g webhook guild oneway` to stop inbound and preserve outgoing delivery.
Disconnect to stop both. No existing route is opted in by migration.
After normal startup verify the inbox registration line, then use a consenting
test guild to check one message each way, an unlinked sender, ignored sender,
muted sender, a different guild, visibility off, and the one-way switch.
