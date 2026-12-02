## What's New in Singulo 0.24.1

This is the standard Java-only build of Singulo 0.24.0. The bundled Rust acceleration has been removed: drone pathfinding and the Jet Forge's main jet mesh use the Java implementations. All gameplay changes from 0.24.0 are included below.

### Androids
- A new android has been added and can be found somewhere in the game.
- Added Program Cards and a **Code** mode to the Android Assembly Station. Use a Python-like language and named locations from Work Location Cards to automate patrols, combat, item transport, mining, and block interactions.
- Programmed androids can message nearby teammates, look for specified mobs, and control levers and buttons. They can pause a program to fight or recharge, then resume it.
- Added an in-game code editor with autocomplete, argument hints, a searchable function reference, example programs, and live program output. Server-side permission checks and execution limits bound program resource use.
- Added the **Android Memory Upgrade Bench**. Upgrade a Compact Crystal Memory's health, attack, speed, or weapon, up to six upgrades total. Weapon upgrades differ by android type.
- Added the **Improved Android Kit** and **Collapsar Android Kit** for printing upgraded memories. Upgrade levels are visible on memory icons and printed androids. The assembly station and portable printer indicate when a kit doesn't match.

### Exploration, combat, and rewards
- Added the **Android Hangar**, a new underground ruin with rooms to explore, a sealed arena, and new rewards.
- Added **Nine Tails**, a multi-phase boss with tail weapons, light cannons, and gravity attacks. Its arena barrier can jam escort androids during the fight.
- Added **Fusion Circuits**, the **Awakened Fusion Core**, an awakened rematch with extra rewards, and new advancements tied to exploration and combat.
- Added the rechargeable **Portable Jammer**. It temporarily stops nearby ruin androids and security drones. Defenders from higher-tier ruins recover sooner, and bosses are immune.
- Updated the in-game handbook and player guides for the new progression, programming, memory upgrades, and jamming mechanics.

### Building, visuals, and sound
- Added waterloggable walls for **White Glass Panel, Black Reinforced Glass, Collapsar Reinforced Glass, Android Gate Glass, and Android Barrier Glass**. All five can be crafted or stonecut, and the Gate and Barrier walls keep their original android-specific collision rules.
- Smoothed android aiming, attack transitions, flight tilt, thruster effects, blinking, and inventory animations.
- Redesigned Work Card icons, animated Cold Atoms and Primordial Seeds, and added an active animation to the upgrade bench.
- Added combat sounds and revised sound mixing and reuse. Android charging start and completion sounds remain the same as in 0.23.2.

### Performance, compatibility, and fixes
- Reduced repeated work in cable energy transfers, gravity panel networks, Keraunos lightning-rod searches, Cosmic Chamber structure checks, and multiblock building holograms.
- Improved compatibility for transparent android weapons, lens glows, fluid and particle effects, and GuideME/Lumina previews. Jade and WTHIT no longer label black holes, singularities, infalling blocks, sword waves, or light pillars as entities.
- Fixed the Ergosphere Leviathan hatchling rendering crash and, on Minecraft 1.20.1, improved wormhole projectile compatibility with other mods' entity tick hooks.
- Fixed blade androids swinging from outside their attack range, melee androids staying in combat states too long, and the Horizon Warden boss bar losing its correct state after a reload.
- Fixed Black Hole Bomb effects being removed early by entity cleanup, recipes incorrectly reporting enough fluid when the same fluid is required twice, optional-mod conditions leaking into unrelated recipes, and upgrade progress carrying over when a memory is swapped.
- Expanded gameplay, startup, and rendering validation across Minecraft **1.21.1 NeoForge**, **1.20.1 Forge and NeoForge**, and **26.1.2 NeoForge**.
