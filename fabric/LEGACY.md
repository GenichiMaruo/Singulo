# Previous Fabric experiment

> This document covers the earlier experimental build through `e41a7f12`. See
> [README.md](README.md) for the current RC2 port. Keep the two profiles and their saves separate.

This independent build starts from the NeoForge 0.28.0 release. It is not the entire
mod, does not replace NeoForge, and is not save-compatible: **use a fresh,
disposable world and a separate Fabric profile. Do not open an existing Singulo
world.** The NeoForge project at the repository root is unchanged.

## Current scope

- Thermoelectric generator: the temperature difference of adjacent hot and cold
  sources generates power. A magma block and blue ice give 75.7 FE/t at default
  settings without melting the ice. Overheating can degrade other cold sources.
- 20,000 FE buffer, persisted charge and fractional generation, and transactional
  energy output through Team Reborn Energy (bundled). Right-click for its original
  screen with temperatures, generation rate and the charge gauge.
- Upstream models, textures and five languages. 121 original data-pack recipes
  span crafting, stonecutting, furnace smelting and machine processing. Ceramic
  can be made with quartz or flint, and bone meal or limestone powder as
  flux. Recipes use common item tags.
- The stage-1 kiln accepts cable power (20,000 FE buffer, 2,000 FE/t input),
  with two input slots and one output slot. The seven item-only kiln
  recipes cover steel, fired ceramics, ceramic substrates, copper wire
  recycling, teacups, zinc ingots and fired phosphor. A running kiln is a 900 K
  heat source. Energy or output shortages pause progress without consuming
  ingredients. It also makes steel from iron ingots, carbon and oxygen.
  Higher tiers, upgrades, face configuration and full machine UI are pending.
- The stage-1 compressor uses the same power and processing rules, with one
  input and one output. Its 28 original dry recipes cover carbon dust, zinc
  dust from tuff, steel plates, limestone, ice, crushed stone and gold/iron
  equipment recycling. Carbon dust is an alternative to coal for steel blend.
  Use the mode button for compressed block Lv1 and mass pellets. Buffered
  mass and input provenance survive restarts. Higher levels, metal mass and
  helium output are pending.
- The electrolyzer makes hydrogen and oxygen from water in separate tanks.
  Connect a fluid pipe to feed oxygen into the kiln. Unused hydrogen stays in
  its output tank. If either tank fills up, the recipe pauses without spending
  water or power.
- The hydrogen fuel cell takes both gases from fluid pipes and sends power
  to cables. At default balance it returns 60% of the energy used to
  produce the hydrogen, up to 240 FE/t. Right-click with an empty hand
  for gas levels and power status.
- A 1,000 mB fluid canister can carry water, hydrogen or oxygen between
  machine tanks without pipes. Right-click the machine and leave inventory
  space for the changed canister when using a stack.
- The Archive Terminal restores one degraded control unit using a basic
  circuit, a ceramic substrate, two copper ingots, and 16,000 FE over 400
  ticks. It preserves previous repairs; restored units initially have up to
  16 uses. Observation Post caches supply degraded units. The terminal also
  decodes one crystal memory into one record for 18,000 FE over 300 ticks.
- The Peltier cooler freezes one bucket of water into one ice block in 200
  ticks at 60 FE/t. Fill the eight-bucket tank by right-clicking with a water
  bucket or via the Fabric fluid input port. Water is used only when ice
  can be made; the tank, existing ice and paid progress survive a restart.
  It does not yet support side configuration or the full NeoForge machine UI.
- SMES cell (10 MFE) and SMES module (2 GFE), directional energy storage and
  charge slots for Fabric energy items. Their original screens are reused.
  The SMES crafting chain is still pending; these blocks are creative-only
  in this test build. Connect the thermoelectric generator to a non-front face.
- The four power cable tiers route energy at the original default rates
  and loss, including cross-chunk connections. Nearby endpoints have priority.
  Place an empty cover frame or right-click it onto a cable; breaking removes
  the frame first. Higher-tier cable recipes, opaque/glass inlays, the wrench,
  and visible flow glow remain outside this slice.
  To tune transmission, open a new world once, stop the server and edit
  `<world>/serverconfig/singulo-cables.properties`. Restart to apply changes.
  The four RC1 prefixes are `copperCable`, `superconductingCable`,
  `topologicalCable` and `horizonCable`. Append `Rate` for the positive
  FE/t limit or `Loss` for a fraction from 0 to 1. The ingress wire costs
  no loss. The route retains at least `minimumCableEfficiency` (default 0.5).
  For example, set `copperCableRate=800`, `copperCableLoss=0.4` and
  `minimumCableEfficiency=0.375` on separate lines. Three copper wires
  between a source offering 2,000 FE and an empty SMES deliver 300 FE
  per tick when no other devices share the line. Missing keys use defaults.
  An invalid value resets the entire cable configuration to defaults for
  that session and logs a warning. Item tooltips still show default values.
