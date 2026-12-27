# Machine energy and fluid ports on Fabric 1.21.1

> Historical notes for the previous Fabric experiment. For RC2 see [the port inventory](RC2_PORT.md)
> and [current build instructions](README.md). To reproduce these older commands, add
> `-PlegacyExperiment` to Gradle and use `build/legacy/` for the generated output and reports.

Baseline Fabric `41794942383fcdd1665217b5be407b83d41b60aa`, NeoForge 1.21.1 RC2 `349fc2c32fee229776b792273a3d76e20b062702`. Java paths below start at `io/github/genichimaruo/singulo/`.

## Contract

Use Fabric Transfer API and Team Reborn Energy for external transfers. A machine owns its buffers, work, fractional balances and save format. Cables and pipes own paths and budgets. Direct adjacency is lossless. No new global ticker, registry IDs, persistent counters, GUI, recipes or acquisition rules are required.

| Component | Responsibility and invariants |
| --- | --- |
| `fabric/MachinePorts` | Register both lookups once per block entity type. Faces are relative to the queried block in world coordinates. Return null for an unavailable capability. Both examples share FE across the six directions and unsided access. Fluid automation requires a real face. Return existing views, never independent balances per face. |
| `fabric/MachineEnergy` | Whole FE, dynamic capacity, input limit shared by all faces in a game tick, independent extraction limit per call. Both limits may be nonzero. Rollback restores stored FE, received FE and the receipt tick. Internal spending is owner-only, after all cost checks. The owner persists charge and chooses the restore ceiling for an upgrade downgrade. |
| `fabric/MachineTank` | One exact Fabric variant at a time. One mB is 81 droplets. Input-only tanks may accept alternatives while empty. Product tanks allow external extraction only. Internal reactions share a transaction and commit only if every debit and credit succeeds. Preserve tank order in CombinedStorage and persist the fluid identity if alternatives are possible. |
| `fabric/MachineTransfer` | For adjacent machines, query the opposite face of a loaded neighbor. Resolve fresh state and block entity and recheck identity after lookup. Do not retain endpoints across removals or chunk events. Active ejection follows the per-face ordered output list. A congested destination leaves unaccepted fluid in the machine. |
| `fabric/EnergyTransfer` | Keep EnergyStorageUtil.move and the existing pump-last order. Deferred pumps are resolved again. A direct neighbor receives at most the offer per face. |
| Existing `EnergyNetwork`, `FluidPipeNetwork`, `ConduitChunkLifecycle` | Keep cable loss, the common bottleneck, nearest source selection, pipe cycle budgets, exclusion of the inlet source, rollback and chunk-edge invalidation in the networks. Never subtract cable loss again at a machine. |

## Pilot and scope

* The electrolyzer in `fabric/ProcessingMachine` receives 2,000 FE/t into 20,000 FE. Water enters an 8,000 mB input. One batch costs 1,600 FE over 20 ticks. Its 200 mB hydrogen and 100 mB oxygen go to separate 8,000 mB outputs. Only those two products are actively pushed here.
* `fabric/HydrogenFuelCell` takes hydrogen and oxygen in a 2:1 ratio into 16,000 and 8,000 mB inputs. Its 50,000 FE buffer generates at most 240 FE/t and offers 2,000 FE per face. One such batch returns 960 FE before network losses. Keep the 98% and 75% standby thresholds, odd droplets and the existing generation_fraction_units remainder.
* The processing block entity is shared. Its other stations also use the extracted ledger and tanks. The common machine and tower types use the new bindings. Existing separate registration paths, item slots, enabled flags, catalysts, alternate cooling feeds and over-capacity save limits stay in place. The shared neighbor lookup also serves existing generator callers. SMES has separate input and output budgets, item charging and telemetry. Keep its specialized implementation.
* RC2 references are `machine/MachineBlockEntity.java` (createTankSides and autoEject), `machine/HydrogenFuelCellBlockEntity.java`, `energy/SinguloEnergyStorage.java`, `energy/NeighborEnergyOutput.java` and `world/LoadedChunks.java`. These adapters preserve Fabric's existing default face behavior. Configurable per-tank faces, relative output priority, pack overrides and non-default capacities are separate work.

## Migrating a machine

1. Record the old directions, unsided policy, FE per tick versus per call, saved keys, units, limits and any upgrade surplus. Use a dedicated implementation if a shared tick output budget, long FE or specialized filtering is required.
2. Construct one ledger and one tank per independent balance. Provide the existing dirty callback and capacity supplier. Keep internal spending after output-fit checks. For multi-tank work, abort the same transaction on the first failed mutation.
3. Implement the two face lookups. Use filtered views for restricted faces. Override autoOutputs only for tanks with active export. For directional FE use EnergyTransfer.move with a selected MachineTransfer.neighbor. Register the type exactly once and retain independent item and menu bindings.
4. Keep the old NBT types and names in the owner. Restore buffers before ticking. Test full, partial and rejected transfers, nested rollback, replacement, capacity downgrade, loss accounting, reload and unloaded neighbors.
5. Validate on a disposable server only. Run seed and reopen sequentially on the same new test profile. Keep the original world on reopen and inspect both XML reports. No runtime verification was performed in this source pass.

## Regression coverage prepared

* `HydrogenFuelCellGameTests.sharedMachinePortsRespectFacesAndTransactions` covers six faces and unsided policy, reversed SMES lookup, capacities, nested and outer aborts, per-call export, a two-copper route, replaced views and cold lookup.
* `sharedMachineLoopAcrossChunksAfterRestart` supplies initial FE and water only during setup. Seed and reopen use x=47 and x=48 at y=-57, z=119. Reopen checks 960 FE and one droplet before stepping, then checks no replay. Standard mode stays inside the template.
* Retain `electrolysisFeedsFuelCellAndCable`, `fuelCellPreservesFractionAndStandbyAcrossRestart`, `electrolyzerBlocksAtomicallyAndResumesGasProductionAfterRestart`, `routeCapacityAndLossRollBackWithOuterTransaction`, `mixedPipeTiersShareCycleBudgetAndRollback`, `framedCableRoutesAcrossChunkBoundaryAfterRestart` and `framedPipeRoutesAcrossChunkBoundaryAfterRestart`. Include cooling, compressor and kiln regressions because the processing class is shared.
* A cold lookup covers non-loading. Removing an actual ticket while the adjoining machine runs, then reloading that chunk in the same process, still needs a dedicated lifecycle test.
