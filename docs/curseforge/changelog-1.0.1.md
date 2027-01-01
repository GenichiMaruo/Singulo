## Singulo 1.0.1

Fixes for Minecraft 1.21.1 (NeoForge). Worlds, recipes and settings are unchanged from 1.0.0.

**Add-on compatibility:** Add-ons that require exactly Singulo 1.0.0 will not load with 1.0.1. If you use Singulo Arsenal or Applied Singulo, wait for a version that lists support for Singulo 1.0.1, and update everything together.

### Fixes
- The glowing disk of a black hole now stays centred on its shadow, also near the edge of the screen and at a wide field of view.
- Clouds no longer show through black holes. They bend together with the scenery behind them, and the Shield Tower dome now tints the clouds behind it.
- The distortion of a Wormhole Mouth now stays inside its frame.
- Androids that read a hologram now swipe each page the same way it moves, with the finger on the screen.
- Black holes now remove mobs, projectiles and items from other mods that refuse damage, death and removal. This applies to Black Hole Bombs, Black Hole Charges, the Penrose Reactor, rogue black holes and the Jet Forge. Players and the Ender Dragon are never force-removed. A boss that its own mod keeps recreating will still come back.
- Entities from other mods that refuse to unload with their chunk no longer stay behind as broken copies, which filled the log with "Fetching packet for removed entity" and "UUID of added entity already exists" warnings.
