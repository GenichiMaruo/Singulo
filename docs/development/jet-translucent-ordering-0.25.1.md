# Jet Forge and translucent terrain

The ordinary world lens previously ran before Minecraft's translucent chunk
layer. Clouds are addressed separately. This layer contains water and the
translucent models used by Singulo's glass walls, including White Glass Panel
Wall and Android Barrier Glass Wall.

For an active Jet Forge in the stock Fast/Fancy renderer, use the existing
offscreen terrain buffer. Resolve the background of that layer before taking
the lens's scene copy, then blend the foreground of that layer over the result
with its original alpha and depth. Moving the entire layer ahead of the lens
is not equivalent: it can make a transparent pane block the jet like a solid
wall. The opaque/early path remains in use for Fabulous, shader packs, and
frames that require the separate android weapon compositing path.

Classification uses the retained depth of the translucent terrain pixel and
the nearest owned Jet lens as a plane. It is not order-independent
transparency: a pixel with several blended surfaces can only be classified
using the depth the terrain layer kept. Check overlapping or waterlogged
glass and multiple nearby forges separately.

## Reproduce and compare

1. In a disposable world, hold the camera and time of day still while an
   Accretion Jet Forge is active. Put a strip of Singulo's glass-wall variants
   and a shallow pool behind its lens, overlapping the lens in screen space.
   Compare lens on and off: behind the lens the wall edges and water surface
   should bend; outside its radius they should remain straight.
2. Move a wall and water in front of the jet. The geometry should stay
   unwarped, and the jet should still be visible through a transparent wall.
3. Repeat with foreground/background clouds, and with lens off and no active
   Forge. Do not treat a successful client launch as a visual test.

## Other late draws

- Translucent particles and weather are separate draws after this terrain
  stage (on 1.20.1 all world particles are late). They are not fixed by
  changing the terrain alone; rain and snow also need foreground separation.
- Tripwire and some deferred entity batches are later in the legacy path.
  Ordinary cutout terrain was already in the scene before the lens.
- HUD, targeting/debug indicators and first-person held objects are not
  world data to be warped. The fairy wing's additive light is intentionally
  late so its emission remains visible.

## 1.21.1 development-client check

Verified stock NeoForge 21.1.256 with White Glass Panel Wall, Android Barrier
Glass Wall and water placed in the test view. Switching the lens off made the
rear wall pattern straight. The lens-on capture showed the pattern bending
beside the core. In the foreground scene, pixel samples at x=501, y=282–286
showed the bright jet through a clear slit, while the horizontal wall frames
covered it in the neighboring rows. The lens-on late terrain hook was active
in 398 rear/444 front frames, and inactive in both lens-off cases. The test
saved and exited normally. This is a development client, not a packaged JAR
or a shader/Fabulous compatibility test.
