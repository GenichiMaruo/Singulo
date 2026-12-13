package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import io.github.genichimaruo.singulo.compat.NbtCompat;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionMenuGameTests {
    private static final BlockPos STATION = new BlockPos(7, 1, 3);

    @GameTest(template = "huge")
    public static void blueprintWaitsForStartAndLocksUntilCancel(GameTestHelper h) {
        var owner = TestScope.player(h);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        h.setBlock(STATION.north().below(), Blocks.STONE);
        owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.north())));
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        be.setOwner(owner.getUUID());
        var menu = (ConstructionMenu) be.createMenu(1, owner.getInventory(), owner);
        h.assertFalse(menu.clickMenuButton(owner, ConstructionMenu.START), "Started without a blueprint");
        h.assertFalse(menu.clickMenuButton(owner, ConstructionMenu.LEFT), "Shifted without a blueprint");
        h.assertFalse(menu.clickMenuButton(owner, ConstructionMenu.CLEAR), "Enabled clearing without a plan");
        h.assertFalse(menu.clickMenuButton(owner, ConstructionMenu.EXCAVATE), "Enabled digging without a plan");
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
        owner.getInventory().setItem(9, card);
        owner.getInventory().setItem(10, new ItemStack(SinguloBlocks.GENESIS_CORE.get()));
        int first = ConstructionStationBlockEntity.SLOTS;
        h.assertTrue(!menu.quickMoveStack(owner, first).isEmpty() && !menu.quickMoveStack(owner, first + 1).isEmpty()
                && menu.getSlot(0).getItem().is(SinguloItems.CONSTRUCTION_BLUEPRINT.get())
                && menu.getSlot(1).getItem().is(SinguloBlocks.GENESIS_CORE.get().asItem()), "Shift-click placed items in wrong slots");
        h.runAfterDelay(8, () -> {
            h.assertTrue(!be.active() && be.status() == Status.READY && menu.value(6) > 0 && menu.getSlot(0).mayPickup(owner),
                    "Preview did not leave the blueprint unlocked");
            h.assertTrue(menu.value(ConstructionMenu.OFFSET) == 0 && menu.value(ConstructionMenu.MIN_OFFSET) == -3
                    && menu.value(ConstructionMenu.MAX_OFFSET) == 3 && !be.shift(0) && !be.shift(2) && !be.shift(-2),
                    "Wrong preview bounds or accepted a multi-block move");
            h.assertTrue(menu.value(ConstructionMenu.CLEAR_ENABLED) == 1 && menu.value(ConstructionMenu.EXCAVATING) == 0
                    && menu.clickMenuButton(owner, ConstructionMenu.CLEAR) && menu.value(ConstructionMenu.CLEAR_ENABLED) == 0
                    && menu.clickMenuButton(owner, ConstructionMenu.CLEAR) && menu.value(ConstructionMenu.CLEAR_ENABLED) == 1,
                    "Could not disable and re-enable default site clearance");
            owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.south(9))));
            h.assertTrue(!menu.clickMenuButton(owner, ConstructionMenu.LEFT)
                    && !menu.clickMenuButton(owner, ConstructionMenu.EXCAVATE), "Changed the site outside menu range");
            owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.north())));
            h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.EXCAVATE) && menu.value(ConstructionMenu.EXCAVATING) == 1,
                    "Could not expand a selected clearance");
            for (int step = -1; step >= -3; step--) {
                h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.LEFT) && menu.value(ConstructionMenu.OFFSET) == step,
                        "Wrong left offset");
            }
            h.assertFalse(menu.clickMenuButton(owner, ConstructionMenu.LEFT), "Moved beyond the left limit");
            h.assertTrue(menu.value(ConstructionMenu.CLEAR_ENABLED) == 1 && menu.value(ConstructionMenu.EXCAVATING) == 0,
                    "New site did not reset excavation to ordinary clearance");
            for (int step = -2; step <= 3; step++) {
                h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.RIGHT) && menu.value(ConstructionMenu.OFFSET) == step,
                        "Wrong right offset");
            }
            h.assertFalse(menu.clickMenuButton(owner, ConstructionMenu.RIGHT), "Moved beyond the right limit");
            h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.SELECT)
                    && !menu.clickMenuButton(owner, ConstructionMenu.START), "Empty manual selection started a build");
            h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.AUTO)
                    && menu.clickMenuButton(owner, ConstructionMenu.START) && !menu.clickMenuButton(owner, ConstructionMenu.START)
                    && !menu.clickMenuButton(owner, ConstructionMenu.LEFT) && be.offset() == 3
                    && !menu.clickMenuButton(owner, ConstructionMenu.SELECT) && !menu.clickMenuButton(owner, ConstructionMenu.CLEAR)
                    && !menu.clickMenuButton(owner, ConstructionMenu.EXCAVATE)
                    && menu.quickMoveStack(owner, 0).isEmpty(), "Start failed or left controls unlocked");
            var registries = h.getLevel().registryAccess();
            var view = be.getUpdateTag(registries);
            var mirror = new ConstructionStationBlockEntity(be.getBlockPos(), be.getBlockState());
            TestNbt.load(mirror, view, registries);
            h.assertTrue(mirror.active() && be.workBounds().equals(mirror.workBounds()) && !view.contains("items"),
                    "Client did not receive shifted enclosure bounds or received private inventory");
            h.assertTrue(!menu.clickMenuButton(owner, ConstructionMenu.MORE_WORKERS)
                    && !menu.clickMenuButton(owner, ConstructionMenu.FEWER_WORKERS)
                    && menu.clickMenuButton(owner, ConstructionMenu.PAUSE)
                    && !menu.clickMenuButton(owner, ConstructionMenu.FEWER_WORKERS), "Changed capacity before workers returned");
        });
        h.runAfterDelay(16, () -> {
            h.assertTrue(be.status() == Status.PAUSED && !menu.getSlot(0).mayPickup(owner)
                    && !menu.clickMenuButton(owner, ConstructionMenu.LEFT) && be.offset() == 3
                    && menu.clickMenuButton(owner, ConstructionMenu.FEWER_WORKERS) && be.crewLimit() == 3
                    && menu.clickMenuButton(owner, ConstructionMenu.RESUME) && !be.paused(), "Resume lost the blueprint lock");
            h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.CANCEL), "Cancel failed");
        });
        h.runAfterDelay(24, () -> {
            h.assertTrue(!be.active() && menu.quickMoveStack(owner, 0).is(SinguloItems.CONSTRUCTION_BLUEPRINT.get())
                    && !menu.getSlot(0).hasItem() && menu.getSlot(1).hasItem(), "Cancel lost parts or locked blueprint");
            h.succeed();
        });
    }

    @GameTest(template = "huge")
    public static void sealedAisleOffersDigOnPlainClickAndWaitsForStart(GameTestHelper h) {
        var owner = TestScope.player(h);
        owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.north())));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        be.setOwner(owner.getUUID());
        var menu = (ConstructionMenu) be.createMenu(1, owner.getInventory(), owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        var plan = new ConstructionPlan(STATION, Direction.SOUTH, card);
        for (var p : plan.excavationVolume()) h.setBlock(p, Blocks.STONE);
        be.inventory().setStackInSlot(0, card);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.NEEDS_DIG, "No blocked aisle warning"))
                .thenExecute(() -> {
                    h.assertTrue(menu.clearanceAction(false) == ConstructionMenu.EXCAVATE
                            && menu.clickMenuButton(owner, menu.clearanceAction(false))
                            && menu.value(ConstructionMenu.TO_REMOVE) == 27 && !be.active() && be.excavating(),
                            "Plain click did not preview the complete aisle");
                    h.assertBlockPresent(Blocks.STONE, STATION.south(2));
                    h.assertTrue(menu.clickMenuButton(owner, menu.clearanceAction(false)) && !be.clearanceEnabled()
                            && be.status() == Status.NEEDS_DIG, "Could not turn digging off");
                    h.assertTrue(menu.clickMenuButton(owner, menu.clearanceAction(false))
                            && menu.clickMenuButton(owner, ConstructionMenu.START) && be.demolishing(),
                            "Cannot confirm the outlined excavation");
                }).thenSucceed();
    }

    @GameTest(template = "huge")
    public static void excavationIsExplicitAndConfinedToAisleAndHeadroom(GameTestHelper h) {
        var owner = TestScope.player(h);
        owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.north())));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        be.setOwner(owner.getUUID());
        var menu = (ConstructionMenu) be.createMenu(1, owner.getInventory(), owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_PLANKS.defaultBlockState())));
        be.inventory().setStackInSlot(0, card);
        var base = STATION.south(2);
        h.setBlock(base, Blocks.DIRT);
        h.setBlock(base.west(), Blocks.STONE);
        h.setBlock(base.above(2), Blocks.STONE);
        h.setBlock(base.east(), Blocks.CHEST);
        h.setBlock(base.west(2), Blocks.STONE);
        h.setBlock(base.above(3), Blocks.STONE);
        h.assertTrue(be.preview() && menu.clearanceAction(false) == ConstructionMenu.CLEAR
                && menu.clearanceAction(true) == ConstructionMenu.EXCAVATE && menu.value(ConstructionMenu.CLEAR_ENABLED) == 1
                && menu.value(ConstructionMenu.EXCAVATING) == 0 && menu.value(ConstructionMenu.EXCLUDED) == 0
                && be.clearingTargets().equals(Set.of(h.absolutePos(base))), "Ordinary clearance reached beyond the structure");
        h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.EXCAVATE)
                && menu.value(ConstructionMenu.CLEAR_ENABLED) == 1 && menu.value(ConstructionMenu.EXCAVATING) == 1
                && menu.value(ConstructionMenu.TO_REMOVE) == 3 && menu.value(ConstructionMenu.EXCLUDED) == 1
                && be.clearingTargets().equals(Set.of(h.absolutePos(base), h.absolutePos(base.west()), h.absolutePos(base.above(2)))),
                "Digging did not respect the one-block aisle, two-block headroom or protected chest");
        h.assertTrue(h.absolutePos(base.east()).equals(new BlockPos(menu.value(ConstructionMenu.EXAMPLE_X),
                menu.value(ConstructionMenu.EXAMPLE_Y), menu.value(ConstructionMenu.EXAMPLE_Z))),
                "Preview omitted the excluded chest location");
        h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.CLEAR) && !be.clearanceEnabled() && !be.excavating()
                && be.clearingTargets().isEmpty(), "Normal click did not turn off digging");
        h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.EXCAVATE) && be.excavating()
                && menu.clickMenuButton(owner, ConstructionMenu.EXCAVATE) && !be.clearanceEnabled() && !be.excavating(),
                "Shift-click did not toggle digging directly");
        h.assertTrue(!be.active() && h.getLevel().getBlockState(h.absolutePos(base)).is(Blocks.DIRT),
                "Preview removed terrain before start");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void crewBoundsSurviveMalformedSelectionsAndMovingTheStation(GameTestHelper h) {
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        var registries = h.getLevel().registryAccess();
        be.energy().setEnergy(1_234);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.STONE, 17));
        var saved = be.saveWithoutMetadata(registries);
        saved.putBoolean("automatic", false);
        var choices = new ListTag();
        choices.add(new IntArrayTag(new int[]{1, 2, 3}));
        choices.add(NbtCompat.createUUID(new UUID(1, 0)));
        for (int i = 0; i < 25; i++) choices.add(NbtCompat.createUUID(new UUID(1, i)));
        saved.put("selected", choices);
        for (int value : new int[]{Integer.MIN_VALUE, 0, 1, 8, 9, 23, 24, 25, Integer.MAX_VALUE}) {
            int expected = Math.clamp(value, 1, 24);
            saved.putInt("crewLimit", value);
            TestNbt.load(be, saved, registries);
            h.assertTrue(be.crewLimit() == expected && be.selected().size() == expected
                    && be.selected().getLast().equals(new UUID(1, expected - 1))
                    && !be.changeCrewLimit(Integer.MIN_VALUE) && !be.changeCrewLimit(Integer.MAX_VALUE),
                    "Invalid limit or duplicate guard survived reload " + value);
        }

        var packed = be.collectComponents().get(DataComponents.BLOCK_ENTITY_DATA);
        h.assertTrue(packed != null && packed.copyTagWithoutId().getIntOr("crewLimit", 0) == 24, "Portable station lost crew limit");
        h.setBlock(STATION, Blocks.AIR);
        h.setBlock(STATION.east(), SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity moved = TestBlocks.get(h, STATION.east());
        TestNbt.load(moved, packed.copyTagWithoutId(), registries);
        h.assertTrue(moved.crewLimit() == 24 && moved.automatic() && moved.selected().isEmpty() && !moved.active()
                && moved.energy().getEnergyStored() == 1_234 && moved.inventory().getStackInSlot(1).getCount() == 17
                && moved.inventory().getStackInSlot(1).is(Blocks.STONE.asItem()), "Moved station lost stock or retained assignments");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void constructionPicksGuardsByIdAndRechecksAccess(GameTestHelper h) {
        var owner = TestScope.player(h);
        owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.north())));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = TestBlocks.get(h, STATION);
        be.setOwner(owner.getUUID());
        var menu = (ConstructionMenu) be.createMenu(1, owner.getInventory(), owner);
        var workers = new ArrayList<RuinAndroid>();
        var registries = h.getLevel().registryAccess();
        h.assertTrue(menu.value(ConstructionMenu.CREW_LIMIT) == 4 && menu.value(ConstructionMenu.CREW_MAX) == 24
                && !be.changeCrewLimit(2) && !be.changeCrewLimit(0),
                "Wrong default or accepted invalid change");
        var legacy = be.saveWithoutMetadata(registries);
        legacy.remove("crewLimit");
        TestNbt.load(be, legacy, registries);
        h.assertTrue(menu.value(ConstructionMenu.CREW_LIMIT) == 3, "Changed existing station capacity");
        for (int n = 2; n >= 1; n--) {
            h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.FEWER_WORKERS) && be.crewLimit() == n, "Cannot lower limit");
        }
        h.assertFalse(menu.clickMenuButton(owner, ConstructionMenu.FEWER_WORKERS), "Allowed zero workers");
        for (int n = 2; n <= 24; n++) {
            h.assertTrue(menu.clickMenuButton(owner, ConstructionMenu.MORE_WORKERS) && menu.value(ConstructionMenu.CREW_LIMIT) == n,
                    "Cannot raise limit");
        }
        h.assertFalse(menu.clickMenuButton(owner, ConstructionMenu.MORE_WORKERS), "Allowed more than 24 workers");
        for (int i = 0; i < 25; i++) {
            var guard = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            var dock = h.absolutePos(STATION.west(2).east(i % 5).south(2 + i / 5));
            guard.makeGuard(owner.getUUID(), dock, RuinAndroid.MODE_GUARD, 30);
            guard.setPos(Vec3.atBottomCenterOf(dock.north()));
            guard.rename("Guard " + i);
            h.assertTrue(h.getLevel().addFreshEntity(guard), "Could not add guard");
            TestScope.of(h).defer(guard::discard);
            workers.add(guard);
        }
        UUID first = workers.getFirst().getUUID();
        h.assertTrue(!menu.pick(owner, first) && menu.clickMenuButton(owner, ConstructionMenu.SELECT)
                && !menu.pick(owner, new UUID(0, 0)), "Accepted an invalid selection");
        for (int i = 0; i < workers.size(); i++) {
            h.assertTrue(menu.pick(owner, workers.get(i).getUUID()) == (i < 24), "Wrong crew limit");
        }
        TestNbt.load(be, be.saveWithoutMetadata(registries), registries);
        h.assertTrue(be.crewLimit() == 24 && be.selected().size() == 24
                && !menu.clickMenuButton(owner, ConstructionMenu.FEWER_WORKERS), "Lost manual selection or limit on reload");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            var view = menu.snapshot(be);
            ConstructionRoster.STREAM_CODEC.encode(buf, view);
            var received = ConstructionRoster.STREAM_CODEC.decode(buf);
            h.assertTrue(view.equals(received) && !received.automatic() && received.workers().size() == 25
                    && received.workers().stream().filter(ConstructionRoster.Worker::selected).count() == 24
                    && received.workers().stream().anyMatch(w -> w.id().equals(first) && w.selected() && w.name().getString().equals("Guard 0")),
                    "Roster lost a name, ID or selection");
            var pick = new ConstructionRoster.Pick(menu.containerId, first);
            ConstructionRoster.Pick.STREAM_CODEC.encode(buf, pick);
            workers.getFirst().setWorkEnabled(false);
            h.assertTrue(menu.pick(owner, ConstructionRoster.Pick.STREAM_CODEC.decode(buf).id())
                    && !menu.pick(owner, first) && menu.pick(owner, workers.getLast().getUUID()), "Could not replace unavailable guard");
        } finally {
            buf.release();
        }
        be.setOwner(new UUID(0, 1));
        h.assertTrue(!menu.pick(owner, workers.getLast().getUUID()) && !menu.clickMenuButton(owner, ConstructionMenu.AUTO)
                && !menu.clickMenuButton(owner, ConstructionMenu.FEWER_WORKERS),
                "Previous owner changed crew through a stale menu");
        h.succeed();
    }
}
