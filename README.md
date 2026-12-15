# RecXMc Rituals – Crafting & Nameplate Fix

## Changes
- Raised the floating weapon nameplate by 0.75 blocks compared with the previous build.
- Handles custom ritual crafting through `InventoryClickEvent` on the crafting result slot. This is necessary because dynamically configured recipes are not registered vanilla recipes and may not emit `CraftItemEvent`.
- Cancels normal result pickup and shift-click, consumes one matching ingredient set, updates the crafting grid, and starts the ritual immediately.
- Checks the one-active-ritual-per-world rule before consuming ingredients.
- Preserves the existing GUI loading and weapon-icon handling from the previous source.

## Build
Run the included GitHub Actions workflow, or run `mvn clean package` with Java 21 and Maven installed.

The crafting result is a ritual trigger, not a direct weapon output. The actual weapon continues to be created by the altar integration.
