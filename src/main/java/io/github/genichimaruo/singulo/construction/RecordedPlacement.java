package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/** 記録した状態と、実際に用意する資材・自動設置できる状態を対応させる。 */
public final class RecordedPlacement {
    private RecordedPlacement() {}

    /** 壁掛けの松明は立てる松明と同じ品。液体はブロックを集計キーに使い、現物だけバケツにする。 */
    public static Block material(BlockState state) {
        if (state.is(Blocks.WALL_TORCH)) return Blocks.TORCH;
        if (state.is(Blocks.SOUL_WALL_TORCH)) return Blocks.SOUL_TORCH;
        if (state.is(Blocks.REDSTONE_WALL_TORCH)) return Blocks.REDSTONE_TORCH;
        return state.getBlock();
    }

    public static ItemStack stack(Block material) {
        if (material == Blocks.WATER) return new ItemStack(Items.WATER_BUCKET);
        if (material == Blocks.LAVA) return new ItemStack(Items.LAVA_BUCKET);
        if (material == Blocks.REDSTONE_WIRE) return new ItemStack(Items.REDSTONE);
        return new ItemStack(material);
    }

    @Nullable
    public static Block block(ItemStack stack) {
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return null;
        if (stack.is(Items.WATER_BUCKET)) return Blocks.WATER;
        if (stack.is(Items.LAVA_BUCKET)) return Blocks.LAVA;
        if (stack.is(Items.REDSTONE)) return Blocks.REDSTONE_WIRE;
        return stack.getItem() instanceof BlockItem item && item.getBlock().asItem() == item ? item.getBlock() : null;
    }

    public static int cost(BlockState state) {
        if (secondary(state)) return 0;
        return state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.DOUBLE ? 2 : 1;
    }

    private static boolean torch(Block block) {
        return block == Blocks.TORCH || block == Blocks.SOUL_TORCH || block == Blocks.REDSTONE_TORCH;
    }

    /** 足場を支えにすると撤去時に壊れてしまう。壁掛けは記録した向きの背面を調べる。 */
    public static boolean supported(Level level, BlockPos pos, BlockState state) {
        var material = material(state);
        if (!torch(material) && !state.is(Blocks.REDSTONE_WIRE) && !(state.getBlock() instanceof DoorBlock)) return true;
        var support = material == state.getBlock() ? pos.below()
                : pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        var base = LoadedChunks.state(level, support);
        return base != null && !(base.getBlock() instanceof ConstructionScaffoldBlock)
                && state.canSurvive(level, pos);
    }

    /** null のマスも図面と投影に残し、仕上げはプレイヤーに任せる。 */
    @Nullable
    static BlockState placement(BlockState recorded) {
        if (RecordedStructure.ordinaryMaterial(recorded)) return recorded;
        var block = recorded.getBlock();
        if (block == Blocks.WATER || block == Blocks.LAVA) {
            return recorded.getValue(LiquidBlock.LEVEL) == 0 ? recorded : null;
        }
        if (RecordedWater.logged(recorded)) {
            // 向き・接続・葉の永続化などは乾いているときと同じ規則。水没で許可品目を増やさない。
            var dry = RecordedWater.dry(recorded);
            if (dry.getBlock() instanceof SlabBlock && dry.getValue(SlabBlock.TYPE) == SlabType.DOUBLE) return null;
            var placed = placement(RecordedStructure.canonical(dry));
            return placed == null ? null : placed.setValue(BlockStateProperties.WATERLOGGED, true);
        }
        if (!recorded.getFluidState().isEmpty()) return null;
        if (torch(material(recorded))) {
            return orient(block.defaultBlockState(), recorded, BlockStateProperties.HORIZONTAL_FACING);
        }
        if (block == Blocks.REDSTONE_WIRE) return recorded.setValue(BlockStateProperties.POWER, 0);
        if (!(block.asItem() instanceof BlockItem item)
                || item.getBlock() != block) return null;
        var namespace = BuiltInRegistries.BLOCK.getKey(block).getNamespace();
        if (namespace.equals("minecraft")) {
            if (block instanceof SlabBlock) return recorded;
            if (block instanceof BedBlock) return recorded.setValue(BedBlock.OCCUPIED, false);
            if (block instanceof DoorBlock) return recorded.setValue(DoorBlock.POWERED, false).setValue(DoorBlock.OPEN, false);
        }
        if (namespace.equals(Singulo.MODID)) {
            if (!(block instanceof AbstractMachineBlock || block instanceof BlueprintTableBlock
                    || block instanceof ConstructionScannerBlock || block instanceof ConstructionStationBlock)) return null;
        } else if (!namespace.equals("minecraft") || !singleBlock(block, recorded)) {
            return null;
        }
        // 火・動作中・開閉・電源などの状態や内部データは持ち込まない。
        var fresh = orient(block.defaultBlockState(), recorded, BlockStateProperties.HORIZONTAL_FACING);
        fresh = orient(fresh, recorded, BlockStateProperties.FACING);
        // ホッパーの出口とクラフターの正面・上面は、汎用の向きとは別のプロパティ。
        fresh = orient(fresh, recorded, BlockStateProperties.FACING_HOPPER);
        return orient(fresh, recorded, BlockStateProperties.ORIENTATION);
    }

