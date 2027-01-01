## Singulo 1.0.1

Fixes for Minecraft 26.1.2 (NeoForge). Worlds, recipes and settings are unchanged from 1.0.0.

**Add-on compatibility:** Add-ons that require exactly Singulo 1.0.0 will not load with 1.0.1. If you use Singulo Arsenal or Applied Singulo, wait for a version that lists support for Singulo 1.0.1, and update everything together.

### Fixes
- Blocks in the inventory now show their names. 333 of them showed a code such as "item.singulo.…" instead.
- Glowing android weapons and gear no longer flicker in a mesh pattern or look too bright.
- The light whip of the Whip Android now hangs from its hand and reaches its target. It used to change shape as you moved and stick into the floor.
- The line of light between you and an android that charges wirelessly while following you is back in place.
- Spawn eggs now have their own picture for each mob, like the vanilla eggs of this Minecraft version.
- Sky Panel Cables and Video Cables now show the block placed in their Cover Frame.
- The Android Work Console lets you choose androids that can do only part of an order. If a step has nobody to do it, the start button says so.
- Security Drones of a raid stay part of it after a reload. They used to forget the raid and stay behind as ordinary drones.
- Black Hole Charges that a boss throws back now fly smoothly.
- The Last Archivist no longer gets stuck when it is moved far from its room, for example with a structure block.
- Impact generators report the right capacity to other mods when their output is raised in the settings.
- "/singulo ruin hangar" now places the hangar. It used to fail.
- The glowing disk of a black hole now stays centred on its shadow, also near the edge of the screen and at a wide field of view.
- Clouds no longer show through black holes. They bend together with the scenery behind them, and the Shield Tower dome now tints the clouds behind it.
- The distortion of a Wormhole Mouth now stays inside its frame.
- Androids that read a hologram now swipe each page the same way it moves, with the finger on the screen.
- Black holes now remove mobs, projectiles and items from other mods that refuse damage, death and removal. This applies to Black Hole Bombs, Black Hole Charges, the Penrose Reactor, rogue black holes and the Jet Forge. Players and the Ender Dragon are never force-removed. A boss that its own mod keeps recreating will still come back.
- Entities from other mods that refuse to unload with their chunk no longer stay behind as broken copies, which filled the log with "Fetching packet for removed entity" and "UUID of added entity already exists" warnings.
