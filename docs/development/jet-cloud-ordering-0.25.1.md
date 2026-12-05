# Jet Forge cloud ordering (0.25.1, Minecraft 26.1.2)

In the stock renderer the frame graph runs the cloud pass after the main pass.
An active Jet Forge applies its gravitational lens during the main pass: clouds
therefore used to arrive after its scene copy, and could appear as an unwarped
stripe over the jet. Put the existing vanilla cloud draw before the lens
captures color and depth, and leave the cloud pass in the graph as a fallback.
The draw callback is single-use, so a successful early draw isn't repeated.
Depth still lets nearer clouds cover the jet.

This is restricted to a queued lens owned by a Jet Forge in the standard
Overworld renderer. Cloud-off, custom cloud renderers, shader packs, and
Fabulous' separate cloud target keep their normal ordering.

## Visual check

Use a disposable world and clear weather around noon. Place and activate a
Jet Forge after allowing the chunks around the placement position to load:

- Rear cloud case: place at y=191 with the camera at x=9.5, y=200, z=11.5,
  looking north at pitch 4 degrees. Clouds outside the lens must remain visible.
  An unwarped background cloud must not paint over the jet.
- Foreground case: place using origin x=121.5, y=179, z=50.5 and look north
  and down from x=129.5, y=209, z=83.5 at pitch 34 degrees. At game time
  near 65,000 ticks, this places a vanilla cloud band in front of the forge.
  The cloud attenuates the block silhouette and covers the jet; toggling
  clouds off reveals the jet from the same camera. Ensure the moving cloud
  actually overlaps the jet before judging.
- Compare clouds on/off and lensing on/off at each position. Toggling lensing
  off must restore the ordinary late cloud draw.

Verified both scenes in a live stock NeoForge 26.1.2 development client.
