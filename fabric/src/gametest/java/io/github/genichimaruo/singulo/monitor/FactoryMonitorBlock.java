package io.github.genichimaruo.singulo.monitor;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloBlockItem;
import io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** GameTest-only factory desk. No camera routing, client payload or partial factory scans. */
final class FactoryMonitorBlock extends LabDecorBlock implements EntityBlock {
    public static final MapCodec<FactoryMonitorBlock> CODEC = simpleCodec(p -> new FactoryMonitorBlock(p, net.minecraft.world.phys.shapes.Shapes.block()));

    static BlockEntityType<FactoryMonitorBlockEntity> TYPE;

    static void registerStorage() {
        var id = SinguloFabric.id("desk_monitor");
        var desk = Registry.register(BuiltInRegistries.BLOCK, id, new FactoryMonitorBlock(
                Properties.of().mapColor(MapColor.SNOW).strength(1.0F, 3.0F).sound(SoundType.METAL)
                        .noOcclusion().lightLevel(s -> 3), Block.box(2, 0, 2, 14, 12, 14)));
        Registry.register(BuiltInRegistries.ITEM, id, new SinguloBlockItem(desk, new Item.Properties(), 1));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("factory_monitor"),
                FabricBlockEntityTypeBuilder.create(FactoryMonitorBlockEntity::new, desk).build());
    }

    private FactoryMonitorBlock(Properties properties, VoxelShape shape) {
        super(properties, shape, null, null);
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && !serverPlayer.isSpectator()) {
            if (level.getBlockEntity(pos) instanceof FactoryMonitorBlockEntity be) {
                be.activate();
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof Player && level.getBlockEntity(pos) instanceof FactoryMonitorBlockEntity be) {
            be.activate();
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FactoryMonitorBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel server) || type != TYPE) return null;
        return (world, pos, current, entity) -> ((FactoryMonitorBlockEntity) entity).serverTick(server, pos);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof FactoryMonitorBlockEntity be ? be.alarm() : 0;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FactoryMonitorBlockEntity be ? be.signal() : 0;
    }
}