    private static boolean singleBlock(Block block, BlockState state) {
        if (block instanceof ChestBlock) return state.getValue(ChestBlock.TYPE) == ChestType.SINGLE;
        return block instanceof BarrelBlock || block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock
                || block instanceof AbstractFurnaceBlock || block instanceof HopperBlock || block instanceof DispenserBlock
                || block instanceof CraftingTableBlock || block == Blocks.CRAFTER || block == Blocks.STONECUTTER
                || block == Blocks.CARTOGRAPHY_TABLE || block == Blocks.LOOM || block == Blocks.SMITHING_TABLE
                || block == Blocks.FLETCHING_TABLE || block == Blocks.GRASS_BLOCK || block == Blocks.PODZOL
                || block == Blocks.MYCELIUM || block == Blocks.MOSS_BLOCK || block == Blocks.MELON;
    }

    private static <T extends Comparable<T>> BlockState orient(BlockState fresh, BlockState original, Property<T> property) {
        return fresh.hasProperty(property) ? fresh.setValue(property, original.getValue(property)) : fresh;
    }

    public static boolean manual(BlockState state) {
        return !state.isAir() && placement(state) == null;
    }

    public static boolean paired(BlockState state) {
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof BedBlock;
    }

    public static boolean secondary(BlockState state) {
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                || state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    static BlockPos other(BlockPos pos, BlockState state) {
        var firstToSecond = state.getBlock() instanceof DoorBlock ? Direction.UP : state.getValue(BedBlock.FACING);
        return pos.relative(secondary(state) ? firstToSecond.getOpposite() : firstToSecond);
    }

    /** 範囲外の半身や、設置した瞬間に流れ出す液体は手作業に残す。 */
    public static boolean manual(BlockPos pos, BlockState state, int bottom, Function<BlockPos, BlockState> lookup) {
        return manual(pos, state, bottom, lookup, new HashMap<>());
    }

    /** 同じ図面・同じ読取時点の池だけで判定を共有する。 */
    public static boolean manual(BlockPos pos, BlockState state, int bottom, Function<BlockPos, BlockState> lookup,
                                 Map<BlockPos, Boolean> water) {
        if (manual(state)) return true;
        if (RecordedWater.source(state)) return !RecordedWater.enclosed(pos, bottom, lookup, water);
        if (state.is(Blocks.LAVA)) return !enclosed(pos, state, bottom, lookup);
        if (!paired(state)) return false;
        var counterpart = lookup.apply(other(pos, state));
        if (counterpart == null || !counterpart.is(state.getBlock())) return true;
        var flipped = state.getBlock() instanceof DoorBlock ? state.cycle(DoorBlock.HALF) : state.cycle(BedBlock.PART);
        return placement(flipped) != placement(counterpart);
    }

    /** 溶岩は従来どおり、横四面の閉じた縦一列だけを下から順に置ける。 */
    private static boolean enclosed(BlockPos pos, BlockState source, int bottom, Function<BlockPos, BlockState> lookup) {
        for (int n = 0; n < RecordedStructure.MAX_SIDE; n++) {
            for (var side : Direction.Plane.HORIZONTAL) {
                var wall = pos.relative(side);
                if (!solid(wall, lookup.apply(wall), side.getOpposite())) return false;
            }
            // 最下段の下は建設先の地面を利用できる。着工後の仮設足場は設置直前に除外する。
            if (pos.getY() == bottom) return true;
            pos = pos.below();
            var below = lookup.apply(pos);
            if (below != source) return solid(pos, below, Direction.UP);
        }
        return false;
    }

    static boolean solid(BlockPos pos, @Nullable BlockState state, Direction face) {
        if (state == null || state.isAir() || !state.getFluidState().isEmpty()) return false;
        var built = placement(state);
        return built != null && built.isFaceSturdy(EmptyBlockGetter.INSTANCE, pos, face);
    }

    static boolean manual(Map<BlockPos, BlockState> layout, BlockPos pos, int bottom) {
        return manual(pos, layout.get(pos), bottom, layout::get);
    }

    static boolean manual(Map<BlockPos, BlockState> layout, BlockPos pos) {
        var state = layout.get(pos);
        int bottom = RecordedWater.source(state) || state.is(Blocks.LAVA)
                ? layout.keySet().stream().mapToInt(BlockPos::getY).min().orElseThrow() : pos.getY();
        return manual(pos, state, bottom, layout::get);
    }

    static boolean matches(BlockState want, BlockState have) {
        if (want == null || have == null || !want.is(have.getBlock())) return false;
        if (want.is(Blocks.REDSTONE_WIRE)) return true; // 通電と接続は設置先で変化する。
        if (RecordedStructure.matches(want, have)) return true;
        var target = placement(want);
        return target != null && target == placement(have);
    }

    static boolean matches(Level level, Map<BlockPos, BlockState> layout, BlockPos pos) {
        var want = layout.get(pos);
        if (!matches(want, LoadedChunks.state(level, pos))) return false;
        if (!paired(want) || manual(layout, pos)) return true;
        var other = other(pos, want);
        return matches(layout.get(other), LoadedChunks.state(level, other));
    }

    private static boolean available(ServerLevel level, BlockPos pos, Player actor) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && LoadedChunks.at(level, pos)
                && level.mayInteract(actor, pos) && !ShieldTowerBlockEntity.locked(level, pos, actor) && level.isEmptyBlock(pos);
    }

