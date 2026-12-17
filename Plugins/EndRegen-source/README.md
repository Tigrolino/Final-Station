# EndRegen

Restores selected End structures from the installed vanilla template, with container protection, backups and verification. Something in the End changes now and then; successful changes can produce cryptic chat and Discord announcements.

## Requirements

Paper **26.3 build 145** and Java **25**. No mandatory plugin dependency. DiscordSRV **1.30.5** is optional for Discord announcements. EndRegen does not require Skript, PlaceholderAPI, LuckPerms or Multiverse.

Version-specific chunk persistence access is isolated in `NativeDurability` and checked at startup. Unsupported server internals fail initialization before any world edits. Discovery reads copied region data on a dedicated storage executor. Template placement is divided across ticks. Chunk tickets are released when an operation finishes or fails.

## Commands

All commands require `finalstation.endregen.admin`, granted to operators by default.

| Command | Purpose |
| --- | --- |
| `/endregen` / `/endregen help` | Open the command guide |
| `/endregen list [page]` | Browse registered structures and their states |
| `/endregen info <id>` | Inspect one entry and its verification result |
| `/endregen scan` | Refresh discovery |
| `/endregen next` | Inspect the administrative scheduler |
| `/endregen reset [id\|random] [--force]` | Request a reset; force bypasses player/storage protection |
| `/endregen dryrun [id]` | Report an operation without editing the world or registry |
| `/endregen verify <id>` | Check the current structure |
| `/endregen restore <id> [backupName]` | Restore a backup, first saving a rollback snapshot |
| `/endregen skip <id>` / `unskip <id>` | Exclude or re-enable an entry |
| `/endregen testmessage [message-id]` | Preview the actual announcement privately |
| `/endregen solutions` | Export the private administrative reference in the plugin data folder |
| `/endregen reload` | Reload configuration and message definitions |

The short alias is intentionally omitted to avoid conflicts with other installed plugins.

Command replies use the server's train prefix, gold headings, gray detail rows and colored statuses. Clickable suggestions fill the chat bar without executing commands. Ship commands accept a full ID or a unique prefix of at least four characters. Lists show five ships per page, and countdowns use readable time units.

Cryptic announcements have their own amethyst and starlight styling, without server branding. The cipher text remains literal; clicking it copies the original text. Discord uses a matching heading and a code block to preserve spacing. Private previews use exactly the same announcement styling.

## Configuration and data

Administrative settings and the message catalog are in the plugin data folder. The `messages.yml` in this repository is only an example catalog (every id starts with `example-`); announcements stay off until the server's `plugins/EndRegen/messages.yml` is replaced with a private catalog. Curated puzzles (riddle, pun, emoji rebus) are trusted as written; anagrams and word ladders are checked against their answers. Their comments explain the options. Private operational details belong in local administrator notes. Configuration errors are logged and backed up; invalid messages reject a reload. Registry and scheduler JSON use atomic replacement with backup files. Reset journals are retained until changed chunks, inventories and frames have been saved and independently read back from disk. Console messages and rotating audit logs describe operations.

The message-style migration replaces the old branded announcement default and writes `config.yml.bak` first. Other configuration values and custom unbranded formats are preserved. `announce.prefix` can decorate the cipher line using `{message}`; command branding is separate.

Snapshots include block inventories and entities. Rollback respawns only entities removed by the reset, preserving unrelated loose items and mobs. Extra player containers and occupied display entities block normal resets. Force mode bypasses these protections and still takes a snapshot.

Reset and restore edits suppress their own item drops, including replaced container contents and loot. Items already on the ground and unrelated drops between edit batches remain unaffected. Overwritten contents remain available in the backup.

## Build

```sh
mvn package
```

Or use `Tools/build_plugins.py EndRegen --output-dir Releases/Plugins/current` from the repository root with the extracted matching Paper server dependencies. The result is `target/EndRegen-1.1.1.jar`. The builder runs JUnit before packaging.

## Testing

JUnit covers bounded NBT/Anvil parsing, rotations, scheduling bounds and distribution, message decoding, persistent shuffle order, registry backups, journal serialization, configuration validation and announcement/command formatting. The disposable server harness is under `tests/`; never install that harness on a real server.

On a fixed-seed disposable Paper server:

- Discover a generated structure and compare its origin/rotation with vanilla metadata.
- Exercise an intact reset and repeat after taking the collectible, removing its frame, removing its support, obstructing the frame position, removing a chest and building inside the footprint.
- Verify every block, chest loot table and frame after every case; repeat all four rotations.
- Add a barrel, shulker box, occupied frame and equipped armor stand; normal operations must skip them. Move a player close and repeat. Check that original template inventories remain eligible.
- Interrupt block clearing with a hard process kill, restart, and confirm backup recovery without duplicated frames or lost inventory. Check ticket cleanup and backup retention.
- Test with DiscordSRV absent, present and unable to reach its channel. Discord failures must leave the verified world change intact.
- Exercise dry run, manual restore, skip/unskip, reload, low TPS, missing worlds and chunk-load timeout behavior.
- Reset populated chests and a forced extra container: no loose items should be created. Repeat with a backup restore, and confirm existing loose items and unrelated drops survive.

Actual Discord delivery requires an administrator's configured test DiscordSRV connection; no credentials or channel identifiers belong in this project.
