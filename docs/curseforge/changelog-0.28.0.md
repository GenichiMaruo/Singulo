## Singulo 0.28.0

### Android construction
- The Construction Station sends your android guards to build a blueprint layer by layer. It can assemble any of the 15 existing Singulo multiblocks or rebuild a structure you recorded, using real materials from the station, adjacent storage or, with Mekanism, a public QIO Dashboard.
- Register machines at the Blueprint Table without spending a controller. You can adjust the cooling tower height and particle accelerator ring size. The table shows a layer-by-layer preview and plays a distinct sound when you write a design.
- Record a structure up to 32 blocks per side with the Construction Scanner. Blueprints keep block states and orientation, but not contents, stored energy or sign text. Guards can rebuild supported furnishings, doors, beds, double slabs, torches, redstone, hoppers, crafters, enclosed water and lava sources, and waterlogged blocks. Unsupported parts are marked for manual placement.
- Rename or copy a blueprint, or preview and adjust its placement before starting. Build mode can clear the site by default, and Excavation can open an entrance to a buried site. Check the preview before starting: cancelling does not restore blocks already removed.
- Repair mode fills eligible empty spots in a blueprint without removing existing blocks. Salvage mode removes matching, recoverable parts from the top down and waits if storage is full. Occupied or charged machines are protected.
- Set 1 to 24 guards per station. Workers share each layer, climb temporary hologram scaffolds with safety rails, and idle cargo drones can airlift materials to upper floors. The station shows each guard's task and which materials are missing.
- Pausing returns unused materials. Cancelling keeps any items that do not fit in storage for their owner. Work progress and reserved materials survive reloads.
- Server owners can tune crew limits, timing, power costs, scaffold speed, airlift capacity and scan cost in the server config.

### Particle accelerator
- Each ring accepts one Accelerator Controller. A second one is refused, and rings that already have several stop until only one remains.
- Attach a Strange Matter Collector to the outside of a completed ring. It recovers one Strange Matter for every eight completed accelerator operations and prevents strangelet leaks while connected. Spare collectors take over when the first is full, and the collector keeps its progress and contents when picked up.

### Other changes
- Work Console: all four route rows fit at the minimum order height, and rebuild results wrap beside their button with the full text on hover.
- With Fancy graphics, clouds behind an android's glowing weapon no longer draw over it. Clouds in front still cover it.
- Guards napping at their post at night now wake up and move to a linked Standby Dock instead of waiting until morning.
