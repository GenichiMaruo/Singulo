## Singulo 0.29.0

**Add-on compatibility:** Singulo Arsenal 0.4.1 and Applied Singulo 0.2.6 do not load with Singulo 0.29.0. If you use either add-on, stay on Singulo 0.28.0 until a compatible add-on build is available.

### Open-pit mining
- The Open-Pit Mining Station sends your androids to dig a pit of up to 80x80 blocks (5x5 chunks), as deep as the world allows. Set the width, length, depth, wall steps and position on the screen. An animated barrier of light marks the area in the world.
- Androids lay temporary scaffolds and dig one layer at a time from the surface. The station drains water and lava and seals the edge of the pit. All terrain and builds inside the area are removed, including anything up to 32 blocks above the station floor, so check the barrier before starting.
- Containers, machines, bedrock and blocks protected by other mods stay in place. Torches, signs and other attached blocks are collected instead of dropping on the ground.
- Mined blocks go to adjacent storage first, then to the station. Work waits when both are full. Fortune and Silk Touch on an android's Mining Upgrade apply to the blocks it digs.
- The pit stays loaded while work is running, so it continues when you leave. Server owners can limit the pit size, turn off chunk loading and tune speed and power costs in the server config.

### Station modules
- The Open-Pit Mining Station and the Construction Station each hold up to six modules. Construction Stations from 0.28.0 keep their contents.
- For both stations: the Android Wireless Power Module charges the assigned androids, and up to four Mining Speed Modules speed up digging, clearing and dismantling for more power.
- For open pits only:
  - Antigravity Module: androids skip the scaffolds and dig four layers at a time in flight.
  - Ore Extraction Module: pulls out only the ores and fills the gaps with stone, so the terrain stays.
  - Discard Filter Module: throws away the items you choose, with a blacklist or a whitelist.
  - Mass Pellet Conversion Module: an upgrade of the Discard Filter Module that turns those items into Mass Pellets.

### Black hole bombs
- The Black Hole Charge is a black hole bomb you stick to a floor, wall or ceiling. Set it off from its screen or with redstone, after a countdown of 0 seconds to 5 minutes.
- Up to 64 Mass Pellets raise its power. The black hole swallows terrain within 4 to 32 blocks and erases entities within 10 to 40, even ones that cannot be killed. The final explosion breaks terrain within 6 to 56 blocks and deals damage within 16 to 80. Nothing swallowed or broken comes back, so back up your world before using a large charge near your base.
- Containers, machines, bedrock, shielded areas and places other mods protect from explosions stay. Some powerful foes can fling the black hole away before it opens.
- Two settings: hide the warning sounds and the light outside the block, or let only the player who placed it use it. An owner-only charge detonates at once if anyone else breaks it.
- The thrown Black Hole Bomb has new plasma effects: spiral arms, twin jets, lightning and shock waves. Its range, duration and swallowed blocks are unchanged.
- Thrown bombs can hit enemies that ordinary projectiles cannot. Thrown and placed black holes swallow enemies that resist the pull as soon as they come within its range, and also remove enemies from other mods that refuse damage, death and removal.
- Attacks from other mods no longer pick thrown bombs or open black holes as targets. You can still see them, and bosses from Singulo can still strike them back.

### Other changes
- The Construction Station, Construction Scanner, Blueprint Table and Strange Matter Collector are now made at the Precision Assembler, with the same parts as before. Modpacks that changed their crafting table recipes need to update them.
- Androids you own are now called androids instead of guards in all five languages, except where they protect someone.
