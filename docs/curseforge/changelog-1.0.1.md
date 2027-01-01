## Singulo 1.0.1

Fixes for Minecraft 1.20.1 (Forge and NeoForge). Worlds, recipes and settings are unchanged from 1.0.0.

**Add-on compatibility:** Add-ons that require exactly Singulo 1.0.0 will not load with 1.0.1. If you use Singulo Arsenal or Applied Singulo, wait for a version that lists support for Singulo 1.0.1, and update everything together.

### Fixes
- The blue plasma of Black Hole Bombs now appears around the bomb, the open black hole and the final blast. On 1.20.1 it was missing there and floated on the opposite side of the camera instead.
- Napping androids now show the small Z letters above their heads, which were invisible on 1.20.1.
- The red slash that sometimes ends the Echo Sentinel fight is now drawn in front of its body, at the right angle.
- Artificial sky panels no longer sway while you walk.
- Name tags now show up on camera monitors, where they were missing on 1.20.1.
- Black holes now remove mobs, projectiles and items from other mods that refuse damage, death and removal. This applies to Black Hole Bombs, Black Hole Charges, the Penrose Reactor, rogue black holes and the Jet Forge. Players and the Ender Dragon are never force-removed. A boss that its own mod keeps recreating will still come back.
- Entities from other mods that refuse to unload with their chunk no longer stay behind as broken copies, which filled the log with "Fetching packet for removed entity" and "UUID of added entity already exists" warnings.
