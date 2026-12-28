## Singulo 1.0.0-rc3

This Beta for Minecraft 26.1.2 (NeoForge) includes fixes since 1.0.0-rc2. Back up your world before updating. Singulo Arsenal 0.5.1 and Applied Singulo 0.3.1 work only with RC2. If you use either, wait until its RC3-compatible update is available for your Minecraft version and loader, then update them together.

### Crash fix
- Fixed a crash the first time a volumetric plasma glow came into view after joining a world, such as the glow of an armed Black Hole Charge.

### Machines
- The Tidal Spindle now plays its working sound only while it is spinning. With its black hole open but no work under way, you hear a quiet black hole hum instead.
- Jet Forge sounds no longer carry at nearly full volume to players far away. They now fade out within 64 blocks at most, and most within 32 to 48.

### Rendering
- Fixed glow shells missing their bright rim. Medic Android barriers, Ambush Jammer Tower waves and the warning sphere around an armed Black Hole Charge are now clearly visible, and Gravity Lift beams are see-through instead of a solid bright column.
- Fixed glass and water behind a black hole showing through undistorted, on top of the accretion disk. This happened whenever a Tidal Spindle, a wormhole or an android with a glowing weapon was also in view. Glass behind any black hole now bends with the scenery, and glass in front of it stays straight.
- The charge ring under an android is easier to read. It now has a dark track, quarter marks and a start mark that always faces you, so the progress shows on any floor.
- Fixed clouds behind the Last Archivist being drawn over its wings and halo.
- Reduced the CPU work of drawing busy bases. Glow effects, galaxies, Jet Forge jets and hanging tank liquids are now shaped on the GPU. Shader packs keep the previous drawing path.
- Reduced the GPU cost of frames with black holes in view, most of all near Jet Forges and androids with glowing weapons.
