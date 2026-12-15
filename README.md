# RecXMc Rituals

Paper add-on for the existing AltarSMP 1.2 and AltarPedestial 1.2 plugins.

## Important
This project is **not** a merged replacement for the two Altar plugins. Keep both original Altar JARs installed.

## Fixes in this revision
- Fixed the Java compilation error in the floating item custom-name line: it now uses `weapons.getOrDefault(ritual.weapon, ritual.weapon)` rather than an undefined `weapon` variable.
- Removed the command-level `recxmc.admin` restriction from `plugin.yml`; permission checks are handled by the command executor so players can open `/recxmc recipes`, while admin actions remain restricted by the Java command handler.
- Updated GitHub Actions workflow to build with Java 21 and fail if no JAR is produced.

## Build
Upload the project contents to your GitHub repository and run **Actions → Build RecXMc Rituals**. Download the `RecXMcRituals` artifact.

## Warning
The Altar weapon command/reward integration is not verified against a live server. The source invokes the original `/giveweapon` command using configured weapon IDs and tries to capture the resulting inventory item. Confirm the exact IDs and command behavior on a backup server before production use.


## Updated recipe editor and ritual display

- Ritual nameplates use an aqua-to-blue hex gradient and are removed immediately when the ritual ends.
- The ritual animation task is cancelled when the ritual ends.
- The recipe editor uses a 3x3 grid, supports normal inventory clicks, drag placement, and shift-clicking ingredients from the player inventory.
- Starter recipes are generated for every configured weapon on first startup. Existing saved recipes are preserved and can be edited with `/recxmc set recipy`.
- Weapon GUI icons are captured from the original `/giveweapon <player> <weapon-id>` command when that command is available. A Netherite Sword is used as a non-Nether-Star fallback if the original item cannot be captured; the plugin cannot recreate a resource-pack custom texture by itself.
