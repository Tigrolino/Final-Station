# Final Station plugin (Paper 26.3)

Sends activity from the Minecraft server to the Final Station bot and keeps the whitelist in sync with the SMP members on Discord.

**Counts** (numbers only, never chat content): playtime, chat messages, deaths, mob kills, blocks placed and broken, and with [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) time spent in voice groups and time spent talking.

**Whitelist:** SMP members and staff with a Minecraft name on their profile, plus names added in Settings → Minecraft. Bedrock players (Geyser + Floodgate) are matched by gamertag. Operators can always join. Until the bot has answered once, nobody is blocked. Members with a known UUID are matched by UUID only, so an old name can't be reused. An empty list from the bot is ignored instead of kicking everyone.

This whitelist is separate from the vanilla whitelist and `whitelist.sk`: while the bot enforces it, players who are only on those lists are kicked.

## Install
1. Put `FinalStation-1.0.1.jar` in the server's `plugins` folder and start the server once.
2. On the panel: **Settings → Minecraft → Make a key**.
3. In `plugins/FinalStation/config.yml` set `bot-url` (your panel address) and `key`, then run `/fstation reload`.
4. `/fstation status` shows whether it's connected.

## Build
Needs Java 25. Either `mvn package` → `target/FinalStation-1.0.1.jar`, or from the repository root: `python Tools/build_plugins.py FinalStation`.
