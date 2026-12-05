# Jet Forge cloud ordering (Minecraft 1.21.1)

An unwarped cloud band could draw over the already composited jet. For an active Jet Forge lens, draw ordinary Overworld clouds before the opaque-scene capture. Keep their depth so nearer clouds still cover the jet, and skip the original later draw exactly once. Other lenses, cloud-off, Fabulous, shader packs, and custom dimension effects keep their usual paths.

## Stock NeoForge visual check

- Build one active Jet Forge at y=191; look from (9.5, 200, 139.5), yaw 180 degrees and pitch 4 degrees, toward the forge built from (1.5, 191, 130.5). The distant cloud band no longer cuts across the lens.
- Build another at y=179; look from (9.5, 209, 35.5), yaw 180 degrees and pitch 34 degrees, toward the forge built from (1.5, 179, 2.5). A nearer cloud still covers the intersecting part of the jet. Turning clouds off exposes it.
- Toggle clouds and lensing in the same session. The test also forced the original draw order with both still enabled and asserted that the early draw only occurred in the eligible case. Cloud animation moves between captures, so compare depth order rather than exact pixels at moving boundaries.

Both cases completed with normal save and exit on NeoForge 21.1.256. Fabulous and third-party shader modes have not been validated.