- Four fluid pipe tiers forward fluid inserted by Fabric transfer devices,
  with the original shared five-tick rates and no storage in the pipes.
  Empty cover frames are supported. The copper pipe uses its original
  sixteen-pipe recipe; the three higher tiers are creative-only for now.
  Pipes do not draw fluid; a compatible pump or other device must push it.
- Craft a fluid pump and place its intake against a Fabric fluid tank or
  a vanilla water or lava source, or a vanilla waterlogged block. Connect
  power and put pipes or tanks on another face. The pump moves fluid before charging energy; for example,
  moving one bucket in a fresh tick costs 105 FE at the original defaults.
  A world source moves only as a whole bucket. Pull-only devices can draw
  from an open outlet if an adjacent source, such as the front of an SMES,
  can supply its power. Both fluid and energy roll back if the request is
  cancelled or underpaid. The pump screen shows live rates and controls each
  outlet. Per-world pricing can be configured (see [Pump balance](PARITY.md#fabric-pump-balance)).
  Custom bucket pickup, pipe animations and opaque/glass inlays are pending.
- Ruin building materials include panels, stairs, slabs, walls, pillars,
  colored lamps and joined translucent glass. Original crafting and
  stonecutting recipes are available. Crafting returns the blueprint unchanged.
  Observation Post caches can supply panel and lighting blueprints.
- New Overworld chunks can contain an Observation Post or one of two
  orbital crash sites. The crash cache supplies crystal memory. Program
  cards retain their source and can be copied onto blank cards. Editing
  and station execution are pending.
- Boost fields, androids, custom rendering effects,
  Rust acceleration, Arsenal and Applied are not part of this test build.
  The generation coefficient follows the default pending the config port.

## Build and verify

Requires JDK 21 and Python 3. To use a non-default Python executable, pass
`-PportPython=/path/to/python`. From this directory:

```sh
bash ./gradlew -PlegacyExperiment build runGameTest
```

The remapped mod is in `build/legacy/libs/Singulo-0.28.0-alpha.1-1.21.1-Fabric.jar`.
For a client session, use Minecraft 1.21.1, Fabric Loader 0.16.14 or newer, and
Fabric API 0.116.19+1.21.1 or newer **for 1.21.1**. Alternately use
`bash ./gradlew -PlegacyExperiment runClient` with an empty development world. The tests check recipe
loading, tick-level power transfer limits and rollback, SMES slot automation,
menu data, and NBT deserialization in the game runtime. To test a full server restart with the same disposable world in `run-persistence`:

```sh
bash ./gradlew -PlegacyExperiment runGameTest -PpersistencePhase=seed
bash ./gradlew -PlegacyExperiment runGameTest -PpersistencePhase=reopen
python3 tools/check_gametest_report.py build/legacy/reports/gametest-reopen.xml
```

The first run seeds a generator with 13,579 FE and an SMES module with
987,654,321 FE and a charged test item, then exits normally. The second run
reopens that world's region and verifies both machines, their saved energy, the
generator's fractional charge and the item in the SMES output slot. A third
probe reopens a framed cable across a chunk boundary and transfers energy again.
The kiln probe saves a partly paid cable-recycling recipe, then reopens the same
world and completes it with the exact remaining power and materials. The compressor
probe also preserves a partially recycled chestplate and its existing output
through a real restart. The Peltier cooler saves a partially run recipe and
its exact water amount (including a single Fabric droplet). The suite also
checks real bucket exchange, full tanks and transactional rollback.
The framed fluid-pipe probe feeds a bucket plus one droplet over a chunk border
on each run and verifies the original amount is present before the second fill.
The pump probe runs a real SMES-to-pipe supply chain and checks that the
cooler gains a bucket for 105 FE both before and after reopening the world.
For a graphical client check, place a generator between magma and
blue ice, let it charge, remove the magma, note the charge, save and close the
world, reopen it, and right-click to read the same charge in the GUI. This additionally checks
that the client view and interaction work.

The experimental GitHub workflow **Fabric client launch probe** starts the actual
development client with Xvfb and Mesa software rendering, in a separate
disposable profile. The [development client pump probe](https://github.com/GenichiMaruo/Singulo/actions/runs/49463067349)
also verifies valve controls, live rates and reopening the saved world. These
probes do not verify shader compatibility or the graphics of the remapped JAR. The
test entrypoint lives in the `clientprobe` source set and must not ship in
the mod JAR. To run it locally with a display: `bash ./gradlew -PlegacyExperiment runClientProbe`.

## Full port status

See [the feature coverage and test gates](PARITY.md). The remaining systems
will be verified separately; neither the existing NeoForge build nor the
release and CurseForge workflows are changed.
