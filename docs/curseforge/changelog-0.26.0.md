## Singulo 0.26.0

### Base defense
- Use the Work Console to send android guards to rebuild raid damage. They reuse recovered blocks or draw from supplies, restore block orientation and container contents, and skip places they cannot safely rebuild.
- The Lure Beacon now records defense runs, best waves, power peaks, breach directions, and kills by players, guards, and devices.
- The Anti-Air Laser Tower targets drones and flying enemies. A new android can also be discovered in-game.

### Factory automation and diagnostics
- The powered Factory Controller runs program cards across the base. Copy a written card onto a blank one to reuse a program.
- The Factory Monitor keeps a history and can signal problems via redstone. Survey Glasses have new diagnostic views.

### Galaxies and space records
- Display Genesis galaxies with desktop and large Galaxy Holo Projectors. Galaxies placed in the sky now use fixed slots to stay clear of each other and the moon.
- Assemble the radio telescope Observatory to collect space records. Completed records unlock the Stellar Defense raid.

### Base infrastructure and exploration
- The Gravity Lift carries players, androids, and items through an adjustable light shaft with three visual styles.
- The Standby Dock gives idle guards a place to wait and recharge.
- Link Status Lamps and editable Hologram Signs to machines to see their state at a glance.
- Explore two new surface ruins: orbital drop pods and crashed satellites. Their caches include sample programs and defense parts.

### Fixes and compatibility
- Recovered vanilla containers retain their contents when placed again. Android orders, machine controls, wrench use, and multiblock interactions now check access more consistently.
- Improved handling of interrupted work, reserved items and energy, wormhole transfers, Genesis output, and raid loot. Fixed several cases where drones, chunk tickets, or cable and port connections could outlive their work.
- Improved rendering state cleanup across world changes, weapon and terrain rendering order, and compatibility with optional rendering integrations.
- JEI is optional. If installed on Minecraft 1.20.1, use JEI 15.20.0.100 or newer.
- Drone route search and Jet Forge tube geometry now run entirely in Java. This release does not bundle a Rust native library.
