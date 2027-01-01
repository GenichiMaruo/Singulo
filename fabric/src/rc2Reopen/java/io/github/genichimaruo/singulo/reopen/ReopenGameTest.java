package io.github.genichimaruo.singulo.reopen;

import static io.github.genichimaruo.singulo.reopen.ObservationSite.item;
import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.PHASE;
import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.PROOF;
import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.REOPEN;
import static io.github.genichimaruo.singulo.reopen.ReopenBootstrap.check;

import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlockEntity;
import io.github.genichimaruo.singulo.item.NeutrinoScannerItem;
import io.github.genichimaruo.singulo.item.UsesHelper;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorBlockEntity;
import io.github.genichimaruo.singulo.machine.WorldlineAnchorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

/** Two separate processes share only a normal world's save and the tiny comparison marker. */
public final class ReopenGameTest implements FabricGameTest {
    private static boolean resumed;
    private static long restoredTime = -1;

    // A normal world can tick for thousands of ticks while the GameTest platform is
    // prepared. Observe the actual first drain, before the anchor's finite fuel runs out.
    static void observeRestoredAnchor(ServerLevel level) {
        if (resumed || level != level.getServer().overworld()) return;
        var factory = new Factory(level, BlockPos.of(Long.parseLong(PROOF.getProperty("base"))));
        if (!level.isPositionEntityTicking(factory.anchor())) return;
        var device = factory.checkActive();
        int energy = device.energy().getEnergyStored();
        if (energy >= Integer.parseInt(PROOF.getProperty("anchorEnergy"))) return;
        check(energy > 0, "Restored anchor lost all energy");
        if (restoredTime < 0) {
            restoredTime = factory.inhabited();
            return;
        }
        factory.checkChunkTicks(restoredTime, "restored_anchor");
        factory.checkPanels();
        resumed = true;
        device.togglePower();
        System.out.println("SINGULO_RC2_REOPEN_ANCHOR resumed energy=" + energy);
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60_000)
    public void siteAndFactorySurviveRestart(GameTestHelper helper) {
        var level = helper.getLevel();
        check(level.getServer() instanceof GameTestServer && level == level.getServer().overworld()
                && level.getSeed() == ReopenBootstrap.SEED
                && level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator,
                "Expected the isolated normal-world test");
        check(ServerConfig.SPEC.isLoaded() && ServerConfig.COPPER_CABLE_RATE.get() == 2731L
                && ServerConfig.PUMP_FE_PER_MB.getAsDouble() == 1.0
                && ServerConfig.REGEN_DAYS_MULTIPLIER.get() == 1.75, "Legacy world settings were lost");
        if (REOPEN) check(level.getGameTime() >= Long.parseLong(PROOF.getProperty("clock")), "Clock was reset");

        ObservationSite.prepare(helper, site -> {
            var unit = site.visit(level);
            var chunk = ObservationSite.factoryChunk(site.center());
            var factory = new Factory(level, chunk.getBlockAt(8, level.getMaxBuildHeight() - 20, 8));
            if (REOPEN) factory.resume(helper);
            else factory.start(helper, unit);
        });
    }

    static void verify(String name, String value) {
        if (!REOPEN) PROOF.setProperty(name, value);
        else check(value.equals(PROOF.getProperty(name)), "Changed " + name + " after reopening: " + value);
    }

    private record Factory(ServerLevel level, BlockPos base) {
        private BlockPos generator() { return base.west(4); }
        private BlockPos smes() { return base.east(4); }
        private BlockPos anchor() { return base.south(4); }
        private BlockPos skyPanel(boolean powered) { return base.north(4).east(powered ? 1 : -1); }

        private BlockState skyState(boolean powered) {
            return SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                    .setValue(ArtificialSkyPanelBlock.SKY, powered ? ArtificialSkyPanelBlock.Sky.SUNSET
                            : ArtificialSkyPanelBlock.Sky.BLACK_HOLE)
                    .setValue(ArtificialSkyPanelBlock.FACING, powered ? Direction.DOWN : Direction.WEST)
                    .setValue(ArtificialSkyPanelBlock.LIT, powered && !REOPEN);
        }

        private void checkPanels() {
            for (boolean powered : new boolean[]{true, false}) {
                var pos = skyPanel(powered);
                check(level.getBlockEntity(pos) instanceof ArtificialSkyPanelBlockEntity
                        && level.getBlockState(pos) == skyState(powered)
                        && level.getLightEmission(pos) == (powered && !REOPEN ? 11 : 0),
                        "Sky panel lost its orientation or retained stale power at " + pos);
            }
        }

        private void place(BlockPos pos, Block block) {
            check(level.getBlockState(pos).isAir() && level.setBlockAndUpdate(pos, block.defaultBlockState()),
                    "Fixture position is occupied or cannot be placed at " + pos);
        }

