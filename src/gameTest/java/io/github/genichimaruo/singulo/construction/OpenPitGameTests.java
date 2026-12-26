package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.OpenPitPlan.Settings;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity.Status;
import io.github.genichimaruo.singulo.construction.StationModuleItem.Kind;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.TicketStorage;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** アンドロイドが実際に足場を歩き、または飛んで掘る。天井のバリアを地形と数えないよう、空を開けておく。地面は y=0〜5 の石、採掘場は x=4〜11・z=4〜11。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class OpenPitGameTests {
    private static final BlockPos STATION = new BlockPos(7, 6, 2);
    private static final int ENERGY = 900_000;

    private record Site(OpenPitStationBlockEntity be, List<RuinAndroid> crew, UUID owner) {
        boolean released() {
            return be.crew().isEmpty() && !be.holding() && crew.stream().allMatch(a -> a.miningStation() == null && !a.isWorking() && !a.floating()
                    && a.onGround() && a.getY() >= be.plan().gate.getY() - 0.1);
        }

        /** 掘り終えて、アンドロイドも足場も残っていないか。 */
        boolean finished() {
            return be.status() == Status.FINISHED && released() && be.scaffolds() == 0;
        }

        String state() {
            return be.status() + (be.holding() ? " holding" : "") + " lift " + be.lift() + " layer " + (be.layer() - be.plan().datum) + " mined " + be.mined()
                    + " scaffolds " + be.scaffolds() + " crew " + be.crew().size() + " " + crew.stream()
                    .map(a -> a.position() + (a.floating() ? " flying" : "") + (a.onGround() ? "" : " in air") + (a.isWorking() ? " working" : "")
                            + " at " + a.miningStation() + " state " + a.state() + " " + a.charge()).toList();
        }
    }

    private static Site site(GameTestHelper h, int guards, int depth, int step, Kind... modules) {
        // 前のバッチで残った落とし物だけを、地形や設備を置く前に取り除く。開始後の落下は全件検査する。
        h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds()).forEach(ItemEntity::discard);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 5, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0x0917, h.absolutePos(STATION).asLong());
        h.setBlock(STATION, SinguloBlocks.OPEN_PIT_STATION.get().defaultBlockState().setValue(OpenPitStationBlock.FACING, Direction.NORTH));
        OpenPitStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, STATION, OpenPitStationBlockEntity.class);
        TestScope.of(h).defer(() -> {
            if (h.getLevel().getBlockEntity(be.getBlockPos()) == be) be.dismantle(h.getLevel());
        });
        be.setOwner(owner);
        while (be.energy().getEnergyStored() < ENERGY) be.energy().receiveEnergy(ENERGY - be.energy().getEnergyStored(), false);
        var crew = new ArrayList<RuinAndroid>();
        for (int i = 0; i < guards; i++) {
            var worker = guard(h, owner, new BlockPos(1 + 3 * i, 6, 0));
            AndroidStationBlockEntity dock = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(1 + 3 * i, 6, 0), AndroidStationBlockEntity.class);
            dock.energy().receiveEnergy(Integer.MAX_VALUE, false);   // 手が空いたアンドロイドはドックで充電し直す
            worker.snapTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1 + 3 * i, 6, 1))), 0, 0);
            crew.add(worker);
        }
        h.assertTrue(be.configure(new Settings(8, 8, depth, step, 0)) && be.plan().rim.cells() == 64, "Could not set the pit");
        for (int i = 0; i < modules.length; i++) be.modules().setStackInSlot(i, module(modules[i]));
        return new Site(be, crew, owner);
    }

    private static ItemStack module(Kind kind) {
        return new ItemStack(switch (kind) {
            case WIRELESS_POWER -> SinguloItems.WIRELESS_POWER_MODULE.get();
            case MINING_SPEED -> SinguloItems.MINING_SPEED_MODULE.get();
            case ANTIGRAVITY -> SinguloItems.ANTIGRAVITY_MODULE.get();
            case DISCARD_FILTER -> SinguloItems.DISCARD_FILTER_MODULE.get();
            case ORE_EXTRACTION -> SinguloItems.ORE_EXTRACTION_MODULE.get();
            case MASS_PELLET -> SinguloItems.MASS_PELLET_MODULE.get();
        });
    }

    /** 足場で掘る間、アンドロイドが昇降路のほかで浮いたり、床から落ちたりしないかを毎 tick 見る。 */
    private static void stayOnFoot(GameTestHelper h, Site site) {
        h.onEachTick(() -> {
            if (site.be.flight()) return;
            for (var a : site.crew) {
                h.assertFalse(a.floating() && !a.ridingPitLift(), "A guard flew without an Antigravity Module: " + site.state());
                h.assertTrue(a.fallDistance < 2.6F, "A guard fell: " + site.state());
            }
        });
    }

    private static void noScaffolds(GameTestHelper h, Site site) {
        h.assertTrue(site.be.scaffolds() == 0, "Station still owns scaffolds");
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 14, 14)) {
            h.assertFalse(h.getBlockState(p).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get()), "Scaffold left at " + p);
        }
    }

    private static int stored(OpenPitStationBlockEntity be, Item item) {
        int count = 0;
        for (int i = 0; i < be.inventory().getSlots(); i++) if (be.inventory().getStackInSlot(i).is(item)) count += be.inventory().getStackInSlot(i).getCount();
        return count;
    }

    private static int left(OpenPitStationBlockEntity be) {
        return be.value(OpenPitMenu.EXCLUDED);
    }

    private static void charge(RuinAndroid worker, float fraction) {
        var tag = io.github.genichimaruo.singulo.test.harness.TestNbt.save(worker);
        tag.putInt("charge", Math.round(worker.maxCharge() * fraction));
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(worker, tag);
    }

    private static void noDrops(GameTestHelper h) {
        var dropped = h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds());
        h.assertTrue(dropped.isEmpty(), "Something dropped on the ground: " + dropped.stream()
                .map(e -> e.getItem() + " at " + h.relativeVec(e.position()) + " age " + e.getAge()).toList());
    }

    @GameTest(template = "huge", batch = "open_pit_dig", timeoutTicks = 4000, skyAccess = true)
    public static void guardsDigThePitSealFluidsAndLeaveContainers(GameTestHelper h) {
        digs(h, site(h, 2, 5, 0));
    }

    @GameTest(template = "huge", batch = "open_pit_flight", timeoutTicks = 4000, skyAccess = true)
    public static void antigravityGuardsDigTheSamePitWithoutScaffolds(GameTestHelper h) {
        var site = site(h, 2, 5, 0, Kind.ANTIGRAVITY);
        h.onEachTick(() -> h.assertTrue(site.be.scaffolds() == 0, "Built scaffolds with an Antigravity Module"));
        digs(h, site);
    }

    private static void digs(GameTestHelper h, Site site) {
        stayOnFoot(h, site);
        var be = site.be;
        var level = h.getLevel();
        h.setBlock(STATION.west(), Blocks.BARREL);
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, STATION.west(), BarrelBlockEntity.class);
        h.setBlock(new BlockPos(3, 4, 7), Blocks.WATER);                       // 外周: 止める
        h.setBlock(new BlockPos(12, 3, 7), Blocks.LAVA);
        h.setBlock(new BlockPos(6, 5, 6), Blocks.WATER);                       // 内側: 抜く
        h.setBlock(new BlockPos(9, 2, 9), Blocks.LAVA);
        h.setBlock(new BlockPos(8, 3, 8), Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(8, 3, 8), ChestBlockEntity.class);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));
        h.setBlock(new BlockPos(5, 6, 5), Blocks.TORCH);
        h.setBlock(new BlockPos(10, 5, 10), Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(10, 6, 10), Blocks.POPPY);
        h.setBlock(new BlockPos(4, 2, 4), Blocks.DIAMOND_ORE);
        h.setBlock(new BlockPos(11, 1, 11), Blocks.BEDROCK);
        h.assertTrue(be.start() && !be.start() && !be.configure(new Settings(9, 8, 5, 0, 0)), "Could not start or changed shape while running");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.mined() >= 2, site.state()))
                // 地表の草と松明だけで、空気の体積まで進んだことにしない。
                .thenExecute(() -> h.assertTrue(be.progress() < 50, "Cleared plants counted as " + be.progress() / 10.0 + "%"))
                .thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            noScaffolds(h, site);
            for (var p : BlockPos.betweenClosed(4, 1, 4, 11, 6, 11)) {
                var state = h.getBlockState(p);
                boolean kept = p.equals(new BlockPos(8, 3, 8)) || p.equals(new BlockPos(11, 1, 11));
                h.assertTrue(kept ? state.is(Blocks.CHEST) || state.is(Blocks.BEDROCK) : state.isAir(), "Unexpected " + state + " at " + p);
            }
            h.assertTrue(io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(8, 3, 8), ChestBlockEntity.class) == chest && chest.countItem(Items.DIAMOND) == 5, "Touched a container");
            // テスト場は y<0 なので、深層岩の丸石で止まる。
            h.assertTrue(h.getBlockState(new BlockPos(3, 4, 7)).is(Blocks.COBBLED_DEEPSLATE)
                    && h.getBlockState(new BlockPos(12, 3, 7)).is(Blocks.COBBLED_DEEPSLATE), "Did not seal fluids around the pit");
            h.assertTrue(h.getBlockState(new BlockPos(3, 3, 7)).is(Blocks.STONE) && h.getBlockState(new BlockPos(7, 0, 7)).is(Blocks.STONE),
                    "Dug outside the pit");
            // 320マス − 水・溶岩2 − チェスト1 − 岩盤1 − 草1 − 鉱石1 = 314個の石
            int cobble = barrel.countItem(Items.COBBLESTONE) + stored(be, Items.COBBLESTONE);
            h.assertTrue(cobble == 314, "Expected 314 cobblestone, got " + cobble);
            h.assertTrue(barrel.countItem(Items.DIRT) + stored(be, Items.DIRT) == 1 && barrel.countItem(Items.TORCH) + stored(be, Items.TORCH) == 1
                    && barrel.countItem(Items.POPPY) + stored(be, Items.POPPY) == 1 && barrel.countItem(Items.DIAMOND) + stored(be, Items.DIAMOND) == 1,
                    "Lost a plant, torch, dirt or ore");
            h.assertTrue(barrel.countItem(Items.COBBLESTONE) > 0, "Did not use adjacent storage");
            noDrops(h);
            h.assertTrue(be.mined() == 318 && be.energy().getEnergyStored() == ENERGY - 318 * 100 - 2 * 10 - 2 * 100,
                    "Wrong cost: mined " + be.mined() + ", left " + be.energy().getEnergyStored());
        }).thenSucceed();
    }

    /** 準備だけを進め、外周の収納・水草・保護された水没ブロックと、内側の保護水源を確かめる。 */
    @GameTest(template = "huge", skyAccess = true)
    public static void pitDrainageRespectsProtectionAndKeepsRimBlocks(GameTestHelper h) {
        var be = site(h, 0, 1, 0, Kind.ANTIGRAVITY).be;
        var source = new BlockPos(5, 5, 5);
        var rim = new BlockPos(3, 5, 6);
        var wet = BlockStateProperties.WATERLOGGED;
        h.setBlock(source, Blocks.WATER);
        h.setBlock(rim, Blocks.OAK_STAIRS.defaultBlockState().setValue(wet, true));
        h.setBlock(rim.south(), Blocks.CHEST.defaultBlockState().setValue(wet, true));
        h.setBlock(rim.south(2), Blocks.SEAGRASS);
        h.setBlock(rim.south(3), Blocks.OAK_STAIRS.defaultBlockState().setValue(wet, true));
        var guarded = List.of(h.absolutePos(source), h.absolutePos(rim));
        Consumer<BreakBlockEvent> protect = event -> {
            if (event.getLevel() == h.getLevel() && guarded.contains(event.getPos())) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(protect);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(protect));
        h.assertTrue(be.start(), "Could not start");
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == Status.WAITING, "Waiting for drainage");
            h.assertTrue(h.getBlockState(source).is(Blocks.WATER) && h.getBlockState(rim).getValue(wet), "Drained a protected block");
            h.assertTrue(h.getBlockState(rim.south()).getValue(wet) && h.getBlockState(rim.south(2)).is(Blocks.SEAGRASS), "Changed a chest or plant");
            h.assertTrue(!h.getBlockState(rim.south(3)).getValue(wet) && be.energy().getEnergyStored() == ENERGY - 100,
                    "Expected exactly one unprotected stair to drain");
        });
    }

    /** 看板や旗も、範囲のすぐ外に付いた物も、支えを掘るときに一緒に回収する。 */
    @GameTest(template = "huge", batch = "open_pit_attached", timeoutTicks = 4000, skyAccess = true)
    public static void attachmentsAreCollectedWithTheirSupport(GameTestHelper h) {
        var site = site(h, 2, 2, 0);
        var be = site.be;
        h.setBlock(new BlockPos(6, 6, 6), Blocks.OAK_SIGN);
        h.setBlock(new BlockPos(8, 6, 9), Blocks.OAK_DOOR);
        h.setBlock(new BlockPos(8, 7, 9), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        h.setBlock(new BlockPos(11, 6, 7), Blocks.STONE);
        h.setBlock(new BlockPos(12, 6, 7), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
        h.setBlock(new BlockPos(11, 6, 9), Blocks.STONE);
        var flag = new BlockPos(12, 6, 9);
        h.setBlock(flag, Blocks.RED_WALL_BANNER.defaultBlockState().setValue(WallBannerBlock.FACING, Direction.EAST));
        var banner = new ItemStack(Items.RED_BANNER);
        banner.set(DataComponents.CUSTOM_NAME, Component.literal("Pit"));
        io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, flag, net.minecraft.world.level.block.entity.BannerBlockEntity.class).applyComponentsFromItemStack(banner);
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            noScaffolds(h, site);
            for (var p : BlockPos.betweenClosed(4, 4, 4, 12, 7, 11)) {
                if (p.getX() < 12 || p.getY() > 5) h.assertTrue(h.getBlockState(p).isAir(), "Left " + h.getBlockState(p) + " at " + p);
            }
            for (var item : List.of(Items.OAK_SIGN, Items.OAK_DOOR, Items.TORCH, Items.RED_BANNER)) {
                h.assertTrue(stored(be, item) == 1, "Stored " + stored(be, item) + " " + item);
            }
            for (int i = 0; i < be.inventory().getSlots(); i++) {
                var stack = be.inventory().getStackInSlot(i);
                h.assertTrue(!stack.is(Items.RED_BANNER) || ItemStack.isSameItemSameComponents(stack, banner), "The banner lost its name");
            }
            h.assertTrue(left(be) == 0, "Counted " + left(be) + " collected blocks as left");
            noDrops(h);
        }).thenSucceed();
    }

    /** 保護された松明や坂のレールの支えは、付属物を落とさないよう残す。 */
    @GameTest(template = "huge", batch = "open_pit_attached_protected", timeoutTicks = 4000, skyAccess = true)
    public static void supportsOfProtectedAttachmentsStay(GameTestHelper h) {
        var site = site(h, 2, 2, 0);
        var be = site.be;
        var support = new BlockPos(11, 6, 7);
        h.setBlock(support, Blocks.STONE);
        h.setBlock(support.east(), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
        var ramp = new BlockPos(11, 6, 9);
        h.setBlock(ramp, Blocks.STONE);
        h.setBlock(ramp.above(), Blocks.RAIL);
        h.setBlock(ramp.east(), Blocks.RAIL);
        h.setBlock(ramp.above(), Blocks.AIR);
        h.assertTrue(h.getBlockState(ramp.east()).getValue(RailBlock.SHAPE) == RailShape.ASCENDING_WEST, "Expected a rail sloping up into the pit");
        var guarded = List.of(h.absolutePos(support.east()), h.absolutePos(ramp.east()));
        Consumer<BreakBlockEvent> protect = event -> {
            if (event.getLevel() == h.getLevel() && guarded.contains(event.getPos())) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(protect);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(protect));
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            noScaffolds(h, site);
            for (var p : BlockPos.betweenClosed(4, 4, 4, 11, 6, 11)) {
                boolean kept = p.equals(support) || p.equals(ramp);
                h.assertTrue(kept ? h.getBlockState(p).is(Blocks.STONE) : h.getBlockState(p).isAir(), "Unexpected " + h.getBlockState(p) + " at " + p);
            }
            h.assertTrue(h.getBlockState(support.east()).is(Blocks.WALL_TORCH) && stored(be, Items.TORCH) == 0, "Took a protected torch");
            h.assertTrue(h.getBlockState(ramp.east()).is(Blocks.RAIL) && stored(be, Items.RAIL) == 0, "Took a protected sloping rail");
            h.assertTrue(be.mined() == 128 && left(be) == 2 && be.energy().getEnergyStored() == ENERGY - 128 * 100,
                    "Wrong count or cost " + site.state());
            noDrops(h);
        }).thenSucceed();
    }

    private static void extend(GameTestHelper h, BlockPos base, Direction facing) {
        h.setBlock(base.below(), Blocks.REDSTONE_BLOCK);
        h.setBlock(base, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, facing));
    }

    /** 伸びたピストンは頭から先に見つかっても、本体を落とさずに1個として回収する。 */
    @GameTest(template = "huge", batch = "open_pit_pistons", timeoutTicks = 4000, skyAccess = true)
    public static void extendedPistonsAreCollectedByTheirBase(GameTestHelper h) {
        var site = site(h, 2, 2, 0);
        var be = site.be;
        var outside = new BlockPos(3, 6, 7);
        extend(h, new BlockPos(6, 6, 6), Direction.UP);
        extend(h, new BlockPos(11, 6, 9), Direction.EAST);   // 頭だけが範囲の外
        extend(h, outside, Direction.EAST);                  // 本体だけが範囲の外
        var heads = List.of(new BlockPos(6, 7, 6), new BlockPos(12, 6, 9), outside.east());
        h.startSequence().thenWaitUntil(() -> {
            for (var head : heads) h.assertBlockPresent(Blocks.PISTON_HEAD, head);
        }).thenExecute(() -> h.assertTrue(be.start(), "Could not start"))
                .thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            noScaffolds(h, site);
            h.assertTrue(h.getBlockState(heads.get(0)).isAir() && h.getBlockState(heads.get(1)).isAir(), "Left a piston head behind");
            h.assertTrue(h.getBlockState(outside).getValue(PistonBaseBlock.EXTENDED) && h.getBlockState(heads.get(2)).is(Blocks.PISTON_HEAD),
                    "Broke a piston outside the pit");
            h.assertTrue(stored(be, Items.PISTON) == 2 && left(be) == 1, "Stored " + stored(be, Items.PISTON) + " pistons, left " + left(be));
            noDrops(h);
        }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "open_pit_full", timeoutTicks = 2000, skyAccess = true)
    public static void fullStorageWaitsWithoutBreakingAnything(GameTestHelper h) {
        // 以前のテストの品が同じ区画に残っても、今回の採掘で落とした品とは混同しない。
        var pos = h.absolutePos(new BlockPos(4, 6, 1));
        var leftover = new ItemEntity(h.getLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, new ItemStack(Items.PAPER));
        h.assertTrue(h.getLevel().addFreshEntity(leftover), "Could not seed the previous batch drop");
        var site = site(h, 1, 1, 0);
        h.assertTrue(leftover.isRemoved(), "Previous batch drop survived site setup");
        var be = site.be;
        for (int i = 0; i < OpenPitStationBlockEntity.SLOTS; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.DIAMOND, 64));
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.FULL, site.state()))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(be.status() == Status.FULL && be.mined() == 0 && be.energy().getEnergyStored() == ENERGY, "Worked without space " + site.state());
                    h.assertTrue(!be.output().extractItem(4, 64, false).isEmpty() && be.output().insertItem(4, new ItemStack(Items.DIRT), false).getCount() == 1,
                            "Automation must take items out but not put them in");
                })
                .thenWaitUntil(() -> h.assertTrue(site.finished() && stored(be, Items.COBBLESTONE) == 64, site.state()))
                .thenExecute(() -> noDrops(h)).thenSucceed();
    }

    /** 出力枠が別の品で埋まっていても、隣の樽に丸石と松明が入るようになったら再開する。 */
    @GameTest(template = "huge", batch = "open_pit_overflow", timeoutTicks = 2000, skyAccess = true)
    public static void pitWaitsForAttachedDropsAndUsesMatchingAdjacentSlots(GameTestHelper h) {
        var site = site(h, 1, 1, 0, Kind.ANTIGRAVITY);
        var be = site.be;
        var support = new BlockPos(11, 6, 7);
        h.setBlock(support, Blocks.STONE);
        h.setBlock(support.east(), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST));
        for (int i = 0; i < OpenPitStationBlockEntity.SLOTS; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.DIAMOND, 64));
        h.setBlock(STATION.west(), Blocks.BARREL);
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, STATION.west(), BarrelBlockEntity.class);
        for (int i = 0; i < barrel.getContainerSize(); i++) barrel.setItem(i, new ItemStack(Items.DIRT, 64));
        barrel.setItem(0, ItemStack.EMPTY);
        var storage = new ConstructionStorage(h.getLevel(), be.getBlockPos(), site.owner);
        var drops = List.of(new ItemStack(Items.COBBLESTONE), new ItemStack(Items.TORCH));
        h.assertFalse(storage.fitsOverflow(drops, 0, () -> true), "Counted a single empty slot twice");
        barrel.setItem(0, new ItemStack(Items.COBBLESTONE, 63));
        h.assertTrue(storage.fitsOverflow(drops, 1, () -> true), "Failed to reserve the station slot for the torch");
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.FULL, site.state()))
                .thenIdle(20).thenExecute(() -> {
                    h.assertTrue(be.mined() == 0 && h.getBlockState(support.east()).is(Blocks.WALL_TORCH)
                            && be.energy().getEnergyStored() == ENERGY, "Worked without space for a torch");
                    barrel.setItem(1, new ItemStack(Items.TORCH, 63));
                })
                .thenWaitUntil(() -> h.assertTrue(be.mined() == 1 && be.status() == Status.FULL && barrel.countItem(Items.TORCH) == 64, site.state()))
                .thenExecute(() -> {
                    h.assertTrue(barrel.countItem(Items.COBBLESTONE) == 64 && barrel.countItem(Items.TORCH) == 64
                            && stored(be, Items.DIAMOND) == 64 * OpenPitStationBlockEntity.SLOTS, "Lost or duplicated the overflow");
                    be.cancel();
                    noDrops(h);
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "open_pit_shared_slot", skyAccess = true)
    public static void twoAndroidsCannotClaimTheSameLastSlot(GameTestHelper h) {
        var site = site(h, 2, 1, 0, Kind.ANTIGRAVITY);
        var be = site.be;
        for (int i = 0; i < OpenPitStationBlockEntity.SLOTS; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.DIAMOND, 64));
        h.setBlock(STATION.west(), Blocks.BARREL);
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, STATION.west(), BarrelBlockEntity.class);
        for (int i = 1; i < barrel.getContainerSize(); i++) barrel.setItem(i, new ItemStack(Items.DIRT, 64));
        barrel.setItem(0, new ItemStack(Items.COBBLESTONE, 63));
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.MINING && be.crew().size() == 2, site.state()))
                .thenExecute(() -> {
                    var first = site.crew.getFirst();
                    var second = site.crew.getLast();
                    var a = be.target(first);
                    var b = be.target(second);
                    h.assertTrue(a != null && b != null && !a.block().equals(b.block()), "Expected two claims");
                    h.assertTrue(be.mine(first, a.block(), false) == OpenPitStationBlockEntity.Result.MINED
                            && be.mine(second, b.block(), false) == OpenPitStationBlockEntity.Result.WAIT
                            && h.getLevel().getBlockState(b.block()).is(Blocks.STONE) && be.energy().getEnergyStored() == ENERGY - 100,
                            "Used the last slot twice");
                }).thenWaitUntil(() -> h.assertTrue(barrel.countItem(Items.COBBLESTONE) == 64 && be.mined() == 1, site.state()))
                .thenExecute(() -> be.cancel()).thenSucceed();
    }

    @GameTest(template = "huge", batch = "open_pit_cancel", timeoutTicks = 4000, skyAccess = true)
    public static void cancelOrRemovalBringsGuardsOutBeforeReleasingChunks(GameTestHelper h) {
        evacuates(h, site(h, 2, 5, 0));
    }

    @GameTest(template = "huge", batch = "open_pit_cancel_flight", timeoutTicks = 3000, skyAccess = true)
    public static void cancelOrRemovalBringsFlyingGuardsOut(GameTestHelper h) {
        var site = site(h, 2, 5, 0, Kind.ANTIGRAVITY);
        for (int i = 0; i < 2; i++) takeOffFrom(h, site.crew.get(i), new Vec3(3 * i - 5.5, 0, -0.5));
        nothingSkipped(h, site);
        evacuates(h, site);
    }

    /** ステーションの裏から、その角をかすめて最初の区画へ向かう。角に気づいたら別の道へ回り、その場で止まってブロックを諦めない。 */
    @GameTest(template = "huge", batch = "open_pit_flight_corner", timeoutTicks = 1000, skyAccess = true)
    public static void flyingGuardGoesAroundTheStationCorner(GameTestHelper h) {
        var site = site(h, 1, 1, 0, Kind.ANTIGRAVITY);
        takeOffFrom(h, site.crew.getFirst(), new Vec3(-0.22, 0, -1.25));
        nothingSkipped(h, site);
        h.assertTrue(site.be.start(), "Could not start");
        h.succeedWhen(() -> h.assertTrue(site.finished() && site.be.mined() == 64, site.state()));
    }

    /** 待機中の動きで飛び立つ位置が変わらないよう、浮くまでステーションから offset の所に留める。 */
    private static void takeOffFrom(GameTestHelper h, RuinAndroid worker, Vec3 offset) {
        var spot = Vec3.atLowerCornerOf(h.absolutePos(STATION)).add(offset);
        var flown = new AtomicBoolean();
        h.onEachTick(() -> {
            if (flown.get() || worker.floating()) {
                flown.set(true);
                return;
            }
            worker.getNavigation().stop();
            worker.setDeltaMovement(Vec3.ZERO);
            worker.snapTo(spot);
        });
    }

    /** 飛んで届くブロックを諦めたら、掘り終わるのを待たずに失敗させる。 */
    private static void nothingSkipped(GameTestHelper h, Site site) {
        h.onEachTick(() -> h.assertTrue(site.be.isRemoved() || left(site.be) == 0, "Skipped a reachable block: " + site.state()));
    }

    private static it.unimi.dsi.fastutil.longs.LongSet savedPitTickets(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        var storage = level.getDataStorage().get(TicketStorage.TYPE);
        if (storage == null) return it.unimi.dsi.fastutil.longs.LongSets.emptySet();
        var ops = level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var encoded = TicketStorage.TYPE.codecFactory().create(level).encodeStart(ops, storage).getOrThrow();
        var owned = ((CompoundTag) encoded).read("neo_ticket_data",
                net.neoforged.neoforge.common.world.chunk.ForcedChunkManager.OwnedChunks.CODEC.listOf()).orElseGet(java.util.List::of);
        for (var entry : owned) {
            if (!entry.controller().equals(OpenPitStationBlockEntity.TICKETS.id())) continue;
            var tickets = entry.blockChunks().get(pos);
            if (tickets != null) return tickets.normal();
        }
        return it.unimi.dsi.fastutil.longs.LongSets.emptySet();
    }

    private static void evacuates(GameTestHelper h, Site site) {
        var be = site.be;
        var level = h.getLevel();
        var chunks = be.plan().chunks();
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.lift() == 1 && be.mined() > 260
                        && site.crew.stream().anyMatch(a -> a.getY() < be.plan().gate.getY() - 2), site.state()))
                .thenExecute(() -> {

                    h.assertTrue(be.holding() && savedPitTickets(level, be.getBlockPos()).equals(chunks),
                            "Work chunks are not force-loaded");
                    h.assertTrue(be.cancel() && be.holding() && !be.running(), "Released chunks while guards were still in the pit");
                    h.assertTrue(be.configure(new Settings(12, 8, 5, 0, 0)), "Could not change the shape after canceling");
                })
                .thenWaitUntil(() -> h.assertTrue(site.released(), site.state()))
                .thenExecute(() -> {
                    noScaffolds(h, site);

                    h.assertTrue(savedPitTickets(level, be.getBlockPos()).isEmpty(),
                            "Chunks stayed loaded after the guards left");
                    h.assertTrue(be.configure(new Settings(8, 8, 5, 0, 0)) && be.start(), "Could not restart");
                })
                .thenWaitUntil(() -> h.assertTrue(site.crew.stream().anyMatch(a -> a.getY() < be.plan().gate.getY() - 2), site.state()))
                .thenExecute(() -> h.setBlock(STATION, Blocks.AIR))
                .thenWaitUntil(() -> h.assertTrue(site.crew.stream().allMatch(a -> a.isAlive() && a.miningStation() == null && !a.isWorking()
                        && a.onGround() && a.getY() >= h.absolutePos(STATION).getY() - 0.1), site.state()))
                .thenWaitUntil(() -> noScaffolds(h, site))
                .thenSucceed();
    }

    /** 深い採掘場の底で本体が撤去された直後を再現する。高い入口は座標だけを渡し、試験場の中で上昇を確かめる。 */
    @GameTest(template = "huge", skyAccess = true)
    public static void androidClimbsOutOfPitsDeeperThan256Blocks(GameTestHelper h) {
        var worker = guard(h, new UUID(0x0917, h.absolutePos(STATION).asLong()));
        var bottom = worker.blockPosition();
        var gate = bottom.above(260).north();
        h.assertTrue(worker.assignMining(gate.north(), gate), "Could not assign the android");
        h.succeedWhen(() -> h.assertTrue(worker.miningStation() != null && worker.floating() && worker.getY() > bottom.getY() + 1,
                "The android gave up at the bottom of a deep pit"));
    }

    @GameTest(template = "huge", batch = "open_pit_charge", timeoutTicks = 3000, skyAccess = true)
    public static void wirelessPowerKeepsLowGuardsWorking(GameTestHelper h) {
        var site = site(h, 1, 2, 0);
        var be = site.be;
        var worker = site.crew.getFirst();
        charge(worker, 0.2F);
        h.assertTrue(be.candidates().isEmpty(), "Called a guard that should recharge first");
        be.modules().setStackInSlot(0, new ItemStack(SinguloItems.WIRELESS_POWER_MODULE.get()));
        h.assertTrue(be.candidates().equals(List.of(worker)) && be.start(), "Wireless power should allow a low guard");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.mined() >= 30, site.state()))
                .thenExecute(() -> h.assertTrue(worker.chargeFraction() > 0.2F && be.energy().getEnergyStored() < ENERGY - (int) be.mined() * 100,
                        "Guard was not charged from the station: " + site.state()))
                .thenWaitUntil(() -> h.assertTrue(site.finished() && be.mined() == 128, site.state()))
                .thenSucceed();
    }

    @GameTest(template = "huge", batch = "open_pit_recharge", timeoutTicks = 3000, skyAccess = true)
    public static void unpoweredGuardLeavesThePitToRechargeAndIsCalledBack(GameTestHelper h) {
        var site = site(h, 1, 4, 0);
        var be = site.be;
        var worker = site.crew.getFirst();
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(worker.getY() < be.plan().gate.getY() - 2, site.state()))
                .thenExecute(() -> charge(worker, 0.05F))
                .thenWaitUntil(() -> h.assertTrue(worker.miningStation() == null, site.state()))
                .thenExecute(() -> h.assertTrue(worker.getY() >= be.plan().gate.getY() - 0.1 && be.running() && be.crew().isEmpty(),
                        "Guard was released inside the pit: " + site.state()))
                .thenExecute(() -> charge(worker, 1))
                .thenWaitUntil(() -> h.assertTrue(site.finished(), site.state()))
                .thenSucceed();
    }

    @GameTest(template = "huge", batch = "open_pit_ticket_reload", skyAccess = true)
    public static void reloadedPitTicketsRespectConfigAndImmediateCancellation(GameTestHelper h) {
        var be = site(h, 0, 1, 0, Kind.ANTIGRAVITY).be;
        var level = h.getLevel();
        var pos = be.getBlockPos();
        var chunks = be.plan().chunks();
        h.assertTrue(be.start(), "Could not start");
        var option = ServerConfig.OPEN_PIT_LOAD_CHUNKS;
        var before = option.get();
        try {
            option.set(false);
            h.assertFalse(OpenPitStationBlockEntity.restoreTickets(level, pos, chunks), "Reinstated tickets with chunk loading disabled");
            option.set(true);
            be.tick(level);

            h.assertTrue(savedPitTickets(level, be.getBlockPos()).equals(chunks),
                    "Missing tickets before reload");
            var registry = level.registryAccess();
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, be.saveWithoutMetadata(registry), registry);
            h.assertTrue(OpenPitStationBlockEntity.restoreTickets(level, pos, chunks) && be.cancel(), "Could not cancel on reload");
            be.tick(level);
            h.assertTrue(savedPitTickets(level, be.getBlockPos()).isEmpty(),
                    "Kept tickets after cancellation before the first tick");
        } finally {
            option.set(before);
        }
        h.succeed();
    }

    @GameTest(template = "huge", batch = "open_pit_reload", timeoutTicks = 3000, skyAccess = true)
    public static void progressCrewAndModulesSurviveReload(GameTestHelper h) {
        var site = site(h, 1, 5, 0);
        for (var p : BlockPos.betweenClosed(5, 3, 6, 9, 3, 10)) h.setBlock(p, Blocks.AIR);   // 足場を張らせる
        reloads(h, site, 320 - 25 - 1);
    }

    @GameTest(template = "huge", batch = "open_pit_reload_flight", timeoutTicks = 3000, skyAccess = true)
    public static void flightSurvivesReload(GameTestHelper h) {
        reloads(h, site(h, 1, 5, 0, Kind.ANTIGRAVITY), 320 - 1);
    }

    private static void reloads(GameTestHelper h, Site site, int blocks) {
        var be = site.be;
        stayOnFoot(h, site);
        var worker = site.crew.getFirst();
        var registries = h.getLevel().registryAccess();
        be.modules().setStackInSlot(2, new ItemStack(SinguloItems.MINING_SPEED_MODULE.get()));
        h.setBlock(new BlockPos(8, 5, 8), Blocks.BEDROCK);
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.lift() == 0 && be.mined() > 100
                && (be.flight() ? worker.floating() : be.scaffolds() > 0 && be.site() != null), site.state())).thenExecute(() -> {
            int floors = be.scaffolds();
            var saved = be.saveWithoutMetadata(registries);
            long mined = be.mined();
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, registries);
            var body = io.github.genichimaruo.singulo.test.harness.TestNbt.save(worker);
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(worker, body);
            h.assertTrue(be.scaffolds() == floors, "Reload forgot scaffolds");
            h.assertTrue(left(be) == 1, "Reload forgot the block left in place");
            h.assertTrue(be.active() && be.mined() == mined && be.modules().count(Kind.MINING_SPEED) == 1
                    && be.crew().contains(worker.getUUID()) && be.getBlockPos().equals(worker.miningStation()) && worker.isWorking(),
                    "Reload lost the job");
            // 別の場所に置き直した本体は、中身だけを引き継ぐ。
            var moved = new OpenPitStationBlockEntity(be.getBlockPos().above(40), be.getBlockState());
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(moved, saved, registries);
            h.assertTrue(!moved.running() && moved.settings().equals(be.settings()) && stored(moved, Items.COBBLESTONE) == stored(be, Items.COBBLESTONE),
                    "Moved station resumed somewhere else");
        }).thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            noScaffolds(h, site);
            h.assertTrue(be.mined() == blocks && stored(be, Items.COBBLESTONE) == blocks, "Reload duplicated or lost blocks " + site.state());
            h.assertTrue(left(be) == 1, "Counted one block left in place as " + left(be));
            noDrops(h);
        }).thenSucceed();
    }

    @GameTest(template = "huge")
    public static void boostedOreExtractionFitsAtMaximumCost(GameTestHelper h) {
        var be = site(h, 0, 1, 0, Kind.ORE_EXTRACTION, Kind.MINING_SPEED, Kind.MINING_SPEED, Kind.MINING_SPEED, Kind.MINING_SPEED,
                Kind.WIRELESS_POWER).be;
        var option = ServerConfig.OPEN_PIT_MINE_FE;
        var before = option.get();
        var energy = be.energy();
        h.assertTrue(energy.getMaxEnergyStored() == OpenPitStationBlockEntity.CAPACITY, "Default capacity changed");
        try {
            option.set(100_000);
            for (int i = 0; i < 32; i++) energy.receiveEnergy(64_000, false);
            h.assertTrue(be.blockFe() == 2_000_000 && energy.getEnergyStored() > be.blockFe()
                    && be.value(OpenPitMenu.CAPACITY) == energy.getEnergyStored(), "Cannot power boosted ore extraction and wireless charging");
        } finally {
            option.set(before);
        }
        int held = energy.getEnergyStored();
        var registries = h.getLevel().registryAccess();
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, be.saveWithoutMetadata(registries), registries);
        h.assertTrue(energy.getEnergyStored() == held && energy.receiveEnergy(1, false) == 0 && energy.consume(2_000_000),
                "Reduced capacity lost energy or accepted more before the surplus was used");
        h.succeed();
    }

    /** 6 tick は2.5倍で2.4 tick。端数を捨てると、3つ目か4つ目のモジュールが電力を増やすだけになる。 */
    @GameTest(template = "huge", batch = "open_pit_speed", timeoutTicks = 1000, skyAccess = true)
    public static void everySpeedModuleShortensMining(GameTestHelper h) {
        var site = site(h, 1, 2, 0, Kind.MINING_SPEED, Kind.MINING_SPEED, Kind.MINING_SPEED);
        var be = site.be;
        var times = new long[2];
        h.assertTrue(be.start(), "Could not start");
        // 区画は15マス以上あるので、1段目の2〜12個目は同じ場所に立ったまま掘る。
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.mined() == 1, site.state())).thenExecute(() -> times[0] = h.getTick())
                .thenWaitUntil(() -> h.assertTrue(be.mined() == 11, site.state())).thenExecute(() -> times[1] = h.getTick())
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED && site.released(), site.state()))
                .thenExecute(() -> {
                    double each = site.crew.getFirst().workTicks(6) / 2.5;
                    h.assertTrue(Math.abs((times[1] - times[0]) - 10 * each) <= 1, "Ten blocks took " + (times[1] - times[0]) + " ticks");
                    h.assertTrue(be.energy().getEnergyStored() == ENERGY - 128 * 175, "Wrong boosted energy cost");
                }).thenSucceed();
    }

    @GameTest(template = "huge")
    public static void modulesHaveLimitsAndStayInTheBlockItem(GameTestHelper h) {
        var player = TestScope.player(h);
        var pos = new BlockPos(7, 1, 3);
        h.setBlock(pos, SinguloBlocks.CONSTRUCTION_STATION.get());
        h.setBlock(pos.east(3), SinguloBlocks.OPEN_PIT_STATION.get());
        ConstructionStationBlockEntity build = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos, ConstructionStationBlockEntity.class);
        OpenPitStationBlockEntity pit = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos.east(3), OpenPitStationBlockEntity.class);
        build.setOwner(player.getUUID());
        pit.setOwner(player.getUUID());
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(pos.north().east())));
        var wireless = SinguloItems.WIRELESS_POWER_MODULE.get();
        var speed = SinguloItems.MINING_SPEED_MODULE.get();
        for (var menu : List.of(build.createMenu(1, player.getInventory(), player), pit.createMenu(2, player.getInventory(), player))) {
            boolean construction = menu instanceof ConstructionMenu;
            var modules = construction ? build.modules() : pit.modules();
            int first = construction ? ConstructionStationBlockEntity.SLOTS : OpenPitStationBlockEntity.SLOTS;
            h.assertTrue(menu.stillValid(player) && menu.slots.size() == first + 36 + StationModules.SLOTS
                    && menu.getSlot(first).container == player.getInventory(), "Module slots must follow the player slots");
            player.getInventory().clearContent();
            player.getInventory().setItem(9, new ItemStack(wireless, 2));
            player.getInventory().setItem(10, new ItemStack(speed, 5));
            player.getInventory().setItem(11, new ItemStack(Items.DIAMOND));
            menu.quickMoveStack(player, first);
            h.assertTrue(modules.wireless() && modules.count(Kind.WIRELESS_POWER) == 1
                    && player.getInventory().getItem(9).getCount() == 1, "Accepted two wireless modules");
            while (player.getInventory().getItem(10).getCount() > 1) menu.quickMoveStack(player, first + 1);
            h.assertTrue(modules.count(Kind.MINING_SPEED) == 4 && menu.quickMoveStack(player, first + 1).isEmpty(), "Wrong module capacity");
            if (!construction) h.assertTrue(menu.quickMoveStack(player, first + 2).isEmpty(), "Output slots accepted an item");
            h.assertTrue(modules.speedPercent() == 300 && modules.miningFe(100) == 200, "Wrong speed or power " + modules.speedPercent());
            var picked = (construction ? build : pit).collectComponents().get(DataComponents.BLOCK_ENTITY_DATA);
            h.assertTrue(picked != null && picked.copyTagWithoutId().getCompoundOrEmpty("modules").getListOrEmpty("Items").size() == 5, "Block item lost its modules");
            h.assertTrue(!menu.quickMoveStack(player, menu.slots.size() - 2).isEmpty()
                    && modules.count(Kind.MINING_SPEED) == 3, "Could not take a module out");
        }
        h.assertTrue(build.value(ConstructionMenu.REMOVE_FE) == ConstructionSettings.removeFe() * 7 / 4
                && pit.value(OpenPitMenu.BLOCK_TICKS) == 24, "Installed modules did not affect work");
        for (var kind : List.of(Kind.ANTIGRAVITY, Kind.DISCARD_FILTER, Kind.ORE_EXTRACTION, Kind.MASS_PELLET)) {
            var one = module(kind);
            h.assertTrue(!build.modules().isItemValid(5, one) && pit.modules().isItemValid(5, one),
                    "Pit modules belong only in the pit station: " + kind);
        }
        pit.modules().setStackInSlot(4, module(Kind.ANTIGRAVITY));
        h.assertTrue(!pit.modules().isItemValid(5, module(Kind.ANTIGRAVITY)) && pit.value(OpenPitMenu.FLIGHT) == 1
                && pit.value(OpenPitMenu.ORES) == 0, "Accepted two Antigravity Modules or did not show the method");
        pit.modules().setStackInSlot(5, module(Kind.ORE_EXTRACTION));
        h.assertTrue(pit.value(OpenPitMenu.ORES) == 1 && pit.value(OpenPitMenu.BLOCK_FE) == 1750, "Wrong ore extraction cost");
        player.getInventory().clearContent();
        h.succeed();
    }

    /** 段差で狭くなる2つ目のベンチと、床のない空洞。昇降路は段の縁を桟橋で越えて降りる。 */
    @GameTest(template = "huge", batch = "open_pit_scaffold", timeoutTicks = 4000, skyAccess = true)
    public static void scaffoldsBridgeCavesAndSteppedWalls(GameTestHelper h) {
        var site = site(h, 2, 5, 1);
        var be = site.be;
        stayOnFoot(h, site);
        for (var p : BlockPos.betweenClosed(5, 2, 6, 9, 3, 10)) h.setBlock(p, Blocks.AIR);
        var most = new int[1];
        var bridged = new boolean[1];
        h.onEachTick(() -> {
            most[0] = Math.max(most[0], be.scaffolds());
            bridged[0] |= h.getBlockState(new BlockPos(7, 5, 4)).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get()) && be.lift() == 1;
        });
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            noScaffolds(h, site);
            for (var p : BlockPos.betweenClosed(4, 1, 4, 11, 5, 11)) {
                boolean shelf = p.getY() == 1 && (p.getX() == 4 || p.getX() == 11 || p.getZ() == 4 || p.getZ() == 11);
                h.assertTrue(shelf == h.getBlockState(p).is(Blocks.STONE), "Wrong block at " + p);
            }
            int expected = 4 * 64 + 36 - 50;
            h.assertTrue(be.mined() == expected && stored(be, Items.COBBLESTONE) == expected
                    && be.energy().getEnergyStored() == ENERGY - expected * 100, "Wrong count or cost " + site.state());
            h.assertTrue(most[0] >= 25 && bridged[0], "Expected scaffolds over the cave and a bridge over the ledge, got " + most[0] + " " + bridged[0]);
            noDrops(h);
        }).thenSucceed();
    }

    /** 採掘場の壁の向こうの、天井がある洞窟。どこへも歩けず、上へも飛べない。 */
    private static void intoCave(GameTestHelper h, RuinAndroid worker) {
        for (var p : BlockPos.betweenClosed(13, 1, 6, 13, 2, 8)) h.setBlock(p, Blocks.AIR);
        worker.getNavigation().stop();
        worker.setDeltaMovement(Vec3.ZERO);
        worker.snapTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(13, 1, 7))));
    }

    private static void returnsFromCave(GameTestHelper h, Site site) {
        var be = site.be;
        nothingSkipped(h, site);
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.mined() >= 10, site.state()))
                .thenExecute(() -> intoCave(h, site.crew.getFirst()))
                .thenWaitUntil(() -> h.assertTrue(site.finished() && be.mined() == 64, site.state())).thenSucceed();
    }

    @GameTest(template = "huge", batch = "open_pit_cave", timeoutTicks = 3000, skyAccess = true)
    public static void guardLostInACaveReturnsToTheScaffolds(GameTestHelper h) {
        returnsFromCave(h, site(h, 1, 1, 0));
    }

    @GameTest(template = "huge", batch = "open_pit_cave_flight", timeoutTicks = 3000, skyAccess = true)
    public static void flyingGuardLostInACaveReturnsToThePit(GameTestHelper h) {
        returnsFromCave(h, site(h, 1, 1, 0, Kind.ANTIGRAVITY));
    }

    /** 中止したときに洞窟にいても、担当だけ外して置き去りにしない。 */
    @GameTest(template = "huge", batch = "open_pit_cave_cancel", timeoutTicks = 1500, skyAccess = true)
    public static void cancelBringsBackAGuardFromACave(GameTestHelper h) {
        var site = site(h, 1, 2, 0);
        h.assertTrue(site.be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.be.mined() >= 10, site.state()))
                .thenExecute(() -> {
                    intoCave(h, site.crew.getFirst());
                    h.assertTrue(site.be.cancel(), "Could not cancel");
                }).thenWaitUntil(() -> h.assertTrue(site.released(), site.state())).thenSucceed();
    }

    /** 担当でない生き物が乗っている床は、降りるまで外さない。 */
    @GameTest(template = "huge", batch = "open_pit_bystander", timeoutTicks = 4000, skyAccess = true)
    public static void scaffoldsUnderBystandersStayUntilTheyLeave(GameTestHelper h) {
        var site = site(h, 2, 4, 0);
        var be = site.be;
        stayOnFoot(h, site);
        for (var p : BlockPos.betweenClosed(5, 2, 6, 9, 3, 10)) h.setBlock(p, Blocks.AIR);
        int finalFloorY = be.plan().low(be.plan().lastLift()) - h.absolutePos(BlockPos.ZERO).getY() - 1;
        var floor = new BlockPos(9, finalFloorY, 10);
        h.setBlock(floor, Blocks.AIR); // below the mining area; the final layer needs a scaffold here
        var visitor = new net.minecraft.world.entity.decoration.ArmorStand[1];
        h.assertTrue(be.start(), "Could not start");
        // Let the dig finish before the visitor can block the androids' route. The assertion
        // below is about protecting an occupied scaffold during retirement, not mining through a mob.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.mined() == 256 - 50
                        && h.getBlockState(floor).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get())
                        && h.getBlockState(floor.above()).isAir(), site.state()))
                .thenExecute(() -> visitor[0] = h.spawn(net.minecraft.world.entity.EntityType.ARMOR_STAND, floor.above()))
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED && be.crew().isEmpty() && be.scaffolds() <= 2, site.state()))
                .thenExecute(() -> {
                    h.assertBlockPresent(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get(), floor);
                    h.assertTrue(visitor[0].getY() > h.absolutePos(floor).getY() + 0.9 && be.mined() == 256 - 50, "Dropped a bystander or lost blocks " + site.state());
                    visitor[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(site.finished(), site.state()))
                .thenExecute(() -> noScaffolds(h, site)).thenSucceed();
    }

    /** A visitor already on the working path may make a tile unreachable, but must never be dropped. */
    @GameTest(template = "huge", batch = "open_pit_live_bystander", timeoutTicks = 4000, skyAccess = true)
    public static void workingCrewKeepsABystanderSupported(GameTestHelper h) {
        var site = site(h, 2, 4, 0);
        var be = site.be;
        stayOnFoot(h, site);
        for (var p : BlockPos.betweenClosed(5, 2, 6, 9, 3, 10)) h.setBlock(p, Blocks.AIR);
        var floor = new BlockPos(9, 3, 10);
        var visitor = new net.minecraft.world.entity.decoration.ArmorStand[1];
        h.assertTrue(be.start(), "Could not start");
        h.onEachTick(() -> {
            if (visitor[0] != null && !visitor[0].isRemoved()) {
                h.assertTrue(visitor[0].isAlive() && visitor[0].getY() > h.absolutePos(floor).getY() + 0.9,
                        "The visitor fell or was harmed during excavation");
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getBlockState(floor).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get())
                        && h.getBlockState(floor.above()).isAir() && be.layer() == h.absolutePos(floor).getY() + 1, site.state()))
                .thenExecute(() -> visitor[0] = h.spawn(net.minecraft.world.entity.EntityType.ARMOR_STAND, floor.above()))
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED && be.crew().isEmpty() && be.scaffolds() <= 2, site.state()))
                .thenExecute(() -> {
                    h.assertBlockPresent(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get(), floor);
                    h.assertTrue(be.mined() > 0 && be.mined() + left(be) == 256 - 50
                                    && stored(be, Items.COBBLESTONE) == be.mined(), "A blocked route lost or duplicated blocks " + site.state());
                    visitor[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(site.finished(), site.state()))
                .thenExecute(() -> { noScaffolds(h, site); noDrops(h); }).thenSucceed();
    }

    /** 地面より高い所も、ステーションの高さまで足場から1段ずつ削る。 */
    @GameTest(template = "huge", batch = "open_pit_hill", timeoutTicks = 4000, skyAccess = true)
    public static void hillsAboveTheStationAreCutFromScaffolds(GameTestHelper h) {
        var site = site(h, 2, 1, 0);
        var be = site.be;
        stayOnFoot(h, site);
        for (var p : BlockPos.betweenClosed(4, 6, 6, 11, 6, 11)) h.setBlock(p, Blocks.STONE);
        for (var p : BlockPos.betweenClosed(6, 7, 7, 9, 8, 10)) h.setBlock(p, Blocks.STONE);
        for (var p : BlockPos.betweenClosed(10, 10, 4, 11, 10, 5)) h.setBlock(p, Blocks.STONE);   // 宙に浮いた岩
        h.setBlock(new BlockPos(13, 8, 8), Blocks.STONE);                                             // 範囲の外
        int expected = 48 + 32 + 4 + 64;
        var highest = new double[1];
        h.onEachTick(() -> site.crew.forEach(a -> highest[0] = Math.max(highest[0], a.getY() - h.absolutePos(BlockPos.ZERO).getY())));
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            noScaffolds(h, site);
            for (var p : BlockPos.betweenClosed(4, 5, 4, 11, 11, 11)) h.assertTrue(h.getBlockState(p).isAir(), "Left " + h.getBlockState(p) + " at " + p);
            h.assertTrue(h.getBlockState(new BlockPos(13, 8, 8)).is(Blocks.STONE), "Dug outside the pit");
            h.assertTrue(be.mined() == expected && stored(be, Items.COBBLESTONE) == expected, "Wrong count " + site.state());
            h.assertTrue(highest[0] >= 10, "Nobody climbed to the top of the hill: " + highest[0]);
            noDrops(h);
        }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "open_pit_swap", timeoutTicks = 4000, skyAccess = true)
    public static void antigravityCanBeAddedAndRemovedWhileDigging(GameTestHelper h) {
        swapsAntigravity(h, false);
    }

    /** 掘り終えた段に岩盤が残り、土も置かれていると、モジュールを外したときに床を張り直す。その下にアンドロイドを閉じ込めない。 */
    @GameTest(template = "huge", batch = "open_pit_swap_blocks", timeoutTicks = 4000, skyAccess = true)
    public static void removingAntigravityNeverTrapsAndroidsUnderScaffolds(GameTestHelper h) {
        swapsAntigravity(h, true);
    }

    private static void swapsAntigravity(GameTestHelper h, boolean obstructed) {
        var site = site(h, 2, 5, 0);
        var be = site.be;
        int extra = obstructed ? 1 : 0;
        if (obstructed) h.setBlock(new BlockPos(8, 5, 8), Blocks.BEDROCK);
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.mined() > 135 && site.crew.stream().anyMatch(a -> a.getY() < be.plan().gate.getY() - 1.5), site.state()))
                .thenExecute(() -> be.modules().setStackInSlot(3, module(Kind.ANTIGRAVITY)))
                .thenWaitUntil(() -> h.assertTrue(be.flight() && be.scaffolds() == 0 && be.mined() > 190
                        && site.crew.stream().anyMatch(RuinAndroid::floating), site.state()))
                .thenExecute(() -> {
                    if (obstructed) h.setBlock(new BlockPos(6, 5, 10), Blocks.DIRT);
                    h.assertTrue(be.pause(), "Could not pause");
                    be.modules().setStackInSlot(3, ItemStack.EMPTY);
                    h.assertTrue(be.resume(), "Could not resume");   // まだ穴の中にいるうちに再開する
                })
                .thenWaitUntil(() -> h.assertTrue(!be.flight() && site.finished(), site.state()))
                .thenExecute(() -> {
                    noScaffolds(h, site);
                    h.assertTrue(be.mined() == 320 && stored(be, Items.COBBLESTONE) == 320 - extra && stored(be, Items.DIRT) == extra
                            && left(be) == extra, "Swapping modules lost blocks " + site.state());
                    noDrops(h);
                }).thenSucceed();
    }

    /** モジュールを足すと上の段から調べ直すが、残した物を二度数えない。 */
    @GameTest(template = "huge", batch = "open_pit_left_once", timeoutTicks = 4000, skyAccess = true)
    public static void blocksLeftInPlaceAreCountedOnceAcrossModuleChanges(GameTestHelper h) {
        var site = site(h, 2, 2, 0);
        var be = site.be;
        h.setBlock(new BlockPos(8, 5, 8), Blocks.BEDROCK);
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.mined() > 70 && left(be) == 1, site.state()))
                .thenExecute(() -> be.modules().setStackInSlot(0, module(Kind.ANTIGRAVITY)))
                .thenWaitUntil(() -> h.assertTrue(be.flight() && site.finished(), site.state())).thenExecute(() -> {
                    h.assertTrue(be.mined() == 127 && left(be) == 1, "Counted one block left in place as " + left(be));
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "open_pit_ores", timeoutTicks = 3000, skyAccess = true)
    public static void oreModuleTakesOnlyOresAndKeepsTheTerrain(GameTestHelper h) {
        var site = site(h, 2, 5, 0, Kind.ORE_EXTRACTION);
        var be = site.be;
        var ores = new java.util.HashMap<BlockPos, Block>();
        ores.put(new BlockPos(4, 1, 4), Blocks.DIAMOND_ORE);
        ores.put(new BlockPos(11, 2, 11), Blocks.DEEPSLATE_DIAMOND_ORE);
        ores.put(new BlockPos(8, 5, 8), Blocks.COAL_ORE);
        ores.put(new BlockPos(6, 3, 9), Blocks.NETHER_QUARTZ_ORE);
        // どの石の鉱石か分からない物は、まわりにいちばん多い石に合わせる。
        var debris = new BlockPos(10, 2, 6);
        ores.put(debris, Blocks.ANCIENT_DEBRIS);
        var around = new java.util.HashMap<BlockPos, Block>();
        around.put(debris.above(), Blocks.DEEPSLATE);
        for (var p : List.of(debris.north(), debris.south(), debris.east())) around.put(p, Blocks.NETHERRACK);
        ores.forEach(h::setBlock);
        around.forEach(h::setBlock);
        var outside = List.of(new BlockPos(3, 3, 3), new BlockPos(7, 0, 7));
        for (var p : outside) h.setBlock(p, Blocks.DIAMOND_ORE);
        h.setBlock(new BlockPos(9, 5, 5), Blocks.WATER);
        stayOnFoot(h, site);
        h.onEachTick(() -> {
            h.assertTrue(be.scaffolds() == 0, "Ore extraction does not need scaffolds");
            for (var a : site.crew) h.assertTrue(a.getY() >= be.plan().datum - 0.2, "A guard went below the surface");
        });
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            for (var p : BlockPos.betweenClosed(4, 1, 4, 11, 5, 11)) {
                var ore = ores.get(p);
                var expected = p.equals(new BlockPos(9, 5, 5)) ? Blocks.WATER : ore == Blocks.DEEPSLATE_DIAMOND_ORE ? Blocks.DEEPSLATE
                        : ore == Blocks.NETHER_QUARTZ_ORE || ore == Blocks.ANCIENT_DEBRIS ? Blocks.NETHERRACK : around.getOrDefault(p.immutable(), Blocks.STONE);
                h.assertTrue(h.getBlockState(p).is(expected), "Expected " + expected + " at " + p + ", found " + h.getBlockState(p));
            }
            for (var p : outside) h.assertTrue(h.getBlockState(p).is(Blocks.DIAMOND_ORE), "Took an ore outside the area");
            h.assertTrue(be.mined() == 5 && be.energy().getEnergyStored() == ENERGY - 5 * 1000, "Wrong count or cost " + be.energy().getEnergyStored());
            h.assertTrue(stored(be, Items.DIAMOND) == 2 && stored(be, Items.COAL) == 1 && stored(be, Items.QUARTZ) == 1
                    && stored(be, Items.ANCIENT_DEBRIS) == 1 && stored(be, Items.COBBLESTONE) == 0, "Wrong drops");
            noDrops(h);
        }).thenSucceed();
    }

    /** アンドロイドの採掘アップグレードに付けたエンチャントを、全員に積む。 */
    private static void enchant(GameTestHelper h, Site site, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key, int level) {
        var holder = h.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(key);
        for (var guard : site.crew) {
            var upgrade = new ItemStack(SinguloItems.ANDROID_MINING_UPGRADE.get());
            upgrade.enchant(holder, level);
            guard.inventory().setItem(RuinAndroid.SLOT_MINING, upgrade);
        }
    }

    /** シルクタッチは、掘ったブロックにも、支えを失って一緒に外れた物にも効く。 */
    @GameTest(template = "huge", batch = "open_pit_silk", timeoutTicks = 3000, skyAccess = true)
    public static void silkTouchOnTheMiningUpgradeKeepsBlocksWhole(GameTestHelper h) {
        var site = site(h, 2, 1, 0);
        var be = site.be;
        enchant(h, site, net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH, 1);
        var core = new BlockPos(8, 5, 8);
        for (var side : Direction.Plane.HORIZONTAL) {
            h.setBlock(core.relative(side), Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(net.minecraft.world.level.block.AmethystClusterBlock.FACING, side));
        }
        h.setBlock(new BlockPos(5, 5, 5), Blocks.DIAMOND_ORE);
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            h.assertTrue(stored(be, Items.STONE) == 59 && stored(be, Items.COBBLESTONE) == 0 && stored(be, Items.DIAMOND_ORE) == 1
                    && stored(be, Items.AMETHYST_CLUSTER) == 4 && stored(be, Items.AMETHYST_SHARD) == 0, "Silk Touch was ignored: stone "
                    + stored(be, Items.STONE) + " clusters " + stored(be, Items.AMETHYST_CLUSTER) + " shards " + stored(be, Items.AMETHYST_SHARD));
            noDrops(h);
        }).thenSucceed();
    }

    /** 鉱石抽出にもエンチャントが効く。幸運の増え方は運なので、20個のどれも増えない確率（0.4の20乗）は無視する。 */
    @GameTest(template = "huge", batch = "open_pit_fortune", timeoutTicks = 3000, skyAccess = true)
    public static void fortuneOnTheMiningUpgradeMultipliesExtractedOres(GameTestHelper h) {
        var site = site(h, 2, 5, 0, Kind.ORE_EXTRACTION);
        var be = site.be;
        enchant(h, site, net.minecraft.world.item.enchantment.Enchantments.FORTUNE, 3);
        for (int i = 0; i < 20; i++) h.setBlock(new BlockPos(4 + i % 5, 2, 4 + i / 5), Blocks.COAL_ORE);
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            h.assertTrue(be.mined() == 20 && stored(be, Items.COAL) > 20, "Fortune was ignored: " + stored(be, Items.COAL));
            noDrops(h);
        }).thenSucceed();
    }

    /** 初めの一覧。名前の付いた物は捨てない。 */
    @GameTest(template = "huge", batch = "open_pit_discard", timeoutTicks = 3000, skyAccess = true)
    public static void discardFilterThrowsAwayOnlyListedItems(GameTestHelper h) {
        var site = site(h, 2, 2, 0, Kind.DISCARD_FILTER);
        var be = site.be;
        h.setBlock(new BlockPos(6, 5, 6), Blocks.DIAMOND_ORE);
        h.setBlock(new BlockPos(7, 5, 6), Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(8, 4, 8), Blocks.OAK_LOG);
        // 出力枠が埋まっていても、捨てる物だけなら止まらない。
        for (int i = 0; i < OpenPitStationBlockEntity.SLOTS - 2; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.STICK, 64));
        var named = new ItemStack(Items.COBBLESTONE);
        named.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Keep"));
        h.assertTrue(be.modules().discards(new ItemStack(Items.COBBLESTONE)) && !be.modules().discards(named)
                && !be.modules().discards(new ItemStack(Items.DIAMOND)), "Wrong default list");
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            h.assertTrue(be.mined() == 128 && be.discarded() == 126 && stored(be, Items.COBBLESTONE) == 0 && stored(be, Items.DIRT) == 0
                    && stored(be, Items.DIAMOND) == 1 && stored(be, Items.OAK_LOG) == 1, "Wrong discards " + be.discarded() + " " + site.state());
            noDrops(h);
        }).thenSucceed();
    }

    /** ホワイトリストは一覧の物だけを残す。出力枠にもうある物は、後から一覧に合わなくても捨てない。 */
    @GameTest(template = "huge", batch = "open_pit_whitelist", timeoutTicks = 3000, skyAccess = true)
    public static void whitelistKeepsOnlyListedItemsAndLeavesStoredOnesAlone(GameTestHelper h) {
        var site = site(h, 2, 1, 0, Kind.DISCARD_FILTER);
        var be = site.be;
        h.setBlock(new BlockPos(6, 5, 6), Blocks.DIAMOND_ORE);
        h.setBlock(new BlockPos(8, 5, 8), Blocks.IRON_ORE);
        be.inventory().setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 5));
        DiscardFilter.DEFAULT.mode(true).add(Items.DIAMOND).save(be.modules().filter());
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            h.assertTrue(be.mined() == 64 && be.discarded() == 63 && stored(be, Items.DIAMOND) == 1 && stored(be, Items.RAW_IRON) == 0
                    && stored(be, Items.COBBLESTONE) == 0 && stored(be, Items.IRON_INGOT) == 5, "Wrong whitelist " + be.discarded() + " " + site.state());
            noDrops(h);
        }).thenSucceed();
    }

    /** 端数の質量を足したステーション。 */
    private static void leaveMass(GameTestHelper h, OpenPitStationBlockEntity be, double mass) {
        var tag = be.saveWithoutMetadata(h.getLevel().registryAccess());
        tag.putDouble("pellet_mass", mass);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, tag, h.getLevel().registryAccess());
    }

    /** 丸石125個と土1個は質量125.5。残っていた2.5と合わせて128で、ちょうど8個になる。途中で読み込み直しても端数は減らない。 */
    @GameTest(template = "huge", batch = "open_pit_pellets", timeoutTicks = 3000, skyAccess = true)
    public static void massPelletModuleTurnsUnwantedBlocksIntoPellets(GameTestHelper h) {
        var site = site(h, 2, 2, 0, Kind.MASS_PELLET);
        var be = site.be;
        h.setBlock(new BlockPos(6, 5, 6), Blocks.DIAMOND_ORE);
        h.setBlock(new BlockPos(7, 5, 6), Blocks.GRASS_BLOCK);
        h.setBlock(new BlockPos(8, 4, 8), Blocks.OAK_LOG);
        for (int i = 0; i < OpenPitStationBlockEntity.SLOTS - 3; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.STICK, 64));
        leaveMass(h, be, 2.5);
        h.assertTrue(be.start() && be.press().mass() == 2.5, "Starting lost the leftover mass");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.mined() > 40 && be.press().mass() > 0, site.state())).thenExecute(() -> {
            double mass = be.press().mass();
            long pellets = be.press().pellets();
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, be.saveWithoutMetadata(h.getLevel().registryAccess()), h.getLevel().registryAccess());
            h.assertTrue(be.press().mass() == mass && be.press().pellets() == pellets && be.active(), "Reload lost mass");
        }).thenWaitUntil(() -> h.assertTrue(site.finished(), site.state())).thenExecute(() -> {
            h.assertTrue(stored(be, PelletPress.pellet()) == 8 && be.press().pellets() == 8 && Math.abs(be.press().mass()) < 1e-6,
                    "Wrong pellets " + stored(be, PelletPress.pellet()) + " left " + be.press().mass());
            h.assertTrue(be.mined() == 128 && be.press().converted() == 126 && be.discarded() == 0 && be.energy().getEnergyStored() == ENERGY - 128 * 100
                    && stored(be, Items.COBBLESTONE) == 0 && stored(be, Items.DIRT) == 0 && stored(be, Items.DIAMOND) == 1
                    && stored(be, Items.OAK_LOG) == 1, "Wrong result " + be.press().converted() + " " + site.state());
            noDrops(h);
        }).thenSucceed();
    }

    /** 枠が空くまで、ペレットになる1個手前で待つ。ホワイトリストにないペレットも残し、質量のない物だけを捨てる。 */
    @GameTest(template = "huge", batch = "open_pit_pellets_full", timeoutTicks = 3000, skyAccess = true)
    public static void massPelletModuleWaitsForRoomAndNeverConvertsItsPellets(GameTestHelper h) {
        var site = site(h, 1, 1, 0, Kind.MASS_PELLET);
        var be = site.be;
        h.setBlock(new BlockPos(8, 5, 8), Blocks.IRON_ORE);
        DiscardFilter.DEFAULT.mode(true).add(Items.DIAMOND).save(be.modules().filter());
        for (int i = 0; i < OpenPitStationBlockEntity.SLOTS; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.STICK, 64));
        h.assertTrue(be.start(), "Could not start");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.FULL, site.state()))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(be.status() == Status.FULL && be.press().converted() == 15 && be.press().mass() == 15 && be.press().pellets() == 0
                            && be.mined() == 15 + be.discarded(), "Did not wait for room " + be.press().mass() + " " + site.state());
                    be.inventory().setStackInSlot(3, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> h.assertTrue(site.finished(), site.state()))
                .thenExecute(() -> {
                    h.assertTrue(be.mined() == 64 && be.discarded() == 1 && be.press().converted() == 63 && be.press().mass() == 15
                            && stored(be, PelletPress.pellet()) == 3 && stored(be, Items.RAW_IRON) == 0 && stored(be, Items.COBBLESTONE) == 0,
                            "Wrong whitelist " + be.discarded() + " " + be.press().mass() + " " + site.state());
                    noDrops(h);
                }).thenSucceed();
    }

    /** 1個に使う質量は圧縮機のレシピと同じ。質量のない物は変えず、廃棄フィルターとは一緒に積めない。 */
    @GameTest(template = "huge")
    public static void massPelletModuleFollowsTheCompressorAndReplacesTheFilter(GameTestHelper h) {
        var level = h.getLevel();
        h.assertTrue(PelletPress.pelletMass(level) == 16, "Does not match the compressor: " + PelletPress.pelletMass(level));
        for (var item : DiscardFilter.DEFAULT.items()) h.assertTrue(PelletPress.massOf(level, new ItemStack(item)) > 0, "No mass for " + item);
        var press = new PelletPress();
        var made = new ArrayList<ItemStack>();
        var shell = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.Singulo.id("degenerate_matter_shell")).orElseThrow());
        h.assertTrue(!press.press(level, new ItemStack(Items.DIAMOND, 64), made::add) && made.isEmpty() && press.mass() == 0 && press.converted() == 0, "Converted an item without mass");
        h.assertTrue(press.forecast(level, List.of(shell, new ItemStack(Items.DIAMOND))) == 410 && press.mass() == 0, "Wrong forecast");
        h.assertTrue(press.press(level, shell, made::add) && made.stream().mapToInt(ItemStack::getCount).sum() == 410
                && made.stream().allMatch(s -> s.is(PelletPress.pellet()) && s.getCount() <= s.getMaxStackSize()) && press.mass() == 1, "Wrong pellets for a heavy block");
        // 金属の板や鉱石のような端数でも、足し合わせればきっかり1個になる。
        made.clear();
        press.load(new CompoundTag());
        for (int i = 0; i < 40; i++) press.press(level, new ItemStack(Items.COBBLED_DEEPSLATE), made::add);
        h.assertTrue(made.size() == 3 && press.mass() < 1e-6, "Rounding lost a pellet " + press.mass());
        var broken = new CompoundTag();
        broken.putDouble("pellet_mass", Double.NaN);
        press.load(broken);
        h.assertTrue(press.mass() == 0, "Read a broken mass");

        var player = TestScope.player(h);
        var pos = new BlockPos(7, 1, 3);
        h.setBlock(pos, SinguloBlocks.OPEN_PIT_STATION.get());
        OpenPitStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos, OpenPitStationBlockEntity.class);
        be.setOwner(player.getUUID());
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(pos.north())));
        for (var pair : List.of(List.of(Kind.DISCARD_FILTER, Kind.MASS_PELLET), List.of(Kind.MASS_PELLET, Kind.DISCARD_FILTER))) {
            be.modules().setStackInSlot(2, module(pair.getFirst()));
            h.assertTrue(!be.modules().isItemValid(3, module(pair.getLast())) && be.modules().isItemValid(2, module(pair.getLast())),
                    "The two filters must replace each other: " + pair);
            h.assertTrue(DiscardFilterMenu.installed(2, player.getInventory(), be).converts() == (pair.getFirst() == Kind.MASS_PELLET)
                    && be.modules().converts() == (pair.getFirst() == Kind.MASS_PELLET), "Wrong settings screen: " + pair);
        }
        leaveMass(h, be, 9.5);
        var picked = be.collectComponents().get(DataComponents.BLOCK_ENTITY_DATA);
        h.assertTrue(picked != null && picked.copyTagWithoutId().getDoubleOr("pellet_mass", 0d) == 9.5, "The block item lost its mass");
        h.succeed();
    }

    /** 一覧はモードごとに別々で、空のホワイトリストと、MODを外して中身が読めないホワイトリストは何も捨てない。 */
    @GameTest(template = "huge")
    public static void discardFilterKeepsSeparateListsAndNeverDiscardsForAnEmptyWhitelist(GameTestHelper h) {
        ItemStack cobble = new ItemStack(Items.COBBLESTONE), diamond = new ItemStack(Items.DIAMOND), dirt = new ItemStack(Items.DIRT);
        var white = DiscardFilter.DEFAULT.mode(true);
        h.assertTrue(DiscardFilter.DEFAULT.discards(cobble) && !white.discards(cobble) && !white.discards(diamond), "An empty whitelist discarded something");
        var both = white.add(Items.DIAMOND).mode(false).remove(Items.COBBLESTONE);
        h.assertTrue(!both.discards(cobble) && !both.discards(diamond) && both.discards(dirt), "Wrong blacklist");
        h.assertTrue(both.mode(true).discards(dirt) && !both.mode(true).discards(diamond) && both.mode(true).items().equals(List.of(Items.DIAMOND)), "Wrong whitelist");
        h.assertTrue(both.reset().discards(cobble) && both.reset().mode(true).discards(dirt) && both.clear().items().isEmpty() && !both.clear().discards(dirt),
                "Reset or clear touched the wrong list");
        var gone = new DiscardFilter(true, java.util.Optional.empty(), List.of(net.minecraft.resources.Identifier.parse("removed_mod:gem")));
        h.assertTrue(!gone.discards(dirt) && gone.add(Items.DIAMOND).discards(dirt) && gone.add(Items.DIAMOND).kept().size() == 2, "An unreadable whitelist discarded items");
        var full = white;
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) if (item != Items.AIR) full = full.add(item);
        h.assertTrue(full.items().size() == DiscardFilter.LIMIT, "The list passed its limit");
        // 一覧だけを並べていた頃のデータは、ブラックリストとして読む。
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var old = new net.minecraft.nbt.ListTag();
        old.add(net.minecraft.nbt.StringTag.valueOf("minecraft:diamond"));
        h.assertTrue(DiscardFilter.CODEC.parse(ops, old).getOrThrow().equals(new DiscardFilter(false, java.util.Optional.of(List.of(
                net.minecraft.resources.Identifier.parse("minecraft:diamond"))), List.of())), "Could not read the old list");
        for (var filter : List.of(DiscardFilter.DEFAULT, both, both.mode(true), full)) {
            h.assertTrue(DiscardFilter.CODEC.parse(ops, DiscardFilter.CODEC.encodeStart(ops, filter).getOrThrow()).getOrThrow().equals(filter), "Reload changed " + filter);
            var buf = io.netty.buffer.Unpooled.buffer();
            DiscardFilter.STREAM_CODEC.encode(buf, filter);
            h.assertTrue(DiscardFilter.STREAM_CODEC.decode(buf).equals(filter), "Sync changed " + filter);
            buf.release();
        }
        h.succeed();
    }

    /** 初期値のうち画面に入らない物は捨てず、外したMODで埋まった一覧にも見本を足せる。 */
    @GameTest(template = "huge")
    public static void discardFilterHonorsVisibleSlotsWhenTagsOrModsChange(GameTestHelper h) {
        int limit = DiscardFilter.LIMIT;
        var samples = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR)
                .limit(limit + 1).map(ItemStack::new).toList();
        var tag = net.minecraft.core.HolderSet.direct(samples.stream().map(ItemStack::typeHolder).toList());
        h.assertTrue(DiscardFilter.defaultDiscards(tag, samples.get(limit - 1)) && !DiscardFilter.defaultDiscards(tag, samples.get(limit)),
                "The default blacklist discarded an item outside its visible slots");

        var missing = java.util.stream.IntStream.range(0, limit)
                .mapToObj(i -> net.minecraft.resources.Identifier.parse("removed_mod:gem_" + i)).toList();
        var gone = new DiscardFilter(true, java.util.Optional.empty(), missing);
        var edited = gone.add(Items.DIAMOND);
        h.assertTrue(gone.items().isEmpty() && !gone.discards(new ItemStack(Items.DIRT))
                && edited.items().equals(List.of(Items.DIAMOND)) && edited.kept().size() == limit
                && edited.discards(new ItemStack(Items.DIRT)) && !edited.discards(new ItemStack(Items.DIAMOND))
                && edited.add(Items.DIAMOND).equals(edited), "Missing items blocked or displaced a whitelist entry");
        h.succeed();
    }

    /** 設定画面。見本を足しても外しても持ち物は増減せず、ステーションの画面と行き来できる。 */
    @GameTest(template = "huge")
    public static void discardFilterScreenEditsTheInstalledModuleWithoutUsingItems(GameTestHelper h) {
        var pickup = net.minecraft.world.inventory.ContainerInput.PICKUP;
        var player = TestScope.player(h);
        var pos = new BlockPos(7, 1, 3);
        h.setBlock(pos, SinguloBlocks.OPEN_PIT_STATION.get());
        OpenPitStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos, OpenPitStationBlockEntity.class);
        be.setOwner(player.getUUID());
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(pos.north())));
        h.assertFalse(be.createMenu(1, player.getInventory(), player).clickMenuButton(player, OpenPitMenu.EDIT_FILTER), "Opened the settings without a module");
        be.modules().setStackInSlot(2, module(Kind.DISCARD_FILTER));
        var menu = DiscardFilterMenu.installed(2, player.getInventory(), be);
        h.assertTrue(menu.fromStation() && menu.stillValid(player), "The settings did not open");
        int listed = menu.listed();
        h.assertTrue(listed > 0 && !menu.whitelist() && !menu.changed(), "Wrong starting list");
        menu.setCarried(new ItemStack(Items.DIAMOND, 3));
        for (int i = 0; i < 2; i++) menu.clicked(DiscardFilter.LIMIT - 1, 0, pickup, player);
        h.assertTrue(menu.getCarried().is(Items.DIAMOND) && menu.getCarried().getCount() == 3 && menu.listed() == listed + 1
                && menu.changed() && be.modules().discards(new ItemStack(Items.DIAMOND)), "Adding a sample went wrong");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(listed, 0, pickup, player);
        h.assertTrue(menu.getCarried().isEmpty() && menu.listed() == listed && !be.modules().discards(new ItemStack(Items.DIAMOND)), "Removing a sample went wrong");
        // ホワイトリストは空から始まる。持ち物の Shift+クリックと JEI からの追加。
        h.assertTrue(menu.clickMenuButton(player, DiscardFilterMenu.WHITELIST) && menu.whitelist() && menu.listed() == 0, "The whitelist did not start empty");
        player.getInventory().setItem(9, new ItemStack(Items.EMERALD, 7));
        menu.clicked(DiscardFilter.LIMIT, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, player);
        h.assertTrue(menu.clickMenuButton(player, DiscardFilterMenu.ADD + net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(Items.DIAMOND))
                && !menu.clickMenuButton(player, DiscardFilterMenu.ADD), "Wrong result for adding by number");
        h.assertTrue(player.getInventory().getItem(9).getCount() == 7 && menu.listed() == 2 && !be.modules().discards(new ItemStack(Items.EMERALD))
                && !be.modules().discards(new ItemStack(Items.DIAMOND)) && be.modules().discards(new ItemStack(Items.DIRT)), "Wrong whitelist");
        var registries = h.getLevel().registryAccess();
        var copy = new OpenPitStationBlockEntity(be.getBlockPos(), be.getBlockState());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(copy, be.saveWithoutMetadata(registries), registries);
        h.assertTrue(DiscardFilter.of(copy.modules().filter()).equals(DiscardFilter.of(be.modules().filter())) && copy.modules().discards(new ItemStack(Items.DIRT)), "Reload reset the list");
        h.assertTrue(menu.clickMenuButton(player, DiscardFilterMenu.CLEAR) && menu.listed() == 0 && menu.clickMenuButton(player, DiscardFilterMenu.BLACKLIST)
                && menu.clickMenuButton(player, DiscardFilterMenu.RESET) && menu.listed() == listed && !menu.changed(), "Clear or reset went wrong");
        var stranger = TestScope.player(h);
        stranger.setPos(player.position());
        h.assertFalse(DiscardFilterMenu.installed(3, stranger.getInventory(), be).stillValid(stranger), "A stranger could change the filter");
        // 開いている間にモジュールを抜かれたら、何も変えずに閉じる。
        be.modules().setStackInSlot(2, ItemStack.EMPTY);
        h.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, DiscardFilterMenu.WHITELIST), "Edited a removed module");
        h.succeed();
    }

    /** 手に持ったモジュールを開くと、その枠だけ動かせない。 */
    @GameTest(template = "huge")
    public static void heldDiscardFilterStaysInHandWhileItsScreenIsOpen(GameTestHelper h) {
        var player = TestScope.player(h);
        var inventory = player.getInventory();
        inventory.setSelectedSlot(3);
        var held = module(Kind.DISCARD_FILTER);
        inventory.setItem(3, held);
        inventory.setItem(4, new ItemStack(Items.DIRT, 2));
        var menu = DiscardFilterMenu.held(1, inventory, net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(!menu.fromStation() && menu.stillValid(player), "The held module did not open");
        int hotbar = DiscardFilter.LIMIT + 27;
        menu.clicked(hotbar + 3, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, player);
        menu.clicked(hotbar + 4, 3, net.minecraft.world.inventory.ContainerInput.SWAP, player);
        menu.clicked(hotbar + 3, 1, net.minecraft.world.inventory.ContainerInput.THROW, player);
        h.assertTrue(menu.getCarried().isEmpty() && inventory.getItem(3) == held && inventory.getItem(4).getCount() == 2, "The held module moved");
        menu.clicked(hotbar + 4, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, player);
        h.assertTrue(menu.getCarried().is(Items.DIRT) && menu.clickMenuButton(player, DiscardFilterMenu.WHITELIST), "Could not use the screen");
        menu.clicked(0, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, player);
        h.assertTrue(DiscardFilter.of(held).equals(DiscardFilter.DEFAULT.mode(true).add(Items.DIRT)), "The held module was not changed");
        menu.setCarried(ItemStack.EMPTY);
        inventory.setSelectedSlot(5);
        h.assertTrue(!menu.stillValid(player), "The screen stayed open after switching items");
        h.succeed();
    }

    /** いちばん下の1段は残すので、その上までの高さでは掘る段がない。 */
    @GameTest(template = "huge")
    public static void stationsWithNothingToDigBelowSaySo(GameTestHelper h) {
        var level = h.getLevel();
        var state = SinguloBlocks.OPEN_PIT_STATION.get().defaultBlockState();
        for (int up = 0; up <= 2; up++) {
            var be = new OpenPitStationBlockEntity(h.absolutePos(STATION).atY(level.getMinY() + up), state);   // 置かずに確かめる
            be.setLevel(level);
            be.setOwner(new UUID(0x0917, up));
            boolean started = be.start();
            h.assertTrue(up < 2 ? !started && be.status() == Status.TOO_LOW : started, "Wrong result " + be.status() + " " + up + " above the limit");
            h.assertTrue(up == 2 || be.configure(new Settings(8, 8, 1, 0, 0)) && be.status() == Status.IDLE, "Kept the warning after a change");
        }
        h.succeed();
    }

    /** 作業中はモジュールを足せるが、どの操作でも外せない。一時停止か中止をすれば外せる。 */
    @GameTest(template = "huge")
    public static void modulesStayInstalledUntilWorkIsPausedOrCanceled(GameTestHelper h) {
        var player = TestScope.player(h);
        var inventory = player.getInventory();
        var pos = new BlockPos(7, 1, 3);
        h.setBlock(pos, SinguloBlocks.OPEN_PIT_STATION.get());
        OpenPitStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos, OpenPitStationBlockEntity.class);
        be.setOwner(player.getUUID());
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(pos.north())));
        be.modules().setStackInSlot(0, module(Kind.ANTIGRAVITY));
        inventory.setItem(0, module(Kind.MINING_SPEED));
        var menu = (OpenPitMenu) be.createMenu(1, inventory, player);
        int slot = menu.firstModule();
        h.assertTrue(!menu.modulesLocked() && menu.clickMenuButton(player, OpenPitMenu.START) && menu.modulesLocked(), "Did not lock on start");
        menu.clicked(slot, 0, ContainerInput.PICKUP, player);
        menu.clicked(slot, 1, ContainerInput.PICKUP, player);
        menu.clicked(slot, 0, ContainerInput.QUICK_MOVE, player);
        menu.clicked(slot, 0, ContainerInput.SWAP, player);
        menu.clicked(slot, 1, ContainerInput.THROW, player);
        h.assertTrue(be.modules().antigravity() && menu.getCarried().isEmpty() && inventory.getItem(0).is(SinguloItems.MINING_SPEED_MODULE.get()),
                "Took a module out while working");
        menu.clicked(slot + 1, 0, ContainerInput.SWAP, player);
        h.assertTrue(be.modules().count(Kind.MINING_SPEED) == 1 && inventory.getItem(0).isEmpty(), "Could not add a module while working");
        h.assertTrue(menu.clickMenuButton(player, OpenPitMenu.PAUSE) && !menu.modulesLocked(), "Stayed locked after a pause");
        menu.clicked(slot, 0, ContainerInput.PICKUP, player);
        h.assertTrue(!be.modules().antigravity() && menu.getCarried().is(SinguloItems.ANTIGRAVITY_MODULE.get()), "Could not take a module out while paused");
        menu.clicked(slot, 0, ContainerInput.PICKUP, player);
        h.assertTrue(menu.clickMenuButton(player, OpenPitMenu.RESUME) && menu.modulesLocked() && be.modules().antigravity(), "Did not lock on resume");
        h.assertTrue(menu.clickMenuButton(player, OpenPitMenu.CANCEL) && !menu.modulesLocked(), "Stayed locked after a cancel");
        menu.clicked(slot, 0, ContainerInput.QUICK_MOVE, player);
        h.assertTrue(!be.modules().antigravity() && inventory.countItem(SinguloItems.ANTIGRAVITY_MODULE.get()) == 1, "Could not take a module out after a cancel");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void menuAdjustsTheShapeOnlyForTheOwnerAndWithinLimits(GameTestHelper h) {
        var owner = TestScope.player(h);
        var stranger = TestScope.player(h);
        var pos = new BlockPos(7, 1, 3);
        h.setBlock(pos, SinguloBlocks.OPEN_PIT_STATION.get());
        OpenPitStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos, OpenPitStationBlockEntity.class);
        be.setOwner(owner.getUUID());
        for (var p : List.of(owner, stranger)) p.setPos(Vec3.atBottomCenterOf(h.absolutePos(pos.north())));
        h.assertFalse(be.createMenu(1, stranger.getInventory(), stranger).clickMenuButton(stranger, OpenPitMenu.START), "A stranger started the pit");
        var menu = (OpenPitMenu) be.createMenu(2, owner.getInventory(), owner);
        int widthUp = OpenPitMenu.ADJUST + 3, widthUpOne = OpenPitMenu.ADJUST + 1;
        for (int i = 0; i < 20; i++) menu.clickMenuButton(owner, widthUp);
        h.assertTrue(be.settings().width() == 80 && !menu.canAdjust(widthUp) && !menu.clickMenuButton(owner, widthUpOne), "Width passed 80");
        h.assertTrue(menu.clickMenuButton(owner, OpenPitMenu.ADJUST + 3 * 4 + 3) && be.settings().step() == 2
                && menu.clickMenuButton(owner, OpenPitMenu.ADJUST + 4 * 4) && be.settings().offset() == -1, "Wrong step or shift");
        h.assertTrue(menu.clickMenuButton(owner, OpenPitMenu.START) && !menu.clickMenuButton(owner, OpenPitMenu.ADJUST)
                && menu.clickMenuButton(owner, OpenPitMenu.PAUSE) && be.status() == Status.PAUSED
                && menu.clickMenuButton(owner, OpenPitMenu.RESUME) && menu.clickMenuButton(owner, OpenPitMenu.CANCEL)
                && menu.clickMenuButton(owner, OpenPitMenu.ADJUST), "Wrong controls while running");
        h.assertFalse(menu.clickMenuButton(owner, OpenPitMenu.ADJUST + OpenPitMenu.SETTINGS * 4), "Accepted an unknown control");
        h.succeed();
    }
}
