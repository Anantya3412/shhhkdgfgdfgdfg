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
