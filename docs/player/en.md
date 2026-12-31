# Singulo — English Manual

[README](../../README.md) · [日本語](ja.md) · [English](en.md) · [简体中文](zh-cn.md) · [繁體中文](zh-tw.md) · [한국어](ko-kr.md) · [Recipes](../recipes/README.md)

Values use the default settings. A `timeCrystalGrowthTicks=14400` setting kept from before 0.17.0 is preserved; `9600` gives eight minutes.

## What is Singulo?

Singulo is a **technology mod that takes your factory from a small generator to a rotating black hole reactor**. Process materials, supply power and catalysts, build multiblock machines, and unlock increasingly advanced technology.

Exploration is part of that progression. Guarded ruins contain records and damaged components you cannot simply manufacture. Recovering and restoring them opens the next stage of your factory. Late-game devices add gravity manipulation, shields, time acceleration and remote logistics. The final goal is the Genesis Engine, which uses a black hole's power to create a universe.

Superconductivity, particle accelerators, the Casimir effect and Hawking radiation provide the themes. Mechanics and numbers are adapted for gameplay; this is not a complete physical simulation.

## Requirements and installation

- **Minecraft 1.20.1**, with **Forge 47.4.26 or later** or **NeoForge 47.1.106 or later** for that Minecraft version. Pick the JAR that matches your loader. Minecraft runs on Java 17.
- Put the Singulo JAR in `mods/`. Multiplayer needs the mod on both the client and server.
- JEI is optional. Its integration shows machine recipes and multiblock construction information.
- JEI’s + button transfers ingredients from your inventory. On a Precision Assembler it lays out one set of parts and supplies the separate catalyst slot. On other processing machines, Shift-click transfers as many sets as fit. Supply fluids and compressor mass separately.
- Assembling controllers, machines and Mk2/Mk3 gear of stage 3 and above in the Precision Assembler takes 2,000 FE/t at stage 3, 20,000 FE/t at stage 4 and 100,000 FE/t at stage 5. A weaker supply only makes it slower; the energy per item stays the same. Frames, walls, panels and similar parts still take 100 FE/t.
- Singulo supplies energy cables and Fluid Pipes for liquids and gases, so no other mod is needed. Compatible transport mods can provide item pipes.

