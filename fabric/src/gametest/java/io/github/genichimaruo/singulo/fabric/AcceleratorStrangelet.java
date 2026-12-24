package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import java.util.function.IntUnaryOperator;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Isolated server mechanics only. No item form, drops or client effects. */
final class AcceleratorStrangelet extends BlockEntity {
    static Block block;
    private static BlockEntityType<AcceleratorStrangelet> type;
    private int converted, idle;

    static void register() {
        var id = SinguloFabric.id("strangelet");
        block = Registry.register(BuiltInRegistries.BLOCK, id, new LeakBlock());
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(AcceleratorStrangelet::new, block).build());
    }

    private static final class LeakBlock extends Block implements EntityBlock {
        LeakBlock() { super(Properties.of().strength(-1, 3_600_000).noLootTable().lightLevel(s -> 10)); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new AcceleratorStrangelet(pos, state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return !l.isClientSide && type == t ? (level, pos, state, entity) -> {
                if (level.getGameTime() % 20 == 0)
                    ((AcceleratorStrangelet) entity).step(AcceleratorRates.current(level.getServer()), level.random::nextInt);
            } : null;
        }
    }

    AcceleratorStrangelet(BlockPos pos, BlockState state) { super(type, pos, state); }

    private boolean spread(ServerLevel world, int limit, IntUnaryOperator next) {
        int r = Math.min(limit, 1 + converted / 6);
        for (int i = 0; i < 8; i++) {
            var p = worldPosition.offset(next.applyAsInt(2 * r + 1) - r, next.applyAsInt(2 * r + 1) - r,
                    next.applyAsInt(2 * r + 1) - r);
            if (p.equals(worldPosition) || worldPosition.distSqr(p) > (double) r * r || !world.hasChunkAt(p)) continue;
            var s = world.getBlockState(p);
            // Fabric's existing terrain guard conservatively covers all live towers.
            if (s.isAir() || !s.getFluidState().isEmpty() || s.getDestroySpeed(world, p) < 0
                    || world.getBlockEntity(p) != null || PressureHullBlock.isSealed(s)
                    || s.is(AcceleratorContainment.matter) || s.is(block) || ShieldTower.protectsTerrain(world, p)) continue;
            if (world.setBlock(p, AcceleratorContainment.matter.defaultBlockState(), Block.UPDATE_ALL)) {
                converted++;
                setChanged();
                return true;
            }
        }
        return false;
    }

    void step(AcceleratorRates settings, IntUnaryOperator next) {
        if (isRemoved() || !(level instanceof ServerLevel world) || world.getBlockEntity(worldPosition) != this) return;
        if (settings.strangeletEnabled() && converted < settings.maxBlocks()) {
            if (spread(world, settings.maxRadius(), next)) {
                idle = 0;
                return;
            }
            if (++idle < 30) return;
        }
        world.setBlock(worldPosition, AcceleratorContainment.matter.defaultBlockState(), Block.UPDATE_ALL);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider access) {
        super.saveAdditional(tag, access);
        tag.putInt("converted", converted);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider access) {
        super.loadAdditional(tag, access);
        converted = Math.max(0, tag.getInt("converted"));
        idle = 0;
    }
}
