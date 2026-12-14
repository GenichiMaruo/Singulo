# Singulo · Minecraft 1.21.1 Fabric experiment

This independent build starts from the NeoForge 0.28.0 release. It is not the entire
mod, does not replace NeoForge, and is not save-compatible: **use a fresh,
disposable world and a separate Fabric profile. Do not open an existing Singulo
world.** The NeoForge project at the repository root is unchanged.

## First slice

- Thermoelectric generator: the temperature difference of adjacent hot and cold
  sources generates power. A magma block and blue ice give 75.7 FE/t at default
  settings without melting the ice. Overheating can degrade other cold sources.
- 20,000 FE buffer, persisted charge and fractional generation, and transactional
  energy output through Team Reborn Energy (bundled). Right-click for a status
  readout in the action bar.
- Upstream models, textures and five languages. Eight real data-pack recipes
  cover the generator, its components, smelting ceramic and blasting steel.
  The first slice accepts vanilla ingredients where the original accepts tags.
- No full machine screen, boost fields, power cables, androids, structures,
  rendering effects, Rust acceleration, Arsenal, or Applied integration yet.
  The generation coefficient follows the default without the NeoForge config.

## Build and verify

Requires JDK 21 and Python 3. To use a non-default Python executable, pass
`-PportPython=/path/to/python`. From this directory:

```sh
./gradlew build runGameTest
```

The remapped mod is in `build/libs/Singulo-0.28.0-alpha.1-1.21.1-Fabric.jar`.
For a client session, use Minecraft 1.21.1, Fabric Loader 0.16.14 or newer, and
Fabric API 0.116.19+1.21.1 or newer **for 1.21.1**. Alternately use
`./gradlew runClient` with an empty development world. The tests check recipe
loading, ticking, output simulation/rollback, and NBT deserialization in the game
runtime. To test a full server restart with the same disposable world in `run-persistence`:

```sh
./gradlew runGameTest -PpersistencePhase=seed
./gradlew runGameTest -PpersistencePhase=reopen
python3 tools/check_gametest_report.py build/reports/gametest-reopen.xml
```

The first run seeds a block with 13,579 FE and exits normally. The second run
reopens that world's region and verifies the block, exact charge and fractional
energy. For a graphical client check, place a generator between magma and
blue ice, let it charge, remove the magma, note the charge, save and close the
world, reopen it, and right-click to read the same charge. This additionally checks
that the client view and interaction work.

## Port order

1. Validate this slice in an independent client and validate its saved world.
2. Add loader adapters for the early machines, cable network and menus before
   expanding the full registry or loading a full Singulo datapack.
3. Port networking, multiblock structures, then androids and rendering separately.
   Keep unported content out of the experimental jar.

No existing branch, release naming or CurseForge workflow is changed.
