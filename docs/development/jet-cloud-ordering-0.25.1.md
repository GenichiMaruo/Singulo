# Jet Forge cloud ordering (0.25.1 development)

## Reproduction
- Minecraft 1.20.1, normal (non-Fabulous) Overworld clouds, gravitational lensing on, a Jet Forge actively irradiating near the vanilla cloud plane. Use an isolated test world.
- In the comparison fixture the forge is placed at y=191 after at least 60 ticks. The comparison camera is at x=9.5, y=200, z=11.5 looking north, slightly down. Allow client lighting to settle. Do not place on the first join tick: the unrelated temporary block-darkness effect can hide the cloud comparison.
- Use the same weather, sky light, camera and machine state for cloud-on/lens-on, cloud-off, and cloud-on/lens-off captures. Clouds should stay visible outside the lens and not overwrite its bright jet as an unwarped stripe. Turning the lens off in the same running game should restore the ordinary cloud path.

## Scope and safeguards
- In the standard legacy renderer, vanilla clouds are normally submitted after the opaque-scene lens copy. A later cloud draw can overlay the already resolved jet with its unwarped geometry.
- Only for a queued Jet Forge lens, draw ordinary Overworld clouds before the opaque-scene lens copy and suppress the normal later copy for that frame. Retain cloud depth and restore renderer state; never disable clouds to hide the issue.
- The renderer must have observed the existing later cloud call before enabling the shift. Fabulous, shader packs, custom dimension cloud renderers and frames without a Jet Forge lens keep their existing paths.
- Compared rear-cloud and cloud/lens toggles on live stock Forge and NeoForge 1.20.1.
- In a second live Forge 1.20.1 fixture, place the forge at y=179 and move the camera to x=9.5, y=209, z=35.5 (yaw 180°, pitch 34°). With clouds on, the nearer cloud still covers the part of the jet below its edge. With clouds off, the jet appears across that area. The opaque forge structure stays normally lit in both captures. Cloud animation drifts between captures; use their spatial order as a visual check rather than comparing pixels at the moving boundary.
- Fabulous, replacement renderers, and the different 1.21.1 and 26.1.2 renderers remain unverified. This prototype is not a release.