        private void start(GameTestHelper helper, ItemStack unit) {
            var chunk = new ChunkPos(base);
            check(level.setChunkForced(chunk.x, chunk.z, true), "Expected an unforced fixture chunk");
            // Promotion also waits for the neighbouring normal-terrain chunks. Do not start
            // either the generator's 80 ticks or the archive's 400 until these can tick.
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(base),
                    "Factory chunk never reached entity ticking")).thenExecute(() -> build(helper, unit));
        }

        // Inhabited time advances at the same player-proximity gate as tickChunk. It
        // proves the gate opened without relying on a random crop or weather event.
        private long inhabited() {
            check(level.players().isEmpty() && level.isPositionEntityTicking(base),
                    "Expected a ticking factory chunk with no players");
            return level.getChunkAt(base).getInhabitedTime();
        }

        private long checkChunkTicks(long before, String reason) {
            long now = inhabited();
            check(now > before, "No playerless chunk ticks for " + reason + " at " + before);
            System.out.println("SINGULO_RC2_REOPEN_CHUNK_TICKS " + PHASE + " " + reason + " " + before + " -> " + now);
            return now;
        }

        private void checkOverlappingTickets(GameTestHelper helper, ChunkPos chunk) {
            // Exercise both controllers at one owner position before placing the real
            // anchor. The vanilla bootstrap ticket stays in force throughout this check.
            var anchor = WorldlineAnchorBlockEntity.TICKETS;
            var pit = OpenPitStationBlockEntity.TICKETS;
            long before = inhabited();
            long[] released = {-1};
            helper.runAfterDelay(5, () -> {
                check(inhabited() == before, "Vanilla bootstrap unexpectedly forced random ticks");
                check(anchor.forceChunk(level, base, chunk.x, chunk.z, true, true)
                        && pit.forceChunk(level, base, chunk.x, chunk.z, true, true)
                        && !pit.forceChunk(level, base, chunk.x, chunk.z, true, true)
                        && anchor.forceChunk(level, base, chunk.x, chunk.z, false, true),
                        "Overlapping tickets lost their independent identities");
            });
            helper.runAfterDelay(10, () -> {
                released[0] = checkChunkTicks(before, "open_pit_after_anchor_release");
                check(pit.forceChunk(level, base, chunk.x, chunk.z, false, true), "Could not release open pit");
            });
            helper.runAfterDelay(15, () -> {
                check(inhabited() == released[0] && level.getForcedChunks().contains(chunk.toLong()),
                        "Last release leaked forced ticks or removed the vanilla ticket");
                System.out.println("SINGULO_RC2_REOPEN_CHUNK_TICKS seed vanilla_only stable=" + released[0]);
            });
        }

        private void build(GameTestHelper helper, ItemStack unit) {
            var chunk = new ChunkPos(base);
            System.out.println("SINGULO_RC2_REOPEN_FACTORY ticking chunk=" + chunk);
            checkOverlappingTickets(helper, chunk);
            // No receiver is present. The lit panel should keep its installed state until the
            // save and lose only power when the real chunk is read back from disk.
            for (boolean powered : new boolean[]{true, false}) {
                var pos = skyPanel(powered);
                check(level.getBlockState(pos).isAir() && level.setBlockAndUpdate(pos, skyState(powered)),
                        "Could not place sky panel at " + pos);
            }
            checkPanels();
            place(base, SinguloBlocks.MACHINES.get(MachineType.ARCHIVE_TERMINAL).get());
            var archive = (MachineBlockEntity) level.getBlockEntity(base);
            archive.items().setStackInSlot(0, unit);
            archive.items().setStackInSlot(1, new ItemStack(item("basic_circuit")));
            archive.items().setStackInSlot(2, new ItemStack(item("ceramic_substrate")));
            archive.items().setStackInSlot(3, new ItemStack(Items.COPPER_INGOT, 2));
            archive.energy().setEnergy(400 * 40);

            place(smes(), SinguloBlocks.SMES_CELL.get());
            var cell = (SmesCellBlockEntity) level.getBlockEntity(smes());
            cell.energy().setEnergy(1_000_000);
            var scanner = new ItemStack(SinguloItems.NEUTRINO_SCANNER.get());
            check(cell.chargeAutomation().insertItem(SmesCellBlockEntity.CHARGE_IN, scanner, false).isEmpty(),
                    "Could not insert a scanner");
            place(generator(), SinguloBlocks.THERMOELECTRIC_GENERATOR.get());
            place(generator().west(), Blocks.CAMPFIRE);
            place(generator().east(), Blocks.BLUE_ICE);
            // Stop generation and allow a full rescan, making stored FE directly comparable at restart.
            helper.runAfterDelay(80, () -> level.removeBlock(generator().west(), false));

            helper.runAfterDelay(425, () -> {
                checkMachines();
                place(anchor(), SinguloBlocks.WORLDLINE_ANCHOR_SMALL.get());
                var device = (WorldlineAnchorBlockEntity) level.getBlockEntity(anchor());
                device.setOwner(ObservationSite.OWNER);
                device.energy().setEnergy(50_000);
                check(device.catalystSlot().insertItem(0, new ItemStack(item("muon_catalyst")), false).isEmpty(),
                        "Anchor rejected a fresh catalyst");
            });
            long[] anchorTime = {-1};
            helper.runAfterDelay(440, () -> {
                check(level.setChunkForced(chunk.x, chunk.z, false), "Could not release the bootstrap ticket");
                anchorTime[0] = inhabited();
            });
            helper.runAfterDelay(465, () -> {
                checkPanels();
                var device = checkActive();
                checkChunkTicks(anchorTime[0], "anchor");
                int energy = device.energy().getEnergyStored();
                check(energy > 0 && energy < 50_000, "Anchor did not consume power");
                PROOF.setProperty("base", Long.toString(base.asLong()));
                PROOF.setProperty("anchorEnergy", Integer.toString(energy));
                PROOF.setProperty("clock", Long.toString(level.getGameTime()));
                finish(helper);
            });
        }

        private void checkMachines() {
            var archive = (MachineBlockEntity) level.getBlockEntity(base);
            var output = archive.items().getStackInSlot(archive.type().outputSlot());
            check(output.is(item("control_unit")) && output.getCount() == 1 && UsesHelper.remaining(output) == 16
                    && archive.energy().getEnergyStored() == 0, "Paid restoration did not yield one intact control unit"
                    + " output=" + output + " energy=" + archive.energy().getEnergyStored());
            for (int slot = 0; slot < 4; slot++) {
                check(archive.items().getStackInSlot(slot).isEmpty(), "Duplicated archive input in slot " + slot);
            }
            var cell = (SmesCellBlockEntity) level.getBlockEntity(smes());
            var scanner = cell.chargeSlots().getStackInSlot(SmesCellBlockEntity.CHARGE_OUT);
            check(cell.chargeSlots().getStackInSlot(SmesCellBlockEntity.CHARGE_IN).isEmpty()
                    && scanner.is(SinguloItems.NEUTRINO_SCANNER.get()) && scanner.getCount() == 1
                    && NeutrinoScannerItem.energy(scanner).getEnergyStored() == NeutrinoScannerItem.CAPACITY
                    && cell.energy().getEnergyStored() == 1_000_000 - NeutrinoScannerItem.CAPACITY,
                    "Lost SMES energy or scanner components");
            var source = (ThermoelectricGeneratorBlockEntity) level.getBlockEntity(generator());
            int generated = source.energy().getEnergyStored();
            check(generated > 0, "Thermoelectric generator never produced energy");
            verify("generated", Integer.toString(generated));
        }

        private WorldlineAnchorBlockEntity checkActive() {
            var chunk = new ChunkPos(anchor());
            var tickets = WorldlineAnchorBlockEntity.TICKETS.ticking(level, anchor());
            check(tickets.size() == 9 && !level.getForcedChunks().contains(chunk.toLong()),
                    "Expected nine independent anchor tickets, got " + tickets);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    check(tickets.contains(ChunkPos.asLong(chunk.x + dx, chunk.z + dz)), "Missing anchor ticket");
                }
            }
            check(level.isPositionEntityTicking(anchor()), "Anchor chunk has no entity-ticking ticket");
            var device = (WorldlineAnchorBlockEntity) level.getBlockEntity(anchor());
            check(device.loadedRadius() == 1 && device.catalyst().is(item("muon_catalyst"))
                    && WorldlineAnchorBlockEntity.activeCount(ObservationSite.OWNER) == 1,
                    "Anchor lost its radius, catalyst or owner");
            return device;
        }

        private void resume(GameTestHelper helper) {
            verify("base", Long.toString(base.asLong()));
            // The first loaded tick can precede or follow the visit. Count the release
            // interval from the actual drain and shutdown, never from terrain loading.
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(resumed,
                    "Restored anchor did not resume operation")).thenExecuteAfter(30, () -> {
                checkMachines();
                check(WorldlineAnchorBlockEntity.TICKETS.ticking(level, anchor()).isEmpty()
                        && WorldlineAnchorBlockEntity.activeCount(ObservationSite.OWNER) == 0
                        && !level.getForcedChunks().contains(ChunkPos.asLong(anchor())), "Anchor leaked tickets");
                finish(helper);
            });
        }

        private void finish(GameTestHelper helper) {
            check(level.getServer().saveEverything(true, true, false), "Could not flush the world");
            if (!REOPEN) ReopenBootstrap.writeMarker();
            System.out.println("SINGULO_RC2_REOPEN_OK " + PHASE + " " + PROOF.getProperty("site")
                    + " remaining=" + PROOF.getProperty("remaining") + " generatorFE=" + PROOF.getProperty("generated"));
            helper.succeed();
        }
    }
}
