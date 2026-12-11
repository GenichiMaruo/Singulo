# Lens and translucent-terrain composition

On Minecraft 1.20.1 (Forge and NeoForge) with the standard renderer, world lenses can use the same
translucent-terrain capture. Terrain behind the lens is composited before
lensing; nearer terrain is drawn over it with its original alpha. Lens radius,
disk details, Jet Forge cloud ordering and Jet glow ownership are independent.

The running Penrose Reactor opts in via addTerrainBlackHole, and the Genesis
Core's diskless lens (every phase drawn through GenesisCoreRenderer.lens) opts
in via addTerrainLens. Jet Forge keeps its
existing ownership-based cutoff. Other world sources, first-person items, shader
packs, Fabulous and the dedicated android compositor retain their prior paths.
The single resolved translucent color/depth buffer cannot independently separate
overlapping translucent layers. When projected depths differ, the new opt-in
does not override the legacy Jet cutoff or introduce a cutoff in a non-Jet frame.
Audit depth and render-stage differences separately before opting in
more sources. This is not an order-independent transparency implementation.

The standalone LensTerrainDepthCheck under tools/review/lens-terrain-src checks
cutoff selection. For visual regression, put Singulo glass walls and glass
stairs in front of and behind a running Penrose Reactor and a Genesis Core; also check a Jet Forge
alone and both lenses at different depths in the same view.
