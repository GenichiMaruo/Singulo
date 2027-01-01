## Singulo 1.0.1

Fixes for Minecraft 1.20.1 (Forge and NeoForge). Worlds, recipes and settings are unchanged from 1.0.0.

**Add-on compatibility:** Add-ons that require exactly Singulo 1.0.0 will not load with 1.0.1. If you use Singulo Arsenal or Applied Singulo, wait for a version that lists support for Singulo 1.0.1, and update everything together.

### Fixes
- The blue plasma of Black Hole Bombs now appears around the bomb, the open black hole and the final blast. On 1.20.1 it was missing there and floated on the opposite side of the camera instead.
- Napping androids now show the small Z letters above their heads, which were invisible on 1.20.1.
- The red slash that sometimes ends the Echo Sentinel fight is now drawn in front of its body, at the right angle.
- Artificial sky panels no longer sway while you walk.
- Name tags now show up on camera monitors, where they were missing on 1.20.1.
- Machine effects no longer vanish when the controller block leaves the screen. This affected 17 machines, including the Penrose Reactor, the Shield Tower, the accelerator and the cooling tower.
- The Nine Tails gravity well and bell no longer stop you while you run, its triple shot now aims ahead of runners, and its ambient and ray sounds are no longer silent.
- Fire Aspect on an Output Amplifier now sets targets on fire.
- The Axe Android leap now reaches further with each weapon upgrade.
- Security Drones of a raid stay part of it after a reload. They used to forget the raid and stay behind as ordinary drones.
- The Android Work Console now shows androids that hold items for a request from another mod as busy. You could choose them before, but they never took the order.
- Android Barrier Glass and Android Gate Glass now let skylight through like other glass.
- The glowing markings of upgraded androids now change colour with their upgrades, and the tooltip of a Compact Crystal Memory lists the upgrades stored in it.
- Androids and Nine Tails now see and aim from the height of their face.
- The glowing disk of a black hole now stays centred on its shadow, also near the edge of the screen and at a wide field of view.
- Clouds no longer show through black holes. They bend together with the scenery behind them, and the Shield Tower dome now tints the clouds behind it.
- The distortion of a Wormhole Mouth now stays inside its frame.
- Androids that read a hologram now swipe each page the same way it moves, with the finger on the screen.
- Black holes now remove mobs, projectiles and items from other mods that refuse damage, death and removal. This applies to Black Hole Bombs, Black Hole Charges, the Penrose Reactor, rogue black holes and the Jet Forge. Players and the Ender Dragon are never force-removed. A boss that its own mod keeps recreating will still come back.
- Entities from other mods that refuse to unload with their chunk no longer stay behind as broken copies, which filled the log with "Fetching packet for removed entity" and "UUID of added entity already exists" warnings.