For building from source, see the [development instructions in the README](../../README.md#開発するには).

## Your first session

1. **Open the handbook.** You receive the Singulo Handbook on your first login. Right-click it and read Stage 1 and Progress for your first goals. In your inventory, hover over a Singulo item and press `H` to open its handbook entry. Use `H` in a crafting table or chest and press `Esc` to return. Stage 1 includes a shopping list and crafting layouts.
2. **Make steel and ceramic.** Craft Steel Blend from iron and coal, then smelt it in a blast furnace. Craft Unfired Ceramic from clay, Nether quartz, bone meal and sand, then fire it in a furnace. Before visiting the Nether, one piece of flint can replace the quartz.
3. **Make circuits and frames.** Steel, ceramic, copper and redstone form the early material base. Check the [recipe gallery](../recipes/README.md) for exact quantities.
4. **Generate and distribute power.** In the Overworld, place a lit campfire against one face of a Thermoelectric Generator and a water source block against another. This produces 20 FE/t without consuming the water. Connect the generator to your machines with Copper Wire. Leave one copper wire between the generator and kiln. A running kiln touching the generator boils the water away. Flowing water cannot cool it.
5. **Build and explore together.** Establish a Kiln, Compressor, Electrolyzer and Archive Terminal. Use an Explorer Compass to find an Observation Post, bring back its records and damaged components, restore them, and work toward your first cooling tower.

Larger temperature differences produce more power, but exceeding the cold source's tolerance consumes or degrades water and ice. Check the generator screen rather than assuming a cold block lasts forever. Magma block + blue ice (about 76 FE/t) and campfire + packed ice (about 55 FE/t) never melt; lava + blue ice gives about 106 FE/t but the ice starts melting within about 40 seconds. Two to four generators running one machine at a time are enough to start.

Cooling tower heat exchange cores and coolant bands can use three packed ice instead of blue ice.

## The five stages

| Stage | Your focus | What it enables |
| --- | --- | --- |
| 1: Startup | Steel, ceramic, circuits and thermoelectric power | Firing, compression, electrolysis, copying records and repairing components |
| 2: Cryogenics | Cooling towers, accelerator rings and Muon Catalysts | Muon-Catalyzed Fusion Reactors, Superconductors, cryogenic turbines, SMES storage, precision assembly and chunk loading |
| 3: Quantum | Research Building salvage and liquid helium | Quantum components, laser cooling, BE Condensate Catalysts, exploration tools and inertial control |
| 4: Temporal | Nihonium frames, Culture Facility salvage and time crystal growth | Degenerate Compactors, exotic matter from C-Cavities, Degenerate Furnaces and Probe Stations |
| 5: Singularity | Defeat the Final Lab guardian and awaken a singularity seed | Penrose reactors, Singularity Cores, shields, time acceleration, gravity tools and wormhole logistics |

After stage 5, awakened rematches, a hidden boss and the final goal, the Genesis Engine, are waiting.

These stages describe the material and technology progression. Unlocking an advancement does not replace the recipes, power supply or components you need.

## Power, logistics and catalysts

Energy is measured in FE. Upgrade from Copper Wire to Superconducting Cable, Topological Wire and the Horizon Bus as your factory grows. Copper loses energy, and the lowest-capacity cable on each route limits its transfer rate. Unrelated branches do not lower that limit; transfers using the same cable share its per-tick capacity. The Horizon Bus has no limit: between Singulo devices it can move more than about 2.1 billion FE per tick (other mods' devices still accept up to about 2.1 billion FE/t each). Only cables that are actually carrying power glow, with a gentle wave running in the direction of flow; the brightness follows the amount of power. Above 100 MFE/t the Horizon Bus is wrapped in a larger glowing sheath, and above 1 GFE/t square frames of light travel along it with the flow.

Spare lower-tier cables feed higher tiers: a crafting table turns 1 Superconducting Wire and 4 Copper Wire into 4 Superconducting Cable, and the Cryogenic Cooling Tower turns 1 Entangled Element and 16 Superconducting Cable into 8 Topological Wire. The Kiln melts 8 Copper Wire back into 2 copper ingots.

Sources nearer to the receiver along the cables supply power first; more distant sources cover the deficit. Equal distances use a stable coordinate order. An empty nearby source or a bottleneck on its route does not block the backup sources. Breaking a cable immediately clears the glow of that wiring.

Ordinary processing machines have a Sides screen for face-specific input, output and auto-ejection. Machines that output two gases, such as the Electrolyzer, let you choose the output faces for each gas. The power button on the right of the screen stops a machine, and machines that can make something from power alone, such as liquid nitrogen in the cooling tower, have a switch to skip those recipes. Multiblocks use shared Multiblock I/O Ports; the Penrose reactor uses its own Extraction Ports. Singulo's cables carry energy, not items or fluids.

Catalysts are consumables placed in dedicated slots. The progression is Muon Catalyst, BE Condensate Catalyst, Time Crystal Catalyst, then Singularity Core. Matching tiers give normal operation. One tier below gives half speed and twice the wear; two or more below cannot run the machine. Higher tiers provide speed and wear bonuses. Depleted catalysts increase power requirements, and insufficient power increases catalyst wear. The Quantum Heat Engine and Degenerate Furnace give 25% of their rated output on a catalyst one tier below. These rules apply to devices running from a catalyst slot; a catalyst listed as a recipe ingredient just uses a fixed count or amount of life and does not change processing speed.

Fusion reactors, Quantum Heat Engines, Degenerate Furnaces and nitrogen-storage Cryogenic Turbines stand by when their energy buffer is nearly full, consume no resources while waiting, and resume below 75%.

Time crystal growth defaults to **9,600 running ticks**, or 8 minutes at 20 TPS. It does not progress in unloaded chunks. Time fields and server configuration can change the effective duration. A weaker supply only takes longer; the total energy and the finished catalyst's life stay the same. Spent catalysts have recycling recipes.

Equipment such as the Core Controller, Singularity Encapsulator, Shield Tower Core and Wormhole Generator Core uses stackable **Time Crystal Modules** from the Precision Assembler. A batch of four cuts two thirds of a fresh crystal's life (30 minutes by default) from the crystal in the catalyst slot; the rest (15 minutes by default) stays usable. Crystals with less than that left cannot be cut. Changing catalyst lifetime settings scales the amount.

### Power and materials

- The Muon-Catalyzed Fusion Reactor is the stage 2 power source: at default settings, 4 kFE/t, 3000 mB of water and one fresh muon catalyst for 10 minutes. It wears catalysts twice as fast, so a used catalyst runs for half its remaining lifetime.
- The Cryogenic Turbine recovers stored power from liquid nitrogen. It does not make net power. Nitrogen costs 250 FE/mB to produce; lava allows up to 90% recovery, capped at 4.5 kFE/t. A height-7 tower draws about 1786 FE/t for nitrogen and keeps progress when power runs short. Other cooling tower processes still use less total power on taller towers.
- **Fluid Pipes** (16 from 6 Copper Ingots and 3 Glass) carry liquids and gases. They connect on their own and send machine outputs to the machines and tanks that use them. One pipe can carry any mix of fluids; machines only receive fluids their recipes use. Tanks do not trade with each other, and pipes do not draw fuel out of turbines or fusion reactors. Next to a water or lava source, a pipe draws from it only while receivers have room for 1,000 mB (this removes that source, so use water sources that refill from two or more neighbors). A machine's Sides settings decide which faces take part; connect multiblocks through their ports.
- **Pipe tiers**: Fluid Pipe (stage 1) carries 2,000 mB per tick, Vacuum-Jacketed Pipe (stage 2) 32,000 mB, Superfluid Conduit (stage 4) 512,000 mB, and Horizon Duct (stage 5) has no limit. Different tiers connect; the amount is set by the narrowest part of the route between two ports, and flows sharing a stretch share its capacity. While fluid flows you can see it and its direction through the windows and clear tubes. Unbranched runs are handled as one stretch, so long networks stay light.
- Fluid Canisters carry 1000 mB of liquids or gases. Coolant Cartridges carry 100 mB of nitrogen and return empty when poured into a machine. Precision Assembler recipes consume the container too.
- Crush tuff for zinc and collect bismuth as a by-product of raw copper refining. Fuse them into nihonium in a ring of side 16 or more. Plates and frames are used in stage 4 and 5 machines and parts. Meteoric iron also goes into magnetic shields, Magnetic Bottles and Gyro Drives.
- Limestone powder replaces bone meal, and carbon dust replaces coal. One piece of flint can replace quartz in Unfired Ceramic; zinc phosphor provides glowstone dust. In the Kiln, 250 mB oxygen, 2 iron and 1 coal or carbon dust make 2 steel. The Peltier Cooler freezes 1000 mB water into 1 ice.
- The Hydrogen Fuel Cell stores and returns energy, rather than producing a surplus: it uses hydrogen and oxygen at 2:1 and returns 4.8 FE/mB of hydrogen, up to 240 FE/t, at default settings.
- In the Time Crystal Incubator, both catalyst growth and the time processing of coal, mossy cobblestone and oxidized copper run at a speed proportional to the power supplied.


## Building multiblocks

Place the controller and **right-click it with a Holo Projector**. Follow the projected shape and missing-material list: fill cyan positions and clear red obstructions. Sneak-use the projector to cycle the size of adjustable structures. Once assembled, right-clicking a component can open the controller screen too.

| Machine | Footprint and key conditions |
| --- | --- |
| Cryogenic Cooling Tower | 5×5, 7–15 blocks high, with a narrow waist. Liquid helium requires height 10 or greater |
| Particle Accelerator | Horizontal square ring with 8–32 blocks per side. Place magnets at all corners and along at least a quarter of the perimeter. Only one controller may touch each ring, inside or out. |
| Degenerate Compactor | Closed 5×5×5 press |
| C-Cavity | 5×5×5 vessel with facing mirror plates inside the top and bottom |
| Degenerate Furnace | 5×5×7 furnace, 5 MFE/t from Lv2 compressed blocks and a Time Crystal Catalyst (1.25 MFE/t on BE catalysts) |
| Penrose Reactor | Three orthogonal rings within 13×13×13; radius 6, controller five blocks below the center |
| Event Horizon Shield Tower | 5×5, nine blocks high |
| T-Cylinder | 5×5×9; its field accelerates supported machine processing |
| Wormhole Generator | Spherical structure within 5×5×5 |
| Accretion Jet Forge | Long 44×16×15 facility: exhaust cup, core, three collimator rings and irradiation chamber in a line. Foundation blocks accept common ports |
| Suspension Reservoir | 7×9×7. Holds 16,000,000 mB of one fluid |
| Nuclear Pasta Accumulator | 7×9×7. Stores 8 TFE, with input and output of up to 2 GFE/t each |
| Tidal Spindle | 7×8×15. Supply a Singularity Seed and 10 GFE to start the core. At 20 MFE/t it spins four Tidal Filaments per minute of processing. Once the core is formed it can also stretch vanilla materials from its left slot at 1 MFE/t without coolant: Wool → 4 String, Iron Ingot → 2 Chains, 4 Blaze Powder → Blaze Rod, Leather → Phantom Membrane, Stone → 2 Pointed Dripstone |

The outer dimensions are only a starting point. Frames, windows, internal components and required air spaces must also match. Shared I/O Ports replace designated panels, not arbitrary components. Accelerator ports sit on either side of its controller. Reactor Extraction Ports replace ring shell blocks: the six ring intersections use Gyro Drives, while the twelve diagonal positions use **Reactor Stabilizer Coils**.

At stage 4, place a **Strange Matter Collector** against the outside of a completed accelerator ring at the same height. It prevents strangelet leaks and collects one Strange Matter block every eight completed processing runs. Inside or diagonally beside a corner, it cannot connect. Only one collector counts each run. Spares take over when one fills up. Even when all are full, they prevent leaks. Item pipes can extract the output.

Structure parts also require the controller's stage. Particle Accelerator tubes use Superconducting Wire; Degenerate Compactor, C-Cavity and Degenerate Furnace parts need a BE Condensate Catalyst in the Precision Assembler's catalyst slot; P-Reactor, Shield Tower, T-Cylinder, Wormhole Generator and Genesis Engine parts need a Time Crystal Catalyst. Each craft uses 1/48 of the catalyst's lifetime and the rest stays in the catalyst. Parts you have already placed keep working.

### Building with androids

The steps below use the default server settings. The station shows the current crew limit and airlift costs. The scanner shows the energy needed for the selected volume.

At stage 3, make a **Construction Station**, a **Blueprint Table** and a **Construction Scanner** in a Precision Assembler, and a **Blank Blueprint** at a crafting table. The station recruits its owner's idle androids within 16 blocks. Enable work on the androids. They need no special tools. New stations default to four androids. Stations from older saves without a crew setting keep their limit of three.

1. Place the station on level ground. As you face the front, the light shaft is immediately to the right. The first block behind the station is for scaffolding and the structure starts at the second block. Unless you use Dig, leave the shaft open above and allow one block of clearance around the structure.
2. Write a machine design to your **Blank Blueprint** at a Blueprint Table, or record your own build with a Construction Scanner. **Sneak-right-click the station with the completed blueprint** to preview the site.
   - For a machine, **insert the blueprint into the Blueprint Table** and click a controller in your inventory. Hold the controller when opening the table to select it automatically.
   - Adjust the cooling tower height from 7 to 15 or the accelerator side length from 8 to 32 in one-block steps. Fixed sizes cannot be changed. The gold square marks the controller. Click the layer number to return to that layer. Use − and + for single steps and the outer arrows for the minimum and maximum.
   - Press **Create plan** to write the machine type and size, then take out the blueprint. You keep the controller. Supply all parts, including the controller, when you build. If the blueprint also has a saved build, right-click in the air with no area selected to restore that build.
3. Supply power and insert the blueprint. The preview appears automatically and stays visible when you close the screen. Before starting, use **◀ / ▶** to move the site one block left or right as you face the station. Zero is the center. Positive numbers move the site to the right. Movement stops when the edge of the structure lines up with the station.
   Stock the 18 slots or place storage against the station. Androids use parts in the station first, then take parts directly from adjacent storage.
   - Before starting, click the gear on the right to **edit the blueprint**. A blank name restores the default. **Copy** writes the name and design to one blank blueprint in your inventory. The bottom of the plan faces the station. **Rotate** turns it 90° clockwise. You can also **Mirror** a recorded build or an accelerator. Moving, rotating or mirroring the design resets Build to **Clear on and Dig off** and switches Dismantle back to Build. Repair stays selected and removes nothing.
   - Click **Materials and jobs** on the right to see the parts list and progress. Choose **Repair** in the list to fill only empty spaces in the design. **Dismantle** recovers eligible parts that matched the design when you selected the mode, starting at the top. Cancelling does not restore removed blocks.
4. **Clear is on by default.** It **breaks terrain and existing building blocks** within the structure, including spaces the plan leaves empty. To keep existing blocks, turn off Clear after setting the position and orientation.
   - **Shift-click Clear** to enable **Dig**. This also clears a **one-block perimeter and two layers above the roof**. The **shaft to the right of the station** is cleared from the bottom layer through two blocks above the roof. Check the yellow outline before starting. Click Dig again to turn off both modes.
   - Check how many blocks will be removed and how many are excluded. Androids set up scaffolding and clear one layer at a time from the top down, then start building automatically. Clearing, digging and dismantling send recovered blocks to adjacent storage first, then to the station. If both are full, androids wait for space before breaking the block.
   - Androids can recover standard structural parts, Accelerator Tubes and Focusing Magnets. Cooling Tower and Accelerator Controllers must be empty, idle and at their default settings. Clearing leaves matching blocks, containers, other machines and special parts such as ports in place.
5. Before starting or while paused, use **−** and **+** below the crew list to set the limit to **1–24 androids**. Use **Auto** to call idle androids or **Select** to pick androids by name, then press **Start**.
   - Scroll the list with the mouse wheel or the scrollbar on the right. To lower the limit below the number selected, click names to deselect androids first.
   - Androids build from the bottom up on temporary hologram scaffolding. Placing a block costs 200 FE. Drones airlift parts for the current upper level, excluding parts already placed or carried by androids. Each trip costs 1,000 FE and carries up to 256 parts across all types. Extra parts follow on later trips. A green crate marks the delivery at the staging area. Without a drone, the androids carry parts themselves.
6. If work stops, check the screen for missing parts and the location of any obstruction. Press Pause to have androids return materials at the pickup point. If storage is full, they wait for space. After they return, you can change the crew and press Resume. To remove the blueprint, press Cancel and wait for the androids to leave. Placed blocks remain.
   Canceling a build or unassigning an android returns materials to their original storage first, then to the station. Any remainder is held for the owner and returned automatically when they have inventory space.

Each android picks an open spot and places nearby blocks in succession. If a spot is blocked, androids work elsewhere, even in another android’s section. They carry parts for the next level and rise one block with the scaffold.

Black and yellow stripes and glowing rails mark the edge of the scaffold. The only opening is at the light shaft. Androids that fall use the shaft to return to the work level and resume building. During construction, translucent panels two blocks high mark the base of the perimeter. You can walk through them.

#### Save and rebuild your own structure

1. Use a blueprint to **sneak-right-click** two diagonally opposite corners. To select the table, station or scanner itself, hold the blueprint in your off hand and leave your main hand empty. Choose both corners in the same dimension, up to **32 blocks per axis**. The outline locks after the second corner. Sneak-right-click again to change it, or sneak-use the blueprint in the air with your main hand to cancel.
2. Place the Construction Scanner **outside the selection, within two blocks of the nearest selected cell**. Measure straight-line distance, including vertical and diagonal offsets. Charge it with **width × height × depth × 10 FE**, counting air. Open the scanner and **insert the blueprint you used to mark the area**.
   - Scroll or use the up and down arrows to preview layers, then press **Start scan**. The scanner reads from the bottom up, taking 0.5 seconds and spending one layer of energy at a time.
   - Switch between the selection and your previous build to compare them. The scanner always reads the selected area. Click the layer number during a scan to follow the current layer automatically.
   - You can close the screen. Stay **within 8 blocks of the scanner** while it works. If the scan stops or fails, the blueprint stays in the scanner with your selection and previous build intact.
3. Take out the blueprint when the scan finishes. The direction you faced when picking the first corner will point out the back of the station. Sneak-use the blueprint in the air to rotate the build 90° at a time.
4. Insert the blueprint into the station. Check the preview and use the arrows to adjust its position. Supply parts and power, check the Clear setting and press Start.

The scanner records every block type except air. Contents, stored energy and machine settings stay with the original. Compatible containers and machines start empty with default settings.

- Double slabs need two slabs. A complete door or bed uses one item for both halves. Torches and redstone dust need permanent support.
- Enclose the bottom and sides of a pool with solid blocks so androids can place adjacent water sources and waterlogged slabs, stairs and fences. Temporary scaffolds do not count. Androids place the blocks first, then fill from the edge with water buckets and return the empty buckets. Cells that become sources naturally need no bucket. For lava, supply a lava bucket and enclose a single source on all four sides and underneath.
- Gold cells in the scan remain on the blueprint for manual work. Finish open pools, flowing liquids, adjacent lava sources and incomplete doors or beds at the marked positions after the androids return.

### Open-pit mining with androids

The steps below use the default server settings. Craft an **Open-Pit Mining Station** at a Precision Assembler at stage 3. Androids dig down from the surface across an area of up to **80×80 blocks**, the size of 5×5 chunks.

1. Place the station on level ground. Androids use the first block behind it as their gate and the pit starts at the second block. Keep the air above the gate clear.
2. Set the width, length, depth, step and shift on the screen. Click to change a value by 8 or Shift-click to change it by 1. The barrier of light with yellow and black stripes marks the area in the world and the diagram on the right shows a cross-section. Step sets how far the walls move inward every 4 layers. Use 0 for vertical walls.
   - **All terrain and builds inside the frame are removed**, including hills and trees up to 32 blocks above the floor. Containers, machines, bedrock and protected blocks are left in place.
3. Supply power, place storage against the station and press **Start**. Idle androids within 16 blocks join in if work is enabled. Each block costs 100 FE. Mined blocks go to adjacent storage first, then to the output slots. If both are full, androids wait for space before breaking the next block.
4. Androids lay temporary scaffolds under the layer they are working on and remove the ground one layer at a time. Hills above the station are cut down the same way. A lift of light connects the gate to layers above or below it, and the scaffolds vanish when the work ends. Every 4 layers, the station drains water and lava inside the area and seals fluids around the edge with cobblestone before digging. A Mining Upgrade on an android applies its enchantments, such as Fortune.
5. The pit's chunks stay loaded while work is running, so mining continues when you leave. After a pause, cancel or finish, the chunks are released once the androids have left the pit.

Open-Pit Mining Stations and Construction Stations hold up to 6 **modules**. An **Android Wireless Power Module** charges the assigned androids from the station. In an open pit, androids no longer leave to recharge. Each **Mining Speed Module** makes mining, clearing and dismantling 50% faster and raises the power per block by 25%.

Three modules only fit an Open-Pit Mining Station, one of each:

- **Antigravity Module**: androids dig four layers at a time in flight, without scaffolds. It needs heavy stage 4 materials.
- **Discard Filter Module**: throws away cobblestone, dirt and similar blocks instead of storing them. Right-click with it in hand, or use the tab on the right of the station screen, to open its settings. Switch between a **blacklist** of items to discard and a **whitelist** of the only items to keep.
- **Mass Pellet Conversion Module**: an upgrade crafted from a Discard Filter Module. Instead of throwing the chosen items away, it turns them into Mass Pellets at the same rate as the Compressor. It inherits the settings of the filter used to craft it. Items without mass are discarded. A station cannot hold this and a Discard Filter Module together.
- **Ore Extraction Module**: leaves the ground in place and pulls only the ores to the surface. Each ore takes 4 times the time and 10 times the power, and the gap is filled with the surrounding stone.

## Exploring ruins

| Ruin | Important salvage and purpose |
| --- | --- |
| Observation Post | Observation Logs and Degraded Control Units for superconducting and muon technology |
| Research Building | Quantum Data Fragments and Degraded Cold Atom Traps for quantum technology |
| Culture Facility | Culture Data and Degraded Time Crystal Seeds for temporal technology and exotic matter |
| Underground Android Laboratory | Tune the compass at the Research Building to find the main shaft. The Foundry Overseer guards a cache with Precision Actuators and Android Kits |
| Final Lab | The Horizon Warden guards the cache and drops Exotic Matter and H-Condensate. Degraded Anomaly Samples replenish. A Dormant Singularity Seed appears only the first time each cache is opened |
| Sunken Reactor Sector | A dead second reactor: exotic matter, Jet Condensate and H-Condensate, guarded by the Ergosphere Leviathan |
| Android Hangar | Found by calibrating the compass at the Underground Android Laboratory. Guarded by the Nine Tails, which drops Fusion Circuits (for memory upgrades) and sometimes a Portable Jammer |

Only the Observation Post stands on the surface; the Research Building is buried shallow underground, the Culture Facility deep underground, the Final Lab deeper still, and the Sunken Reactor Sector below it (around Y −60 to −54). The Explorer Compass starts out finding only Observation Posts. Sneak-use it on the cache of a ruin you have cleared (opened yourself) to tune it for the next ruin; sneak-use it in the air to switch between the ruins it can find. Operators can place a ruin with `/singulo ruin <ruin> [pos]`. Gravitational Wave Detectors and Neutrino Scanners provide further exploration support. After a cache is emptied, contents replenish by default after seven in-game days for Observation Posts, Research Buildings and Underground Android Laboratories, or fourteen for Culture Facilities, Final Labs and Sunken Reactor Sectors.

**Antechambers:** in the Final Lab and the Sunken Reactor Sector, a bulkhead seals the boss room. Start every **Ruin Relay** at the end of each wing to open it; until then the guardian will not wake. The Final Lab has three wings: a gravity gradient test hall of platforms over lift and heavy fields, a time-field corridor of alternating slow and fast zones, and a loading hangar guarded by the Containment Hauler. The Sunken Reactor Sector has four: an outer ring whose floor keeps carrying you back toward the entrance (each section stops once its brake is pulled), flooded coolant lines you swim through to open the drain valve, an extraction tower that charges from items and enemies dropped into its vortex pit, and a workshop guarded by the Rogue Hull Repairer. Pressure-glass viewing windows ring both boss rooms: look in from the observation gallery around the Final Lab dome, or from the outer ring of the Sunken Reactor Sector. A relay cannot be started while security drones or ruin androids remain nearby. Breaking into a boss room before every relay runs sets off an alarm: the lights turn red and a purge-mode guardian with 20× health and no reward appears. The bulkhead opens so you can evacuate, and it seals again once you are out. A bulkhead opened by the relays stays open, so rematches can head straight for the boss room.

**Android Hangar:** calibrate the compass at the Underground Android Laboratory cache to find this ruin even deeper underground (its cache refills in 14 days, and probes do not fly there). Climb down the collapsed lift shaft into the antechamber and start every relay at the back of the assembly line, parts store and hangar control room to open the bulkhead to the launch deck. While you fight the Nine Tails on the deck, a force field seals it until the fight ends. Androids you bring are jammed (they take no damage while stopped and start again once the fight is over). The Nine Tails drops Fusion Circuits and Precision Actuators, and sometimes a **Portable Jammer**, which stops nearby ruin androids and security drones for 2 to 10 seconds using power. Use an **Awakened Fusion Core** from the Singularity Encapsulator on the guardian core to fight the awakened Nine Tails.

Every ruin hides a **sealed container** that opens only with the key of the next stage (magnetic, quantum, temporal, then singularity). Keys are made in the Precision Assembler and used up each time. Inside are materials, coloured lamps and sometimes a rare item for that tier: the Overclock Chip, Gravity Boots, Catalyst Stabilizer or Dimensional Pocket. Breaking a sealed container destroys its contents. Once you reach a stage you can craft its container yourself, and sneak-use a key on it to seal it.

A loaded Singularity Core also unlocks Research Building collection. At the matching tier, a probe visits one site in five minutes. Cooldown and full-output waiting consume no resources, and overflow cargo is saved. A Probe Station only visits ruins a player has discovered by opening their caches. With default settings, the stage 4 station automates Observation Posts. Culture Facilities, Final Labs and Sunken Reactor Sectors always require manual exploration. Decode Crystal Memories in the Archive Terminal and read the decoded items to add ancient stories to your handbook.

**Facility Reconstructor:** Rebuilds a facility generated by an older version as the current one. Craft it from a Block of Copper, a Diamond, a Precision Actuator and a Crystal Memory, then use it on the core of a facility whose boss has been defeated and whose vault is unsealed (the Observation Post is not eligible). The first use shows the area that will be overwritten and a warning; sneak and use it on the same block again within 30 seconds to proceed. Terrain, blocks, builds and containers in that area are overwritten and cannot be restored, so **back up the world first**. The vault's contents are kept. By default only the owner of a single-player world or a server operator can run it, every chunk in the area must be loaded, and no other player may be inside. Each site can be rebuilt once. The server settings `recipeEnabled` and `multiplayerAccess` (`admins_only`, `everyone` or `disabled`) under `[facilityReconstruction]` control it.

**Facility Imprinter:** If you explored with an older version and then updated the mod, newer facilities cannot generate where they belonged, because that land already exists. A Facility Imprinter creates such a facility once, at the spot where the current version would have placed it. Make one per stage on a Precision Assembler; from Stage 3 on, each is made from the stage below (Stage 2: Research Building; Stage 3: Culture Facility and Underground Android Laboratory; Stage 4: Final Lab and Android Hangar; Stage 5: Sunken Reactor Sector; each also covers the earlier ones); the color shows the stage. Sneak-use it in the air to choose the facility, and use it in the air to search for a nearby missing spot (within 1024 blocks): it shows the coordinates, and a light pillar stands there while you hold it. Use it on a block within 4 blocks of the pillar to see the area it would overwrite in red, then sneak-use it again within 30 seconds to create the facility. The terrain, builds and inventories in the area are overwritten and cannot be restored. **Back up the world first.** It works only when every chunk of the area is loaded, no other player is inside and nothing there is spawn-protected or shielded. The same players as for the Facility Reconstructor may use it (`multiplayerAccess`), and each spot works once.

## Androids

Every ruin has **Ruin Android Fabricators** against its walls. When a survival player comes near, a fabricator prints two or three androids of its kind onto its bed, built up from the feet, and sends them out. Defeat the whole wave for a 50% chance that a **compact crystal memory** of that design appears on the fabricator (which then rests for a day).

| Kind | Main moves |
| --- | --- |
| Blade Android "Lumina" | Dash slash with afterimages, pillars of light from the floor (leave the warning rings), spin slash |
| Whip Android "Verna" | A lash reaching about 6 blocks, a bind that pulls you in, a shockwave along the floor (jump it) |
| Saber Android "Soleil" | Lunging thrust, a sweep whose blade stretches, a flying crescent slash. Raises a light shield when hit and counters if you keep striking |

The Underground Android Laboratory also has two prototypes. Foundry summons the axe-wielding Alma and Nox, who attacks with floating bits.

**Rarer designs:** six more kinds can be printed once you find their memories. Some memories are the reward of a particular challenge, and the game only hints at the others.

| Kind | Role |
| --- | --- |
| Medic Android "Melisse" | Repairs androids with the same owner and shields allies in danger. Her memory comes from base defenses (below) |
| Shift Android "Renard" | Switches between a blade, a lance and a cannon to suit the distance. Her memory is in the Android Hangar's cache the first time you open it |
| Gunner Android "Ciel" | Long-range shots and a piercing railgun |
| Katana Android "Rouge" | Fast sword strikes that cut straight through enemies |
| Spark Android "Eclair" | Lightning that jumps between enemies, and power for androids nearby |
| Scythe Android "Eclipse" | Gathers enemies into one place. With three of your androids of different kinds nearby, it can lead a joint finisher |

Androids run on charge and run out after about ten big moves. They return to a nearby fabricator, unfold a solar panel under the open daytime sky, or sit down at night or indoors to recharge (fabricator 5 s, solar 10 s, sitting 14 s). They do not attack while charging.

**Your own androids:** make an **Android Assembly Station** and android kits in the stage 2 Precision Assembler. Put a compact crystal memory (never used up) and kits (one per print) in the station and supply power, and it prints one android on top. Most android types cost 40,000 FE per print. A Factory Print Unit halves the printing cost for all types. If it falls, the station prints it again while kits last.

- Androids target hostile mobs, including ruin androids and security drones. They ignore bosses.
- Modes: Guard (by the station), Wander (within 16 blocks), Follow (accompanies the selected player) and Patrol (walks a set route). Below its return health it goes back to the station and repairs and recharges in 5 s.
- While following, if you carry an **Android Wireless Charger** (30 refills when full), it recharges as it walks beside you.
- While following, choose "Just follow" (never fights) or "Escort" (fights nearby enemies), in the station or by clicking the mode tag in the android screen.
- Register at least one player on a **Shield Permit** and put it in the station. Only the owner and registered players can then open the station and android screens. Androids treat other Survival and Adventure players as intruders, and both sides can hurt each other. You can also choose whether it follows the owner or one of the registered players. Players on the owner's vanilla team (/team) can use them without being registered; the same goes for work consoles, drone stations and drone ports. The server setting `shareWithTeam` turns this off.
- Right-click an android to open its inventory: **Self-Repair Kits** (one restores half its health when it gets hurt) and an **Android Armor Plate** that takes armor enchantments.
- **Higher-tier chargers and armor:** The Android Wireless Charger and Android Armor Plate come in Mk2 (stage 3) and Mk3 (stage 5), each made on the Precision Assembler from the tier below; stored power, enchantments and names carry over. The Mk2 charger holds 150 refills, charges twice as fast and reaches 8 blocks; the Mk3 holds 800, charges four times as fast and reaches 16 blocks. If you carry several, the highest tier that still has power is used. While you carry a Mk3, your own androids within 16 blocks whose charge drops below half are recharged without stopping their work or fight. The Mk2 plate gives +10 armor and +4 toughness, the Mk3 +12 and +6, and both add knockback resistance. The Mk3 does not burn. Androids with a Mk2 or Mk3 plate show a glowing energy shield.
- **Weapon modules:** On the android's screen, the slot to the right of the armor plate takes one weapon module. The Android Assembly Station and the Portable Android Printer have the same slot and fit the module to the androids they print. The **Output Amplifier** multiplies the damage of every move by 1.3 (Mk2 1.6, Mk3 2.0) and accepts sword enchantments (Sharpness, Smite, Bane of Arthropods, Fire Aspect, Knockback and Looting). A Mk1 Output Amplifier can be rebuilt on the Precision Assembler into a specialised module, losing its enchantments: **Heavy Strike Module** (signature moves ×2.2), **Rapid Strike Module** (move cooldowns ×0.75), **Drain Module** (heals 10% of the damage dealt), **Piercing Module** (ignores 40% of the target's armor), **Frost Module** (Slowness II for 2 seconds on hit) and **Warden Breaker Module** (the android fights bosses and deals ×1.8 damage to them).
- **Upgrades:** a **Production Upgrade** in the station lets it print up to two androids (only one charges on top at a time; the other waits beside it). On the android's "Gear and inventory" page (the button left of its name) you can fit **Battery Upgrades** (+50% charge each, up to two), a **Backpack Upgrade** (three tiers: +12, +18 or +24 inventory slots; each tier is made from the one below) and a **Mining Upgrade** (for mining work; takes pickaxe enchantments). Androids carry 5 slots of items, more with a backpack.
- **Work automation:** an **Android Work Console** uses the chests next to it as the stockpile (add **Supply Ports** for more; with Mekanism, the back of a linked QIO Dashboard placed against it works like a chest). Link **Recipe Racks** to it with a **Work Location Card**. Put **Recipe Cards** recorded in the console's Record tab in a rack row, with a Work Location Card holding a crafting table, and you can order them at the console. Finished items go to the console's outbox or a named **Delivery Port**. Orders need every material in stock, and intermediate materials are crafted automatically.
- **After updating to 1.0.0:** 26 machines and parts of stage 3 and above moved from the crafting table to the Precision Assembler, and the Motion Detection Camera now uses an observer instead of a sculk sensor. Recipe Cards recorded earlier for these items are rewritten to the current recipe while they sit in a Recipe Rack, so there is no need to record them again. To order the items that moved to the Precision Assembler, put a Work Location Card holding one on the left of a row in a linked Recipe Rack.
- **Precision Assembler recipes:** in the **Assembler** mode of the Record tab, place patterns on the same board and catalyst slot as the real machine, and the product is worked out for you (JEI's + button lays out the whole recipe). Assembler cards you recorded earlier in Processing mode keep working.
- **Processing, procedures and mining:** the **Processing** mode of the Record tab records what goes into a furnace or machine (with counts) and what comes out (byproducts too); androids put it in from above and take it out from below (JEI's + button works here too). The **Procedure** mode writes insert, extract and mine steps onto a **Procedure Card**, which keeps the places on the card. Androids with a **Mining Upgrade** dig the blocks in an area until they have enough (like a diamond pickaxe, with the upgrade's enchantments). An **Android Workbench** crafts four times as fast as a vanilla crafting table. Androids can share an order. If mining and felling are separate steps, you can choose a miner and a feller. Each step needs one android with all the equipment and carrying capacity it requires.
- **Saved orders and progress:** switch the button when confirming an order to **save** it instead (up to 16): **Keep in stock** (orders automatically whenever the stockpile drops below the amount), **Once per signal** (orders each time the console receives a redstone pulse) or **Keep stock while powered**. If materials are short, it waits until they are in stock. A comparator reads 15 from the console while an order is running. Click a running order to see each step's progress and what every android is doing (an icon also floats over their heads; it can be turned off in the config).
- **Fighting back and greetings:** an android attacked while working fights back against that attacker only, then resumes where it stopped. It waves when you come back after a while, gives a small raised hand or a tilt of the head to fellow androids it meets again, and gives a little nod when it delivers.
- **Free time:** an android standing idle now and then stretches, yawns or straightens its outfit. Near its station it may also hum and dance (next to a playing jukebox if there is one), pet a small animal, read a hologram, play rock-paper-scissors with another android, or throw snowballs with one in the snow. It stops at once when there is an enemy or work to do. The snowballs do no damage and do not change the terrain.
- **Farming and using blocks:** procedure cards can also harvest (pick crops and replant), fell (cut whole trees and replant; needs a **Felling Upgrade**), farm (till soil and plant seeds, or give bone meal; needs a **Farming Upgrade**), fish (fish in an area of water; needs a **Fishing Upgrade**), breed, shear, milk, cull, and use blocks (levers on/off, buttons, doors).
- **When an android stops:** the reason (station out of power, destination unreachable, missing materials, protected block, nothing to work on in the area, storage full) appears in red in the android screen's speech bubble and in the Work Console's order details. With **Survey Glasses** on, a barrier icon floats over its head.
- **Programs:** use a **Program Card** in hand to write what an android does in a Python-like language (if, while, for, def, lists). Set the station mode to Code and insert the card and Work Location Cards for places (their anvil names, or p1 to p8); the androids of the station follow it. They act with `go`, `take`, `put`, `use`, `mine` and `wait`, check things with `count`, `count_at`, `block`, `redstone` and more, and message the owner with `say`. Errors show their line and reason in the editor and on the station. Places must be within 64 blocks of the station.
- **Controller displays:** a Factory Controller program can set a Status Lamp with `set_lamp(p, "warn")` (`"off"`, `"stop"`, `"idle"`, `"run"` or `"warn"`) and write a Hologram Sign label, status and note line with `set_sign(p, "Reactor", "run", "FE 80%")`, even with no device behind it. The display stays until the program passes `"auto"` or someone sneak-uses the block empty-handed. The Factory dashboard example in the editor shows how.
- **Upgrades:** the **Android Memory Upgrade Bench** upgrades a Compact Crystal Memory one level at a time (health, attack and speed up to three times each, the weapon modification two or three times depending on the kind, six levels in all). It takes Fusion Circuits, Precision Actuators (plus a Collapsar Ingot from level 4) and power. Printing from an upgraded memory needs an **Improved Android Kit** for levels 1 to 3 or a **Collapsar Android Kit** for levels 4 to 6. Upgraded androids have glowing gauntlet and shoulder trims, and lights on the right shoulder show the level.
- **Liquids and gases:** androids with a **Tank Upgrade** (two tanks of 32,000 mB) take liquids and gases from tanks next to supply ports and carry them to machines. Click a pattern slot with a bucket or other container, or use JEI's + button, to place a fluid in processing or procedure mode.
- **Decorations:** the third page of the android screen has six slots, all usable at once: head (ribbon, hair flower, beret, headdress, cat ear headband, witch hat, straw hat, hair extension, diamond tiara, headphones, bunny ear headband, orbit ring, astronaut helmet, mini top hat, casquette, and headbands with deer antlers, dragon horns, imp horns, or floppy dog, bear or fox ears), face (glasses, monocle, diamond earrings, glowing visor, heart glasses, fox mask, lollipop), neck/back (cape, scarf, fairy wings, necktie, diamond necklace, mechanical wings, bell choker, wind-up key, shoulder chick, starry capelet, ruffled collar), waist (waist ribbon, apron, diamond brooch, cat tail, tool pouch, bunny tail, test tube belt, strawberry pochette, fox tail, curly dog tail, imp tail, dragon tail), hand (paperback, bouquet, teacup, umbrella, lantern, broom, teddy bear, bottled black hole, sheep hug pillow) and outfit (long uniform skirt, classic maid dress, sailor uniform, hakama, lab coat, mechanic overalls, hoodie and shorts, starry dress, stage outfit, harlequin doll dress, fluffy winter coat, fluffy loungewear, down jacket and denim shorts, cardigan and plaid miniskirt, slouchy sweater). Hand items are held only while idle. Outfits only change the look and work together with armor plates and backpacks. Hair extensions (ponytail, twin tails) take the android's own hair color; dyeing them changes the hair tie. Fill an **RGB Dye Station** with red, green, blue, white and black dyes to dye them any color you pick on its color wheel (the ink used depends on the color). Except for the teacup, they are made at the **Android Tailoring Table**, not on a crafting table, and can be dyed. Pick one from its list to lay out the materials and see it worn in the mirror. Sneak-use **Survey Glasses** or Glasses to set how high they sit, up to 4 pixels up or down (others see the same height).
- The station has a refill slot (tops up repair kits automatically) and an upgrade slot (a **Transfer Upgrade** passes a fallen android's inventory to the next one), and hoppers can insert into it.
- Name your android in the station or android screen, and read its health with a comparator. If the station is broken, Link the android to a new one.

**Android glass:** Barrier Glass (only androids cannot pass) and Gate Glass (only androids can pass), each in a plain kind that joins with its neighbours and a patterned kind.

### Base defense

From stage 2 you can call a strike force from the ruins to your base and hold it off for rewards. It never starts on its own.

1. Put a **Lure Catalyst** (stages 2 to 5) in a **Lure Beacon** and press Start. The first wave comes after 5 seconds, then a new one every minute, each stronger than the last. A commander leads every fifth wave.
2. The force lands 90 to 110 blocks away and heads for the beacon. If the beacon's integrity runs out, the defense ends. The beacon itself is not destroyed, and you keep the rewards you have earned.
3. Every wave you hold adds rewards to the beacon. There is no last wave, so retreat from the screen whenever you like.

- **Enemies break blocks**, including machines and containers, inside the breakable zone (radius 16 to 48 blocks, set on the beacon screen). A separate defense site is safer than your factory. Defeat whoever took a block to get it back with its contents. Blue marks show where blocks were, and androids linked to a Work Console can put them back.
- Your androids go out to meet the force. You can turn this off for each one with the crosshair button on its screen.
- Rewards include **Tactical Composite** for Mk2 and Mk3 android gear and specialised modules, and four rare materials for Particle Beam Turrets, Ambush Jammer Towers, Anti-Air Laser Towers, Self-Repairing Armor Walls and Gravity Well Traps.
- Defeat a commander at wave 10 or later to earn one memory of the Medic Android "Melisse" per defense.
- **High-Threat Lure Catalysts** call a tougher force for better rewards. The server settings `raidBlockBreaking` and `raidBreakOtherModContents` control block breaking.

## Drone delivery

A **Drone Station** prints cargo drones that carry crates between **Drone Ports**. Each port lists destinations of the same kind and owner. For cross-dimensional routes, see “Using Collapsar” below.

- **Getting drones**: defeating a whole wave from a ruin Guard Dock sometimes drops a **Drone Crystal Memory**. Put the memory (not used up) and **Drone Kits** (one per drone) in a station and give it power to print a drone for 20,000 FE. Each Production Upgrade adds a drone, up to three.
- **Drone types**: the memory decides the type. Rotor memories drop from any facility, **jet** memories (1.6× the rotor speed) from the Research Building and higher, and **anti-gravity** memories (1.25×) rarely from the Culture Facility and the Underground Android Laboratory.
- **Sending**: put an empty **Packing Crate** and cargo in a port, pick a destination and send. It costs 2,000 FE plus 50 FE per block, and the crate decides the range (160, 760 or 3,160 blocks). Arriving crates unpack into the received row and the empty crate comes back. A port can also auto-send once cargo reaches a threshold.
- **Routes**: drones do not pass through walls. They find a way through open space a few blocks above the ground; a sealed room shows No route. A **Phase Shift Upgrade** (stage 4) in the station lets its drones take shortcuts through walls.
- **Cargo is never lost**: while a drone flies through unloaded areas the cargo stays in the flight record and arrives when the destination loads.
- **Androids**: a port next to an Android Supply Port or Delivery Port lets androids use arrivals as materials or ship finished products to another base.

See the in-game handbook chapter "Drone Delivery" for details.

**Sending fluids:** The Fluid Drone Port sends fluids with the same drones and stations (destinations are fluid ports with the same owner). Put in empty Fluid Capsules, fill the send tank and press Send: up to 64,000 mB of one fluid goes into a capsule. Arrived capsules empty into the receive tank (128,000 mB) and return to the crate slot. Pipes fill the send tank through input faces and drain the receive tank through output faces; auto-eject pushes received fluid into a neighbouring tank. Range and power match packing crates (Fluid Capsule 160, Battery 760, Large Battery 3,160 blocks).

## Black holes and late-game technology

Insert your first Singularity Seed into the Core Controller, start ignition, and supply **50 GFE within ten seconds** under default settings. The formation sequence then creates the core. Prepare a high-capacity power network before attempting ignition: 50 GFE in ten seconds averages 250 MFE/t, and a power route is capped by its lowest-capacity cable, so a single topological-wire route delivers at most 20 GFE. While igniting the screen shows the intake and what will arrive, and a failure reports what was missing.

A new core starts in **harvest mode**: it keeps mass at 480 or below, so H-Condensate forms every five minutes with a Hawking Collector. The first Singularity Core needs six (four directly, two to restore the Anomaly Sample). Turn harvest mode off afterwards for full power. Harvest mode also sheds 2 mass per second from an overgrown core.

During operation, feed Mass Pellets and manage core mass and spin. Spin determines accretion efficiency; mass affects the fuel injection limit. Collectors produce Jet Condensate, H-Condensate (Hawking Condensate) and exotic matter under their respective operating conditions. Pellet-driven growth is capped, but feeding other matter beyond safe limits can collapse the reactor and leave a rogue black hole.

**Bosses and rematches:** the Echo Sentinel guards the Research Building, the Gravity Remnant the Culture Facility, the Foundry Overseer the Underground Android Laboratory, the Horizon Warden the Final Lab and the Ergosphere Leviathan the Sunken Reactor Sector; each cache stays sealed until its guardian falls. After the endgame, awakening cores made in the Singularity Encapsulator (Awakened Record Core, Awakened Echo, Gravity, Foundry and Ergosphere Cores) can be used on the seal console or a guardian core to fight an awakened version (2.5× health, 1.5× damage, faster moves) as often as you like. Victory adds Overclock Chips and more to the usual drops. If you give up and leave, the core is returned.

**Chapters of records:** the three awakened guardians (Echo Sentinel, Gravity Remnant, Horizon Warden) drop chapters of records, and the Ergosphere Leviathan drops the Chapter of the Vortex. Bind all four into a Terminus Record in the Singularity Encapsulator and use it on the Final Lab's seal console, and something that slept in the time field wakes up. The chamber is sealed until the fight ends, and some attacks change gravity, so prepare for falls. The Genesis Engine also needs one chapter of the Vortex, so collect extras if you want both.

**Playing together:** bosses grow stronger with the number of challengers in the room (each extra player adds 50% health and slightly shortens their attack gaps, up to six players). Everyone's attacks land independently, so a larger party defeats a boss faster. Drops come once per challenger present when the fight begins; players who join later do not add more. Server settings `bossHealthPerPlayer`, `bossMaxScaledPlayers` and `bossLootPerPlayer` adjust this. Each boss is tuned so that the gear you would normally have at that point can just about win; the server setting `bossHardMode` makes them stronger. Boss drops appear on the guardian core in the floor (on the seal console for the Horizon Warden), and boss experience is split evenly among the challengers in the room and goes straight to them (the total, like the drops, counts the challengers present when the fight begins; Mending still works).

Late-game devices protect a base, accelerate supported machines, keep chunks loaded and manipulate gravity. The Metric Drive works from your inventory and does not require a Curios equipment slot. Wormholes are paired mouths that you generate, stabilize and place; nearby ports link distant energy, items and fluids. Exotic matter maintains the mouths, and the destination chunks must remain loaded.

## The final goal: the Genesis Engine

The old civilization tried to turn all mass into energy and perished. The Genesis Engine does the reverse: it uses a black hole's power to make a universe.

1. **Build:** place eight Genesis Frames level with the Genesis Core, three blocks out on each axis and two blocks out on each diagonal. Stack three Genesis Pylons on each of the four diagonal frames (twelve in all). One recipe makes two frames. The Holo Projector and the Builder Wand support it.
2. **Primordial Seed:** craft it in the Singularity Encapsulator from a Chapter of the Vortex, one use of a restored anomaly sample and the other required materials, then use it on the core.
3. **Kindling:** The default charge is 2.25 TFE. At the input cap of 1.5 GFE/t, this takes about 75 seconds. Use a Horizon Bus all the way from the power source to the core. A single Topological Wire path carries only 100 MFE/t, too little for stabilization.
4. **Stabilizing:** hold 150 MFE/t for about four minutes of active progress. Now and then a surge alarm sounds, and four seconds later the surge begins. Stop the feed while it surges, with the switch on the screen (use the core empty-handed) or a redstone signal on the core. If you keep feeding, instability rises, and at 100% the proto-universe collapses and progress is lost. Pausing also cuts off power input. Upkeep draws on the buffer until it runs out. Events (gravity leaks, echoes, gravity waves) still happen. A shield softens surges and events. A T-Cylinder field speeds progress up.
5. **Birth:** after a 30-second cinematic, the newborn galaxy rises into the overworld night sky, visible to every player.

A born universe performs **mass synthesis**. Put the item you want in the frame on the screen, and the engine makes it from power. By default, one item costs `mass × 1.5 GFE × 10^rarity`, with rarity 0 (stone, wood) to 4 (nether star, elytra, dragon egg). One diamond (mass 1, rarity 2) costs 150 GFE. It makes the plain item, so enchantments and names on the sample are not copied. Processing synthesized items and feeding them to the P-Reactor never produces a power surplus.

A broken core keeps the memory of its universe (stage, galaxy, chosen item) when placed again, but stored power and partial progress are lost. The list of items is a datapack (`data/<namespace>/mass_synthesis/`).

## Accretion Jet Forge

The P-Reactor makes power and the Genesis Engine makes matter; the **Accretion Jet Forge** reworks existing materials with huge amounts of power. Three collimator rings squeeze the jets from both poles of its black hole into a thin white beam that strikes the material.

1. **Build:** a long facility, 44 long, 16 high and 15 deep. The exhaust cup, the core (a vertical accretion disk between two Confinement Coils), three collimator rings, the irradiation chamber and a beam stop stand in a line. The eight 45° points of the coils are Reactor Stabilizer Coils, as on the P-Reactor. A chamfered plinth lies under the core, with the controller set into the middle of its front edge. The Holo Projector and the builder wand support it. Keep the beam path and the space around the core clear. Any foundation block can be swapped for a multiblock port.
2. **Core:** like the P-Reactor, it needs ignition. Insert a Singularity Seed (or a Singularity Core) into the controller, press Ignite on its screen and pour in 25 GFE within the ignition window (10 s by default); light flows from the stabilizer coils into the seed and the core black hole forms (the seed is used up). The black hole pulls in its surroundings and swallows anything that touches the horizon. If the controller is broken, it stays in the core as a rogue black hole and is taken back in when you rebuild.
3. **Forge:** with 1 Collapsar Billet, 16 Mass Pellets and 1,000 mB of liquid helium, room for the product and power, it starts. Warning beacons and a force field, ignition, focusing, irradiation (250 MFE/t for 60 s, about 300 GFE), a finishing flash and shockwave, then cooling: one Collapsar Ingot in about 78 s. Input is at most 1 GFE per tick.
4. **Pauses lose nothing:** if power runs short, the structure breaks, part of the facility is unloaded or the output is full, it pauses where it is. A redstone signal on the controller stops new runs from starting.
   Liquid helium can also come in Liquid Helium Cartridges (filled from empty coolant cartridges in a cooling tower) or fluid canisters placed in the material slots; the empties go to the bottom-right slot.

Make the Collapsar Billet in the Singularity Encapsulator from a Netherite Ingot, a Degenerate Matter Shell, 4 Jet Condensate, 2 Exotic Matter and 2 Nihonium Plates. The Collapsar Ingot has the common tag `c:ingots/collapsar`. Use it to make a Collapsar Parallel Cassette for up to four batches of the same forge recipe at once, or a Wormhole Seam Upgrade for each mouth of a walkable wormhole. Anything in the path of the jets and beam takes heavy damage that ignores armour (the irradiating beam is lethal). The finishing flash and screen shake can be reduced or turned off with the client settings `jetForgeFlash` and `jetForgeShake`. `flashIntensity` and `screenShake` reduce every flash and screen shake at once, including bosses and the Genesis Core, if they strain your eyes.

## Using Collapsar

Collapsar Ingots from the Accretion Jet Forge also go into these:

- **Collapsar Lining**: replaces casing blocks on the Degenerate Compactor, Casimir Cavity and Cryogenic Cooling Tower. Each lining speeds processing up by 5%, up to 2× at 20. Use the Holo Projector on a finished controller: swappable casing glows in gold, and the bar below shows the count and speed.
- **Event Horizon Vault**: stores a practically unlimited amount (about 9.2 quintillion) of one item inside a small black hole. Use an item to insert it; use again quickly to insert every matching item you carry. Empty-handed use takes a stack, or one while sneaking. Breaking it keeps the contents in the item.
- **Wormhole delivery**: place a Wormhole Drone Beacon within 4 blocks of both mouths of a wormhole, and ports in the far dimension appear as destinations. The drone flies into the near mouth, comes out of the far one, delivers to the port and returns to its own station the same way, so the far side needs no station. Range and power use the sum of the two port-to-mouth distances. Within one dimension, drones also take a beaconed wormhole as a shortcut when going through it is shorter.
- **Walking through a seam**: with a Wormhole Seam Upgrade on both mouths, you come out at the same spot in the far opening, like a Nether portal, with no wait. Your facing and momentum turn to match the far mouth. You are not sent back until you step out of the opening; if the spot is blocked, dangerous or has no floor within 4 blocks, you land in front of the far mouth instead.
- **Projectiles pass too**: arrows, tridents, thrown items, fireballs and other projectiles that fly into a seamed opening come out of the same spot in the far opening, turned to match the far mouth. An unloaded far mouth is loaded on the spot. Guns from other mods that hit instantly without firing a projectile do not pass.

## Troubleshooting and hazards

- **A machine will not run:** check power, ingredients, catalyst tier and remaining life, output space and required fluids. For multiblocks, check the structure and port positions too.
- **Tool controls differ:** hold right-click for the Inertial Control Gauntlet. Hold left-click for the Graviton Manipulator; while levitating a target, charge right-click and release to throw it. Check your configured key bindings in-game.
- **A generator is idle:** it is on standby because its storage is full; it resumes when power is used.
- **The factory stops when you leave:** unloaded chunks do not process. Worldline Anchors also need their operating requirements maintained. Each player can run up to 8 anchors at once by default (server setting `maxAnchorsPerPlayer`, 0 for no limit).
- **Equipment hazards** include black holes that exert pull, deal tidal damage and consume entities at the event horizon. Hydrogen leaks near fire can explode. Large accelerators with low stored energy can leak strangelets. Fit a collector to prevent leaks and keep Magnetic Bottles and protective equipment ready.

Standard textures are 16×16. Accelerator sides and corners connect automatically, with a circulating light effect while operating.

The server setting `preset` changes difficulty: `casual` removes nether stars, doubles catalyst life and halves ruin regrowth, Warden health and shell compression; `expert` doubles stars, uses 0.75× catalyst life, allows two repairs, uses 1.5× shell compression and doubles ignition energy. Individual settings such as star counts, shell materials and growth time also apply to recipes and JEI when changed from their defaults.

This manual describes the current implementation and default settings. See the [recipe gallery](../recipes/README.md) and [documentation audit](../history.md) for references. Server settings and data packs may change recipes or behavior; use the actual in-game information for your world.


## Relocation and automatic ejection

Craft the Relocation Wrench from 3 steel ingots, 2 copper ingots and a basic circuit. Sneak-use it to pack a supported device with its items, fluids, energy, progress and side settings. Only the controller of a multiblock is packed. See “Power and Logistics → Relocation Wrench” in the handbook for supported devices.

Sneak-use the wrench in the air to switch to cable and pipe removal. Use it on a cable or fluid pipe to collect one, or sneak-use it to collect up to 64 connected pieces of the same kind. Left-click to break one instantly.

Automatic ejection on ordinary processing machines defaults off. Enable the master switch in Sides to eject through allowed output faces. Hover a face to see the adjacent block. Newly generated underground labs always include both shafts, with the supply shaft connected to a dedicated cargo lift room.

Unused Observation Logs, Quantum Data Fragments, Culture Data and restored parts stack to 64 when their state matches. Each machine input slot accepts only one; shift-click inserts one as well. Partly used items do not stack.

Restored parts and original records exhausted during processing become item outputs with their usage and repair data intact. If the output slot is occupied, they wait in their input slot and can still be extracted by hoppers or item pipes. Enable automatic ejection to send them to adjacent inventories. Parts inserted for repair are not automatically ejected.

## Precision Assembler recipe selection

The Precision Assembler normally stores 100,000 FE and accepts up to 4,000,000 FE per reception. Install one Capacity Upgrade Mk1, Mk2 or Mk3 in the dedicated slot on the right rail for 1,000,000, 4,000,000 or 40,000,000 FE. Craft Mk1 on a crafting table using stage 2 materials. Make Mk2 and Mk3 in the assembler using the previous tier as an ingredient. The separate slot supports speed upgrades at the same time, and intake limits stay unchanged. Removing or replacing an upgrade preserves surplus charge, including charge from older versions, and blocks further reception until the buffer falls below capacity. Recipes whose per-tick cost exceeds the normal buffer, such as the Mk3 sensitivity module, require a capacity upgrade; JEI shows this requirement.

To assemble by hand, follow the pattern with up to one stack per cell. Each craft uses one item from each occupied cell. Hover over a product in the assembler’s recipe list to see the pattern, or look it up in JEI. The board has 21 cells in a 5×5 square with the four corners removed. Put the catalyst in its dedicated slot. Once the layout is complete and the machine has enough power, it processes the parts and places the product in the output slot. Click JEI’s + button to lay out one batch, or Shift-click it for as many batches as fit. Androids use their processing cards to place parts on the same board. Spent catalysts go to their own output slot. Pipes and hoppers can extract products and spent catalysts. The Singularity Encapsulator still accepts a selected recipe or matches its inputs, waiting three seconds if another recipe might still be loading.

## Facility blueprints

Ruin and laboratory chests hold **blueprints**: Ruin Panel, Pristine Ruin Material, Ruin Glass, Lighting, Laboratory Material, Laboratory Furnishing and Rayleigh Sky Panel. Arrange a blueprint and materials in its shape on a crafting table to make building blocks; the blueprint stays in the grid. Tooltips and JEI show where each is found and its recipes. Lab doors and the Lab Rayleigh Sky Panels in lab ceilings cannot be collected or crafted.

White Panels, Black Reinforced Panels, Ruin Panels (including cracked, mossy and tiled), Pristine Ruin Panels and Tiles, and Lab Panels and Floor Tiles have **stairs, slabs and walls**. Craft them in the vanilla shapes, or one at a time on a stonecutter; no blueprint is needed. Ruins and laboratories generated from 0.20.0 on use them.

**Collapsar building blocks:** Eight Black Reinforced Panels around a Collapsar Ingot make eight **Collapsar Reinforced Panels**, and eight Black Reinforced Glass around a Collapsar Ingot make eight **Collapsar Reinforced Glass** (stage 5). Both resist explosions like bedrock, cannot be broken by the Wither or the Ender Dragon, and need a diamond or better pickaxe. Eight Collapsar Reinforced Panels around Glowstone Dust make **Glowing Collapsar Reinforced Panels** (light level 15), and eight Collapsar Reinforced Glass around Nether Quartz make **Starred Collapsar Reinforced Glass**. Collapsar Reinforced Panels have stairs, slabs and walls; Collapsar Reinforced Glass has stairs and slabs.

Slabs of two different panels (white, black or Collapsar) can share one block, one above the other, and so can slabs of two different glasses. Breaking the block drops both. White Glass Panel, Black Reinforced Glass, Collapsar Reinforced Glass, Android Gate Glass and Android Barrier Glass have **walls**: six glass in two rows on a crafting table make six, or a stonecutter makes one from one. They can be waterlogged. Android glass walls follow the same rule as their glass: only androids pass Gate Glass, and only androids are stopped by Barrier Glass.

## Sky and gravity panels

A **Panel Receiver** powers connected low-gravity, high-gravity and zero-gravity panels, crafted Rayleigh Sky Panels and Artificial Sky Panels. The nearest receivers pay first, and other receivers cover what they cannot. One receiver can handle thousands of panels.

- **Rayleigh Sky Panel:** placed in a ceiling, it lights the space below with clear noon sunlight (sky light, daylight detectors and sunlight-burning mobs all respond). World time and weather are unchanged. The Lab Rayleigh Sky Panel runs on facility power.
- Craft 4 **Artificial Sky Panels** from 4 Rayleigh Sky Panels, 2 amethyst shards, 2 lapis lazuli and 1 Basic Circuit. Supply 20 FE/t per panel.
  - Make a **Panel Receiver** in a Precision Assembler at stage 2. Connect it to power and place it against a panel or its cable. A 4×4 array needs 320 FE/t. Right-click a panel with an empty hand to change the sky and see the active count, total count and power needed for the panels that switch together. Right-click the receiver with an empty hand to check the whole power network, including other panel types, without changing the sky.
  - Face ceiling, wall and floor displays into the room and match their edges at inside corners. Both the view and power continue around corners. Extend an edge to copy the sky and orientation. Sneak while placing to face out from the surface you click.
  - Right-click with an empty hand to cycle all loaded panels with joined displays through Dawn, Sunset, Night Sky, Space and Black Hole. Powered panels in any orientation emit block light at level 13 for Dawn, 11 for Sunset and 0 for the other scenes.
  - Only downward-facing panels recreate clear-weather daylight below them for the selected time of day. Space and Black Hole both simulate midnight. Daylight detectors and mobs that burn in sunlight respond to this local light. World time and weather stay unchanged.
- Craft 8 **Sky Panel Cables** from 2 Copper Wires, 1 amethyst shard and 2 glass blocks. Connect them to any face of an Artificial Sky Panel or another Sky Panel Cable.
  - When you bridge a gap, the connected panels match the sky of the panel nearest the last cable you placed. Right-click a panel with an empty hand to cycle all connected, loaded panels together. Break the connection to choose each sky separately.
  - A Panel Receiver can supply power through the cable at 20 FE/t per panel. The cable uses no power. Sky changes do not pass through the receiver itself.
- Craft 6 **Soundproof Panels** from 2 Steel Plates and 3 wool blocks. A panel directly between you and a sound source reduces its volume to one quarter. Extra layers give the same reduction. No power is needed.
- **Zero-Gravity Block:** makes a weightless space above it. Jump to drift up and sneak to drift down. The height is 5 blocks by default and changes with a **Zero-Gravity Control Box**. Each block uses 30 FE/t at height 5, and each extra block of height multiplies that by 1.4. Control boxes joined through zero-gravity blocks share one height, and a broken box remembers it. Androids are not affected by gravity changes.

## Security and panoramic cameras

Mount a camera on a wall, ceiling or floor facing the area you want to see. Place its controller at the display.

- For a **Security Camera**, place a **Camera Controller** against any **Camera Monitor**. Monitors touching edge to edge on the same plane and facing the same way form one screen. As you adjust the angle, the camera head turns and everyone with viewing access sees the change on each linked monitor.
- A **Panoramic Camera** covers about 220° facing away from its mounting surface. Place a **Sky Panel Controller** against an Artificial Sky Panel or a Sky Panel Cable. The view wraps across walls, ceilings and floors and extends to panels linked by cable. Adjusting the projection angle or rotation immediately changes the view only on panels connected to that controller. Panels still need 20 FE/t each. The selected sky scene determines light and daylight.

Right-click the controller with an empty hand. Select a compatible camera in the same dimension that you can reach, view and control. Drag a slider to steer in real time, scroll over it for 1° steps or press **Reset** to return all angles to 0° immediately.

On the Sky Panel Controller, click the button beside **Projection** to cycle through **Standard** (512×256, default), **High** (1024×512) and **Ultra** (2048×1024). Higher quality increases rendering load. The preview always uses Standard quality.

**Apply** saves the camera link, angles and sky panel quality. Quality changes take effect only when you apply them. Switching cameras before applying restores the previous camera to its original angle.

Press Esc or **Cancel** to restore the original link and angles. Moving too far from the controller or disconnecting from the server also discards unsaved changes. Select **Unlink** to disconnect the camera.

The live view shows terrain and entities your game has loaded within about 20 blocks of the camera. Cameras never force chunks to load. The display turns black if the linked camera is unavailable. Areas outside the panoramic field of view are also black.

Security and panoramic cameras can show the feeds you have permission to view on Camera Monitors, including screens made of several monitors. The picture has a slight delay because the camera uses the monitor's last completed frame without triggering another camera capture. Particle effects do not appear in the feed.

You can display up to 12 feeds at once, including feeds seen through other monitors. A connected screen counts as one feed. Controller previews do not count toward the limit.

### Wireless range and cabling

Right-click a camera you placed with an empty hand to name it and set its range. Choose 8, 16, 32, 64 (default) or 128 blocks. The server setting `maxCameraRange` under `[camera]` caps wireless range. The controller shows the server limit (128 m by default). Hover over a listed camera to see its own range. If a camera is missing, check that its chunk is loaded, then check its range and both viewing and control permissions at the camera.

- Place a **Camera Repeater** within range of a camera to forward its feed up to 64 blocks farther. You can chain up to four repeaters.
- Run **Video Cable** from a camera to a controller to reach beyond wireless range. A repeater can bridge a cable and a wireless link. The network checks up to 2,048 cable blocks, including branches. Only loaded cables and repeaters work.
- Right-click a Video Cable or Sky Panel Cable with a **Cover Frame** to fit it. You can also place the frame first and insert the cable later. Set glass into the frame to keep the cable visible, or use stone or planks to conceal it in a wall or floor.

### Sharing feeds and controls

Right-click a camera you placed to set viewing and control permissions separately. Choose **Public**, **Team only**, **Permit list** or **Owner only** for each. On a controller or Split Monitor, select **Access** on the control screen. To let someone steer a camera, grant both viewing and control access on the camera and its controller.

By default, everyone can view a newly placed device and only its owner can operate it. The first time you place a public camera, a chat message explains how to restrict viewing. Devices without an owner in existing worlds stay open for both viewing and control until someone saves permissions at the device.

- Right-click a **Shield Permit** to edit its list. You can add online players and remove players even when they are offline. Your own name stays on the list. Right-click another player with the permit to open the editor with their name selected. Changes take effect when you save.
- To make a second permit, choose the copy option in the editor, select a blank permit in your inventory and confirm. You can edit the two lists independently afterward.
- In the camera access settings, select a permit from your inventory and review the names. To let only those players watch while keeping control yourself, set viewing to **Permit list** and control to **Owner only**, then apply. You keep the permit. Select and apply it again after editing the list.
- Right-click a **Surveillance Server** to select up to 64 of your cameras on the network. Applying the settings replaces the range, viewing and control permissions and player list on each selected camera. Each camera keeps its own name.

### Split screens, portable viewing and motion detection

- A **Split Monitor** works on its own. Right-click to choose a 2×2 or 3×3 grid and assign a camera to each view.
- Right-click a **Portable Monitor** in your hand to watch cameras within range of your position. The handheld screen is for viewing only.
- A **Motion Detection Camera** emits a strength 15 redstone signal when a player or mob moves within its field of view up to about 20 blocks away. Aim it at the area of interest with a Camera Controller.

## Laboratory rooms

Every newly generated underground lab has at least one of a **Solarium**, planted under an artificial sky, or an **Outdoor Test Ground** for training. The observation hut chest at the test ground usually holds the Rayleigh Sky Panel Blueprint. Each of the eight **private rooms** has a **Room Light** in its ceiling, switched by the lever beside it (no facility power needed; craftable from the Lighting Blueprint).

Androids printed by Ruin Android Fabricators and drones launched by Guard Docks drop a few parts when killed by a player. Ones from spawn eggs and similar sources drop nothing.


### Expansion and storage

Thirty minutes of catalyst life, one optical lattice substrate and two steel plates make four Time Crystal Modules. SMES Modules are made in the Precision Assembler with a temporal component. You can also upgrade an old cell by placing it at the centre of a crafting table, which preserves its stored energy. After the initial BE and time catalysts are unlocked, projection cores and degenerate nuclei can be reconstructed in the Precision Assembler, so expansion need not repeat the same boss fights. Older generators can remain as auxiliary power.
