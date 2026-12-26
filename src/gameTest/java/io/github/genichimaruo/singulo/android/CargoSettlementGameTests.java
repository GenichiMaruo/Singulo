package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import io.github.genichimaruo.singulo.compat.Capabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CargoSettlementGameTests {
    private static final BlockPos BOX = new BlockPos(4, 2, 3);
    private static final UUID OWNER = new UUID(82, 499);

    private static final class Sink extends BarrelBlockEntity {
        /** 樽は自前の窓口を先に返すので、こちらで差し替える。 */
        @Override
        public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(
                net.minecraftforge.common.capabilities.Capability<T> type, net.minecraft.core.Direction face) {
            return type == Capabilities.ItemHandler.BLOCK
                    ? net.minecraftforge.common.util.LazyOptional.of(() -> storage).cast() : super.getCapability(type, face);
        }

        Runnable onReceipt;
        final ItemStackHandler storage = new ItemStackHandler(1) {
            @Override public int getSlotLimit(int slot) { return 4; }

            @Override public ItemStack extractItem(int slot, int count, boolean simulate) {
                var result = super.extractItem(slot, count, simulate);
                if (!simulate && !result.isEmpty()) notifyTransfer();
                return result;
            }

            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                var rest = super.insertItem(slot, stack, simulate);
                if (!simulate && rest.getCount() < stack.getCount()) notifyTransfer();
                return rest;
            }

            private void notifyTransfer() {
                if (onReceipt == null) return;
                var callback = onReceipt;
                onReceipt = null;
                callback.run();
            }
        };

        Sink(BlockPos pos) { super(pos, Blocks.BARREL.defaultBlockState()); }
    }

    private record Fixture(RuinAndroid worker, Sink sink) {}

    private static Fixture setup(GameTestHelper h) {
        var level = h.getLevel();
        h.setBlock(BOX.below(), Blocks.STONE);
        h.setBlock(BOX, Blocks.BARREL);
        var sink = new Sink(h.absolutePos(BOX));
        level.setBlockEntity(sink);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(level, sink.getBlockPos());
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level);
        worker.moveTo(h.absolutePos(BOX.west()).getCenter());
        worker.makeGuard(OWNER, h.absolutePos(BOX.west(2)), RuinAndroid.MODE_GUARD, 25);
        worker.setNoAi(true);
        level.addFreshEntity(worker);
        worker.inventory().setItem(RuinAndroid.CARRY_START, new ItemStack(Items.DIAMOND, 10));
        sink.onReceipt = worker::dismantle;
        return new Fixture(worker, sink);
    }

    private static void check(GameTestHelper h, Fixture f) {
        int received = f.sink.storage.getStackInSlot(0).getCount();
        int dropped = h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h), e -> e.getItem().is(Items.DIAMOND))
                .stream().mapToInt(e -> e.getItem().getCount()).sum();
        int kept = f.worker.inventory().countItem(Items.DIAMOND);
        h.assertTrue(received == 4 && dropped == 6 && kept == 0, "搬入先 " + received + "、足元 " + dropped + "、手元 " + kept);
        f.worker.discard();
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void tidyInterruptedByReceiverDropsOnlyTheRemainder(GameTestHelper h) throws ReflectiveOperationException {
        var f = setup(h);
        var life = f.worker.life;
        var held = AndroidLife.class.getDeclaredField("held");
        var chest = AndroidLife.class.getDeclaredField("chest");
        held.setAccessible(true);
        chest.setAccessible(true);
        held.set(life, f.worker.inventory().removeItemNoUpdate(RuinAndroid.CARRY_START));
        chest.set(life, f.sink.getBlockPos());
        f.sink.onReceipt = life::stop;
        var tidy = AndroidLife.class.getDeclaredMethod("tidy", ServerLevel.class);
        tidy.setAccessible(true);
        tidy.invoke(life, h.getLevel());
        check(h, f);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void programPutSettlesBeforeDismantling(GameTestHelper h) throws ReflectiveOperationException {
        var f = setup(h);
        var put = AndroidProgram.class.getDeclaredMethod("put", ServerLevel.class, BlockPos.class, Predicate.class, long.class);
        put.setAccessible(true);
        put.invoke(f.worker.program, h.getLevel(), f.sink.getBlockPos(), null, 10L);
        check(h, f);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void processingInputSettlesBeforeDismantling(GameTestHelper h) throws ReflectiveOperationException {
        var f = setup(h);
        insert(f.worker, f.sink.storage);
        check(h, f);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void stashSettlesBeforeDismantling(GameTestHelper h) throws ReflectiveOperationException {
        var f = setup(h);
        var target = RuinAndroid.class.getDeclaredField("stashTarget");
        target.setAccessible(true);
        target.set(f.worker, f.sink.getBlockPos());
        var constructor = Class.forName(RuinAndroid.class.getName() + "$StashGoal").getDeclaredConstructor(RuinAndroid.class);
        constructor.setAccessible(true);
        ((net.minecraft.world.entity.ai.goal.Goal) constructor.newInstance(f.worker)).tick();
        check(h, f);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void deathDuringInsertionDropsOnlyUnsentCargo(GameTestHelper h) throws ReflectiveOperationException {
        var f = setup(h);
        f.sink.onReceipt = f.worker::kill;
        insert(f.worker, f.sink.storage);
        check(h, f);
    }

    private static Fixture withdrawal(GameTestHelper h) {
        var f = setup(h);
        f.sink.storage.setStackInSlot(0, f.worker.inventory().removeItemNoUpdate(RuinAndroid.CARRY_START));
        return f;
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void programTakeSettlesBeforeDismantling(GameTestHelper h) throws ReflectiveOperationException {
        var f = withdrawal(h);
        var take = AndroidProgram.class.getDeclaredMethod("take", ServerLevel.class, BlockPos.class, Predicate.class, long.class);
        take.setAccessible(true);
        take.invoke(f.worker.program, h.getLevel(), f.sink.getBlockPos(), null, 6L);
        check(h, f);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void machineOutputSettlesBeforeDismantling(GameTestHelper h) throws ReflectiveOperationException {
        var f = withdrawal(h);
        var get = AndroidWorkGoal.class.getDeclaredMethod("extractToCarry", IItemHandler.class, ItemStack.class, long.class);
        get.setAccessible(true);
        get.invoke(new AndroidWorkGoal(f.worker), f.sink.storage, new ItemStack(Items.DIAMOND), 6L);
        check(h, f);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void returnKeepsUnsentPickupsMarked(GameTestHelper h) {
        var f = setup(h);
        var inventory = (AndroidCargoInventory) f.worker.inventory();
        inventory.setPickups(RuinAndroid.CARRY_START, 7);
        f.sink.onReceipt = null;
        h.setBlock(BOX.north(), SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, BOX.north());
        console.setOwner(OWNER);
        boolean done = console.depositAt(f.worker, null, console.getBlockPos());
        h.assertTrue(!done && f.sink.storage.getStackInSlot(0).getCount() == 4 && inventory.countItem(Items.DIAMOND) == 6
                && inventory.pickups(RuinAndroid.CARRY_START) == 3, "返せなかった拾得物と私物の区別が消えた");
        f.worker.discard();
        h.succeed();
    }

    private static long insert(RuinAndroid worker, IItemHandler dest) throws ReflectiveOperationException {
        var give = AndroidWorkGoal.class.getDeclaredMethod("insertFromCarry", IItemHandler.class, ItemStack.class, long.class);
        give.setAccessible(true);
        return (long) give.invoke(new AndroidWorkGoal(worker), dest, new ItemStack(Items.DIAMOND), 10L);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void nestedMachineCannotTakeTheSameCargo(GameTestHelper h) throws ReflectiveOperationException {
        var f = setup(h);
        var nested = new ItemStackHandler(1);
        f.sink.onReceipt = () -> {
            try {
                insert(f.worker, nested);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        };
        long n = insert(f.worker, f.sink.storage);
        int kept = f.worker.inventory().countItem(Items.DIAMOND);
        h.assertTrue(n == 4 && f.sink.storage.getStackInSlot(0).getCount() == 4 && kept == 6 && nested.getStackInSlot(0).isEmpty(),
                "再入先 " + nested.getStackInSlot(0).getCount() + "、手元 " + kept + "、搬入 " + n);
        f.worker.discard();
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void stockReturnSettlesBeforeDismantling(GameTestHelper h) {
        var f = setup(h);
        h.setBlock(BOX.north(), SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, BOX.north());
        console.setOwner(OWNER);
        console.depositAt(f.worker, null, console.getBlockPos());
        check(h, f);
    }
}
