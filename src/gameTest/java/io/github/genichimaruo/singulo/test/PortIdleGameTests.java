package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.wormhole.WormholeGeneratorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.material.Fluids;
import io.github.genichimaruo.singulo.compat.Capabilities;
import io.github.genichimaruo.singulo.compat.RegisterCapabilitiesEvent;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.ItemStackHandler;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class PortIdleGameTests {
    private static final BlockPos HOME = new BlockPos(15, 1, 16);

    private static final class Sink extends SignBlockEntity {
        int queries;
        final ItemStackHandler items = new ItemStackHandler(1);
        final EnergyStorage energy = new EnergyStorage(2048);
        final FluidTank tank = new FluidTank(4000);

        Sink(BlockPos pos) { super(pos, Blocks.OAK_SIGN.defaultBlockState()); }
    }

    static {
        register(new RegisterCapabilitiesEvent());
    }

    private static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BlockEntityType.SIGN, (sign, face) -> {
            if (!(sign instanceof Sink sink)) return null;
            sink.queries++;
            return sink.items;
        });
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BlockEntityType.SIGN, (sign, face) -> {
            if (!(sign instanceof Sink sink)) return null;
            sink.queries++;
            return sink.energy;
        });
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, BlockEntityType.SIGN, (sign, face) -> {
            if (!(sign instanceof Sink sink)) return null;
            sink.queries++;
            return sink.tank;
        });
    }

    private static Sink sink(GameTestHelper h, BlockPos target) {
        h.setBlock(target.below(), Blocks.STONE);
        h.setBlock(target, Blocks.OAK_SIGN);
        var sink = new Sink(h.absolutePos(target));
        h.getLevel().setBlockEntity(sink);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.invalidate(h.getLevel(), sink.getBlockPos());
        return sink;
    }

    private static void tick(GameTestHelper h, MultiblockPortBlockEntity port) {
        MultiblockPortBlockEntity.serverTick(h.getLevel(), port.getBlockPos(), port.getBlockState(), port);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void jetForgePortSkipsEmptyBothSlotsAndSendsReturnedContainer(GameTestHelper h) {
        checkItems(h, Blueprints.Kind.JET_FORGE);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void wormholePortWaitsForEitherOutputSlot(GameTestHelper h) {
        checkItems(h, Blueprints.Kind.WORMHOLE_GENERATOR);
    }

    @GameTest(setupTicks = 20, template = "forge")
    public static void spindlePortSkipsRawMaterialOnly(GameTestHelper h) {
        checkItems(h, Blueprints.Kind.TIDAL_SPINDLE);
    }

    private static void checkItems(GameTestHelper h, Blueprints.Kind kind) {
        boolean spindle = kind == Blueprints.Kind.TIDAL_SPINDLE;
        var home = spindle ? HOME : new BlockPos(2, 2, 3);
        if (spindle) TestBuild.build(h, kind, home, Direction.NORTH, 7);
        else {
            h.setBlock(home, Blueprints.controllerBlock(kind));
            h.setBlock(home.east(), SinguloBlocks.MULTIBLOCK_PORT.get());
        }
        var owner = h.getLevel().getBlockEntity(h.absolutePos(home));
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, home.east());
        var sink = sink(h, home.east().south());
        h.startSequence().thenWaitUntil(() -> h.assertTrue((h.getLevel().getGameTime() + port.getBlockPos().asLong()) % 8 == 0, "搬出待ち"))
                .thenExecute(() -> {
                    port.link(owner.getBlockPos());
                    if (owner instanceof CosmicChamberBlockEntity c) c.items().setStackInSlot(0, new ItemStack(Items.DIRT));
                    sink.queries = 0;
                    for (int i = 0; i < 20; i++) tick(h, port);
                    h.assertTrue(sink.queries == 0, "空の出力でも搬入先に " + sink.queries + " 回問い合わせた");
                    var product = new ItemStack(Items.BUCKET, 2);
                    if (owner instanceof JetForgeBlockEntity forge) forge.items().setStackInSlot(JetForgeBlockEntity.SLOT_EMPTY, product);
                    if (owner instanceof WormholeGeneratorBlockEntity generator) generator.output().setStackInSlot(1, product);
                    if (owner instanceof CosmicChamberBlockEntity c) c.items().setStackInSlot(3, product);
                    tick(h, port);
                    h.assertTrue(sink.queries == 1 && sink.items.getStackInSlot(0).getCount() == 2
                            && sink.items.getStackInSlot(0).is(Items.BUCKET), "出力枠に入った品物を搬出しなかった");
                }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "forge")
    public static void accumulatorPortSkipsEmptyAndSpentBudgets(GameTestHelper h) {
        TestBuild.build(h, Blueprints.Kind.PASTA_ACCUMULATOR, HOME, Direction.NORTH, 7);
        CosmicChamberBlockEntity owner = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, HOME);
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, HOME.east());
        var sink = sink(h, HOME.east().south());
        port.link(owner.getBlockPos());
        sink.queries = 0;
        for (int i = 0; i < 20; i++) tick(h, port);
        h.assertTrue(sink.queries == 0, "蓄電量が空でも " + sink.queries + " 回問い合わせた");
        var tag = owner.saveWithoutMetadata();
        tag.putLong("stored", owner.rate() * 2);
        owner.load(tag);
        tick(h, port);
        h.assertTrue(sink.queries == 1 && sink.energy.getEnergyStored() == 2048, "送電できるのに送らなかった");
        long rest = owner.energyFor(null).extractLong(owner.rate(), false);
        h.assertTrue(rest == owner.rate() - 2048 && owner.stored() > 0, "ポートと本体で送電上限が異なる");
        tick(h, port);
        h.assertTrue(sink.queries == 1, "送電枠を使い切った後も問い合わせた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "forge")
    public static void reservoirRejectsStalePortOutsideItsLayout(GameTestHelper h) {
        TestBuild.build(h, Blueprints.Kind.SUSPENSION_RESERVOIR, HOME, Direction.NORTH, 7);
        CosmicChamberBlockEntity owner = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, HOME);
        var extra = HOME.south(5);
        h.setBlock(extra, SinguloBlocks.MULTIBLOCK_PORT.get());
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, extra);
        var sink = sink(h, extra.east());
        port.link(owner.getBlockPos());
        owner.tank().setFluid(new FluidStack(Fluids.WATER, 1000));
        sink.queries = 0;
        tick(h, port);
        h.assertTrue(sink.queries == 0 && sink.tank.isEmpty() && owner.tank().getFluidAmount() == 1000, "範囲外のポートから液体が流出した");
        h.succeed();
    }
}