    /** 両方の空き・保護を先に確認し、二つのマスの承認後だけ近隣を更新する。 */
    static boolean placePair(ServerLevel level, Map<BlockPos, BlockState> layout, BlockPos pos, Player actor) {
        var want = layout.get(pos);
        if (want == null || !paired(want) || secondary(want) || manual(layout, pos)
                || level.captureBlockSnapshots || level.restoringBlockSnapshots) return false;
        var other = other(pos, want);
        var first = placement(want);
        var second = placement(layout.get(other));
        if (!available(level, pos, actor) || !available(level, other, actor) || !supported(level, pos, first)) return false;
        if (first.getBlock() instanceof DoorBlock) {
            boolean powered = level.hasNeighborSignal(pos) || level.hasNeighborSignal(other);
            boolean open = powered || want.getValue(DoorBlock.OPEN) && !want.getValue(DoorBlock.POWERED);
            first = first.setValue(DoorBlock.POWERED, powered).setValue(DoorBlock.OPEN, open);
            second = first.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        }
        if (!level.isEmptyBlock(pos) || !level.isUnobstructed(first, pos, CollisionContext.empty())
                || !level.isUnobstructed(second, other, CollisionContext.empty())) return false;
        var snapshots = List.of(BlockSnapshot.create(level.dimension(), level, pos),
                BlockSnapshot.create(level.dimension(), level, other));
        int flags = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        boolean approved = false;
        try {
            if (!level.setBlock(pos, first, flags) || !level.isEmptyBlock(other)
                    || !level.setBlock(other, second, flags) || EventHooks.onMultiBlockPlace(actor, snapshots, Direction.UP)
                    || !matches(level, layout, pos) || !supported(level, pos, first)) return false;
            approved = true;
        } finally {
            if (!approved) {
                level.restoringBlockSnapshots = true;
                try {
                    for (var snapshot : snapshots.reversed()) {
                        if (level.getBlockState(snapshot.getPos()).is(want.getBlock())) snapshot.restore(flags | Block.UPDATE_CLIENTS);
                    }
                } finally {
                    level.restoringBlockSnapshots = false;
                }
            }
        }
        for (var snapshot : snapshots) {
            var cell = snapshot.getPos();
            level.markAndNotifyBlock(cell, level.getChunkAt(cell), snapshot.getState(), level.getBlockState(cell),
                    Block.UPDATE_ALL, Block.UPDATE_LIMIT);
        }
        return true;
    }
}
