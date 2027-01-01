package io.github.genichimaruo.singulo.reactor;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidProgramStorageGameTests;
import io.github.genichimaruo.singulo.android.AndroidStationBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.command.SinguloCommands;
import io.github.genichimaruo.singulo.drone.FluidCapsuleItem;
import io.github.genichimaruo.singulo.drone.FluidDronePortBlockEntity;
import io.github.genichimaruo.singulo.item.CatalystHelper;
import io.github.genichimaruo.singulo.item.FluidCanisterItem;
import io.github.genichimaruo.singulo.item.RelocationWrenchItem;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.machine.CatalystDeviceMenu;
import io.github.genichimaruo.singulo.machine.DegenerateFurnaceBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineMenu;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Shapes;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.advancements.critereon.BlockPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.AdventureModePredicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class InteractionProtectionGameTests implements FabricGameTest {
    private static final Map<Player, List<BlockPos>> DENIALS = new IdentityHashMap<>();
    private static final Map<Player, List<BlockPos>> DENIED_USES = new IdentityHashMap<>();
    private static final Map<Player, BlockPos> DENIED_VIEW = new IdentityHashMap<>();
    private static final Map<Player, Runnable> REPLACE_ON_BREAK = new IdentityHashMap<>();

    static {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            var replace = REPLACE_ON_BREAK.remove(player);
            if (replace != null) replace.run();
            var attempts = DENIALS.get(player);
            if (attempts == null) return true;
            attempts.add(pos.immutable());
            return false;
        });
        // This claim registers after Singulo, so an early SUCCESS would bypass it.
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (hit.getBlockPos().equals(DENIED_VIEW.get(player))) return InteractionResult.FAIL;
            var attempts = DENIED_USES.get(player);
            if (attempts == null) return InteractionResult.PASS;
            attempts.add(hit.getBlockPos().immutable());
            return InteractionResult.FAIL;
        });
    }

    private static ServerPlayer player(GameTestHelper h) {
        var level = h.getLevel();
        return new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "ClaimMiner"),
                ClientInformation.createDefault());
    }

    private static InteractionResult click(ServerPlayer actor, InteractionHand hand, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
        return actor.gameMode.useItemOn(actor, actor.level(), actor.getItemInHand(hand), hand, hit);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void spectatorViewsMachinesWithoutClaimingThemOrUsingHeldItems(GameTestHelper h) {
        var level = h.getLevel();
        var core = h.absolutePos(new BlockPos(3, 2, 2));
        SinguloCommands.place(level, Blueprints.Kind.DEGENERATE_FURNACE, core, Direction.SOUTH, 7);
        var part = Shapes.FURNACE.pos(core, Direction.SOUTH, 1, 1, 0);
        var furnace = (DegenerateFurnaceBlockEntity) level.getBlockEntity(core);
        h.assertTrue(furnace != null && core.equals(Blueprints.controllerOf(level, part)), "Missing formed furnace");
        var viewer = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "Spectator"),
                ClientInformation.createDefault()) {
            int opens;
            byte[] data;

            @Override public OptionalInt openMenu(MenuProvider provider) {
                containerMenu = provider.createMenu(++opens, getInventory(), this);
                data = provider instanceof ExtendedScreenHandlerFactory<?> factory
                        ? (byte[]) factory.getScreenOpeningData(this) : null;
                return OptionalInt.of(opens);
            }
        };
        // Keep the viewer a real player. Only use a sink for the game-mode change packets.
        viewer.connection = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "ViewSink")).connection;
        viewer.gameMode.changeGameModeForPlayer(GameType.SPECTATOR);
        viewer.setPos(core.north().getCenter());
        var hand = InteractionHand.MAIN_HAND;
        var fuel = new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("compressed_block_2")), 2);
        h.assertTrue(viewer.isSpectator() && DegenerateFurnaceBlockEntity.isFuel(fuel), "Invalid spectator fixture");
        viewer.setItemInHand(hand, fuel.copy());
        DENIED_VIEW.put(viewer, core);
        try {
            h.assertTrue(!click(viewer, hand, part).consumesAction() && viewer.opens == 0,
                    "Clicking a part bypassed the controller's claim");
        } finally {
            DENIED_VIEW.remove(viewer);
        }
        for (var pos : List.of(core, part)) {
            int before = viewer.opens;
            h.assertTrue(click(viewer, hand, pos).consumesAction() && viewer.opens == before + 1
                            && viewer.containerMenu instanceof CatalystDeviceMenu server && core.equals(server.pos())
                            && server.kind() == furnace.kind() && viewer.data != null,
                    "Spectator got a raw or unrelated menu at " + pos);
            var buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(viewer.data), level.registryAccess());
            try {
                var client = CatalystDeviceMenu.client(viewer.opens, viewer.getInventory(), buf);
                h.assertTrue(core.equals(client.pos()) && client.kind() == furnace.kind() && !buf.isReadable(),
                        "Extended opening data was incomplete or misaligned");
            } finally {
                buf.release();
            }
            h.assertTrue(ItemStack.matches(viewer.getMainHandItem(), fuel) && furnace.fuel().getStackInSlot(0).isEmpty(),
                    "Viewing a controller inserted its fuel");
        }

        var front = core.north();
        viewer.setItemInHand(hand, ItemStack.EMPTY);
        level.setBlockAndUpdate(front, SinguloBlocks.ANDROID_STATION.get().defaultBlockState());
        var station = (AndroidStationBlockEntity) level.getBlockEntity(front);
        h.assertTrue(click(viewer, hand, front).consumesAction() && viewer.data != null && station.owner() == null,
                "Viewing an unclaimed station claimed it or omitted extended data");
        level.setBlockAndUpdate(front, SinguloBlocks.ANDROID_WORK_CONSOLE.get().defaultBlockState());
        var console = (WorkConsoleBlockEntity) level.getBlockEntity(front);
        h.assertTrue(click(viewer, hand, front).consumesAction() && viewer.data != null && console.owner() == null,
                "Viewing an unclaimed console claimed it or omitted extended data");
        level.setBlockAndUpdate(front, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState());
        int before = viewer.opens;
        h.assertTrue(!click(viewer, hand, front).consumesAction() && viewer.opens == before,
                "Opened a construction station for a spectator");
        level.setBlockAndUpdate(front, Blocks.CHEST.defaultBlockState());
        h.assertTrue(click(viewer, hand, front).consumesAction() && viewer.data == null
                        && viewer.containerMenu instanceof ChestMenu,
                "An ordinary chest lost its vanilla spectator menu");

        var regs = level.registryAccess();
        level.setBlockAndUpdate(front, SinguloBlocks.MACHINES.get(MachineType.PRECISION_ASSEMBLER).get().defaultBlockState());
        var assembler = (MachineBlockEntity) level.getBlockEntity(front);
        var saved = assembler.saveWithoutMetadata(regs);
        var cargo = new ListTag();
        cargo.add(new ItemStack(Items.DIAMOND, 3).save(regs));
        saved.put("legacy_assembly_inputs", cargo.copy());
        assembler.loadWithComponents(saved, regs);
        h.assertTrue(click(viewer, hand, front).consumesAction() && viewer.containerMenu instanceof MachineMenu
                        && viewer.data != null && viewer.getInventory().countItem(Items.DIAMOND) == 0
                        && cargo.equals(assembler.saveWithoutMetadata(regs).get("legacy_assembly_inputs")),
                "Spectator claimed the assembler's legacy cargo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void formedPortOpensControllerBeforeItemFirstPlacement(GameTestHelper h) {
        var level = h.getLevel();
        var controller = h.absolutePos(new BlockPos(3, 2, 2));
        SinguloCommands.place(level, Blueprints.Kind.CASIMIR_CAVITY, controller, Direction.SOUTH, 5);
        var port = Shapes.CAVITY.pos(controller, Direction.SOUTH, 1, 3, 0);
        level.setBlockAndUpdate(port, SinguloBlocks.MULTIBLOCK_PORT.get().defaultBlockState());
        h.assertTrue(controller.equals(Blueprints.controllerOf(level, port)) && level.isEmptyBlock(port.north()),
                "Missing formed port or free placement cell");
        // Ordinary player, not a Fabric fake player (which intentionally skips part clicks).
        var actor = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "PortUser"),
                ClientInformation.createDefault()) {
            int menus;
            @Override public OptionalInt openMenu(MenuProvider menu) {
                return OptionalInt.of(++menus);
            }
        };
        GameType.SURVIVAL.updatePlayerAbilities(actor.getAbilities());
        var hand = InteractionHand.MAIN_HAND;
        var bin = SinguloBlocks.CREATIVE_FLUID_TRASH.get();
        actor.setItemInHand(hand, new ItemStack(bin));
        var hit = new BlockHitResult(port.getCenter().add(0, 0, -0.5), Direction.NORTH, port, false);
        h.assertTrue(actor.gameMode.useItemOn(actor, level, actor.getMainHandItem(), hand, hit).consumesAction()
                && actor.menus == 1 && level.isEmptyBlock(port.north()) && actor.getMainHandItem().is(bin.asItem()),
                "Item-first placement intercepted the controller click");
        actor.setShiftKeyDown(true);
        h.assertTrue(actor.gameMode.useItemOn(actor, level, actor.getMainHandItem(), hand, hit).consumesAction()
                && actor.menus == 1 && level.getBlockState(port.north()).is(bin) && actor.getMainHandItem().isEmpty(),
                "Sneaking must still allow placement against the port");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void claimsPrecedeResealingAndOffhandStationRestock(GameTestHelper h) {
        var level = h.getLevel();
        var actor = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "UseClaim"));
        GameType.SURVIVAL.updatePlayerAbilities(actor.getAbilities());
        var boxPos = h.absolutePos(new BlockPos(2, 2, 2));
        var stationPos = h.absolutePos(new BlockPos(4, 2, 2));
        level.setBlockAndUpdate(boxPos, SinguloBlocks.SEALED_CONTAINERS.getFirst().get().defaultBlockState());
        level.setBlockAndUpdate(stationPos, SinguloBlocks.ANDROID_STATION.get().defaultBlockState());
        var box = (SealedContainerBlockEntity) level.getBlockEntity(boxPos);
        var station = (AndroidStationBlockEntity) level.getBlockEntity(stationPos);
        var main = InteractionHand.MAIN_HAND;
        var off = InteractionHand.OFF_HAND;
        var key = new ItemStack(SealedContainerBlockEntity.keyItem(box.tier()));
        var armor = new ItemStack(SinguloItems.ANDROID_ARMOR_PLATE.get());
        actor.setItemInHand(main, key.copy());
        actor.setItemInHand(off, armor.copy());
        actor.setShiftKeyDown(true);
        var attempts = new ArrayList<BlockPos>();
        DENIED_USES.put(actor, attempts);
        try {
            h.assertTrue(click(actor, main, boxPos) == InteractionResult.FAIL
                    && click(actor, off, stationPos) == InteractionResult.FAIL
                    && attempts.equals(List.of(boxPos, stationPos)), "A later claim was skipped or called twice");
        } finally {
            DENIED_USES.remove(actor);
        }
        int slot = AndroidStationBlockEntity.SLOT_PLATE;
        h.assertTrue(box.phase() == SealedContainerBlockEntity.Phase.OPEN && ItemStack.matches(actor.getMainHandItem(), key)
                && station.owner() == null && station.items().getStackInSlot(slot).isEmpty()
                && ItemStack.matches(actor.getOffhandItem(), armor), "Denied use consumed an item or claimed the station");
        var hit = new BlockHitResult(stationPos.getCenter(), Direction.UP, stationPos, false);
        h.assertTrue(UseBlockCallback.EVENT.invoker().interact(actor, level, off, hit) == InteractionResult.PASS
                && station.owner() == null && station.items().getStackInSlot(slot).isEmpty()
                && ItemStack.matches(actor.getOffhandItem(), armor), "Permission-only query performed the restock");
        h.assertTrue(click(actor, main, boxPos).consumesAction() && actor.getMainHandItem().isEmpty()
                && box.phase() == SealedContainerBlockEntity.Phase.SEALING && ItemStack.matches(actor.getOffhandItem(), armor),
                "Allowed reseal failed or touched the wrong hand");
        h.assertTrue(click(actor, off, stationPos).consumesAction() && actor.getOffhandItem().isEmpty()
                && actor.getUUID().equals(station.owner()) && ItemStack.matches(station.items().getStackInSlot(slot), armor),
                "Allowed offhand restock did not insert exactly one plate");
        actor.setShiftKeyDown(false);
        var base = boxPos.south();
        level.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
        actor.setItemInHand(main, new ItemStack(Blocks.COBBLESTONE, 2));
        h.assertTrue(click(actor, main, base).consumesAction() && level.getBlockState(base.above()).is(Blocks.COBBLESTONE)
                && actor.getMainHandItem().getCount() == 1, "A passed click did not reach vanilla placement exactly once");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void deniedBreakPreservesCoverAndArmedTrap(GameTestHelper h) {
        var level = h.getLevel();
        // Fabric sends block updates to the miner when a claim denies a break.
        var miner = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "ClaimMiner"));
        var wire = h.absolutePos(new BlockPos(2, 2, 2));
        var device = h.absolutePos(new BlockPos(4, 2, 2));
        var covered = SinguloBlocks.COPPER_WIRE.get().defaultBlockState()
                .setValue(ConduitCover.PROPERTY, ConduitCover.State.FRAME);
        level.setBlockAndUpdate(wire, covered);
        level.setBlockAndUpdate(device, SinguloBlocks.BLACK_HOLE_CHARGE.get().defaultBlockState());
        var charge = (BlackHoleChargeBlockEntity) level.getBlockEntity(device);
        charge.toggleGuarded(miner);
        var attempts = new ArrayList<BlockPos>();
        DENIALS.put(miner, attempts);
        try {
            h.assertTrue(charge.mayUse(miner) && charge.trapped(), "Owner's guard was not set");
            h.assertTrue(!miner.gameMode.destroyBlock(wire), "Denied removal consumed a cover");
            h.assertTrue(!miner.gameMode.destroyBlock(device), "Denied removal broke the charge");
            h.assertTrue(attempts.equals(List.of(wire, device)), "Break callbacks were skipped or repeated");
            h.assertTrue(ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.FRAME
                    && level.getEntitiesOfClass(ItemEntity.class, new AABB(wire)).isEmpty(), "Denied cover dropped");
            h.assertTrue(level.getBlockEntity(device) == charge && charge.trapped(), "Denied charge was disarmed");
        } finally {
            DENIALS.remove(miner);
            charge.release();
        }
        h.assertTrue(miner.gameMode.destroyBlock(wire) && level.getBlockState(wire).is(SinguloBlocks.COPPER_WIRE.get())
                && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.NONE,
                "Allowed cover removal failed or broke the wire");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(wire));
        h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(SinguloItems.COVER_FRAME.get())
                && drops.getFirst().getItem().getCount() == 1, "Allowed removal must drop exactly one frame");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void allowedBreakMustNotMineAReplacementOrItsCover(GameTestHelper h) {
        var level = h.getLevel();
        var miner = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "CoverSwap"));
        miner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var framed = SinguloBlocks.COPPER_WIRE.get().defaultBlockState()
                .setValue(ConduitCover.PROPERTY, ConduitCover.State.FRAME);
        for (var replacement : List.of(Blocks.BARREL.defaultBlockState(), framed)) {
            level.setBlockAndUpdate(pos, framed);
            var original = level.getBlockEntity(pos);
            REPLACE_ON_BREAK.put(miner, () -> {
                level.removeBlock(pos, false);
                level.setBlockAndUpdate(pos, replacement);
            });
            try {
                miner.gameMode.destroyBlock(pos);
                h.assertTrue(!REPLACE_ON_BREAK.containsKey(miner) && level.getBlockState(pos) == replacement
                        && level.getBlockEntity(pos) != null && level.getBlockEntity(pos) != original,
                        "A permitted break destroyed a replacement or stripped its new frame");
            } finally {
                REPLACE_ON_BREAK.remove(miner);
            }
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void coverMiningWearsPickOnlyOnAllowedSurvivalBreak(GameTestHelper h) {
        var level = h.getLevel();
        var miner = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "CoverMiner"));
        miner.setGameMode(GameType.SURVIVAL);
        var pick = new ItemStack(Items.IRON_PICKAXE);
        miner.setItemInHand(InteractionHand.MAIN_HAND, pick);
        var wire = h.absolutePos(new BlockPos(2, 2, 2));
        var copper = SinguloBlocks.COPPER_WIRE.get();
        level.setBlockAndUpdate(wire, copper.defaultBlockState().setValue(ConduitCover.PROPERTY, ConduitCover.State.FRAME));
        var holder = (ConduitCover.Holder) level.getBlockEntity(wire);
        holder.setCoverState(Blocks.STONE.defaultBlockState());
        ConduitCover.settle(level.getBlockState(wire), level, wire);
        var attempts = new ArrayList<BlockPos>();
        DENIALS.put(miner, attempts);
        try {
            h.assertTrue(!miner.gameMode.destroyBlock(wire) && attempts.equals(List.of(wire))
                    && pick.getDamageValue() == 0 && holder.coverState() == Blocks.STONE.defaultBlockState()
                    && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.BLOCK
                    && level.getEntitiesOfClass(ItemEntity.class, new AABB(wire)).isEmpty(),
                    "Denied mining damaged the pick, changed the stone cover or dropped an item");
        } finally {
            DENIALS.remove(miner);
        }
        var worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 1);
        miner.setItemInHand(InteractionHand.MAIN_HAND, worn);
        h.assertTrue(miner.gameMode.destroyBlock(wire) && worn.isEmpty()
                && holder.coverState() == Blocks.STONE.defaultBlockState()
                && level.getEntitiesOfClass(ItemEntity.class, new AABB(wire)).isEmpty(),
                "The cover must check its tool after the last point of durability is consumed");
        miner.setItemInHand(InteractionHand.MAIN_HAND, pick);
        h.assertTrue(!miner.gameMode.isCreative() && miner.gameMode.destroyBlock(wire) && pick.getDamageValue() == 1
                && level.getBlockState(wire).is(copper) && holder.coverState() == null
                && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.FRAME,
                "Survival mining must remove just the stone and wear the pick once");
        var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(wire));
        h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.STONE)
                && drops.getFirst().getItem().getCount() == 1, "Expected exactly one stone cover drop");
        miner.setGameMode(GameType.CREATIVE);
        h.assertTrue(miner.gameMode.isCreative() && miner.gameMode.destroyBlock(wire) && pick.getDamageValue() == 1
                && level.getBlockState(wire).is(copper) && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.NONE
                && level.getEntitiesOfClass(ItemEntity.class, new AABB(wire)).equals(drops),
                "Creative frame removal damaged the pick, broke the wire or changed the drops");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void coverPredictionKeepsTheWireUntilWholeCableRemoval(GameTestHelper h) {
        var level = h.getLevel();
        var actor = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "CoverWrench"));
        actor.setGameMode(GameType.SURVIVAL);
        var wire = h.absolutePos(new BlockPos(2, 2, 2));
        var copper = SinguloBlocks.COPPER_WIRE.get();
        level.setBlockAndUpdate(wire, copper.defaultBlockState().setValue(ConduitCover.PROPERTY, ConduitCover.State.FRAME));
        var holder = (ConduitCover.Holder) level.getBlockEntity(wire);
        holder.setCoverState(Blocks.STONE.defaultBlockState());
        ConduitCover.settle(level.getBlockState(wire), level, wire);
        var wrench = new ItemStack(SinguloItems.RELOCATION_WRENCH.get());
        RelocationWrenchItem.setMode(wrench, RelocationWrenchItem.MODE_CABLE);
        actor.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        h.assertTrue(ConduitCover.keepConduit(level.getBlockState(wire), level, wire, actor)
                && actor.gameMode.destroyBlock(wire) && level.getBlockEntity(wire) == holder
                && holder.coverState() == Blocks.STONE.defaultBlockState(),
                "A cable wrench removed a locked stone inlay or replaced the wire");
        actor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        h.assertTrue(ConduitCover.keepConduit(level.getBlockState(wire), level, wire, actor)
                && actor.gameMode.destroyBlock(wire) && level.getBlockEntity(wire) == holder
                && ConduitCover.of(level.getBlockState(wire)) == ConduitCover.State.FRAME,
                "Removing one inlay must keep the wire and its block entity");
        actor.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        h.assertTrue(!ConduitCover.keepConduit(level.getBlockState(wire), level, wire, actor)
                && actor.gameMode.destroyBlock(wire) && level.isEmptyBlock(wire) && level.getBlockEntity(wire) == null,
                "A cable wrench should remove the entire framed wire");
        h.succeed();
    }

    // Power a tower only during synchronous actions. A running shield would affect adjacent tests.
    private static final class TestShield extends ShieldTowerBlockEntity implements AutoCloseable {
        private final GameTestHelper helper;
        private final ItemStack card = new ItemStack(SinguloItems.SHIELD_PERMIT.get());

        TestShield(GameTestHelper h, BlockPos core) {
            super(core, SinguloBlocks.SHIELD_TOWER_CORE.get().defaultBlockState());
            helper = h;
            h.getLevel().setBlockAndUpdate(core, getBlockState());
            h.getLevel().setBlockEntity(this);
            catalystSlot().setStackInSlot(0, new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("time_crystal_catalyst"))));
            ShieldPermitItem.add(card, h.makeMockPlayer(GameType.SURVIVAL));
            permit().setStackInSlot(0, card);
            apply(h.getLevel(), CatalystHelper.effect(MACHINE_TIER, catalyst()), true);
        }

        void allow(Player player) {
            ShieldPermitItem.add(card, player);
        }

        @Override public void close() {
            apply(helper.getLevel(), CatalystHelper.effect(MACHINE_TIER, catalyst()), false);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void harvestRequiresPermissionAndActualRemoval(GameTestHelper h) {
        var level = h.getLevel();
        var core = h.absolutePos(new BlockPos(2, 2, 2));
        var target = core.east();
        var station = core.south();
        var actor = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "[Singulo Android]"));
        actor.setGameMode(GameType.SURVIVAL);
        level.setBlockAndUpdate(station, SinguloBlocks.ANDROID_WORK_CONSOLE.get().defaultBlockState());
        var console = (WorkConsoleBlockEntity) level.getBlockEntity(station);
        console.setOwner(actor.getUUID());
        var worker = AndroidProgramStorageGameTests.farmWorker(console, actor.getUUID(), target.south());
        int before = worker.charge();
        var mob = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        mob.moveTo(worker.position(), 0, 0);
        var pumpkin = Blocks.PUMPKIN.defaultBlockState();
        level.setBlockAndUpdate(target, pumpkin);
        try (var shield = new TestShield(h, core)) {
            h.assertTrue(ShieldTowerBlockEntity.locked(level, target, actor)
                    && ShieldTowerBlockEntity.denyGriefing(worker) && !level.destroyBlock(target, false, mob),
                    "The field is not protected against outsiders and mobs");
            AndroidProgramStorageGameTests.harvestPumpkin(worker, console, target);
            h.assertTrue(level.getBlockState(target) == pumpkin && worker.charge() == before && worker.carryEmpty(),
                    "Unlisted customer collected a protected crop");

            shield.allow(actor);
            var attempts = new ArrayList<BlockPos>();
            DENIALS.put(actor, attempts);
            AndroidProgramStorageGameTests.harvestPumpkin(worker, console, target);
            DENIALS.remove(actor);
            h.assertTrue(attempts.equals(List.of(target)) && level.getBlockState(target) == pumpkin
                    && worker.charge() == before && worker.carryEmpty(), "A denied harvest consumed power or produced items");

            REPLACE_ON_BREAK.put(actor, () -> level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState()));
            AndroidProgramStorageGameTests.harvestPumpkin(worker, console, target);
            h.assertTrue(level.getBlockState(target).is(Blocks.STONE) && worker.charge() == before && worker.carryEmpty(),
                    "The android harvested a replacement or collected the old crop");
            level.setBlockAndUpdate(target, pumpkin);
            AndroidProgramStorageGameTests.harvestPumpkin(worker, console, target);
            h.assertTrue(level.isEmptyBlock(target) && worker.charge() < before
                    && java.util.Arrays.stream(worker.carrySlots()).mapToObj(worker.inventory()::getItem)
                            .filter(s -> s.is(Items.PUMPKIN)).mapToInt(ItemStack::getCount).sum() == 1,
                    "Harvest must remove one crop and produce one pumpkin");
            level.setBlockAndUpdate(target, pumpkin);
            h.assertTrue(!level.destroyBlock(target, false, worker) && !level.destroyBlock(target, false, mob),
                    "A previous harvest authorized another break");
        } finally {
            DENIALS.remove(actor);
            REPLACE_ON_BREAK.remove(actor);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void shieldPermitProtectsBothDirectionsOfCauldronTransfer(GameTestHelper h) {
        var level = h.getLevel();
        var core = h.absolutePos(new BlockPos(2, 2, 2));
        var vat = core.east();
        var actor = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "VatUser"));
        actor.setGameMode(GameType.SURVIVAL);
        var hand = InteractionHand.MAIN_HAND;
        var water = new FluidStack(Fluids.WATER, 1_000);
        var capsule = FluidCapsuleItem.pack(new ItemStack(SinguloItems.FLUID_CAPSULE.get()), water);
        var canister = new ItemStack(SinguloItems.FLUID_CANISTER.get());
        try (var shield = new TestShield(h, core)) {
            level.setBlockAndUpdate(vat, Blocks.CAULDRON.defaultBlockState());
            h.assertTrue(ShieldTowerBlockEntity.locked(level, vat, actor) && level.getBlockEntity(vat) == null,
                    "Expected a protected tank without a block entity");
            actor.setItemInHand(hand, capsule);
            h.assertTrue(click(actor, hand, vat) == InteractionResult.FAIL && level.getBlockState(vat).is(Blocks.CAULDRON)
                    && FluidStack.matches(FluidCapsuleItem.fluid(actor.getMainHandItem()), water),
                    "An outsider emptied a capsule into the protected cauldron");
            level.setBlockAndUpdate(vat, Blocks.LAVA_CAULDRON.defaultBlockState());
            actor.setItemInHand(hand, canister);
            h.assertTrue(click(actor, hand, vat) == InteractionResult.FAIL && level.getBlockState(vat).is(Blocks.LAVA_CAULDRON)
                    && FluidCanisterItem.fluid(actor.getMainHandItem()).isEmpty(), "An outsider removed protected lava");
            shield.allow(actor);
            h.assertTrue(click(actor, hand, vat).consumesAction() && level.getBlockState(vat).is(Blocks.CAULDRON)
                    && FluidStack.matches(FluidCanisterItem.fluid(actor.getMainHandItem()), new FluidStack(Fluids.LAVA, 1_000)),
                    "Permit holder did not receive exactly one bucket of lava");
            actor.setItemInHand(hand, capsule);
            h.assertTrue(click(actor, hand, vat).consumesAction() && level.getBlockState(vat).is(Blocks.WATER_CAULDRON)
                    && FluidCapsuleItem.fluid(actor.getMainHandItem()).isEmpty(), "Permit holder failed to pour water");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void capsuleRespectsAdventurePredicateAndAwardsOneUse(GameTestHelper h) {
        var level = h.getLevel();
        var actor = player(h);
        GameType.ADVENTURE.updatePlayerAbilities(actor.getAbilities());
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var block = SinguloBlocks.FLUID_DRONE_PORT.get();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var port = (FluidDronePortBlockEntity) level.getBlockEntity(pos);
        port.setOwner(actor.getUUID());
        var capsule = FluidCapsuleItem.pack(new ItemStack(SinguloItems.FLUID_CAPSULE.get()), new FluidStack(Fluids.WATER, 1_000));
        var stat = Stats.ITEM_USED.get(capsule.getItem());
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var hand = InteractionHand.MAIN_HAND;
        actor.setItemInHand(hand, capsule);
        h.assertTrue(UseBlockCallback.EVENT.invoker().interact(actor, level, hand, hit) == InteractionResult.PASS
                && port.sendTank().getFluidAmount() == 0 && FluidCapsuleItem.fluid(capsule).getAmount() == 1_000
                && actor.getStats().getValue(stat) == 0, "Adventure player poured without a placement predicate");
        capsule.set(DataComponents.CAN_PLACE_ON, new AdventureModePredicate(
                List.of(BlockPredicate.Builder.block().of(block).build()), false));
        var attempts = new ArrayList<BlockPos>();
        DENIED_USES.put(actor, attempts);
        try {
            h.assertTrue(actor.gameMode.useItemOn(actor, level, capsule, hand, hit) == InteractionResult.FAIL
                    && attempts.equals(List.of(pos)) && port.sendTank().getFluidAmount() == 0
                    && FluidCapsuleItem.fluid(capsule).getAmount() == 1_000 && actor.getStats().getValue(stat) == 0,
                    "A denied early use transferred fluid or awarded the item-use stat");
        } finally {
            DENIED_USES.remove(actor);
        }
        var result = actor.gameMode.useItemOn(actor, level, capsule, hand, hit);
        h.assertTrue(result.consumesAction() && port.sendTank().getFluidAmount() == 1_000
                && FluidCapsuleItem.fluid(actor.getMainHandItem()).isEmpty()
                && actor.getStats().getValue(stat) == 1, "Allowed early use must pour and count exactly once");
        h.succeed();
    }
}
