# Singulo 0.25.0

Changes since Singulo 0.24.1.

## Base Defense
- Start endless raids from stage 2 using a Lure Beacon and a stage 2–5 catalyst. The first wave arrives after 5 seconds, with later waves scheduled 60 seconds apart. The beacon shows the drop zone, block-breaking radius and core range. It recovers 20 of its 100 integrity after a completed wave. You can withdraw at any time and keep rewards you've already earned.
- Fight stage-scaled troops that break walls, build scaffolds and stairs, dig, charge or deploy as drones. Commanders arrive every five waves and can attack shields or call in reinforcements. Defeating one lets you choose a defense material.
- Recover stolen blocks and their contents from a defeated carrier or from the beacon. Rebuilding markers show where blocks were lost. Raiders respect player-based protections; servers can configure block damage, container behavior, troop limits and which extra blocks to protect.
- Earn ruin materials, self-repair kits, Tactical Composite and defense materials. Build the Particle Beam Turret, Ambush Jammer Tower, Self-Repairing Armor Wall and Gravity Well Trap. All four devices also work outside raids.
- Use Tactical Composite in Mk2 and Mk3 android armor and upgraded weapon modules; Mk1 equipment does not require raid materials.
- Turrets and jammers draw more power when clustered. The Factory Monitor shows their power use, beacon integrity, remaining enemies and the next-wave timer.
- Craft High-Threat Lure Catalysts at the Precision Assembler for stages 2–5. These raids have tougher enemies and richer rewards, with a distinct boss bar and animated catalyst icons.
- Assign guard androids to the beacon or let them continue their regular work. Android programs can read the nearby raid using `raid_wave()`, `raid_core()` and `raid_next()`. The handbook now has a Base Defense chapter.

## Building, rendering and compatibility
- Stacked Android Gate Glass and Android Barrier Glass of the same type no longer show horizontal seams. The white, black reinforced and Collapsar reinforced glass variants keep their frames.
- Android weapons and their attached lights now bend together through gravitational lensing, including more equipment and attack effects. World effects no longer interfere with some draws from other renderers.
- Improved lighting compatibility with Flywheel and with Sodium or Embeddium, including gravity panel changes and shader reloads. Improved fallback handling for missing fluid textures and handbook assets, and corrected some pipe-cover visuals.

## Fixes and performance
- Fixed cases where following guard androids jumped into glass walls, had trouble docking or blocked each other's paths.
- Improved recovery when loading older or malformed saves involving android and drone jobs, work orders, storage and inventories, food printers, assemblers, the Penrose Furnace, wormholes, the Factory Monitor, ruins and bosses. Fixed Keraunos lightning-rod range not being retained after a reload.
- Improved long cargo-drone routes and reduced repeated work in drone dispatch, android tidying, ranching, stock counting, panel networks, fluid routing and recipe processing. Reduced work for cooling towers, the Work Console, wormhole selection, the dye wheel, particle accelerator rings and the Observatory.
- This standard build includes Rust acceleration for drone pathfinding and the Jet Forge's main jet mesh, with a Java fallback when native acceleration cannot be used. The Java-only 0.24.1 build did not include that acceleration.
- Updated the player guides for android equipment, facility rebuilding and building blocks, along with translations.

The changes from 0.24.0 are also included for players upgrading directly from 0.23.2. See the [0.24.0 release notes](https://github.com/GenichiMaruo/Singulo/blob/19c82a66/docs/curseforge/changelog-0.24.0.md) for that update.
