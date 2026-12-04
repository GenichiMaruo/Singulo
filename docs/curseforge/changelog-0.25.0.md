# Singulo 0.25.0

## Base Defense
- Start an endless raid from stage 2 with a Lure Beacon and a stage 2–5 catalyst. The first wave arrives after 5 seconds; subsequent waves are scheduled 60 seconds apart. The beacon shows the enemy drop band (90 to 110 blocks away), the configurable block-breaking radius (16 to 48 blocks), and the core's reach. Its 100 integrity recovers by 20 after each completed wave. Withdraw at any time; rewards already earned are kept even if the beacon falls.
- Face stage-scaled troops including wall breakers, scaffold and stair builders, reinforced units, diggers, chargers, and two kinds of drone. The default concurrent limit is 64 raiders plus 8 per extra participant. Commanders arrive every five waves, attack shield defenses or call in flank reinforcements, and offer a choice of defense materials when defeated.
- Raiders only break blocks inside the configured area and respect player-based protections. Recover stolen blocks and their contents by defeating the carrier or collecting them from the beacon. Up to 512 rebuilding markers show which blocks were lost. Server settings control breaking, other mods' containers, troop counts, and defense-device power growth; a block tag protects additional blocks.
- Waves reward ruin materials, self-repair kits, Tactical Composite, and occasionally defense materials. Craft the Particle Beam Turret, Ambush Jammer Tower, Self-Repairing Armor Wall, and Gravity Well Trap. These devices also operate outside raids. Tactical Composite is used for Mk2/Mk3 android armor, output amplifiers, and specialty modules; Mk1 still does not require raid materials.
- Powered turrets and jammers draw more power when crowded together. The Factory Monitor shows their status, the power multiplier, beacon integrity, enemies remaining, and the next-wave timer.
- Craft High-Threat Lure Catalysts at the Precision Assembler for stages 2–5. These raids grant enemies 25% more health and 15% more attack, offer richer rewards, and use a different boss-bar color and an animated catalyst icon.
- Set guard androids to defend the beacon or continue their normal work. Programs can query a nearby raid with `raid_wave()`, `raid_core()`, and `raid_next()`. The handbook now includes a Base Defense chapter; player guides and five language catalogs have been updated.

## Exploration
- New android variants have been added and can be encountered in-game.

## Building and fixes
- Stacked Android Gate/Barrier Glass walls of the same type no longer render seams. White, Black Reinforced, and Collapsar Reinforced variants keep their framed seams.
- Improved raid and guard persistence across saves, reward recovery across sessions, beacon data recovery, wave reservations and correct wave scaling for delayed arrivals, troop limits, commander cooldowns, and cleanup of raider scaffolding on withdrawal.
- Fixed guard androids jumping into glass walls, android docking, and allied pathing conflicts.

## Rendering and compatibility
- Android weapons and their attached lights now pass through gravitational lensing together, including additional equipment and attack effects. World effects preserve other renderers' framebuffers and queued draws. Improved lighting compatibility with Flywheel and Sodium, or Embeddium on Minecraft 1.20.1, including panel changes and custom shaders.
- Fixed missing custom fluid texture handling and handbook fallbacks. Bounded connected-glass caches and improved pipe-cover handling.

## Automation, saves, and performance
- Improved recovery of machines, benches, assemblers, food printers, android and drone tasks, Penrose Furnace collapse state, wormhole settings, and malformed Factory Monitor reports. Keraunos lightning rods retain their range after reload. Improved resilience of ruins and boss progression.
- Longer cargo-drone trips use bounded route segments. Reduced repeated work in drone flight and dispatch, android tidying, ranching, stock tracking, panel power, fluid routing, and recipe processing.
- Reduced work for cooling towers, console scans, wormhole selection, dye-wheel rendering, particle accelerator rings, observatory scans, and panel rendering. Shared worker requirements between the console and crew selection, and consolidated work settlement, android tank persistence, and generator transport slots.
- Updated the player guides for recent android equipment, facility rebuilding, and new building blocks.

## Testing
- Strengthened GameTest assertions and consolidated overlapping pipe scenarios. Distribution JAR validation reuses the source inventory.
