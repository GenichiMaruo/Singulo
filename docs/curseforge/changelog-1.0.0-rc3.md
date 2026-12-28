## Singulo 1.0.0-rc3

This Beta for Minecraft 1.21.1 (NeoForge) includes fixes since 1.0.0-rc2. Back up your world before updating. Singulo Arsenal 0.5.1 and Applied Singulo 0.3.1 work only with RC2. If you use either, wait until its RC3-compatible update is available for your Minecraft version and loader, then update them together.

### Machines
- The Tidal Spindle now plays its working sound only while it is spinning. With its black hole open but no work under way, you hear a quiet black hole hum instead.
- Jet Forge sounds no longer carry at nearly full volume to players far away. They now fade out within 64 blocks at most, and most within 32 to 48.

### Rendering
- Fixed the glow of Temporary Hologram Scaffold railings showing through the packing crates carried by cargo drones. All three crate sizes now hide the railings behind them.
- Fixed glass and water behind a black hole showing through undistorted, on top of the accretion disk. This happened whenever a Tidal Spindle, a wormhole or an android with a glowing weapon was also in view. Glass behind any black hole now bends with the scenery, and glass in front of it stays straight.
- The charge ring under an android is easier to read. It now has a dark track, quarter marks and a start mark that always faces you, so the progress shows on any floor.
- Fixed clouds behind the Last Archivist being drawn over its wings and halo.
- Raised frame rates in busy bases. Glow effects, galaxies, Jet Forge jets, hanging tank liquids and android gear are now shaped on the GPU, and androids standing together are drawn in batches. In a base full of machines and androids, frames took about 40% less time while looking around. Shader packs keep the previous drawing path.
- Made bosses and drones cheaper to draw. Nine Tails takes about a quarter of the CPU time it did, and the Ergosphere Leviathan and the cargo and security drones take about half or less.
- Reduced the GPU cost of frames with black holes in view, most of all near Jet Forges and androids with glowing weapons.
