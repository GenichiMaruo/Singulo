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

## 1.20.1 development-client check

Compared four stock Forge 47.4.26 cases and five stock NeoForge 47.1.106
cases with White Glass Panel Wall, Android Barrier Glass Wall and a shallow
water trough, in front of or behind the active forge. The rear wall bends
around the lens. The foreground wall stays straight: the beam is visible
through clear slits, while opaque horizontal trim masks it. Stock NeoForge
also passed a cloud-on/lens-on capture with the early cloud draw active.
Both versions saved and exited normally.

The 1.20.1 shader resets blend state during binding, unlike 1.21.1. The
split terrain capture and composite reapply their respective alpha blend
functions after binding, only on the new terrain path. The preliminary dark
pane regression is no longer visible in the final captures.
