# Singulo 0.28.0 / Minecraft 1.21.1: Fabric parity

> Historical notes for the previous Fabric experiment. For RC2 see [the port inventory](RC2_PORT.md)
> and [current build instructions](README.md). To reproduce these older commands, add
> `-PlegacyExperiment` to Gradle and use `build/legacy/` for the generated output and reports.

Reference: NeoForge [v0.28.0](https://github.com/GenichiMaruo/Singulo/tree/v0.28.0),
`132365c2e35b458a5b313a2836527cd0ae592455`. This initial reference sizes the base mod only. The 0.29.0 baseline is
NeoForge [v0.29.0](https://github.com/GenichiMaruo/Singulo/tree/v0.29.0),
`3a277e3062039946dc84ec927932cfc61c48004d`. Its shipped recipes,
not older crafting instructions in the guide, define progression. The current
completion target is NeoForge [v0.30.1](https://github.com/GenichiMaruo/Singulo/tree/v0.30.1);
the 0.30.0 feature inventory and the 0.30.1 behavior delta are below.
Keep existing releases intact. Interim builds must use the experimental branch
and disposable worlds; a successful build is not evidence of feature parity.

## Coverage and order

| System | State in this branch | Evidence needed for parity |
|---|---|---|
| Registry, tags, recipe progression and localization | Selected early items and 125 original recipes with their item tags, including the limestone/flint ceramic alternatives and hand-crafted steel plates. The normal SMES Cell recipe is now staged; the original superconducting wire and cable recipes are staged. The SMES Module and later cable tiers are pending their ingredients. | Registry IDs, default block states, five languages, upstream recipe IDs and obtainable survival progression through every tier. Carbon dust is restored in the original carbon tag. Complete the remaining item tag alternatives. |
| Thermoelectric generation | Thermal data, melting, saved charge, energy output and original menu. Running kiln heat source at 900 K. RC1 limits a selected lit campfire or soul campfire with source water to 20 FE/t at defaults outside ultra-warm dimensions. The water retains any prior wear. Heat and coolant are rechecked before a melt. Time-field interaction pending. | Test heat sources, cold-source changes, Nether, tunable coefficient and output, tooltips, time fields and reopening the same world. |
| Energy storage and transport | SMES cell/module, shared directional transfer budget and item charge. All four cable tiers with per-world RC1 rate, loss and minimum efficiency settings (see README), segmented routing, branch priority, loss, transactional rollback, and attachable frames. | Opaque/glass inlays, live light/audio visuals, client sync for cable settings, PackBalance overrides, advanced recipes and wrench modes remain. Thermoelectric and cable output serve ordinary consumers before the fluid pump. Revalidate manual client rendering and live unloading/reloading outside the saved boundary probe. Save the charged component on upgrade. |
| Fluids and item logistics | Peltier water tank plus all four pipe tiers. Pipes share their original five-tick rate across branches; no fluid is stored in a pipe. Verified transfer rollback, full/wrong-fluid receivers, reconnect, empty frames and cross-chunk reload. Copper pipe and pump recipes are available. Powered pumps deliver from Fabric tanks or whole vanilla water/lava sources and vanilla waterlogged blocks at the original default tariff (or a per-world balance override); FE is only charged for successful transfers. Pull-only machines can take fluid from an open outlet when an adjacent energy source can pay, sharing push accounting in the same tick. The original six-face menu exposes active status and flow/power rates and toggles server-authoritative outlet valves. [The graphical development client](https://github.com/GenichiMaruo/Singulo/actions/runs/49463067349) verified working valve controls, live rates, and persistence on reopening. Waterlogged pickup keeps the dry block and its orientation. | Custom bucket pickup, inlays, general tanks, filtered ports and live in-pipe fluid rendering. Verify custom visuals in a client. |
| Machine tiers, research and balance | Stage-1 kiln and compressor, 7 and 28 original dry recipes respectively, both original stage-one mass recipes, electrolyzer, oxygen steelmaking and the hydrogen fuel cell, plus Peltier cooling (1 bucket → 1 ice; 200 ticks at 60 FE/t). Default ports, shared machine screen adapted to the original slot counts, paused progress and saved-world resume. | Original electrolyzer side controls and graphical verification, later compressor tiers, higher compression, metal mass, mass-bonus configuration, and helium modes, later machines, diagnostics, guides, full menus, sound, upgrades and config. Run progression from a new survival world. |
| Ruins, lab, raids and bosses | Ruin masonry, glass, lighting, reusable blueprints, terrain grading, and manually placed observation-site blocks including the working Guard Dock. The meteor crater generates naturally. Original Observation Post worldgen is now packaged in the normal experimental profile; generation, cache interaction and restart passed in hosted run 50629226135. Both orbital crash variants use the normal generator and original cache loot. | Generate structures in clean worlds, loot/progression and bosses, single-player and dedicated server. Keep hidden content details out of public notes. |
| Androids, commands and charging | Selected printing, charging, movement, home and weapon behavior covered by development tests. | Obtain and configure each existing unit, navigate under claimed behavior, charge and persist; state synchronized across multiplayer. |
| Blueprint, construction and Genesis Engine | Scanner and blueprint data, plus selected real-android construction jobs including save/resume and fluid placement, verified in test worlds. | Scan, preview, materials, start, pause, save/rejoin/resume, cancel, repair, demolition, terrain and liquid handling; test with the existing small and 32×32 examples. |
| Endgame: astrophysics, multiblocks and dimensions | Selected machine chains and paid Penrose ignition/Hawking output work in test worlds with supplied prerequisites. | Reactor, multiblock sizes and rebuilds, cosmic machinery, time fields, wormhole transitions without dropped payloads, and new/existing Fabric worlds. |
| Client models, particles, shaders, sounds and compatibility | Original staged block assets and shared UI code. Software-rendered development client reached the title screen and exercised the pump menu in a saved world on CI. | Client graphical check in vanilla Fabric and separately with supported rendering/optimization mods; depth/translucency across glass/water/clouds, public assets, menus, sound. Confirm no client code loads on a dedicated server. |
| v0.29.0 additions | Pending: open-pit mines, six construction/mine module items, Black Hole Charge and thrown plasma. The four moved recipes and eight board recipes need the final shipped acquisition path. | Verify authorized excavation, storage backpressure and scaffold cleanup; install/remove modules without breaking existing saves; verify effects and protection rules. |
| Historical native acceleration | Not required for the Java-only v0.29.0 release target. | Keep the Java behavior of the reference release. |
| Cross-loader save conversion | **Not supported by this experiment.** | Separate opt-in project with explicit backups and evidence. Matching IDs alone does not make conversions safe. |

The baseline contains 809 main Java files, of which 300 directly mention NeoForge,
602 generated recipe definitions and 226 upstream GameTest source files.
These counts size the project; they are not a count of features or of ported
tests. Reproduce the snapshot from a checkout that includes the base commit:
`python3 fabric/tools/audit_upstream.py`. The source is probed by pinned commit,
not the working directory. If the upstream latest release changes, record the
new comparison and audit its additions; do not silently replace the baseline.

Prefer compiling loader-neutral logic and widgets directly from upstream where
possible (see `stage_shared_java.py`). Use Fabric adapters at the loader boundary.
Resources are staged alongside real implementations, not mass-copied as stubs.
A slice is only complete when builds, game tests and relevant manual checks are
shown separately. Leave unsupported settings, recipes and client integrations
visibly pending instead of registering no-op features.

### Fabric pump balance

The world creates `serverconfig/singulo-transport.properties` at server startup.
Edit it while the world is closed, then reopen it. `pumpStartFe` and
`pumpFeAtHighFlow` set the cost at 1 mB and 2,100,000,000 mB delivered in a
tick. A high-flow price no higher than the start price is flat.
`pumpFePerMb` above zero instead selects the original fixed-price mode
(in 0.001 FE/mB increments, rounded to the nearest increment). The default
is zero, so existing worlds keep the previous flow pricing. Invalid files
are reported in the server log and left intact; the server uses defaults.
Unused fixed-price fractions remain with that pump across ticks and saves.


### Stage-one compressor mass mode

The compressor can switch between normal processing, compressed block Lv1
(9 mass, 10 ticks at 20 FE/t), and mass pellets (16 mass, 40 ticks at 20 FE/t).
Material values use the original reloadable `data/<namespace>/mass_values/*.json`
table. The machine keeps the mass buffer, selected recipe, and source material
IDs across saves; a Lv1 block made with at least three different source items
carries the original `mixed_source` component. Lv2 is restricted to the
compactor server fixture below. Higher levels and the server-side settings
for the mixed bonus have not been ported.


### Electrolysis and oxygen steel

An electrolyzer uses 1,600 FE over 20 ticks to turn 200 mB of water into
200 mB of hydrogen and 100 mB of oxygen. Each product has a separate 8,000 mB
buffer. The original default pushes the products to neighboring compatible
storage or pipes; blocked products are not vented. The kiln accepts only
oxygen in its new input tank. It uses 250 mB and 4,800 FE over 80 ticks, plus
two iron ingots and one carbon ingredient, to make two steel ingots. Existing
dry kiln recipes and Peltier water saves are unchanged.

### Hydrogen fuel cell
The original crafting recipe, two input-only gas tanks (16,000 mB hydrogen
and 8,000 mB oxygen), six-face connections, active block model and empty-hand
status are present. At default balance the cell uses the 2:1 gas ratio and
generates 4.8 FE per mB of hydrogen, capped at 240 FE/t. The 50,000 FE buffer
enters standby at 98% and resumes below 75%; sub-FE amounts are saved exactly.
This slice does not yet port configurable gas/energy scaling, time-field or
other late-game overrides. The real-client appearance still needs checking.

### Fluid canister
Original shaped recipe, 1,000 mB capacity, stack size 16 and gas/liquid
tooltips. Right-click a machine to fill from its output or pour into its
input, one canister per click. Filling a canister from a stack requires an
inventory slot for the changed item. Transfer and inventory exchange roll
back together if it cannot fit. Exact stored droplets survive save/reopen.
Original sprites and tinted liquid layer are used; live client view is pending.

### Archive Terminal: control-unit restoration
The four inputs and one output use the original IDs and original recipes:
craft the terminal with glass, glowstone dust, a basic frame and a basic
circuit, then restore a degraded control unit using a basic circuit, a ceramic
substrate and two copper ingots. Restoration uses 40 FE/t for 400 ticks. The
result carries the original serialized usage and repair data: a fresh unit
has 16 uses, the default wear factor is 0.75 per previous repair, and a
degraded unit with more than three repairs cannot be restored. Output capacity
is checked before spending power or ingredients. The actual ruin loot source,
other archive recipes, use-consuming machines, difficulty/config overrides,
running sound and live client checks still need porting.

### Ruin building materials and world-generation foundation

The original 37 shell and decorative block IDs and four building blueprint
items are registered, with all five languages, original baked models and loot,
and 55 unchanged crafting/stonecutting recipes. Mining requirements and shape
connections follow the original tags. Fabric's stack-aware crafting remainder
returns the same blueprint and its components; glass culls shared full faces
within the currently ported ruin-glass family. The original `singulo:graded`
codec and terrain-grading logic are registered without enabling any incomplete
site. Cache/dock/fabricator behavior, associated loot and actual natural
generation are separate remaining work; blueprints are creative fixtures for
now. Cross-family translucency and graphical checks are deferred to integration.

### Observation-post cache and records

Ported the original ruin-cache block, 27-slot inventory, sealed interaction,
blocked hopper access, original NBT keys and open-time replenishment. The
observation-post loot table is unmodified. By default the cache refills on
opening after seven in-game days empty. Player-placed caches never generate loot.
The optional world file `serverconfig/singulo-ruins.properties` accepts
`regenDaysMultiplier` (default 1.0, clamped to 0–10, zero disables refills)
and `general.preset=casual` (halves the delay). These keys affect only the
Observation Post cache. Startup and successful `/reload` read them without
rewriting the file or changing the saved empty time. Removing the file restores
defaults. A malformed or non-finite multiplier uses 1.0. An unreadable file
retains the last delay, or the default on startup. First fill, loot quantities
and the separate single-use container are unchanged.
Observation logs and crystal memories have the original item IDs, assets and
five languages. Observation logs use the shared usage component and show a
16-use default; see below for archive usage and repairs.
Discoveries are kept in a persistent Fabric player attachment copied on death.
The RC1 advancement path includes root, steel, circuit, archive and
ruin_observation. Parent links arrange the tab and do not gate completion.
A normal tick and inventory changes use vanilla criteria. Opening the unsealed
Observation Post cache sends the original milestone, including on a return
visit. Loading the saved discovery list never awards it.

The RC2 (349fc2c3) cooling branch also starts at circuit. Obtaining a
thermoelectric generator and a compressor triggers thermo and compressor
through vanilla inventory changes. The tower criterion requires recognition
of a complete cooling tower, including a first successful check after load.
It applies to players in the controller block's box expanded by 32 blocks
on each axis. Holding the controller or walking up to an already formed
tower does not trigger it.

Beyond this delay, other config and difficulty multipliers,
caches with unported loot, natural site generation, the sealed
containers, guard and printer remain separate work. This slice is not a
complete survival progression or a live-client validation.

### Observation records in the archive terminal

The archive now copies one observation log use onto a blank data card (200
ticks at 40 FE/t) without destroying the original. A worn-out original can be
repaired with the original ingredients (400 ticks at 40 FE/t); the first
repair restores 12 uses. Blank cards have the original shaped recipe.
Following RC1 (80836c95), the archive returns exhausted logs and fragments,
and the cooling tower returns degraded control units. The product goes first.
While blocked, the spent item stays visible and extractable in its input slot
and cannot be processed again. The saved `pending_returns` indices distinguish
these items from repair inputs. Old saves without that tag keep their contents
in place. Reinsert a returned original to repair it.
The archive also decodes crystal memories (300 ticks at 60 FE/t). The
decoded item learns the next public record and keeps the learned sequence in
a persistent, owner-synced attachment copied on death. The handbook history
view, hidden records, other advancements and later-tier archive recipes remain
unported. Natural generation and graphical checks are still pending.

### Meteor materials

Original meteoric iron chunks, raw iron and ingots, including tool
requirements, the original Silk Touch and Fortune loot table, and the
blast-furnace recipe. Meteorite crust only grows stardust crystals when
marked natural: it can grow into air or a water source, retaining
waterlogging. Placed crust never grows crystals.

The meteor crater now generates with the original placement and dry-ground
rules, highest permitted slope, crater shapes and core loot. Core removal
is stored per dimension as in the original. The shaped meteor compass
tracks an unmined core and clears its target after mining. Its original
dial models and angle predicate are included; client visuals have not yet
been checked. The original kiln can also turn raw meteoric iron into ingots as described
below. Natural generation of other ruin types is still disabled.

### Precision assembly board and magnetic key

Ported the 21-slot board (five rows, with all four corners absent), the 100,000 FE
base buffer, and the original magnetic-key recipe. A recipe needs the exact
layout, including empty cells. The board consumes one part from each occupied
cell only when its result fits, after 160 ticks at 200 FE/t. Hopper insertion
does not fill the board. The original key item and assembler block assets and
translations are included.

The board is now testable in a disposable creative world. The original survival recipe is now enabled by the cooling tower below. Sealed containers, catalyst
handling, assembly upgrades, automatic recipe transfer, and in-game appearance
checks are still pending.

### Machine overclock chip

An appended, manual-only upgrade slot equips one original overclock chip without
moving any existing item slots. The default speed is tripled and energy per
tick quadrupled. The electrolyzer instead retains its normal total energy cost
(with whole-FE rounding up). A paid job keeps its timing and power requirement
until completion, including when the chip is removed during that job.

### Tier-one sealed container

Original tier-one block, nine-slot inventory, 90-tick unlock, 50-tick reseal,
local sound cues, assets and one-time tier-one treasure table. It consumes one
magnetic key in survival, keeps automation out even when open, and preserves
the saved phase, start tick, inventory and pending-loot flag. The original lid
and item presentation are ported through Fabric's ordinary translucent/cutout
draw layers; actual client visuals and shared cloud/depth work are pending.

The original Android fabricator is registered in the normal profile, and
the structure probe uses normal resources. The container's original board
recipe is enabled by the cooling tower below. Higher tiers remain unported.


### Cooling tower, liquid nitrogen and coil progression

The original controller, seven structural parts and stage-two coil have their
original IDs, assets, loot, recipes and five languages. The controller checks
the 5×5 structure in four rotations and heights 7–15, including the air
cells, narrow waist and exhaust grate. The check refreshes every 20 ticks
without loading chunks. An incomplete tower cannot process.

The cooling tower and catalytic reactor use the v0.30.1 stage-two defaults
of 100,000 FE storage and 10,000 FE/t shared across faces. A ten-level tower
can make 100 mB of nitrogen every 10 ticks with a steady 2,500 FE/t supply.
The kiln retains its stage-one limits (20,000 FE and 2,000 FE/t). The precision
assembler still accepts up to 4,000,000 FE/t, subject to available buffer space.

The RC1 lightning button on a formed tower toggles ingredient-free production
when the server has a matching recipe. It defaults to on and saves as
`make_free`. Turning it off stops automatic nitrogen production while recipes
using stored nitrogen or other materials can still run. As in RC1, a recipe
change on the next tick cancels unfinished work without refunding spent FE.
Switching during an unchanged material job keeps its progress.

The separate controller power button pauses both kinds of work. The tower
saves `enabled` independently of `make_free` and defaults to on for old saves.
It can still accept FE while paused. As in RC1 (80836c95), turning it back
on with a fully loaded but incomplete structure cancels unfinished progress without a refund
or ingredient charge. Fabric checks the structure immediately on resume,
even within the normal 20-tick recheck interval.

The tower makes 100 mB of nitrogen at the original fixed FE-per-batch rate
(25,004 FE at height 7 after tick rounding). Its extract-only tank can supply
a canister or a compatible pipe. The original coil recipe pays 40 mB from
that same tank, the original materials and one control-unit use for four
coils. The original precision-assembler crafting recipe and tier-one sealed
container board recipe are enabled.

This slice uses the standard Fabric machine screen and controller ports.
Separate multiblock side ports, Collapsar lining, helium, the cryogenic
turbine, other tower recipes, formation and operation effects, final
rendering and real-client validation are not included.


### Catalytic reactor, meteoric iron and bismuth

The original catalytic reactor can be crafted from a superconducting coil
and the original supporting parts. It has five input slots, two independent
output slots, an input-only water tank, and the standard Fabric energy and
automation ports. Refining eight raw copper with 250 mB of water costs 400
ticks at 300 FE/t and produces six copper ingots and one bismuth ingot.
Neither input nor water is consumed if either result cannot fit. A separate
recipe uses two sand and 250 mB at 200 FE/t for 200 ticks to make one quartz.
Items, tank contents and paid progress use the existing save path.

The kiln accepts the original stage-two meteoric-iron and bismuth-crystal
recipes without any new upgrade. The original glowing bismuth crafting
recipe is included. Six original recipe files and all five locales are
retained. Muon catalysts and recycling, nihonium, original operating
effects remain unported. The latest tests cover
dual-output blocking and block-entity NBT reload, not a full packaged-world
restart or client visuals.


### Security drone groundwork

The original security drone and its Horizon Bolt are both registered under
their original IDs. The creative spawn egg uses the original white and blue
colors. This is an independently playable combatant, not a replacement for
the dock. The drone uses original three-tier health and attack settings,
flight-height limits, circling, burst/homing fire, charge/ram, and tier-three
pulse. Jamming and damage preserve their original duration, health and home
data. Other security drones remain allied; later guard entity types are not
registered yet. The projectile retains its original damage modes and hit
effects.

The original entity model, textures, rotor and lens animation, bolt shape,
and sounds are included. Charge and projectile glow use the upstream
emissive fallback while the shared depth pipeline is unported. Client
appearance, sustained combat in a real world, and packaged-world reopen
are not established by the dedicated tests.

### Guard Dock and its original rewards

The unbreakable dock is available for manual placement. It launches two
tier-one guards or three at higher tiers when a survival player approaches.
The one-day cooldown and the original tier-dependent memory drop rates and
types are retained. A full wave must be defeated by players for a chance at
a memory. The original facility drops and all four component items now load
without stubs. The repair kit's original recipe yields four from one steel
plate, two copper ingots, a basic circuit, and redstone.

The dock preserves its wave UUIDs and remaining cooldown across NBT reload.
An absent, unloaded drone does not count as dead or trigger a duplicate
wave. A real death/removal while the dock is unloaded is queued in the
dimension save and handed to the dock after it loads. Dedicated tests cover
the original recipe/tiers, player detection, unload and entity NBT recreation, genuine player
kills, an environmental removal with no memory reward, and outcome NBT.
A packaged world restart and live rendering of the animated dock remain
unverified.

The memories do not print transport drones yet; the repair kit matches
the original resource and recipe, but its Android consumer is not ported.
The jammer item and raid roles are not enabled.


### Android fabrication prerequisites

The original Observation Post is a 19×19×19 template with no preset
entities. Its original cache, tier-one guard dock and loot-bearing seal
have Fabric implementations. The runtime Android fabricator selects one of
the original three ruin Android types. The normal pack includes the unmodified
graded jigsaw pool and 32/12 spacing with salt 19370501. No substitute
block or altered layout is staged.

The original precision boards for the basic Android/cargo-drone kits,
production, battery, backpack, liquid tank, and first armor, combat and
work modules are now craftable. These are real materials and original
equipment classes with unchanged ingredients, power and tool enchantment
categories. The ruin fabricator is separate from player-owned production.
The transport-drone printer and full player-owned equipment remain pending.

### Backlog added by the immutable 0.29.0 release

This branch's assets and behavior are still pinned to 0.28.0; the upstream
1.21.1 release at `3a277e3062039946dc84ec927932cfc61c48004d` adds:

- Android open-pit work, with saved plans, protected blocks, storage
  backpressure, scaffold ownership, load tickets and server configuration.
- Six-slot construction/pit modules with original migration and recipes:
  wireless power and faster excavation, then the pit-only flight, ore,
  discard-filter and mass-pellet modules.
- Four construction/collector recipes move from the table to the
  precision assembler. Stage these with the real blocks and prerequisites.
- In-game black-hole charge and thrown bomb changes. Port the original
  saved owner/timer/trigger and shield/protection rules before client
  visuals or boss integration; test supported rendering paths.
- Five-locale Android terminology and recipe viewer changes. New
  0.29.0 game behavior is not implied by this checklist.


### Shared Android entity lifecycle (not registered)

The abstract entity now owns the original 60-tick print sequence (including
ordinary mob finalization), synchronized print state, charge, guard and
jamming flags, standard facility/factory markers, and the original owner and
dimension-linked home keys. A legacy guard home without a dimension keeps
its unresolved coordinate and cannot silently bind to a different station.
Timed jam and missing-boss checks retain the original boundaries. Tests
round-trip these fields through binary NBT and assert no surrogate entity is
registered. This does not establish live Android AI, client rendering, save
migration from another loader, or a complete charging/repair loop.

The original ruin fabricator options are Blade, Whip and Saber, in that
order, with their own entity/memory IDs and 0.55×1.65 body/1.46 eye height.
Before enabling them, Blade needs its three combat moves, Whip its distinct
rope attacks and hit effects, and Saber its independent reach and crescent
projectile. All three share authentic navigation, charging, variant
attributes, animated renderers and fabricator notification on death/removal.
Then the original fabricator can hand out the corresponding design memory,
and the complete original observation structure can be staged.


### Blade light-pillar prerequisite

The original transient light pillar is registered under its original ID and
dimensions, with its 22-tick warning, 9-tick damage window, once-per-target
damage and original geometry. Both warning and beam use the upstream
emissive fallback until Fabric shared depth staging is available. The
server test checks exact timing, spatial/ally filtering and removal. It
does not test live rendering, Blade navigation, its attack timing or
player-owned behavior. Blade itself is still not registered; its real
attacks, movement, charging and model remain the next prerequisites.


### Blade server combat and dry-land charging

The actual original Blade combat goal, including dash, sweep, spinning,
pillar cast and regular swing, now runs on the shared synchronized
state and charge layer. Core attributes, stored weapon level and original
charge/attack sounds and base textures are staged. The test mod registers
the actual Blade class under a test-only registry ID to exercise the
real swing and charge lifecycle. That ID is absent from the distribution
JAR and no Blade entity is enabled in production yet.

The remaining production blockers are the original Blade model and
animation renderer, pathing for Android-specific glass/terrain and water,
real dock/owner charging, station callbacks, and owned guard policy.
Tests cover the original paid basic swing and indoor charge recovery, not
all moves, visual appearance, wet/solar/dock charging or a real game save.


### Blade mesh and poses

The original 128×64 Blade model layer now stages the common body mesh and
blade geometry along with the original walk, print, recharge and seven
attack-state poses. It is available for the future renderer but is not
linked to an incomplete production entity. The original print clipping,
eye layers, weapon geometry and strike trails now have a Blade renderer
using the ordinary emissive fallback instead of unported global depth
staging. Pose blending, accessories and in-world client validation remain
pending. The normal client launch probe checks that the model bakes; it is
not a rendered entity test. Distribution audit compares
the original base and emissive texture bytes.

### Android water movement and recovery

The shared runtime now switches to the original constrained flying navigation
in water, uses the original depth hysteresis on exit, and does not drown or
drift with fluid current. An exhausted Android checks for a nearby standable
shore and only attempts the original bounded near-straight route. Otherwise it
rises and charges at the water line, or settles and rests on the bottom when
a solid ceiling blocks the surface. The real Blade GameTest fixture exercises
both open and covered pools and checks recharge without losing air.
Entity-aware collision shapes are used for the surface and shore checks;
the dedicated Android glass path cache, zero-gravity, construction lifts,
station hooks, and wet visual accessories are separate outstanding ports.
Neither Blade nor the natural Observation Post is enabled by this batch.

### Ruin fabricator linkage

The original ruin fabricator wave state, save keys, per-Android home assignment,
print cadence and killed-versus-lost tracking now have a port in the Fabric
module. A hostile Android can use its original kind's loaded fabricator for
dock charging. The actual Blade and fabricator are paired only in the test
registry. Production activation still requires the other original variants,
their three original design memories, and facility-origin effects, with no
substitute variants, rewards or natural structure generation enabled.

### Final survival progression acceptance

In an exact candidate distribution JAR, create a fresh disposable Survival
world and obtain the degraded control unit from a naturally generated
Observation Post cache (no ruin-ID injection, inventory grants, or modified
loot). Restore it in the Archive Terminal, obtain superconducting coil from
the Cooling Tower chain, and reach the first Precision Assembler. Save and
reopen normally once in this progression. Current fixture tests cover the
component operations, not this natural acquisition/across-save route.

### Saber server combat and crescent

The original Saber state machine now includes its thrust, sweep, directional
guard, riposte, energy costs, and crescent volley. The transient crescent uses
the original registered ID, range, color, one-hit bookkeeping, wall collision
and moon-shaped world-rendered effect. Only the effect is registered in the
distribution, with the existing emissive fallback instead of the unported
global depth pass. The actual Saber class is used in a dedicated server test,
not registered as a production entity; its model, accessories, design memory
and in-world render are still pending.

### Whip server combat

The original Whip movement and combat state machine is implemented with its
lash, bind/slow/pull, projected slam, close crack and original energy costs.
Entity aim and link synchronize and clear on release. The actual class is
registered only in the test mod; the body geometry, visible whip and slam
effects, design memory and production registry remain gated.

### Saber and Whip body rigs and world renderers

The shared 128×64 mesh now builds the three original ruin variant layers.
Saber adds its authentic hilt/guard; Whip has its handle and mirrored hair.
The original poses and pinned base/emissive textures are staged. The two
unbound world renderers include the scan effect, glow, Saber blade and shield
trails, and Whip curve, bound target and slam wave, using the same emissive
fallback as Blade. The graphical probe requires all three body rigs to bake;
it does not spawn or render these entities in a world. Inventory presentation,
accessories, global depth staging, original design-memory usage, and production
registration remain separate, and the natural Observation Post is still off.

### Ruin design memories

The three original stage-two design-memory items retain their model, textures,
five translated names and stack behavior. Their original persistent/network
component records all four upgrades and chooses the exact required
base/improved/Collapsar kit by tier. Registry entries are available for
integration and tests but not added to the creative catalog or any substitute
loot. The higher-tier kit items and recipes are not staged yet. The owned FE station
and transfer of memory upgrades into a printed,
controlled Android are the next real prerequisites. The hostile fabricator
and natural Observation Post remain gated and no acquired memory is promised
in Survival.

### Owned Android station core (fixture only)

The isolated owned platform preserves the base station's original 400,000 FE
capacity, 4,000 FE/t input, 40,000 FE/print, 100 FE per powered charging tick,
base-kit use and reusable memory. Owner/home, linked UUID, energy and two
implemented input slots survive NBT reload; an absent unit does not count as
a loss. It selects the exact type from the original memory and applies the
original health/speed/weapon state before printing. The server menu only
exposes the two validated slots to its live, nearby owner; no automation item
port, public menu, or recipe is enabled. Permission cards, team/program
policies, module slots, controller menus and full attack modifiers are not
ported by this checkpoint; until then the fixture deliberately fails closed.

For production, finish the original station block/menu and gated FE access,
authorize opening and every inventory mutation, and include the unmodified
Precision Assembler station recipe. Connect exact Blade/Saber/Whip registry
IDs and renderers with their real original facility loot and origin metadata.
Verify each linked kind, an unloaded and restored unit, and return-to-charge
across a normal save/reopen. Enable the original Observation Post placement
only after the complete template palette, loot/progression and lifecycle are
working; then perform the final fresh-Survival acceptance above.

### Exact three-kind bindings and original facility resources (fixture only)

Blade, Whip and Saber are now exercised through the exact original entity
registry construction, dimensions and attributes; the isolated test mod is
the only caller of this binding. The original unbreakable level-seven
fabricator block, renderer bindings, pinned models/textures and exact
facility loot are ready to connect. Only an instance printed by a facility
selects the original player-kill loot; its actual facility rank and linked
home persist. This does not enable the natural structure, an alternate
reward, or production registry/recipe exposure. Station UI, original
permission policy, owned variant controls and in-world acceptance remain
separate gates.

### Station screen and original permit policy (fixture only)

The station now has the original screen-handler ID and frame/slot positions
for the implemented inputs, full-width energy and live status sync, and the
original Shield Permit item membership data and interactions. A server opt-in
on the isolated fixture exercises ordinary no-permit sharing, explicit
permit members and the owner's vanilla team. Offline owner-name lookup uses
the original profile-cache fallback but is not a dedicated-server fixture. Unclaimed stations are always closed; before opt-in existing fixtures
remain owner-only. Only the owner can edit the permit slot. Every inventory
action rechecks distance, world, exact block entity and current policy,
including after revocation or replacement. No item automation or public
screen/permit/structure registration is enabled. Controller and program
modes, team-sharing server config integration and real client opening
of the station screen remain outstanding.

### Owned station block and original basic controls

The isolated integration now registers the real directional station block
under its original ID, with the original placement owner, FE input, powered
light, health comparator, screen binding and safe inventory drop on break.
The main Fabric initializer now registers that same block and its menu, and
the client initializer binds the existing screen. The exact original stage-two
Precision Assembler recipe, pickaxe tag and station loot are staged for the
normal build with the existing pinned visuals. The assembly regression exercises
200 ticks, 20,000 FE and the nine original inputs before obtaining the registered
block; the station behavior test uses the same main registry entries. Guard, 16-block Wander, Follow/Just
Follow and Escort keep the original numeric mode IDs and targeted behavior,
with collision-checked follow landings and guarded recall. Mode/retreat/
escort persist on both station and unit; immediate revocation checks and
exact ownership/home checks remain enforced. Breaking or replacing a
station clears the loaded unit's home without clearing its owner.

Patrol, programs, multi-unit controls, wireless charging, shared leader/
escort options, and full native-client menu/world acceptance are separate
dependencies. The port does not provide a new way to obtain a memory or permit;
it does not establish natural memory acquisition or a graphical station-menu playthrough.

### Natural Observation Post in the normal Fabric profile
The normal experimental JAR now includes the five unchanged upstream
Observation Post structure resources. The separate `observationProbe`
source set adds only verification code: no structure data or registration
overrides. The project already ports the original graded Jigsaw codec.
The probe uses the runtime ruin registry, finds the site using vanilla's structure locator with original
biomes and spacing, then inspects the naturally generated chunks. It checks
the cache, dock, sealed container and fabricator. A synthetic Survival
player joins through the server player list, opens the generated cache
using the ordinary block interaction, and claims one unit through menu
clicks. The probe checks the discovery and compares generated positions
and saved cache contents after restarting the same world. It does not
test player travel, a real client's screen, or full Survival progression.

For a disposable world only, use `fabric/run-observation-probe` with an
accepted EULA and server properties `level-name=observation-probe`,
`level-seed=284092`, `level-type=minecraft:normal`,
`generate-structures=true`, `server-ip=127.0.0.1`, `server-port=0`, and
both `view-distance` and `simulation-distance` set to 3. From `fabric`, run
`./gradlew runObservationProbe`, check `SINGULO_OBSERVATION_WORLDGEN_OK seed`
and clean shutdown, then run `./gradlew runObservationProbe -PobservationPhase=reopen`
and check the corresponding `reopen` marker. Never point this profile at a
player's world. The package audit requires the five original resources
byte for byte and excludes probe code. Hosted run 50629226135 passed generation, ordinary cache interaction and
reopen. The archive and cooling chain still use staged inputs. The integrated
client check for printing at the untouched natural station is separate; it
is not evidence until its explicit natural-ruin marker passes.

### Natural orbital crash sites and the Archive Terminal

The normal Fabric profile uses the structure and piece from NeoForge v0.30.1
(`802e98372d5d1bac52e46d830bfd2a7f5ffb0fbc`). Both variants share
`singulo:orbital_drop_pod`, the original biome tag, dry-ground and slope
checks, 24/10 spread, salt 19370619, piece coordinates and seed. The original
loot table supplies a written sample, crystal memory, prototype parts and
supplies. Its sample preserves the bounded `singulo:program` component and
the original copy recipe leaves the written card in place. Blank cards can
roll as supplies. Crafting them still needs the Procedure Card port. The
editor, program execution at stations, prototype consumers and full machine
reporting remain pending. The status lamp reads Fabric processing machines
and keeps the original status, light, comparator and manual states.

For a dedicated server test, use the Observation Post settings above with a
fresh `fabric/run-orbital-probe` directory and `level-name=orbital-probe`.
Run `bash gradlew runObservationProbe -PorbitalProbe` from `fabric`, then repeat
with `-PobservationPhase=reopen` after a clean shutdown. Require the matching
`SINGULO_ORBITAL_WORLDGEN_OK` marker for each phase. The probe uses vanilla
structure lookup, the generated piece and its central cache. A synthetic
Survival player teleports to the opening, uses the block, records discovery
and takes one crystal via menu clicks. A supplied terminal and 300 payments
of 60 FE process that crystal into one decoded record. The copy check uses
a separate blank stack in a read-only crafting preview. Restart compares the
saved cache contents and card program, piece location, variant and terminal
output. Travel, a real client, power generation and terminal crafting are
outside this test. Both phases passed on fresh normal worlds with seeds
`284092` (satellite) and `262` (pod). These runs used a local Loom 1.9.2
build with Unix domain socket support marked unavailable on the cloud host.

The guarded Research route still requires all five actual neighboring
sets, starting with Sunken Reactor and its unfinished encounters and rewards.
No guarded worldgen or alternate quantum fragment source is enabled here.

### Construction blueprint data foundation (0.29.0 format)
The upstream 0.29.0 `RecordedStructure` supports 32×32×32
regions (only the nullable annotation import differs). The separate corner
selection uses dimensions; records keep bounded palettes, exact block
states and complete-layer scans. It excludes air and block-entity payloads.
The original persistent and network component IDs are registered. The
selection helper never replaces the stored blueprint until scan completion.
The isolated fixture uses a private ItemStack and proves capture and
persistence; no blueprint item, scanner, construction station or recipe is
enabled by this batch. The next gameplay dependencies are the real powered
scanner and card slot/session, then editable plan placement, block/material
accounting, owner controls, construction-worker assignments and saved-job
pause/resume. Blueprint data compatibility does not imply this gameplay is
ported.

Ordinary Survival Observation-to-assembly gate: the cache, Archive Terminal
restoration, Cooling Tower nitrogen/coil, and first Precision Assembler all
have active mechanics. The original fabricator and three hostile Android
variant IDs now share the normal Fabric registry, with their existing client
renderers bound at startup. The five original structure files are now in the normal experimental
profile. Generation and cache consumption across restart passed in run
50629226135. The three-variant client fixture passed separately, using placed
stations. Test printing at the naturally generated station independently and
verify an exact packaged-JAR Survival route through the archive, coils and
first assembler without supplied intermediate materials.

### Powered construction scanner server slice (isolated)
The original `construction_scanner` block and block entity and stage-three
`construction_blueprint` card identity are registered only in the GameTest
profile. The scanner's one-card slot accepts the original item only. Its
500,000 FE buffer accepts up to 32,000 FE per insertion and exports none;
the default scan pays 10 FE per cell, including air, after each successful
layer, at 10 ticks per layer. The server fixes the authenticated actor,
actual card and its snapshot at start. Replacing the scanner, an invalid
actor or a card mismatch invalidates the session. Cancellation preserves the
old record and already-paid energy. Only a complete scan writes a new
record. Save/re-entry restores the original inventory/energy fields and
leaves an in-progress scan stopped, matching upstream; it requires a new
explicit start rather than resuming a partial scanner job.

This does not enable the machine in normal gameplay. Remaining gates: the
shared original scanner/blueprint-table menu, active-menu request validation,
in-world blueprint corner interactions/previews, Shield Tower access checks,
server-configured FE/timing, scanner placement/failure feedback, exact
models/locales, inventory preservation when picked up, and original recipes.
The test-only permission predicate and ItemStack save/load fixture are not
evidence for those gates or a whole-world scanner restart.

### Construction scanner's isolated menu bindings
The powered scanner now has the original `construction_scanner` menu ID,
inventory and offhand ordering, card slot 37, scan buttons 0/1 and original
full-width data indices for progress, status, FE, price and capacity. It
uses the real server card slot, not a copied client slot; every action and
slot mutation checks the active viewer, live block and current permission.
The scanner block can open it in the isolated registry, but this batch still
does not register the block/menu in normal gameplay or expose a substitute
screen or recipe.

Remaining menu branch: original blueprint-table block/slot and unaltered
machine controller/design size semantics and write actions, then the
real scanner/table client screen, detailed validation feedback and preview.
The full pass must still prove the real shield-region checks, original
configured timings, world pickup/reload, card interactions and recipes.

### Isolated Blueprint Table: original Cooling Tower card
The actual `blueprint_table` block has the original facing and shape, one
original blueprint slot, and the shared `construction_scanner` menu ID.
It recognizes the already-real `cooling_tower_controller` in the active
player's inventory, uses the original `cooling_tower` kind and 7–15 height
range, and writes the original component layout. Presets 7, 11 and 15
use the legacy index; other exact heights retain that index and also store
the exact size. Writing keeps the earlier free-built record, clears its
old transform and does not consume the controller. Controller and card
identity are rechecked at write and the table and scanner share the same
saved original card-slot format.

Only the actual Cooling Tower controller is supported in this isolated
profile. Other upstream controllers, returning to the earlier recording
via the card's world interactions, client table/scanner screens and preview,
real shield-region checks, original feedback/sounds/recipes and normal
registration are pending. Next bring the real Cooling Tower layout into
transform-aware material planning, without enabling an incomplete
construction worker or downstream station.

### Read-only construction plans and material survey
The original planner positions free-build recordings relative to the station,
rotates/mirrors the states with their coordinates, keeps the original
station/shaft orientation and offset limits, and surveys layers from the far
edge back. Cooling Tower cards use the same actual block layout as the
already-operating multiblock recognizer; fixed-shape Cooling Tower plans
rotate but do not mirror. The survey separates required, installed and
remaining counts before inventory reservation. It accounts for paired doors
and beds, double slabs, wall-torch item forms, waterlogged materials and
enclosed liquid pools; unsupported or exposed-liquid cells remain manual.
Repair counts only eligible openings. Read-only preflight rejects protected
or unloaded target and paired-half cells without altering the world.

No new controller type, station, worker, recipe or normal activation. The
next integration is a real authenticated station/job with the original
ownership and construction modes, exact material/energy accounting, and
permission rechecks at every actual block change. Forge-specific placement
and fluid snapshots, external storage, clearance/protected machinery,
scaffold exclusions, deployment and worker scheduling still need Fabric
implementations; the preview query alone cannot authorize execution.

### Isolated construction station and parked jobs
The original `construction_station` block and entity are registered only
for the isolated server test. The placer owns the station; access rechecks
the live actor, server, station and queried position. The authored card
uses its own slot, while 18 slots accept unchanged material stacks. The
transactional FE receiver keeps the original 1,000,000 buffer and 32,000
insertion ceiling. Preview uses the real plan and stock without spending
resources or placing blocks.

The upstream owner, origin, inventory, FE, mode and job fields survive
same-origin save/load. A loaded work job is intentionally **parked and
locked** until the real crew scheduler exists; no automatic world change,
reservation or worker adoption is executed. A relocated storage snapshot
does not adopt the old job. The isolated fixture does not establish whole-
world restart, salvage, region integration or real crew return handling.
Remaining next step is original Android eligibility/scheduler plus safe
cargo reservation and per-operation placement, then owner-visible station
controls, menus, configuration, recipes and assets. Normal registration
remains off.

### Owned Android construction staging
The isolated construction station can select a real owned, active, idle
guard in the original default recruitment range after an authorized
build/repair preview. Disabled work, another task, escrow, a full baseline
carry area, combat, jam, vehicle, wrong world/owner and inactive entities
cannot be taken over. It binds the Android to the exact station and moves
it to the genuine built approach using a priority-2 navigation goal. The
station and actor recheck the live binding and permissions; unloaded
worksites do not trigger forced chunk loads or teleporting. Cancellation
clears the staging goal and unlocks the card without changing Guard/Follow,
fabricator ownership or private cargo.

Original work, station/dimension and personal-mask keys are saved. Base carry
slot occupancy is read from original inventory NBT; unported storage/cargo
and escrow remain opaque and cannot be reassigned. This is staging only,
not the original full construction/clearance/lift navigation algorithm.
No placement, worker cargo transfer, automatic work start or production
activation. Next connect real worker task reservation/custody and original
PICKUP/PLACE/RETURN only with transactional material/FE and per-write
permission; original backpack, programs, work-console and escrow recovery
remain unported.

### Local construction cargo handoff
The owner can reserve materials the active blueprint still needs from the
real station stock, within the worker's normal assignment. Reservation
metadata does not remove or duplicate a stack. The Android's staging goal
picks up only upon reaching the real approach and only from its persisted
station instance. It stores the single physical construction load separately
from the opaque personal inventory and original escrow. The source slot
and count are provenance, not a second physical stack. Station/worker save
fields rebind at the same instance; a replacement at the same coordinates
cannot claim the old load. A cancelled loaded Android returns to that
approach and prefers the source slot, then compatible free stock. If no
room, the Android retains the whole load and its binding. Known orphaned
loads are intended for the original owner's pending-cargo SavedData, not a
drop or a replacement station.

This is limited to one local load per worker and coherent save/re-entry.
External storage, full carry/backpack integration, orphan inventory delivery
integration checks and crash-atomic cross-chunk reconciliation are not
claimed. Active placement, clearance and normal gameplay registry remain
off. The next step is the original worker instruction at a real reserved
build cell, with fresh site/owner permissions and reversible materials/FE
commit tied to that write; never place directly from the station preview.

### Authenticated single-cell dry construction
An isolated station can send its actual cargo-carrying Android to a
supported adjacent stand for one exact recorded cell. An occupied target
is never replaced. The worker must physically arrive, and the same live
owner, station, worker and stock binding are checked again before writing.
Only a simple dry full block is supported. One carried block and the
original 200 FE are reserved reversibly before setting the block; failure
releases both and success records the cell. The outstanding instruction
and completed-cell progress survive station serialization. Remaining cargo
still uses the original return route.

This uses vanilla bounds, world border, current owner build ability and
`ServerLevel.mayInteract` plus the explicit position permission passed by the
isolated station fixture. It is not wired to any production Fabric claims
adapter. Fabric's player-click or block-break callbacks are not a general
permission API for an Android placing a block. No normal station
registration, paired/fluid placement, clearance, scaffolds/lift, crash-atomic
world/entity persistence or autonomous full-layout scheduler is claimed.

### Isolated autonomous dry layout
A single authenticated start can execute a small recorded dry full-block
layout with one actual owned Android. The station finds the first
incomplete plan layer, uses the original horizontal Builder stand order
and distance scoring, and requires a reachable, loaded and permitted
stand with headroom. It obtains plan-limited stock, schedules an order
and waits for the real builder to arrive. The next layer is only eligible
after the lower one matches. The job keeps its worker/layer across station
serialization; it leaves mismatched occupied cells untouched. Work that
cannot find a valid stand or resource waits rather than teleporting,
replacing blocks or waiving the per-write checks.

Verified in the isolated server suite with two material types, three
recorded cells and two physical layers, without individual placement
orders. Not the full original multi-worker return-connectivity planner:
flight, scaffolds, clearance, paired/fluid paths, advanced stock, claim
integration and normal gameplay registration remain gated.

### Isolated paired construction
The recorded dry scheduler now accepts original complete door and bed
pairs. The original primary block drives one order, material and FE debit,
and the paired cell is part of the same checked write. Doors preserve the
original powered/open handling and require unchanged valid support. Both
positions must be loaded, empty and independently permitted; live checks
are repeated immediately before each write. An unsuccessful second write
restores the first position and reverses the FE and cargo reservation.
Only a successful pair notifies the surrounding blocks and records one
completed operation.

No production claims adapter or normal registry is activated. The
permission fixture for an upper-half rejection acts after a temporary
lower write; it is not a Fabric equivalent of NeoForge's global placement
event. Fluid and equipment/clearance routes remain separate.

### Isolated recorded water and bucket return
The original recorded-pool enclosure and live wall/support checks now
gate a worker's water order. The worker walks to a loaded, authorized
shore stand and rechecks the whole enclosure before committing. The
write accepts an empty recorded source cell, compatible flowing water or
a matching already installed dry non-block-entity material. It cannot
replace unrelated blocks, fill in ultra-warm dimensions or create water
without a physical water bucket. Water and 200 FE are transactional; a
successful placement converts exactly one carried water bucket to a
real empty bucket. The same station/worker retain the residual bucket
through save data and return custody, including when stock capacity is
temporarily unavailable.

The isolated test covers a recorded source pool, missing wall, denied
fill, successful fill and saved empty-bucket return with a real owned
Android.

### Isolated two-phase waterlogged slab
For an originally recorded waterlogged single slab, the same authenticated
job can install the correct dry slab with one slab item and 200 FE.
It must have real sturdy support and a valid reachable stand. The dry
base consumes a work operation but does not count as a complete blueprint
cell. Only after the original enclosure is intact does the builder carry
a water bucket to the shore, pay the separate 200 FE fill and return the
remaining empty bucket. It does not replace a wrong existing slab or
bypass a missing wall.

This slice is for recorded single slabs, not all waterloggable blocks.
Waterlogged block entities, deep/submerged construction, full original
shore/path planning, lava, native/production claims and normal registration
remain gated.

### Isolated temporary construction scaffold
The original `construction_scaffold` block and block-entity IDs, directional
connections, rail mask, light and collision geometry are present in the
isolated construction profile. An authorized station can stage a temporary
floor for its actual selected Android within the worksite or at the original
approach. It must be loaded, empty, unoccupied and currently allowed; the
temporary floor cannot replace blueprint blocks or unrelated terrain.
A floor holds the exact originating station identity and its owner across
save data. Occupied floors and floors still assigned to a worker are retained,
including during return. Otherwise, scheduled cleanup rechecks the exact
anchor, loaded station, current online owner authority and position policy.
A replaced station cannot claim its predecessor's scaffold. Legacy anchors
without Fabric ownership proof and offline/unloaded owners fail closed.

This supplies a usable temporary approach floor, not the complete original
floor switching, lift, clearance or automatic scaffold route planner.
Client scaffold visuals and the production registration/claims adapters
remain gated.

### Isolated construction station control
The original `construction_station` server menu, stock/player slots and
trailing module positions are bound to the real autonomous Build executor.
The original Start/Pause/Resume/Cancel button IDs and bounded worker Pick
payload use the current live owner, station and container session. Stale,
foreign, distant or replaced-station sessions cannot mutate the station.
Manual single-worker selection and bounded automatic selection use real
owned Androids. Other original job/actions remain rejected, and module
slots are reserved but inactive.

Pause stops pending writes and recalls unused cargo; Resume waits for the
return and continues from the actual placed plan. A paused job and its
blueprint lock survive station serialization. Cancel also returns unused
cargo and unlocks the card only after return, without removing earlier
construction or refunding consumed blocks/FE.

This is an isolated server gameplay path, not client screen/roster
rendering or original multi-crew, module, salvage, repair, clearance or
full controller parity. Production registration and claims remain gated.

### Isolated Event Horizon Shield Tower
The original `shield_tower_core` and five tower part IDs form the
real rotated 5×5×9 arrangement, including the required empty shaft
and exact crown. The core takes real Fabric FE, resumes from saved
energy/permit/catalyst, spends the original radius² FE and ages actual
tier-4 time-crystal/tier-5 singularity catalysts with the original
`uses` component and spent item IDs. Paid protection is runtime-only;
saved data is revalidated and cannot retain an old shield. The original
permit checks the 32-block sphere and member UUIDs. The exact active
tower can deny Fabric-native player break and block-entity interaction
and Singulo construction/scaffold changes; cutting its crown removes
only that tower's protection. No approval bypass for another shield or
any other installed access policy.

Still isolated: alternate multiblock transport ports, original catalyst
magazine/time-field wear/config, crafting progression, original UI and
renderer, generalized item placement/entity/attack hooks, explosions,
mob/spawn/repel effects and raid integration are not enabled. This is
not a universal Fabric claims API. Nothing registers the tower on the
normal artifact path yet.

### Isolated Time Crystal Incubator
The source reference for this isolated machine is NeoForge 1.21.1 RC1
(`80836c9527be2ca5e6f7bd4fd4ecd7b76c99d297`), specifically
`MachineBlockEntity.advance`, `TimeCrystalIncubatorBlockEntity` and
`guide.singulo.stage4.time.body`. The original stage-four
`time_crystal_incubator` keeps inputs 0–4, output 5, catalyst supply 6
and reserved sibling slots. The charged seed, echo shard, entangled
elements, phase-sync plate and minimum-tier Bose catalyst feed the
unchanged recipe. The loaded catalyst and same-kind reserve pay from
actual remaining charges. Completion spends the seed and catalyst once,
returns an exhausted seed in its input and queues the spent casing.

With the default Bose catalyst, growth costs 9,600 × 30,000 FE. Partial
payments advance work proportionally and zero FE pauses it. Growth
saves the fraction alongside whole progress, loaded catalyst, stored FE
and queued returns. Older saves retain their recorded whole progress.
The mixed-power GameTest supplies 120 half-rate and 9,540 full-rate
ticks, including a reload at half a tick and another after 500 units.
It checks the full 54,000-use output, rollback and single extraction.
The separate supply test exercises full power. These are Fabric server
checks, with no live NeoForge comparison.

The server fixture also stages the RC1 incubator board at 200 × 20,000 FE,
seed restoration at 2,400 × 10,000 FE, the four-module board and the
repeat nucleus board. Restoration keeps its integer FE credit and repair
count. Default seed life is floor(8 × 0.75^repairs) with at most three repairs.

The supply test assembles and places the incubator, restores a once-worn
seed, grows a 54,000-use catalyst and spends 36,000 uses on four modules.
It spends 4,500 more to reconstruct a nucleus from an actual compactor
precursor. The encapsulator board consumes two of those modules and the
new nucleus. The seed has five uses left, the catalyst 13,500 and the
board stock two modules. The original independent billet test still
supplies those three inputs to keep its own timing and restart checks.

The worn-seed control supplies the first nucleus, worn seed, three Bose catalysts,
frames, substrates, elements, coils, clock, echo shard, amethyst, phase
plates, steel, quantum modules, reactor shell, exotic matter, compressed
blocks, pressure crystal, equipment for assembly and compaction, and FE.
Reconstruction cannot bootstrap the first nucleus. No loot, advancement,
upgrades, other transformations, UI or normal registration are added.

### Entanglement Synthesizer and its original quantum inputs (isolated)

The unexposed stage-three synthesizer has the original five material slots,
pair output, reserved capacity cell, 400,000-FE buffer, 40,000 FE/t input,
and an input-only liquid-nitrogen tank. The isolated chain uses three exact
v0.29.0 recipe files: the Archive Terminal creates the quantum-fragment card
using one charge from the reusable original and one blank card; the formed
Cooling Tower draws three superconducting wires from one coil; and two
quartz, two amethyst shards, a diamond, one wire, one card, and 10 mB of
liquid nitrogen produce exactly two entangled elements for 600 × 4,000 FE.
Original Fabric convention tags still select quartz and diamond.

The isolated chain test creates real Archive, Cooling Tower and Synthesizer
block entities, supplies an original quantum fragment and one superconducting
coil as fixtures, transfers tower-generated nitrogen through the actual Fabric
ports, recreates the live synthesizer from its in-progress save, and checks
that a full output does not consume ingredients or fluid before successful
completion. The five locales and original visuals are staged; the compatible
client menu, capacity upgrade, phase-sync plate recipe, original precision
craft of the synthesizer and natural Research Building/raid discovery of the
quantum-fragment original are not activated. This is not normal Survival
availability: the original dependencies have no invented alternate recipe.

### Laser Cooler dual-fluid path (isolated)

The original stage-three cooler processes two exact v0.29.0 recipes. A
cold-atom cycle spends one authentic trap use and 10 mB liquid helium with
stardust and quartz at 4,000 FE/t for 200 ticks. The original exhausted trap
is replaced by the degraded form with its repair count carried forward; the
real output-side item API returns it. The Bose cycle uses four cold atoms,
two superconducting wires, either original muon-catalyst form selected by
the exact original tag (active sits in the loaded catalyst position), and
20 mB nitrogen plus 25 mB liquid helium for 800 × 8,000 FE. Both fluid draws
share one Fabric transaction and only happen on successful completion.
Independent tank amounts, active loaded catalyst and paid progress survive
the recreation of the block entity from its own in-world save.

The server test uses original formed-tower nitrogen, verifies an underfilled
helium path leaves nitrogen and FE untouched, exercises two real cold-atom
cycles and the active-muon Bose path, and sees the full-charge original
36,000-tick catalyst. It supplies the original cold-atom trap, muon catalyst
and superconducting wiring plus already-liquid helium as fixtures. The
compressor/gas → tall Cooling Tower → liquid helium route is verified
separately below. Trap discovery/restoration, muon production, spent-casing
completion in-world, lattice substrate, broader magazine exchange/upgrades,
and normal client/Survival availability are still unresolved. No fixtures
are distributed with the remapped normal JAR.

### Deep-stone helium line (normal experimental profile)

Displays and saves distinguish gaseous helium from liquid helium and the
tower's existing nitrogen. The original compressor recipe spends sixteen
ordinary helium-bearing stones from the exact original tag (deepslate,
cobbled deepslate, basalt, smooth basalt) for 20 mB gas and 160 × 20 FE. A
formed tower of height at least ten can liquefy 100 mB gas to 100 mB liquid.
At height ten the original time is 50 ticks at 2,000 FE/t. Gas and product
capacity commit atomically with the final energy tick. The free nitrogen
recipe retains fixed batch energy; it is not substituted for the original
fluid-fed recipe's per-tick rate. Selection counts fluid requirements as in
the original ordering and revalidates the tall structure before finishing.

The full line GameTest uses supplied ordinary vanilla stones (not mined
from a newly generated Survival world) and an original trap as fixtures,
but no helium or nitrogen is granted to the production chain. Compressor
gas actually transfers through Fabric storage to the formed tower; height
seven retains the gas and still makes nitrogen. At height ten the active
tower is recreated from saved state and finishes gas/liquid conversion.
Its extracted liquid actually runs the Laser Cooler cold-atoms recipe.
The normal experimental JAR now registers both fluids and includes the
original compressor and liquefaction recipes and helium-bearing-stone tag.
The same test consumes those normal resources, not duplicate test copies.
The transfer canister names the two fluids separately. The normal tower can
also fill the original Stage 3 helium cartridge from one empty cartridge and
250 mB gaseous helium. At height ten the fill takes 125 ticks at 2,000 FE/t.
A focused fixture stages gas through the real storage port and exercises
blocked output and exact consumption. Both original filled cartridges can
now exchange whole liquid doses with sided fluid storage (including by
right-click), without pipes. Nitrogen holds 100 mB and helium holds 250 mB
of liquid, not gas. The transfer refuses a partial dose or an inventory
without room for the resulting item. The Frost Module and Laser Cooler
remain isolated or unported; this is not proof of natural Survival
progression or full client UI.

### Echo Projector and Echo Sentinel arena (isolated)

The original Echo Projector block and block entity, room-bound Echo Sentinel,
shared RuinBoss, damage windows, ordinary safe-arena loot and default player
scaling have an isolated Fabric server registration. Both block break checks
and damage deny interaction during the original 100-tick emergence. The
saved room, UUID, projector links and emergence state are kept, and real
time, room drift, linked-projector mitigation, light bolts, lance/circle,
blink/strike and echoes retain the original behavior. Loading a saved
emergence also restores the boss bar's visibility gate. Only the exact
v0.29.0 ordinary loot table is staged to the isolated profile. Neither boss
or projector nor its loot table is enabled by the normal registry.

The fixture is an arena with a real Survival player and original projector
blocks; the entry adapter supplies the original room center and calls the
actual boss emergence. It does not install a surrogate Guardian Core,
open a cache or grant a quantum fragment. The test verifies genuine movement
and projectile fire, resume with the same boss UUID, normal Survival
projector removal and higher damage after exposure. It checks the unchanged
ordinary table is loaded, not that a full defeat was completed. Standard config defaults are
ported; custom server tuning, the loader-specific tiny-damage remainder
and potion conversion hooks, exact black-hole drop-protection integration,
awake-specific unlocks, full client model/audio behavior, actual Guardian
Core/vault callbacks and natural Research Building generation are not yet
proved by this slice. No new command, reward shortcut, or public gameplay
registration is added.

### Culture Facility encounter and restoration (isolated)

The server test profile stages the RC1 (80836c95) guardian, projectile and
both loot tables from pinned inputs. It uses the existing isolated core and
cache binding. A supplied arena models the original tank and vault offset.
The test accelerates the retreat grace period and player damage. It checks
ownership, emergence, retreat, victory, direct loot and the unclaimed cache
across the seed/reopen runs. The challenger collects the drops into a
vanilla barrel. The restart check compares the live barrel, collector, cooler,
core and vault with a snapshot that never supplies inventory.

On reopen, one earned nucleus goes into the assembled incubator. The
challenger quick-moves the cache stock and passes one untouched original
to restoration. Growth leaves seven of eight uses. The shared module
board spends 36,000 catalyst uses. The second earned nucleus and two
modules go into the encapsulator, leaving one nucleus, two modules and
18,000 catalyst uses. The independent worn-seed control still covers
reconstructing a nucleus. The same cooled-shell, billet and forge checks
carry the actual station and manufactured shell through to one ingot.

The shared collector board spends 400,000 FE and one Muon Catalyst.
The passive collector retains one crystal and 30 of the next 60 samples
at insufficient depth across restart. Restoring the column finishes the
second crystal in 30 samples. A rolled-back extraction and a committed
transfer feed exactly two renewable crystals and two collected drops into
four precursors. Surplus drops stay in the barrel.

The shared electronics batch uses 20,266,592 FE. It produces nitrogen,
coils, wires, coolant, six encoded cards, twelve entangled elements, a
Laser Cooler, six optical substrates and one quantum computing module.
The barrel carries the remaining nine coils, five elements, six substrates
and module across restart.

On reopen the same assembled Laser Cooler produces fourteen cold atoms
while the compactor makes the shell. The Synthesizer spends one atom,
one saved substrate and two amethyst shards on a Phase Sync Plate.
The cooler spends twelve atoms, six wires made from two saved coils
and three Muon Catalysts on three full Bose Catalysts. Together these
jobs and the tower consume 28,082,204 FE, 145 mB of liquid helium and
60 of 100 mB of nitrogen. The test checks a one-mB shortfall, a reload
at 400 paid ticks and a rolled-back withdrawal. The incubator board,
seed restoration and growth each spend one 36,000-use catalyst. Growth
also consumes the plate. Five coils, a cold atom and the worn trap remain.

The fixture provides the water column, red sand and lightning events,
a Sentinel Core (distinct from the earned nuclei), a fragment with six
uses, blank cards, a control unit with three uses, a capacity chip, five
Muon Catalysts, stardust, quartz, a trap with seven uses, liquid helium,
basic board materials, Nihonium frames, a clock,
amethyst, an echo shard, steel, exotic matter and a reactor shell.
It also provides the upstream machines and structures, compressed stock,
netherite, condensate, plates, ignition seed, mass pellets, helium
containers and fluid, and FE.

This covers the default encounter only. Natural placement, client assets,
awakened rematches, secondary record uses, non-default configuration and
ordinary acquisition remain outside the profile.

### Guardian Core, sealed Research vault (isolated)

The original unbreakable Guardian Core now starts the real Echo Sentinel for
an eligible nearby Survival entrant and binds the nearest original guarded
Research cache, its persistent identity/reconstruction revision, and the
exact actor UUID. The existing Research vault's 27 slots are populated by
the byte-matched v0.29.0 table, not a handout or substitute; ordinary access
remains sealed. A second core does not take over the claimed cache, and
reloading the core with its actor temporarily absent never spawns another
copy. A genuine death callback accepts only the linked, dead, emerged
actor and records a pending cache release if the exact cache is unavailable.
Do not steal a nearby cache or reopen a different cache at the same block
coordinates. The gate fails closed for legacy orphans; no administrative
override or cross-loader migration is asserted.

Earlier coverage includes a real automatic core-driven fight with
a Survival entrant and reconnect of the actual saved actor, and a separately
labeled callback-only completion fixture. The latter supplies the dead
actor state without calling death or granting any drops, and demonstrates
that only the original restored cache can receive the saved release receipt,
with its pre-existing loot counts unchanged. A separate isolated regression drives the linked actor through the real
player-damage and death path (accelerated damage fixture) and quick-moves the
original quantum fragments from the released cache into the Survival inventory.
The same arena now follows one set of earned parts through two parallel
production lines and a final precision assembly (RC1 80836c95). It reloads
the cache before and after claim, resumes a half-paid repair and checks
the missing-card gate and single extraction. The fixture supplies the
workstations except the manufactured cooler, a fresh catalyst, other
crafting materials, blank media, coolants and power.
It is not a normal combat playthrough, natural find, or full server restart.
The remapped normal JAR still omits the guarded Research loot and all natural
Research structure definitions. Other rooms, relays, commands and special
variants are not exposed by this Echo-only core registration.

Research Building's natural generation plan retains the original overworld
biome tag, nested rigid jigsaw pool and avoidance wrapper, random spread
45/16, salt 19370502 and original -20…4 start range. The wrapper needs both
real vanilla sets (ancient cities and trial chambers, radius twelve) and
all five actual custom neighboring sets (radius ten), not invented or
deleted set entries. The real template includes the now-tested Guardian
Core/Echo arena and cache, plus a tier-two sealed container and the original
Android/dock content. These remaining registry/loot and worldgen dependencies
must be coherent before trying the exact template or normal Survival route.

### Research Building placement and the original Quantum Key prerequisites

The original `singulo:avoiding` codec, direct nested structure and
registry-bound neighbor list are ported in the isolated profile. It uses
the real vanilla random-spread candidate query, original spacing-cell order,
square radius, frequency restrictions and each neighbor's authentic
biome/height generation check. A required unbound set fails closed; a
neighbor wrapper checks its inner structure to avoid recursive exclusion.
The pinned v0.29.0 structure, structure set, rigid template pool and biome
tag are preserved byte-for-byte under inert asset paths (all seven authored
neighbors/radii are checked), not active worldgen definitions. The avoidance
fixture uses actual built-in Trial Chamber and Ancient City registrations
with the vanilla normal generator/biomes/pinned seed, not a substituted
Research manifest or generated neighboring ruins.

The unchanged authored Research Building template is staged only in the
server GameTest mod. In a disposable test world, Minecraft's structure
placement resolves all 41 palette states and places the 51 × 15 × 23
template; the test checks all 14,602 authored block IDs in-world and
verifies the Quantum lock loot flag, both tier-two guard docks, real
Android fabricator block entities and the sealed Research cache's identity
and reconstruction revision. The regular Fabric JAR does not contain this
test template, and this isolated placement does not establish legal natural
generation or full-world persistence. A second isolated test brings a
Survival challenger into the untouched authored Echo room without a
fragment, lets the regular room trigger select its authored projectors and
vault, then accelerates real player damage to verify the defeat and loot
transfer. The real vault menu hands over its original fragments; exactly
one recovered fragment enters a fixture-supplied Archive Terminal with a
blank card. The original recipe pays 8,000 FE and one fragment use for
one quantum fragment card while retaining the recovered fragment. This
does not verify entering through the normal exploration route, defeating
the boss at ordinary damage rates, or natural generation.

The exact v0.29.0 stage-three Quantum Key recipe now runs through the original
precision board: two entangled elements, two cold atoms and one quantum
fragment card, with no alternative recipe or adjusted slots. The isolated
server check supplies those genuine items as fixtures, verifies a misplaced
part does not run or spend FE, and consumes all parts for one original
Quantum Key at 200 × 2,000 FE. No prototype opens tier two: the original
container, complete original tier-two loot and its armor/material behavior
are pending. Normal JAR excludes the stage-three recipe and natural Research
datapack; renderer and normal Survival acquisition are not proved.

### Isolated Research quantum lock

Tier-two containers use the original `sealed_container` block entity and same
phase/loot save keys, accept only the Quantum Key, and process the exact tier-two
loot data once. The isolated registration includes the real rare Gravity Boots
with the original armor stats, equipped fall protection and three wall jumps,
and the original stage-two Muon Bundle material. The boots' controls and
appearance are not yet verified in a real client. Natural Research generation,
the complete original neighbor sets, and natural acquisition remain gated.

### Lightning-to-optics progression

The original Fulgurite server event converts sand under a vanilla bolt (including
stacked rods) and its exact loot supplies the dry optical-substrate Laser Cooler
recipe. The real substrate is consumed by the original Tier-2 sealed container
board recipe. The test explicitly summons an ordinary bolt and supplies quartz,
entangled elements, a Tier-1 box and power; it is not a natural storm or full
Survival acquisition test. Sand-to-Fulgurite registration, canonical harvesting data and
pickaxe tag are now in the regular Fabric build, with no test-profile duplicate.
The substrate and sealed-container processing still use isolated registrations;
Research natural placement stays disabled.

### Sunken Reactor dependency: wired antechamber
Sunken Reactor is the root of the authentic avoidance chain: its 90/36
spread avoids the original Ancient City and Trial Chamber sets. Final Lab
adds Sunken Reactor; Hangar adds Final Lab; Android Laboratory adds Hangar;
Culture Facility adds Android Laboratory, and Research Building references
all five. None of these missing sets can be substituted or disabled.

The original relay and bulkhead now register with their original block/item
IDs and Stage 1 Creative entries. The existing Survival interaction test uses
the normal registries to exercise rotated/mirrored wiring, shared state, charge
item consumption and layered draining. No recipes or natural placement were
added. Guarded relay spawns still require their original encounter and remain
unavailable in the normal profile.
The original root Sunken Reactor template still needs the pressure shell/
glass, drag-floor and brake, tier-four lock/rewards, authored stage-five vault
and real mid-boss and Ergosphere encounter; the fixture does not implement
natural placement, nor does it expose a route to the boss.

### Sunken Reactor dependency: pressure materials and route
The original sealed/unsealed hull, pressure glass and welded hatch are registered
in the normal Fabric mod with their original assets, drops and tool tiers.
They are available in Creative; no crafting recipes or natural acquisition
were added. A Fabric player-break hook is limited to these actual blocks and
rejects stale state; Creative remains exempt as upstream. Original material
strengths, glass/neighbor geometry and piston denial are preserved. The
pressure glass uses the existing translucent layer. A test exercises normal
registry IDs, tool requirements and actual server loot; the client visual
result and natural placement are not verified. The original spherical/cylindrical/dome geometry and cardinal route
lookup are available, with a fail-closed full wired-panel check bound to an actual
core location. Missing panels are never regenerated or overwritten by this
lookup. The fixture exercises the real server Survival break handler and a
wired relay/rotated sphere gate; a genuine natural room, restored world, boss
victory repair/unseal, the other two room variants and modded grief hooks are
not claimed. Sunken Reactor and dependent worldgen remain disabled.

### Sunken Reactor dependency: frame-drag ring
The original tangent force (0.13 maximum contribution along travel, capped
increment, no vertical/lateral change or creative-flight force) and irreversible
same-segment 48×8 brake now register in the normal profile with the original IDs and graphics.
The real site lookup uses only already loaded starts and exact authored pieces;
manual layouts without natural Sunken use the original local bounds.
The last platform's wired relay is a separate authentic encounter step: operating
a brake does not activate it or bypass defenders. Floor/brake states are vanilla
persistent block state. As upstream, a one-shot brake only scans loaded chunks,
so already stopped tiles survive reload but a floor absent at activation is
not reconciled yet. No forced loads or normal world generation enabled.

### Sunken guarded relay: Hull Repairer
The original flying Hull Repairer (registry/attributes, emergence, orbit,
three-shot sparks, tier-two defense drones, slam and interruptible repair)
is now linked to its exact guarded relay in the isolated server profile. An
actor receipt can update only its own current loaded relay and saved binding.
The original hull-repairer loot data stays isolated; the earlier foreign
Containment Hauler ID remains unregistered. The ordinary artifact does not
register this entity or unlock natural Sunken generation. The original
client renderer compiles but is not registered for normal clients. The
Android-jammer integration, natural fight, full victory/reward pickup and
larger reactor boss are not yet claimed.
The shared Horizon Bolt now uses the itemless vanilla projectile base: saving
an in-flight bolt had crashed because the old throwable-item base tried to
encode an empty stack. Save/reload preserves real ownership, damage and
render parameters without adding a made-up carrier item.

### Sunken Guardian Core: isolated Ergosphere Leviathan opening
The original authored pressure gate and completed wired relay authorize the
primary vault at its authored position, not the nearest cache. The isolated
dedicated-server Survival canary verifies denial with closed and manually opened
panels, real relay activation, the original 230-tick emergence and first-form
orbit, entity NBT recreation, and that both caches stay sealed. The six opening
cues use the original resource IDs. No client playback or full process restart
was tested. Multipart combat, later phases, legitimate victory and rewards, the
client renderer, ordinary initialization and natural placement remain disabled.

### Isolated Singularity seal
Tier four reuses the original sealed-container block entity and consumes the
original Singularity Key. The isolated test uses a supplied key and existing
stored items, not natural loot or an assembly shortcut. Natural Tier-4 opening
remains out of scope: the authentic loot registry and stage-five key inputs
(Hawking condensate, vessel and gravity stabilizer) are not available together.
### Isolated Leviathan first dive
The near-arena Survival test now follows autonomous original windup, dive and
head damage to the same challenger. Original head contact damage and knockback
are used during the dive only. The opening attack is not replayed after saving
the spent flag; active attack state is not restored. Multipart targets, regular
body contact, later attacks/forms, victory, rewards, normal registration and
natural generation are still gated. Client rendering/playback and a full
restart at the attack are unverified.

### Isolated Leviathan abandonment and retry

NeoForge v0.30.1 checks the arena every 20 ticks after emergence. A living
Survival or Adventure player resets the count. Creative players and spectators
do not count. After 180 consecutive empty checks the actor returns to its core
unless `wardenResetOnLeave` is false. The isolated Fabric guardian profile
reads this original key from optional `serverconfig/singulo-ruins.properties`
in the world directory at server start, following the Fabric transport
configuration convention. Missing or invalid values default to true. The
adapter never writes a file or changes entity or block entity NBT. A bound
actor defers the reset while its home chunk is unavailable, so the saved core
can clear its own actor UUID without a forced load.

The isolated chamber test completes the wired relay and waits through the
230-tick emergence. It uses the upstream `skipResetGrace` helper to advance
the empty counter to the last check, then lets the server perform the actual
check. It covers cancellation by a present challenger, sealed and unchanged
primary and spare caches, no item or XP payout, and reentry. A detached actor
loaded from NBT exercises an unloaded home separately. This does not cover
a full three-minute wait, a live chunk unload/reload or server restart.

The Sunken Reactor still needs multipart combat, the remaining attacks,
boss drops and high-tier lock rewards.
Normal registration, world generation and loot remain disabled.

### Isolated Sunken Reactor vault contents

Source baseline: NeoForge v0.30.1 `802e98372d5d1bac52e46d830bfd2a7f5ffb0fbc`.
After the wired relay completes, the Guardian Core calls the original
`refillIfDue` on its authored cache before spawning the Leviathan. An
unsealed cache is considered for regeneration only after an exact prior
binding. The default interval is 14 game days from empty. The original
27 slots, fill flag, empty time, guardian identities and revision remain
authoritative. Sealed interaction still runs the shared cache code.

Only the GameTest profile carries `singulo:ruins/sunken_reactor` and the
stage-five epic `singulo:jet_condensate` item with its original resources
and five translations. Each roll contains 3–5 exotic matter, 2–3 jet
condensate, 1–2 Hawking condensate and 2–3 crystal memory, with a 35%
chance of one overclock chip. No first-only table exists for this vault.
The ordinary profile still excludes the encounter, table and worldgen.
The isolated release path is described below.

Run the Leviathan opening and Guardian Core GameTests with the complete
isolated item registrations. Use a fresh disposable world for
`-PpersistencePhase=seed` and the same world in a second process for
`-PpersistencePhase=reopen`. The vault test waits for the real encounter
and compares both caches and the core against a test-only NBT snapshot.
The snapshot is never used to populate the room. Repeated sealed use,
live defeat callbacks and a projected refill date must leave both caches
unchanged. The existing retreat test also compares the roll after retry.
This fixture covers the chamber only. It does not establish natural
generation or successful reward collection.

### Isolated Leviathan ordinary head damage and vault release

Based on the vault at `f574e5a0` and NeoForge v0.30.1
`802e98372d5d1bac52e46d830bfd2a7f5ffb0fbc`. The ordinary damage path
uses ten armor points, existing per-attacker windows and the original
two-thirds and one-third health thresholds. A large hit stops 0.01 HP
below the threshold. On the next AI tick the actor starts its 80-tick
molt or its 50-tick submergence followed by an 80-tick ascent. Hits are
rejected throughout emergence and transformation. The skeletal and wyrm
forms appear at the original burst ticks. The existing abandonment logic
continues to run during transitions. A fresh challenger after a reset
starts in the first form with the same sealed roll.

Only the ordinary bound actor dying inside an accepted final-form hit can
signal the core. Bypass damage remains disabled in this profile. The
existing pending victory flag waits for the exact cache identity and
revision. Repeated death callbacks cannot refill the vault. The existing
form and health fields survive loading. As upstream, the transition timer
is transient and a pre-burst save at a threshold restarts that transition.

The isolated Survival tests accelerate player damage magnitude and the
empty-arena grace period. They check transition boundaries, retreat, a
late entrant, live and duplicate notifications, the original inventory
transfer and no additional drops or XP. Seed preserves a skeletal encounter
and a second consumed vault. Reopen checks both and finishes the resumed
fight with a substitute cache temporarily present. The pending receipt
uses an in-memory NBT round trip. The tests do not simulate mouse input.

Multipart hits, later attack patterns, flying plates, rendering, new
sound cues, awakened fights and boss loot are outside this slice. Ordinary
Sunken registration and natural generation remain disabled.

### Isolated Leviathan arrow hits on the body

This path depends on the final-form death and vault logic in `3f7a3804`.
The v0.30.1 head trail drives twelve transient hitboxes. The first is
1.9 blocks behind the head and the spacing is 1.7 blocks. Radii decrease
from 1.15 to 0.53. The server rebuilds the trail after loading. Parts have
no separate registration, tracking, saves or drops.

The GameTest server includes intersecting parts only for player-owned
`Arrow` entities. Vanilla still limits the ray to the projectile movement,
clips it against blocks and selects the nearest eligible hit. The head
keeps its usual damage. The body passes 60% in form one and 90% in later
forms. The tail passes 160% in all forms. The parent applies armor,
per-attacker windows, health floors and the existing final death checks.

The targeted chamber fires unenchanted arrows at a moving body and tail
and checks a shot blocked by stone. Direct damage calls exercise stronger
hits, independent attackers, the tick 9/10 boundary, detached parts,
emergence and transformation immunity. A resumed fight uses a direct
tail hit to finish while the original vault is absent. The fresh fight
keeps the original head-kill test. Client picking, melee routing, other
projectiles, outgoing segment contact and plate attacks remain pending.
Ordinary input, registration, rendering and worldgen are unchanged.

### End Void Collector (normal profile, Creative acquisition only)
The original collector, dust, block entity and collection sound now register in
ordinary Fabric games. Creative can place it; only an unobstructed column to
the bottom of the End collects dust (one per 1,200 eligible ticks, no energy).
Right-click collects what fits and leaves any remainder in the one-slot output;
vanilla hoppers and the Fabric item port support extraction, never insertion.
Original block drops, material tier, appearance resources and saved output/progress
are retained. The original Stage-4 recipe is still gated on its authentic inputs
(Nihonium Frame, Quantum Computing Module, Optical Lattice Substrate and the
finite Bose catalyst). This is not a Survival acquisition route. Time-field
boosts, full-world restart and the active appearance/audio in a client are not
verified or claimed here.

### Deep-Sea Pressure Collector and Pressure Crystal (normal profile)
The RC1 stage-three Precision Assembler board costs 400,000 FE and
24,000 Muon Catalyst uses, with its stock basic frame, steel, pistons,
diamond and clear glass. The assembled collector is the actual production
block, not a fixture. It makes Pressure Crystals without FE at water depths
of 16–48 blocks, at one per 1,200 ticks at maximum depth. It shares the
Void Collector's saved output, manual retrieval and extraction-only item port.
At each staggered 20-tick check, a continuous column of at least 16 water
sources contributes depth / 48 of the maximum rate, capped at 48. There is
no random roll. A completed crystal blocked by full output can settle after
pressure falls, without earning new progress. Manual overflow stays in the
collector on Fabric. The normal jar excludes the compactor and both test
tanks. No client visual/audio or whole-Survival run is claimed.

### Isolated stage-five Gravity Field Stabilizer
The exact original 21-cell board recipe uses three Exotic Matter, two Optical
Lattice Substrates, four Void Dust and two Cold Atoms at 100 FE for each of 400
working ticks. The isolated test collects all four Dust in the End before
running the machine; remaining ingredients are authentic fixture inputs. This
does not unlock normal fabricator progression, the vessel, Hawking Condensate
or Singularity Key assembly.

### Empty BH Containment Vessel assembly (normal profile)

The two v0.30.1 Cooling Tower recipes each turn one Entangled Element and
either four Superconducting Wires or sixteen Superconducting Cables into
eight Topological Wires. The base cost is 400 ticks at 4,000 FE/t. An
unmodified seven-level tower needs 286 work ticks (1,144,000 FE).
The Precision Assembler uses four of those wires, two Meteoric Iron Ingots
and two Superconducting Coils for one Magnetic Confinement Ring. The next
board uses that ring, four steel plates, one Optical Lattice Substrate and
three clear glass blocks for one empty vessel. Each board costs 20,000 FE.

The GameTests use the normal items, recipes and machines with supplied
materials, structures and power. The cable test fills the nitrogen tank to
isolate the batch, checks insufficient input and output space, then reloads
the tower from its own in-progress NBT. Natural Quantum Data Fragment
acquisition and Laser Cooler assembly still gate fresh Survival progression.
Filling the vessel with Hawking Condensate and Exotic Matter remains isolated.

### Particle Accelerator collisions (isolated, RC1)

Only GameTests and the disposable launch probe register the accelerator controller, tubes,
focusing magnets, magnetic monopole and monopole upgrade. GameTests stage
the original three part grids, upgrade grid, three collision recipes and zinc tag. The controller accepts energy,
two material inputs and hydrogen, and exposes only slots 2 and 3 for extraction.
Horizontal square rings span 8–32 blocks with magnets in all four corners
and at least side minus one magnets overall. Nihonium requires side 16.
Broken rings reset work, blocked outputs preserve it. The controller
rechecks after track edits and on reload. The bonus draw uses the original
0.001 × side / 32 per completed collision. Tests inject fixed draws around
the threshold, not a statistical estimate.

Slots 4 and 5 are manual. Monopole doubles speed and divides FE/t by 1.5,
while the alternative overclock chip defaults to 3× speed and 4× FE/t.
Mk1 raises storage from 100,000 to 1,000,000 FE without increasing the
10,000 FE/t receipt budget. Test worlds optionally read existing Java
properties in serverconfig/singulo-accelerator.properties on startup and
successful data reload. Keys are machineEnergyMultiplier (1),
machineBufferMultiplier (1), overclockSpeedMultiplier (3) and
overclockPowerMultiplier (4). Only an explicit zero price permits ticks
without FE. Work retains the old paid fraction until the next advance.
Old saves without work_rate use each original collision's base FE/t.
The isolated client verifies installation and removal by quick move.

The test mod also stages the original multiblock port board and drops.
Only the two positions perpendicular to the controller-to-ring direction
connect. All six faces relay the same inventory, hydrogen tank and receive
budget. Only products eject, every eight ticks, including while paused.
Links are transient and rechecked after replacement or reconstruction.

The controller and linked port open the same fixture menu. Its separate
test wire ID carries the controller position without changing the normal
machine payload. The 24 split words include RC1's last FE payment, speed,
fraction and ETA. The four process slots and power switch are functional.

The default disposable runClientProbe continues after the title check in
a fresh flat world. It opens the port, clicks the power switch, reads the
running and paused PNGs, checks both glyphs and compares paused NBT with
the client's work and energy before resuming. The launch log records the
pixel checks. The existing artifact list retains only the title PNG from
this profile. Other client probes do not register the accelerator.
Only the hydrogen collision is staged for this UI check. Full idle recipe
diagnostics and a matched live NeoForge comparison remain outstanding.
The existing Handbook illustration stays available separately. Mk2/Mk3,
track visuals and other multiblocks' port roles remain outside this slice.
No normal registration or Survival unlock.

### Building a working accelerator from processed materials (isolated, RC1)

The server fixture refines 56 raw copper with 1,750 mB water into seven
bismuth and 42 copper ingots. A seven-level tower produces 200 mB of
nitrogen, turns 40 of those ingots into 20 coils and converts eight coils
into 24 wires. The compressor and kiln turn 56 tuff into seven zinc ingots.
The kiln also processes eight raw meteoric iron. Upstream cost is
1,831,908 FE at the Fabric defaults.

A Survival player's crafting menu consumes the grids for 23 tube crafts,
eight magnet crafts, one controller and one pair of ports. One tube goes
into the controller and the last two copper ingots go into the ports.
Block items build a side-16 ring with 45 tubes and 15 magnets. A missing
corner prevents linkage. A spare magnet, two coils and one wire remain.

The two real ports carry inputs, power and automatic barrel delivery.
The test pauses the first collision through the menu after 60,000 FE,
reloads its block entity, checks the stopped buffer, resumes and holds
the seventh output one FE short. At 600 FE/t and 200 ticks per full
collision the seven pairs cost 840,000 FE. Extraction checks rollback
and a second reload. The independent frame test below still supplies its
own ingots. Neither test unlocks the accelerator in the normal jar.

Fixtures supply the upstream equipment, bench, barrel, FE, water, tuff,
raw copper and meteoric iron, 118 steel plates, 32 basic frames, twelve
ceramic substrates, two basic circuits, 46 glass blocks, four iron ingots,
one diamond, 20 redstone dust and a control unit with five uses left.

### Nihonium Frame (server GameTests only, RC1)

The stage-three precision board uses one Basic Frame in the centre, two
Nihonium Plates horizontally and two Superconducting Wires vertically.
It makes one frame in 200 ticks at 400 FE/t without a catalyst. The chain
test supplies zinc and bismuth ingots, the frame base, wires, machines
and power. Eight side-16 collisions produce eight Nihonium for four kiln
ingots and four compressor plates. The two frames cost 646,400 FE each
including assembly. The test reloads actual work in progress and checks blocked
output, the last FE, aborted extraction and committed withdrawal.
The shared Fabric assembler holds a partial tick's FE in its buffer.
RC1 records that amount as fractional work. Both require full payment.
Only server GameTests stage the frame board, artwork and registered item.
The accelerator and downstream Nihonium recipes remain gated.

### Degenerate Compactor (isolated server and client tests, RC1)

The eight stage-four precision boards include both frame patterns. The
controller uses one full Bose catalyst (36,000 uses) and 160 × 20,000 FE.
The direct-feed 5×5×5 shell uses 44 frames, 35 plates, 12 vents, four
windows, a ram, an anvil and a controller. The 27 interior cells must be
air. Enabled controllers check loaded cells every 40 ticks. A failed
check clears work. Switching off retains it, even across a block entity
reload. The default 4,000,000 FE buffer accepts 400,000 FE/t in total.
Six Lv2 compressed blocks and a pressure crystal produce one precursor
in 200 ticks at 20,000 FE/t. A short payment advances fractional work.

Only the server fixture admits the two RC1 nonmetal Lv2 recipes in normal compressor
mode (20 ticks at 40 FE/t). Nine ordinary Lv1 blocks yield one Lv2. The
priority-one variant requires eight marked Lv1 blocks. Its Fabric components
ingredient checks the original mixed-source flag without requiring exact
stack components. The mixed test makes marked blocks from three sources.

The chain compresses 486 cobblestone into 54 Lv1 and six Lv2 (15,600 FE).
It assembles the Deep-Sea Pressure Collector for 400,000 FE and 24,000
Muon uses, places it and harvests three crystals at full depth. Two go
into the anvil and one goes into the precursor. Another assembler runs
all eight boards (3,520,000 FE and 60,000 Bose uses) with one manufactured
Nihonium Frame for the controller. Of 64 frames, 17 feed the other boards.
Placing the 98 blocks leaves three frames and one plate. The test checks
that a missing anvil prevents work and reloads block entities halfway
through anvil assembly and precursor production.

The controller now takes a manufactured Quantum Computing Module and
both Optical Lattice Substrates. A seven-level tower produces 300 mB of
nitrogen, twelve coils, three wires from one coil and a filled cartridge.
Three control-unit uses and 120 mB pay for the coils. Filling costs 100 mB
and three synthesizer runs use 30 mB, leaving 50 mB. The Archive Terminal
spends the last three uses of a supplied fragment and three blank cards.
The synthesizer makes six elements. The module uses four, one basic circuit
and the filled cartridge (200 × 100 FE). The Laser Cooler uses one element,
quartz and real lightning loot (400 × 4,000 FE, dry). One element remains.
Neither job takes a catalyst. The test checks incomplete inputs, reloads
both paid jobs and verifies single withdrawal before controller assembly.

The same base assembler first builds the Laser Cooler from one tower
coil and supplied parts, including the Sentinel Core and Muon Catalyst.
It refills the 100,000 FE buffer for 240 × 2,000 FE. The test withholds
the core, reloads after 120 and 239 paid ticks, checks the one-FE shortfall
and then pays the final FE. The catalyst spends 24,000 uses and returns
one casing. The actual placed output processes the optical substrates.
The three RC1 catalyst boards retain saved 100 or 400 FE/t terms for
unfinished batches only.

One coil goes to the ram, four to the controller and two to recovery with
the precursor and second Nihonium Frame. Three coils remain. The chain
costs 23,842,392 FE at Fabric defaults, including 9,813,992 FE for cooler
and electronics supply. Fixtures provide other machines and the tower,
water, raw materials, core, fragment, blank cards, circuit, control unit,
power, catalysts, frame wiring, topological wire, magnet and two extra
Nihonium Plates. Natural core and fragment acquisition and ordinary
cooler and module assembly remain outside this chain. The focused
shape and payment tests still supply Lv2 and a crystal directly. This does
not establish survival access to Lv2 compression
or the upstream isolated machines.

The isolated compactor accepts Collapsar Lining only in plate positions.
RC1 80836c95 counts these on each 40-tick shape check. The speed bonus
is 5% per plate up to 20. The guide describes constant total energy, but
FixedShapeControllerBlockEntity.Compactor inherits the non-fixed branch
of MachineBlockEntity.fixedEnergyPerCraft. The fixture follows that code:
20 plates reduce the precursor to 100 ticks at 20,000 FE/t. Four plates
come from RC1's stage-five precision board (160 × 100 FE). The test makes
the Nihonium Frame and supplies plates, wires, frame base and the original
Collapsar Ingot. The billet, forge chain and additional boundary-test
panels are outside that production proof.

Slots 5 and 6 are manual only. The first accepts a Monopole Upgrade
(2× speed, divide FE/t by 1.5 and round up) or Overclock Chip (defaults
3× speed, 4× FE/t). The Mk1 buffer minimum is below the 4M FE base and
does not increase it. The controller uses the isolated accelerator's
shared rate settings. Progress keeps its paid proportion until the next
debit, including across reloads. Mk2, Mk3 and projection remain absent.

The server fixture also loads the RC1 stage-four shell recipes. Four Lv3
blocks, four precursors, a Lv2 metal block and 1,200 mB of liquid nitrogen
take 900 ticks at 50,000 FE/t. The alternative consumes 32 strange matter,
a Lv2 metal block, an entangled element and 600 mB in 800 ticks at the same
rate. The tests run the seven-level tower and normal-mode compressor (nine
Lv2 blocks per Lv3 at 40 × 80 FE and nine Lv1 metal blocks per Lv2 metal
at 20 × 40 FE). They supply the lower blocks, crystals, strange matter,
element, structures and power. They check final settlement after a paused
reload and a one-FE shortfall. Old work without a recipe ID is dry only.

In the isolated profiles, RC1 multiblock ports can replace exterior plates
only. A complete shape check binds all of them to the controller. The six
faces share its 400,000 FE/t intake, four item inputs and one output.
Links are transient. Revalidation handles rotated shells and replacement
ports. As in RC1, switching off pauses shape checks and leaves already
linked ports usable. They push products every eight ticks, including when
stopped, skipping the same controller and its other ports. The precursor
is dry. All six faces share the controller's 8,000 mB input tank. This
fixture accepts only liquid nitrogen, mirroring the pipe recipe filter.
It has no fluid output or configurable sides.

The disposable accelerator client also opens this controller through the
shared multiblock menu and frame. The direct-feed precursor uses four stock
inputs, one product, a power switch and the same display words as the
accelerator. The RC1 structure indicator shows 5 while formed. Its menu
reach is 14 blocks. The controller validates its viewer, active menu and
block entity. The fixed-position stock slots retain their RC1 locations,
and the input gauge shows the shared tank. Linked ports open the same menu.
The size tooltip reports the lining count and capped speed factor. The Japanese/English probe uses
supplied Lv2 blocks, a pressure crystal, FE and 4,000 mB of liquid nitrogen.
It checks the half-full gauge, pauses, resumes, removes
and reinstalls the ram while the menu stays open. It then equips both
rails and checks a single lined panel at 95 ticks and 13,334 FE/t.
The server tests cover
fractional paid work across reload. Compactor assembly boards remain
server-fixture only. The normal jar contains neither controller nor menu.

### Accelerator containment (server GameTests only, RC1)

A server-fixture mixin accepts the original six-ingredient stage-four
precision board for the outer collector (240 × 20,000 FE). Its separate
board test supplies the precursor and frame. The combined chain makes
both as described above. The legacy crafting grid is excluded.
A finished collision advances one available outer collector. Eight yield
one block. A full collector still contains the ring, and the next available
collector may advance. The saved output and partial count survive a reload.
The 20-tick connection display is transient.

Uncontained sides 24–32 below one fifth of capacity after payment roll
strictly below 1/400. Tests control both the draw and air search. The
isolated server supports strangeletEnabled (true), strangeletMaxBlocks
(512, range 0–4096) and strangeletMaxRadius (8, range 0–32) in the same
test properties. Conversion uses Fabric's existing conservative terrain
protection for all live shields. RC1 specifically tests shield level 4.
Collector UI, magnetic bottle interaction, milestone, client effects and
a live shield comparison remain open. The graphical launch probe keeps
its existing subset and does not register containment.

### Isolated original Hawking Collector attachment
The original kiln smelts Nihonium, the compressor makes Nihonium plates, and
the Stage-5 board consumes both actual plates to produce the collector. Raw
Nihonium and other original materials are test inputs. The authentic raw source,
a size-16 particle accelerator with zinc and bismuth, is now tested separately
in isolation and remains unavailable in the normal profile.
This does not register the Penrose reactor or produce Hawking Condensate;
no normal acquisition, filled vessel or Singularity Key recipe is unlocked.

### Isolated Genesis Engine first kindling

NeoForge v0.30.1 `802e98372d5d1bac52e46d830bfd2a7f5ffb0fbc` checks eight frames
and twelve pylon blocks every 40 ticks. Use one Primordial Seed on a formed
cradle, then supply 1,500,000,000,000 FE at up to 1,000,000,000 FE/t across
all faces. These are the original defaults. Each active tick drains the
whole buffer and caps charge at the target, including on the last tick.
Redstone, the server-side manual stop and an incomplete structure pause
kindling. The isolated port remains open for stabilization.

GameTests supply the structure, seed and power. Seed and reopen use the same
disposable world to check the stopped core with both charge and buffered FE.
The original seed recipe requires an Ergosphere Chapter, four Hawking
Condensate, an Artificial Star Core, eight Exotic Matter and one use of an
Anomaly Sample. Its acquisition chain remains unavailable. A filled vessel
cannot seed the core. There is no normal registration, recipe, menu, visual
effect or natural seed acquisition in this slice.

### Isolated Genesis stabilization

The v0.30.1 baseline has no shield or accelerating field. Each formed tick
spends up to 100,000,000 FE from the same 4 GFE buffer. A partial payment
is spent without progress. Manual stop and redstone block new input and
progress while stored maintenance and instability timers continue. A broken
structure freezes maintenance, progress, instability and both countdowns
after the next shape scan. Repair resumes the same phase.

The first warning occurs after 600 ticks. The original 80 + 200 tick surge
counter is decremented before the active check. At 100 instability the
core loses up to 1,200 ticks of progress. The isolated tests exercise the
collapse, the full 4,800 progress target and the handoff to birth with
the original seed formula. A second dedicated process compares a broken
core during a warning to a test-only snapshot before repairing the pylon.

This covers server state and FE accounting only. Shield and time-field
modifiers, event encounters, collapse damage, audio and visual effects
remain absent. No normal registration or acquisition paths are enabled.

### Isolated Genesis birth and overworld storage

The v0.30.1 birth clock continues without power or a formed structure.
At tick 420 the core appends its seed and traits to the overworld's
`singulo_galaxies` data. The two arrays retain the newest eight pairs.
Existing seeds keep their original traits, and missing legacy traits load
as zero. At tick 600 the core enters COMPLETE. Synthesis, subsequent seeds,
observatory hooks, milestones, record unlocks, packets and presentation
are outside this slice.

The paid stabilization test follows every birth tick through completion.
In a fresh seed world it also saves copies of the real core at 419, 420
and completion in an unticked chunk. Reopen checks the actual overworld
record before ticking the copies. Two extra test fixtures cover a pending
distinct seed and a post-registration seed no longer in the list. No GUI
or item acquisition is involved in these recovery fixtures.

### Accelerator to Penrose rings (isolated server GameTest, RC1 80836c95)

The original stage-five reactor_shell recipe uses one Degenerate Matter
Shell, one Nihonium Frame, three Superconducting Coils and one Time
Crystal Module. The formed compactor consumes 50,000 FE/t for 1,200 ticks
at default settings, with no coolant. All 24 blocks must fit. At 48 blocks
the next batch waits without charging. Removing eight allows an exact fit.

The side-16 ring receives 20 supplied zinc/bismuth pairs for the first
five batches. Another 32 pairs run on the same accelerator while the
compactor works. Together they yield 52 Nihonium, 26 ingots, 26 plates
and seven frames for 7,923,200 FE. Six compactor batches cost 360 MFE.
The first five retain their original deadline, paid reload, final FE,
rollback and exact-fit checks. Of 144 shells, 120 form the plain ring
positions and 19 go into assembly. Five remain in stock.

The same assembler makes six gyro drives and twelve reactor stabilizers
at 100 FE/t. It also makes two gravity field stabilizers and four time
crystal modules for the controller. The controller board uses RC1's
100,000 FE/t for 180 ticks. Those assembly jobs cost 18,804,000 FE.
One supplied time crystal catalyst pays 6 × 1,125 for the drives and
36,000 for the modules, retaining 11,250. Tests cover a missing catalyst,
reloading the first drive at tick 90 and the controller one FE short.

All 139 placed blocks come from those jobs. One missing stabilizer and
a swapped shell and drive each prevent ignition. The original drops
allow the misplaced parts to be put back. The formed controller reloads
before and after 50 GFE ignition. One supplied pellet delivers 1,143,819,168
FE to a supplied SMES module at zero spin without replay after reload.

The fixture also supplies machines and FE, a seed, seven Basic Frames,
14 wires, six Degenerate Matter Shells, six Time Crystal Modules for
compaction, 54 coils, 12 meteoric ingots, 24 Entangled Elements, 24
gold nuggets, 24 White Ceramic Composites, 16 Cold Atoms, six Exotic
Matter, five optical substrates, eight Void Dust, two steel plates and
two Quantum Computing Modules. No extraction ports or mass alarms are
used. Reactor assembly recipes and drops stay in the test profile.

### Isolated Penrose ignition, pellet generation and Hawking collection

The original all-shell layout and vacuum gate permit default-profile ignition
with a genuine seed, 50 GFE within 200 ticks, and the 320-tick sequence.
An interrupted ignition returns to dormancy on disk load, losing its charge
and keeping the seed. A running controller accepts mass pellets through its
Fabric fuel port. Automatic and timed feeds follow the mass-dependent limit.
Harvest mode prevents a pellet from raising the core above 480 mass. The
mounted collector still yields one condensate after 6,000 eligible ticks.

At zero spin a pellet adds four mass before evaporation and produces
1,143,819,168 FE. The original spin-dependent yield fills a 40 GFE buffer.
Spin-up spends up to 200 MFE/t before the controller exports up to 2.1 GFE/t
across all faces together. Broken rings pause feed and spin while the core
evaporates and can discharge stored FE. Running saves retain fuel, mass, spin,
target, buffer, feed interval and mode. Fractional pellet credit is transient.

Server tests supply the structure, authentic seed, pellets and ignition FE.
One pays for ignition and transfers output to a real SMES Module across block
entity recreation. Separate running-state fixtures cover a broken ring, spin
cost, saturation and evaporation shutdown. The controller remains isolated.
No normal acquisition, extraction-port blocks, alarms, rogue-core capture,
world hazards, GUI, Expert tuning or normal Encapsulator is enabled here.

### Isolated Penrose jet collection (RC1)

The GameTest profile uses the original stage-five Jet Collector board (180
ticks at 100 FE/t) with supplied materials, including two Nihonium Plates.
Slot 2 accepts up to eight collectors. A formed, running reactor advances
once per collector on ticks with a pellet consumed or energy left after
spin-up. Each 1,200 units produces one Jet Condensate before Hawking output;
the remainder survives reload. A full output inventory forfeits that cycle
as in RC1. Only the shared product slots allow automated extraction.

The collector, recipe and its assets are test-only. The existing isolated
condensate registration is reused. The normal profile gains no accelerator,
seed, reactor, rewards or late crafting path. The test supplies ignition
power and seed. No reactor GUI or Survival acquisition is claimed.

### Isolated Stage-5 micro black hole vessel encapsulation
The original encapsulator processing station uses its six inputs and original
40 MFE buffer and 4 MFE/t receive limit. Its original vessel recipe consumes
the empty vessel, one supplied Hawking condensate, and two exotic matter over
1,200 ticks at 200,000 FE/t. The normal station, its acquisition
recipe, the graphical menu and filled-vessel abilities remain gated.

### Isolated Stage-5 encapsulator assembly and billet
The server GameTest assembles the RC1 machine (180 × 100,000 FE) from supplied
board parts, including two time crystal modules and a degenerate nucleus.
It transfers the actual cooled compactor shell into that machine with supplied
netherite, jet condensate, exotic matter and nihonium plates. One billet costs
1,200 × 200,000 FE. Both recipes are test-only.

### Isolated accretion jet forge
The same server fixture passes the manufactured billet to an RC1 forge
without a cassette. The original Python layout places 726 parts, and the original Java
layout checks the rotated 44×16×17 structure and air gaps. The fixture supplies
the structure, seed, 16 mass pellets, 1,000 mB liquid helium and FE. The default
25 GFE ignition is separate from processing. At full power processing costs
316.25 GFE including ignition and focus phases. A quarter-power first payment
tests fractional progress and final rounding, taking the run to 316,257,812,500 FE.
Two foundation panels relay the controller's energy, items and coolant.
For the batch, two cartridges and a partially filled canister contribute
750 mB, with 250 mB piped in. The test reloads with the return slot blocked,
then collects the three empties in a barrel. A separate capacity check uses
additional fixture coolant. A redstone signal blocks starting a batch.
Lost power or an incomplete structure holds paid work.

A separate test assembles the cassette on a Mk1-equipped precision assembler
(400 × 200,000 FE) from supplied ingots, coils, entangled elements and plates.
The unlined compactor uses supplied compressed blocks, precursors, compressed
metal, 3,600 mB nitrogen and 135 MFE to make three shells. The forge receives
these shells through a port, plus 96 supplied pellets and 6,000 mB liquid helium.
The default four-way limit yields three nuclear pasta for 699,375,000,000 FE
after ignition. The test removes the cassette during a power hold and reloads
during irradiation, with output blocked and after extraction. FE, structure
parts and seed are supplied. No continuous survival chain is implied.

The isolated client opens the seven-slot menu and uses its manual cassette
rail and ignition button. It checks the four indicators before starting a
single billet and removing the cassette during the power hold. It supplies
the cassette, billet, seed, pellets, helium, structure and FE. No ordinary
registration, component acquisition, remnant, gravity,
hazards, world effects or pack tuning is enabled.

### Isolated Stage-5 key and Assembler Mk1 buffer
The original key uses the original board, all three genuine item IDs, and
300 × 200,000 FE. The unmodified 100,000-FE base capacity cannot run this
recipe: its appended Mk1 slot gives the original 1,000,000-FE buffer. This
isolated test supplies the actual Mk1 and three recipe inputs, and does not
enable the normal upgrade recipe, later capacity tiers, or normal acquisition.

### Mk1 capacity upgrade acquisition
The original crafting recipe and item are available normally, with their original
tags and shape. The cooling tower GameTest routes four genuine tower-produced
coils into the exact 3×3 Mk1 recipe; other grid materials and the tower's own
inputs use fixtures. The Mk1 is supported on the precision assembler; later
tiers and full player progression (including the key) remain gated.

### Isolated natural cache to archive restoration
The disposable Observation Post probe now extracts one real degraded control
unit from the original naturally generated cache and restores it in the real
powered Archive Terminal. It uses the exact unit claimed by the test
Survival player. The probe supplies the terminal, circuit, substrate,
copper and FE; natural acquisition of those other materials is not tested. Reopen checks the consumed cache count and
restored output in the same world. The production JAR remains unchanged.

The same probe now passes the restored unit into the original seven-level
Cooling Tower and uses its own nitrogen and one catalyst use to make four
coils. The coils are tested with the actual Mk1 crafting recipe. The probe
places the crafted result in its fixture storage for restart verification;
the tower, other ingredients and power are supplied, not player-acquired.

### Precision Assembler off-board catalyst, isolated machine recipes

The reserve and spent-return slots are appended after the existing Mk1 slot.
As in RC1 (80836c95), the normal precision assembler shows the loaded
catalyst and its remaining life at the reserve slot. With an empty cursor
and no reserve, click there to retrieve the actual loaded item. Removing a
required catalyst invalidates the recipe on the next processing tick.
The existing magazine save data, menu indices and recipe gates are unchanged.
A loaded finite catalyst can draw charges from matching reserve units; the
assembler checks the dedicated return slot before consuming inputs or FE.
The 24,000-use Laser Cooler board stays in the isolated profile.
The Entanglement Synthesizer board is staged normally. Both use the
original RC1 board patterns, costs and item IDs.

### Cosmic Muon Collector

The ordinary Fabric registry exposes the original collector and Muon Bundle
IDs, original shaped recipe, lit models, and block loot. The sky at the
block above and altitude determine collection (zero at Y <= 100, linear to
full at Y = 200); the machine consumes no FE. Fabric provides extract-only
automation, original output/progress save fields, and a panel with altitude,
rate, sky status and progress. The panel has not been visually checked.
Conversion into the finite Muon Catalyst and downstream natural acquisition
are not part of this slice.

### Collected muons and finite catalyst

The normal profile's Cosmic Muon Collector now feeds the original Catalytic
Reactor recipe: two bundles, ceramic substrate, copper, redstone, an observation
log, 20 mB of liquid nitrogen and 400 ticks at 200 FE per tick. Water and nitrogen
have distinct storage and do not substitute for one another. The development
test collects both bundles from a working collector and confirms the 24,000-use
result and exact net payment. The same item then powers the original
Entanglement Synthesizer board recipe in the development profile, returning one
spent shell. Other ingredients and energy are supplied by the test. The
synthesizer recipe is not yet enabled for normal gameplay. The full Survival
progression and graphical tank readout remain unverified.

### 0.29 open-pit geometry foundation

The original OpenPitPlan is carried over byte-for-byte into this experimental port.
It computes four-layer benches, inset walls, tiles, depth limits and the
required chunk coverage without materializing the excavation volume.
The open-pit station, upgrades, Android excavation/return, saved jobs,
loot/storage policy, UI and visuals are not enabled by this geometry slice.

### Open-pit ore survey

The original incremental ore survey uses Fabric's matching common ore and
host-stone tags and keeps the original Ancient Debris exception. The survey is
read-only, honors the stepped footprint, and orders each tile for shallowest-
first extraction. This is a foundation for ore-only work; no station, excavation, block
replacement, or chunk-ticket lifecycle is enabled by this class.

### 0.29 station module storage and filter foundation

The isolated test profile registers the five other module IDs and the
original filter component and discard tag. It reuses the ore extraction
module registered by the normal profile. A separate six-slot store
preserves the upstream sparse `modules` save format and leaves material
slots untouched. Insertion, extraction locks, stack limits, exclusion of
the two filter types and independent whitelist/blacklist settings are
covered by tests. Speed and power arithmetic uses the original default
values; server-config wiring and FE transfer are not active here. Original
models, icons and five-language tooltips are staged without visual approval
claims. Five station module recipes remain inert fixtures. The station menus, other upgrades,
filter screen and preserving filter settings during assembly are still
gated along with the incomplete recipes and mining lifecycle.

### RC2 neutrino scanner and ore extraction module

The two original precision assembler recipes are ordinary resources. The
scanner takes 160 ticks at 100 FE/t. The stage-four module takes that
scanner, a mining upgrade, two entangled elements, two ender pearls and
two phase sync plates for another 240 ticks at 100 FE/t. The ore extraction
module fits one slot on the open pit only. This does not register the pit,
its recipe, a quantum module or new sources of quantum fragments.

The handheld scanner uses the original energy and scanner_tier components,
charged through a sided output while sneaking or through an item energy
port. It scans loaded chunks within 24 blocks, reports up to 600 marks
and spends 10,000 FE per Survival scan. Five missing ruin tag entries are
optional until registered. Sensitivity upgrade recipes are separate work.
The two server tests exercise supplied inputs, save/load in the same JVM
and Survival use. A full Survival acquisition, restart and visual check
still require separate verification.

### Open-pit pellet conversion

This port's pellet press shares the actual compressor's loaded mass recipe
and per-item material table, keeping fractional mass and job counters in
the original NBT keys. It forecasts output before mutating, allowing the
station to reserve storage. The station and filter-to-press routing are not
enabled yet; this is a tested conversion component, not an active module.

### 0.29 construction module integration

The isolated Construction Station now loads and saves the independent six
modules and transfers the two permitted types through its original trailing
menu slots without shifting the material or player inventory. While a live
job is running, its bound worker can receive the original half-rate wireless
charge only if the station can pay the entire batch and leave one work
action's FE. Paused jobs stop charging. The mining-speed module retains its
original removal cost/speed calculations; the unavailable clearing and
dismantling scheduler is not enabled, and ordinary placement remains 200 FE.
The station and module acquisition remain gated from normal gameplay. No
client screen is registered for the isolated station menu.

### Quantum module and Blueprint Table assembly

The isolated test profile loads the original stage-3 board recipes for the
Quantum Computing Module and the Blueprint Table. A real Precision Assembler
uses the first board's output in the second board and pays 20,000 FE and
16,000 FE respectively. In the same test, the original crafting grid makes
four empty cartridges. A seven-level Cooling Tower produces its own 100 mB
nitrogen batch, then fills one cartridge using 14 powered ticks at 20 FE per
tick. The resulting cartridge feeds the actual Quantum Computing Module board.
Some ingredients, the formed tower and FE are still supplied by the fixture.
Cartridge fluid-container interactions and the table's normal acquisition
and client flow are not exposed by this isolated slice.

### Open-pit job persistence

The reusable job codec preserves upstream position, owner, pause state, survey
height and per-tile progress keys. It rejects restoration at another position or
when owner metadata is absent. The isolated test exercises the codec only; no
station yet uses it to resume excavation or acquire chunk tickets.

### Isolated Open Pit station startup

The test profile registers the original open-pit station ID. Placement
sets the owner and only that player, within interaction distance, can
start or toggle the one attached job. The survey checks loaded chunks
and the entry shaft without modifying blocks or acquiring tickets.
Saved jobs are accepted only at their original position and restore
paused; the owner must explicitly resume them. The current interaction
is test-only: the original menu, reservations for crew, storage, module
routing, scaffold recovery, and excavation are not enabled.

### Construction Scanner assembly

The isolated profile loads the original Stage-3 Construction Scanner board.
The board test makes its Quantum Computing Module from a tower-filled cartridge
and its Optical Lattice Substrate from sand struck by lightning and processed
in the Laser Cooler. The unused second substrate stays in the cooler. Original
recipe costs are tracked per machine, and the two board routes still use fixture
supplies for energy, base machines, and some inputs. The scanner remains
unavailable in ordinary survival.

### Open Pit module installation and ore survey

The isolated station accepts one module at a time into its six original
independent slots. The owner must be nearby; existing slot, duplicate and
filter rules remain in force. Installing the ore module causes the station
to survey the ground and gate, then prospect only loaded chunks in the
original stepped footprint. Ore-free tiles count as surveyed; no ore is
removed. Module inventory and ore mode survive saving and loading, but the
ore cache is rebuilt only when the owner resumes the paused station.
Crew bindings, work claims, extraction, storage and module menu are not
enabled by this slice.

### Construction Station production chain

The isolated assembly profile uses workbench recipes for White Panels and
the Holo Projector, precision assembly for Zero Gravity Blocks and the
Gravity Lift, and the Construction Station board. Its formed Cooling Tower
produces four coils and fills two crafted coolant cartridges. Those outputs
feed the lift and two Quantum Computing Module boards without replacing them
with pre-made inputs. The assembled station is the existing functional test
block. The Gravity Lift is an ordinary block. A regular Survival route
to the Construction Station remains outside this fixture.

### Isolated single-ore extraction transaction

The test-only station can perform one ore work action after surveying the
loaded stepped footprint. It checks the owner, current ore, protection
callback, energy and output capacity before replacing ore with its host rock.
The default ore cost is 1,000 FE and the storage uses 18 original slot keys.
Output, energy and mined count are saved separately from transient ore scans.
The direct transaction fixture supplies a plain diamond pickaxe. The separate
crew trial automatically recruits one nearby owned Android. Its approach is
grounded, its owner must be online in the same level within eight blocks of
the station, and each committed mining action spends three Android charge.
An obstructed worker tries another grounded approach or yields its movement
goal for a timed retry. Lift travel, scaffolding, antigravity, expanded crews,
neighboring inventory routing and external automation are not enabled.

RC2 mining return is limited to this isolated crew. An accepted assignment
sets the original `mining_return` flag. Fabric also saves the pit and dimension
in `fabric_return_pit` and `fabric_return_dimension` to look up the live
owner and entrance after a restart. The last ore releases the worker.
The worker checks progress every 20 ticks and waits 300 ticks without
a gain of more than four blocks before checking for a walkable route.
A stranded miner may land near the loaded entrance and then walk home.
The trip survives a server restart while the mine stays paused.
A stored work console blocks this fallback. Console jobs, forbidden-zone
rules and full RC2 mining travel remain outside this test profile.

The owner of this test-only station can sneak-use it to open the vanilla
two-row output view. The menu allows retrieval only. Tests fill the 18 slots,
observe that mining waits without spending power, then collect one stack to
free space and recover one mined ore without duplication on reload. Guests,
stale menus and insertion attempts cannot modify its output. This is not a
normal Survival unlock or a verified live client screen.

The station accepts FE through its receive-only block capability. In the
isolated world, its owner installed the module and started the job through
ordinary block interactions. A newly recruited Android must be owned, enabled
for work, and at least half charged. Tests verify guest denial and conservation
of FE, charge and ore when a work action is denied, then complete one extraction.
The original recipes and full crew/scaffold workflow remain gated.

### Natural Observation Post: ceramic, circuit and plate prerequisites

The disposable Observation Post probe now feeds the Archive Terminal, Cooling
Tower and Mk1 recipe with parts produced in the same world. A normal Kiln
fires eight composites from unfired ceramic, then turns six of those into
three substrates; two original workbench grids use the remaining composites
to make basic circuits. Four plates use the original two-ingot hand recipe.
The probe checks the recipe IDs, counts, and 28,000 FE total Kiln consumption;
no completed substrate, circuit or plate is supplied directly. Raw ceramic,
steel ingots, vanilla ingredients, machine placement and power are still
supplied. This probe is not a complete Survival unlock or client playthrough.


### NeoForge 0.30.0 delta audit

The next comparison baseline is NeoForge [v0.30.0](https://github.com/GenichiMaruo/Singulo/tree/v0.30.0)
(`8d930af076bd26143bfbf8174d4a4ceb0f84850e`). The earlier 0.29.0
requirements remain open wherever this inventory does not show parity.

- Ported: Soundproof Panels and the mono sealed-container cues. Server
  tests verify the quarter-volume result where the sound path crosses a
  panel and recovery after removal. Live client audio is not yet verified.
- Still to audit and port: artificial skies, video networks and their
  separate view/operation permissions, related covers and glass joints,
  and the placed Black Hole Charge changes. This list starts the 0.30.0
  audit, not a complete feature or compatibility claim.


#### NeoForge 0.30.1 sunlight follow-up

Compared the public 1.21.1 tags directly. [v0.30.1](https://github.com/GenichiMaruo/Singulo/tree/v0.30.1)
(`802e98372d5d1bac52e46d830bfd2a7f5ffb0fbc`) changes the Rayleigh sunlight
implementation and its tests, not registries, recipes, or world generation.
When moving the sunlight path beyond the isolated Fabric panel-power profile,
retain lock-free world snapshot reads, skip irrelevant block changes, and
verify unchanged sunlight and daylight-detector behavior. This delta is
tracked, not implemented or benchmarked in Fabric.

#### Camera devices and artificial sky power

Directional, panoramic and motion camera blocks and their original recipes
are in the normal JAR. The panoramic camera uses the original block ID,
shared camera block-entity ID, and unmodified model and loot. Its fixed-lens
behavior and authorization feed the isolated controller preset test; this
does not enable the normal controller, client views or artificial-sky projection.
Server-side tests exercise directional state, motion detection and the states
used by the Minecraft redstone signal. Normal camera display and client
visuals are not verified.

##### Video cables, passive repeaters and isolated monitor sessions

The normal profile registers the original video cable and passive repeater,
including their crafting grids, block/item IDs, repeater block-entity ID and
translations from v0.30.1. Cable arms and shape connect only to video terminals.
Cables can be waterlogged and accept/remove the existing empty conduit frame;
opaque and glass inlays and emissive model parity are not yet ported. Neither
cables nor repeaters tick to scan the world. The on-demand server graph only
traverses loaded chunks, bounds relay hops and cable count, and checks view
and control at both endpoints. It does not cache access or expose a transport
packet by itself.

Controller selection, presets and monitor subscriptions share common server code.
A controller interaction is bound to one player and the live device: it exposes
only reachable sources the caller may both view and operate, bounds snapshot size
and refresh rate, and expires. The selected coordinate is not exposed if access
is revoked. Apply/Unlink close the session and recheck live authority and route.
Monitor subscriptions serve metadata only, not rendered frames.

Fabric now registers the bounded request/reply codecs and client receivers.
Only a trusted, nearby server-side device interaction can open a session.
Subsequent requests reference one active token belonging to that connection, and
disconnect/world shutdown/idle cleanup discards it. Replies go to the authorized
viewer only. Tests exercise the actual codecs and server dispatch state with
world fixtures; an installed client exchanging packets and rendering the original
control screen is still unverified. No monitor pixels are sent.

The normal profile now registers the original directional controller and
monitor, with their original recipes and block-entity IDs. Nearby empty-hand
controller interaction opens the real selection screen; users can select an
authorized camera, change yaw and pitch, apply the result or unlink. A linked
monitor can confirm that the same route is authorized, but it does not yet show
live pixels. Preview, sky-panel controller, surveillance server,
split and portable displays remain gated. The game test covers the original
monitor-to-controller recipe. Real controller UI interaction and live feed
rendering are separate verification gates.

Empty-hand use on a directional or motion camera, or sneaking empty-hand
use on the directional controller, opens single-device settings for its
owner. Applying to an unclaimed device claims it. The server checks the
live device and editor again on apply. Viewing and operation are separate.
Name, camera range, public, team and private access use the saved device
settings. Existing permit restrictions and rosters survive unrelated edits.
New permit selections, roster editing, panoramic settings and controller-screen
shortcuts are not included. Camera GameTests cover revocation, team changes,
device replacement and saving the private camera across a server restart.

The ordinary client now requests metadata for the clicked directional monitor
after the server opens a session. Refreshes and captures each have a five-tick
minimum interval. Automatic refreshes stop after ten ticks without demand.
Each valid FRAME keeps the server-provided metadata visible for ten ticks,
even for an unloaded or panoramic source. Only a loaded directional camera
can supply a local capture request. Replacing that camera invalidates the
capture and requires a new session for the replacement to supply images.
Idle sessions expire after sixty ticks without a reply. Camera GameTests
exercise server routes, packet codecs and real blocks in disposable worlds.
The panoramic and unloaded cases use client-side reply fixtures and do not
enable additional server routes.

Two clicked monitors can hold independent server grants per player. The
third replaces the oldest, and reopening a tile replaces its own token.
This bound is specific to the Fabric transport. A directional capture may
serve both tiles only while both have fresh metadata for the same local
camera instance and pose. Losing the issuing tile invalidates its work.
The surviving tile can consume its own pending reply. These are scheduling
rules only. The normal profile still lacks a renderer consuming these requests. Continuous
display requires visible tile selection, off-screen capture with render-state
restoration, texture reuse and cleanup, and in-game checks of the original
monitor layout. The isolated two-image probe consumes the ordinary capture requests.
An unchanged pose may keep its last issued image visible across a timely
renewal until the next request is consumed. A change of pose, expiry or
loss of either device invalidates that image. Rendering remains probe-only.

##### Isolated artificial-sky power

The artificial-sky test registration uses the original panel, dedicated cable
and gravity receiver IDs. One isolated loaded graph consumes 20 FE per panel
per tick. Tests cover corners, a line cut, facing/sky state and stale light after
block-entity reload. Committed Fabric FE is retained while short of one complete
panel cost or disconnected; only the pending credit is saved using
`SkyPendingFe`. This avoids losing a committed transfer; it is a prototype
adaptation, not the original unbuffered receiver behavior. Multiple receivers
fail closed and the isolated graph is limited to 4096 loaded positions.
In this isolated profile, an empty-hand click changes the sky of co-facing
panels, inside corners and panels connected by dedicated cables. Connecting
a cable to two existing links can adopt the nearest existing sky. The
selection never traverses the power receiver; it stops at inaccessible
positions and refuses over-limit changes before updating any panel. It changes
neither facing nor power. The normal items and recipes, client rendering and full disk restart
are not verified. An isolated camera
controller now holds a panoramic source and its own yaw, pitch, roll and
quality. It checks both devices before linking or serving the preset; changing
one controller does not turn the shared camera. The original preset keys are
saved on the server, not included in unfiltered tracker updates. This does not
enable a connection screen, projection on panels or live video.

The isolated ceiling panel now has a candidate port of the v0.30.1
artificial-daylight field and vanilla brightness/sky queries. The port
keeps the original loaded-chunk-only propagation, opacity and cached
invalidation behavior, and leaves original light packet storage alone.
A required GameTest exercises a powered ceiling, blockage, restoration,
rotation and power-off through real blocks. This candidate still needs
CI verification. It does not enable normal registration, client sky
rendering, lab panels, sensors or mob goals.

### Gravity Lift: powered carriage in the isolated profile

A real lift block in disposable game-test worlds scans a loaded path and
carries dropped items and Androids. At the original base tariff, a tick
carrying both requires 180 FE. With 179 FE it moves neither; redstone can
stop movement without spending FE. The tests cover an item moving toward
a roof, diagonal clearance, reversal, and block-entity data restoration.
The isolated profile now accounts for nearby players in the same FE budget
and synchronizes the shaft length and speed for local client movement.
Flying players are excluded. A dedicated-server test covers paid and unpaid
carriage accounting, fall-distance reset, and the limited update packet.
Live player movement, the menu and visuals still require client verification.
The original crafting recipe now produces the functional block item in the isolated
profile. The original stage-3 Open Pit Station board consumes that lift and
28,000 FE, and its output places a station claimed by the player. The board
probe supplies the other ingredients. Neither recipe nor block is enabled for
ordinary Survival.

The isolated ore station also applies the original discard-filter module to
mined drops. Retained drops still require output space before work commits;
discarded drops are counted only after successful extraction, with the count
saved under the original key. The isolated ore-extraction backend also routes
filtered drops into the original mass-pellet recipe, retaining saved remainder
and counters. A proposal reserves output before spending energy or removing ore;
full output retries without spending. Its conversion/backpressure fixture awaits
hosted testing. Normal Survival routing and adjacent overflow are not enabled.

### Isolated placed Black Hole Charge terrain backend

The server test profile can build separate, nearest-first terrain plans using
the original pellet-scaled swallowing and final-wave radii. Both use the
same no-drop removal path: even a filled storage block is removed through
its normal block teardown while fresh item/XP drops at that cell are suppressed.
The current check rejects protected cells, sealed hull and unbreakable blocks;
unloaded terrain is not generated. Adjacent fragile blocks are conservatively
preserved pending the original support-chain port. The protection callback is
not yet wired to third-party explosion/claim integrations.

The terrain removal code and its drop hook load only in the GameTest mod.
The isolated wave advances by a bounded batch using the original phase
lengths, pauses on a deadline, and rechecks each cell when it resumes. The
nearest-first, resumed protection, and repeat-call checks passed in
[50484462391](https://github.com/GenichiMaruo/Singulo/actions/runs/50484462391).
The loaded-only scan now resumes across bounded batches of cells or skipped
chunks and rechecks that each chunk is loaded when resuming. It preserves
nearest-first shell ordering; scanning does not modify the world. The
sliced/unsliced equivalence and deadline checks passed in
[50515594086](https://github.com/GenichiMaruo/Singulo/actions/runs/50515594086).

A second isolated slice registers the original block/entity ID and attachment
geometry with a server-side fuse tick. It captures the placement signal
without arming, starts on a later rising edge, and retains the original
`seconds`, `fuse`, `powered` and `owner` keys. Zero remains inert by default.
An opt-in fixture can now drive the bounded swallow and final waves in
sequence from the fuse tick, with an explicit allowlist and rechecked
protections. The block-owned prototype passed the end-to-end terrain
regression in [50527890979](https://github.com/GenichiMaruo/Singulo/actions/runs/50527890979).
The next test slice removes the block at expiry and continues both phases in
a separate test-only entity, matching the original handoff. The updated
regression checks that the source has already gone before either wave erases
terrain, and that the driver is gone after the final wave. This driver is not
saved and does not run in normal gameplay. [50539389243](https://github.com/GenichiMaruo/Singulo/actions/runs/50539389243)
verified the handoff on initial load and reopen. The test profile now
registers an actual BlockItem at the original ID; regressions place it
with a Survival-mode player on a powered wall and a floor, consume one
item, and run the existing fuse and terrain checks. This item is not
obtainable in ordinary Survival and the original assembler recipe,
remaining break/recovery rules and client assets are not connected yet. The earlier
redstone, serialized reload, and inert expiry test passed in
[50491387156](https://github.com/GenichiMaruo/Singulo/actions/runs/50491387156).
A test-only sided item port now caps mass pellets at 64, rolls back uncommitted
transfers, preserves named pellets, and restricts automation while armed or
guarded as in the original. Its owner-setting and inventory regression passed
on seed and reopen in [50503270284](https://github.com/GenichiMaruo/Singulo/actions/runs/50503270284).
The test-only server controls now cover the original timer buttons, manual arming,
disarming, owner/silent settings, and component-preserving owner pellet transfers.
They reject out-of-range, stale and unauthorized access. The player-facing menu,
normal-play item, visuals, warnings, entity effects, and Survival activation remain unported. This does not change thrown charges or Penrose behavior.

The isolated pit now transfers already-mined items and installed modules to the
existing owner cargo recovery on block replacement, without recovering pending
rolls from unmined ore. This test-profile behavior is not a normal-play unlock.

The isolated ore station now attempts to forward at most one stack per second
to an unlocked, non-loot vanilla barrel directly below it while the authorized
owner is nearby. A full barrel leaves the remaining ore in the station. The
regression covers unsupported destinations, non-owner access and partial
insertion; that regression and owner recovery both passed in Actions run
[50468792711](https://github.com/GenichiMaruo/Singulo/actions/runs/50468792711).
Other adjacent storage and
third-party claim integration are not ported, and ordinary Survival remains
disabled for this station.

### Runtime ruin Android client fixture

An isolated development-client profile is configured to place the normal
fabricator block for each of the three original kinds and let a nearby
Survival player trigger printing. It checks the client receives the original
entity IDs, resolves their renderers, and can reopen the same disposable
world with the first printed entities and all three fabricator types intact.
Actions run 50616976145 passed this profile, including reopening; the still
was taken before reopen and visibly shows the three variants. This fixture
adds no registrations and does not test naturally placed fabricators.

A separate client fixture generated an ordinary Survival world with seed 284092,
used its naturally placed Observation Post fabricator without replacing it, and
verified the Android's renderer, UUID and home across save and reopen.
[Actions 50641878162](https://github.com/GenichiMaruo/Singulo/actions/runs/50641878162)
passed; its screenshot shows the naturally printed Android. This confirms that
one natural-site route, not all ruin variants or a complete playthrough.

### Construction materials in ordinary Survival

The original white panel, light panel, stairs and wall now register in the
normal Fabric mod. They use upstream recipes, loot, models, names, harvest
tiers and building tags. A fixture crafts both panel blocks through vanilla
recipes and checks the stair and wall stonecutting recipes. The new recipe
coverage passed [Actions 50647131376](https://github.com/GenichiMaruo/Singulo/actions/runs/50647131376). The mixed white-panel slab is kept
out until its distinct mixed-material block state is ported; this does not
yet unlock the Gravity Lift or Open Pit Station.

Ordinary white glass and star-patterned white glass now use their original
shaped recipes, transparent layer, assets, tool tier and shared face
culling with the ported glass family. The new GameTest exercises both
original recipes and tests which faces join. White glass stairs, walls and
mixed slabs are not part of this slice. Runtime rendering is not yet verified.

### Cold-chain cartridges in the normal profile

The original empty and filled Stage 2 coolant cartridges register in the
normal Fabric mod. The original four-cartridge crafting recipe and the
cooling tower recipe (one empty cartridge and 100 mB of liquid nitrogen)
are staged unchanged. The existing cold-chain fixture uses these normal
registrations and recipes without test duplicates. Construction Scanner,
Gravity Lift and the downstream Open Pit Station are not unlocked by this step.

### Cryogenic milling in the normal profile

The normal cooling tower now includes the original liquid-nitrogen milling
recipes for blaze rods, bones, and wool. A formed-tower fixture checks the
original outputs and nitrogen costs using the tower's production ticker.
Milling passed [Actions 50712332160](https://github.com/GenichiMaruo/Singulo/actions/runs/50712332160).
The original water and lava quenching recipes share the tower’s external
feed tank with gaseous helium, without mixing feed types. Each recipe consumes
one bucket of its feed and 50 mB of the tower’s nitrogen, producing one packed
ice or obsidian. Both recipes use the normal registry. Use a water or lava
bucket on the controller to fill the shared feed and receive an empty bucket.
A conflicting fluid or less than one bucket of free space leaves the held
bucket intact. GameTests cover both server-side Survival interactions, fluid port
input, blocked output, feed restoration and exact resource use. Client tank
display and a full Survival playthrough remain unverified.

### Stage-two SMES Cell crafting

The original vanilla-grid SMES Cell recipe is staged unchanged. Its four coils
come from the normally craftable cooling tower; the extended tower fixture
checks that the produced coils match the original grid. Energy storage,
directional transfer and persistence use the existing tested SMES Cell,
not a separate fixture block. The advanced SMES Module is not unlocked here.

### Stage-two superconducting cable crafting

The normal profile stages the original tower recipe for making three
superconducting wires from one coil, and the original crafting recipe for
making four cables with one wire and white ceramic. The fixture-only wire
registration and duplicate recipe were removed. The tower GameTest exercises
both recipes with a coil produced by the existing tower fixture; it does not
establish an end-to-end Survival playthrough or unlock higher cable tiers.


### Pump saved-energy recovery

Fabric pumps read the original legacy stored-energy and fixed-price fractional
credit keys. The server ticker can push with those reserves without accepting
new FE; a powered pull can spend the same reserve. Fluid movement and reserve
accounting roll back together. Normal pumps do not acquire a new energy buffer,
and returning zero from an external energy insertion still cannot move fluid.
Regression fixtures cover an outlet reopening, an aborted pull, a round-trip
through block-entity NBT and insufficient power. This does not generally
migrate cross-loader world saves, the original pending-fluid buffer or custom
bucket handlers; a saved Forge/NeoForge world has not been opened as Fabric.


### Vacuum-jacketed pipes in the ordinary profile

The original shaped recipe upgrades three ordinary pipes into three
vacuum-jacketed pipes using steel plates and white ceramic composite, both
available through normal processing. The existing fluid-pipe fixture now
crafts the copper-and-glass pipes first and uses their output in the original
upgrade recipe. This enables acquisition of the second pipe tier, not the
superfluid or horizon recipes and not an end-to-end Survival test.

### Authored Research reward chain (fixture)
The original Echo boss is actually defeated with accelerated player damage in
the authored Research fixture; its two original core drops are picked up, one
feeds the Stage-3 Laser Cooler board alongside 24,000 uses of Muon Catalyst
produced from two real collector bundles. That exact integrated assembly and
the separate guarded fragment-to-card chain passed both CI GameTest cycles
(run 50969760353). This is not regular combat or natural Research worldgen;
fixture-provided base parts, power and placed machines do not establish a full
Survival route.

### Shared lab facility palette
The 19 original lab shells, furniture, instrumentation, powered blocks and
conveyor register normally with their original resource IDs, state, light,
geometry, harvest tags and unchanged loot. The two original lighting recipes
use the already available lighting blueprint. The separate lab-building and
furniture plans are not yet normally obtainable, so their recipes are not
enabled here. The palette passed both GameTest runs and the remapped JAR audit
at bef327b8 (CI 50988117775).

The original lore terminal now registers normally and reads the matching
record title and body on use, retaining all 16 authored log indices and five
original locales. It is not the desk monitor or archive terminal, and this
does not enable natural placement or add any crafting recipe. Terminal states
and all record indices passed both CI GameTest runs (run 51006894222), not a
graphical client click.

### Lab reactor restoration (isolated profile)
The original timed reactor console and chunk-section LabPower scheduler are
wired into an isolated fixture. Its test uses the console interaction rather
than skipping the startup, and distinguishes ignition, restoration, wired
bulkheads, and the separate pressure-hull unseal operation. The staged startup passed both GameTest cycles (run 51030942969). Pending
sections retain the original SavedData format. A separate regression now
queues restoration in an unloaded chunk and opens the same test world again
without requesting restoration again; its CI is pending. Vending, lab Rayleigh panels, the advancement
chain and the boss's unseal invocation are not enabled by this fixture. Desk
monitor, whole-template placement, natural generation and model emissive parity
remain incomplete. No encounter or structure gate has been removed.

### Food printer ingredients, cartridges and outputs

The original three ingredient tags, five printed food items, and food
cartridge are registered in the normal profile. The original crafting grid
makes the cartridge. Its original food_paste component carries both variety
and quantity; malformed values behave as empty on the server and client.
Nutritional values, effects, item art and cartridge tint are from the stable
reference. The five outputs now use the original powered printer; no alternate crafting
recipes were added for the outputs.

### Original powered food printer (normal profile)

The original shaped printer has its seven-slot inventory, typed cartridge
feeding, selection/automatic mode, exact paste reservation at job start and
20 FE/tick printing. Jobs stop without power and retain paid paste and progress
in the original NBT layout. GameTests exercise original food production using
the real tick loop and a serialized block-entity reload, plus output blocking
and transactional power. The normal profile also registers the server menu
with its original slot order and six synchronized values; buttons require the
live nearby printer and its current viewer. The Fabric item port accepts typed
ingredients and at most one cartridge per slot, and only exposes the output
for extraction. A required test covers abort/commit, menu authority and slot
restrictions. Production registration, original crafting recipe, screen, and
moving parts are wired up. The [graphical development-client probe](https://github.com/GenichiMaruo/Singulo/actions/runs/51276666228)
opened and operated the screen, saved and reopened the same world after ten
paid ticks, and finished with exactly one output. A fresh Survival playthrough
remains unverified.

### Verified 204-test integration

[Fabric CI](https://github.com/GenichiMaruo/Singulo/actions/runs/51307376421/job/158497402300)
passed both 204-test runs and the remapped JAR audit at
`71a52776605cd5531763db4a5710a2330722785f`. This includes the ordinary
white-glass recipes and face joining, the pressure collector's original
Stage-3 assembly and collection/output path, and authenticated video
selection metadata over Fabric play payloads. It does not prove the
white-glass rendering in an installed client or any live camera pixels.

The separate graphical development-client probe placed a normal Android
Station block as its owner, fed it 4,000 FE, and opened the actual menu with
a right click. It clicked the Wander, Follow and Escort controls and the retreat
slider, then required the screen state to reflect the selected mode and 40%
threshold. The probe saved a screenshot and passed its own marker check.
This supersedes the earlier fixture-only statement about opening the station
screen. It does not test a linked Android following these controls, or an
end-to-end fresh Survival path.

Owned guards and wanderers now return to their linked, loaded station for
idle repairs or a nearby top-up. RC1 checks for damage at tick 7 of each
20-tick cycle and missing charge at tick 13, strictly within 24 blocks for
top-ups. Both wait more than 100 ticks after a mob hit and skip combat,
active work and Follow mode. The existing dock still needs 100 FE per
charging or repair tick. This covers the three registered ruin variants,
without adding standby docks, portable chargers or repair-kit inventories.

### Opaque mixed panel slabs, laser cooling and powered zero gravity

The original white and black opaque panel slabs can now stack with either
material on top, using the original recipes, paired block-state and two
original drops. Mining, pick and explosion resistance use the target layer.
Original dynamic border rendering and target-layer sound are not equivalent
yet. Collapsar and transparent mixed variants are still gated.

The ordinary Laser Cooler uses real sided item, liquid and energy ports.
Original recipes for restoring worn traps, producing cold atoms and making
Bose catalyst are enabled. The test restores a worn trap with original
helium and FE cost, then reuses that exact trap. The original screen,
ordinary assembly from Sentinel loot, optical-substrate cooling and Frost
Module acquisition were not unlocked by this change.

RC2 (349fc2c3) lists both the Zero Gravity Block and Gravity Panel Receiver
as Stage 2 precision assembly. At 100 FE/t they take 100 ticks for four
blocks and 120 ticks for one receiver. One receiver supplies its loaded connected
panels at 30 FE per panel per tick; a powered panel reduces entity gravity
within the original default five-block height and provides fall protection.
Adjustable height, low/high and multiple receiver parity remain incomplete.

### Ordinary Gravity Lift and control menu

RC2 replaces the workbench recipe with Stage 3 precision assembly. Center
the original nine inputs on the board. One lift takes 160 ticks at 2,000 FE/t
(320,000 FE at base speed), without a catalyst. Original lit/unlit models, block loot,
and menu strings are staged in all five locales. Right-click opens the original
controls; server edits require the same live block, open menu, local interaction
permission and range, and are limited to one accepted edit per tick. Existing
carriage tests now exercise the ordinary registration and also check control
authorization, redstone, energy accounting and settings persistence.
First-person carriage and the original shaft-effect renderer remain
unverified. Open Pit Station remains separately gated.

### Ordinary Entanglement Synthesizer and optical-substrate processing

The original Entanglement Synthesizer and Deep Sea Collector boards require
a tier-two or higher catalyst. Each consumes 24,000 Muon Catalyst uses in
200 ticks or 19,200 Bose Condensate Catalyst uses in 160 ticks. Both boards
use RC1's 2,000 FE/t without upgrades (400,000 or 320,000 FE respectively).
The base 100,000 FE buffer can be refilled during assembly. A job saved with
the old 100 FE/t rate or its 400 FE/t overclock keeps that rate and chip speed
until it completes. The next job uses RC1 costs.
The loaded catalyst can pool uses with matching reserves. The Laser Cooler
recipe for Bose Condensate Catalyst still consumes a whole active or spent
Muon Catalyst. Tests supply the higher-tier item directly. The original
Laser Cooler assembly recipe remains outside the normal profile.

The normal Fabric profile registers the original block, saved inventory,
basic processing menu, and sided item, nitrogen and energy interfaces.
The original Archive Terminal encoding, Entanglement Synthesizer pair,
and Laser Cooler optical-substrate recipes are also staged normally.
The menu leaves the original reserved inventory cell untouched while using
the displayed slot order for shift-clicks. Original recipe and mining-drop
bytes are required by the JAR audit. The original Phase Sync Plate and Ender
Pearl conversion recipes are also staged; their required GameTest checks
item counts, paid ticks and the absence of nitrogen consumption.

The original Precision Assembler Quantum Key recipe is staged normally. It
uses two entangled elements, two cold atoms, one encoded card and 200 ticks
at 2,000 FE/t. Research-building fragment acquisition and the sealed tier-two
container remain gated; the key still needs supplied authentic ingredients
until a complete fresh Survival route exists.

### Laser Cooler interaction in the isolated profiles

RC1 (80836c95) opens the shared machine screen. Only the GameTest and
disposable accelerator client initializers enable this cooler menu. Its
four inputs, output, Muon reserve, overclock and Mk1 capacity rails use the
existing eight inventory cells. The two gauges show the port's fixed liquid
nitrogen and liquid helium tanks. The charged item can be returned by clicking
its dim icon with an empty cursor and reserve. The server checks the live menu,
distance and block entity. The tests cover paused repair, reload, resume and
return of the same partial charge. The client probe uses the same integrated
world for the Japanese and English display checks.

This does not enable the assembly recipe in the normal profile. The Sentinel
core and fragments remain supplied. Generic catalyst pooling, other catalyst
tiers, the empty-slot time-crystal hint and side tabs are outside this slice.
