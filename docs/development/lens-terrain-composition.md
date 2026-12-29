# Lens and translucent-terrain composition

On Minecraft 1.20.1 (Forge and NeoForge) with the standard renderer, world lenses
use the same translucent-terrain capture as the 1.21.1 line.

Minecraft draws translucent terrain (glass, water) after everything a lens can
copy, so terrain behind a lens would stay straight and float over the disk. In
Fast and Fancy graphics Singulo therefore draws that terrain into a separate
color/depth target and composites it in depth order while it applies the lenses.
This works for every world lens, any number of them, with or without glowing
android weapons in view.

## Order within the frame

1. AFTER_BLOCK_ENTITIES: `GravitationalLensing.beforeTranslucent` postpones the
   lenses.
2. `AndroidWeaponTerrainMixin` redirects the translucent layer to the separate
   target (`beginTranslucentTerrain`).
3. AFTER_TRANSLUCENT_BLOCKS: lenses run from the farthest. Just before a lens
   copies the screen, the terrain behind it is blended over the part of the
   screen that lens covers. Light belonging to a Jet Forge or another group does
   the same for the terrain behind it, except where a lens is still to come: there
   only terrain behind that lens may be blended yet.
4. The remaining terrain and the weapon layer are blended per pixel, and the
   terrain depth is written to the main target for particles and clouds.

`LensTerrainCells` splits the screen along the edges of all lens rectangles and
remembers, per cell, how near the terrain has been composited. Each step draws
only the depth range that is still missing, so nothing is blended twice, nothing
has to be erased, and an unchanged cell costs nothing. The number of cells grows
with the square of the lens count, so only the 24 largest lenses split the
screen; glass behind the remaining small ones may stay straight.

## Limits

- The terrain target keeps one color and one depth per pixel. Where glass in
  front of and behind a lens overlaps, the pixel counts as being in front. This is
  not order-independent transparency.
- Fabulous graphics and first-person items keep their own paths.
- Shader packs: Iris writes depth to the main target and finishes compositing before
  AFTER_LEVEL, so all lenses and the glow groups around them are applied there.
  `beforePackTranslucents` keeps the opaque depth. Translucent terrain is already in
  the image: in front of a lens it bends with the background, and the shadow and the
  disk cover it.

## Cost

- The weapon layer is bent by the same lenses. `WeaponArea` records where each
  android's glow is, and a lens with no glow nearby skips that layer, including
  its full-screen copy. The shader skips empty weapon pixels before tracing the
  disk.
- Late glow (`GlowDepth.flush`) never writes depth. It is drawn into a framebuffer
  that pairs the main color with the opaque depth, so no depth is copied.

## Checks

- `tools/review/lensing.gradle` (CI, real GPU client): glass behind one of fifteen
  lenses must not appear at its unbent position; glass beside or in front must.
- `tools/review/lens-terrain-src` (standalone, plain Java): every pixel is blended
  exactly once, and never before a lens behind it.
- By eye: glass in front of and behind a running Penrose Reactor, Genesis Core and
  Jet Forge, with a Tidal Spindle and an android with a glowing weapon in view.
