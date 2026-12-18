package io.github.genichimaruo.singulo.sky;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.fabric.ShieldTower;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Isolated server slice. Not initialized by the distributable Fabric mod yet. */
final class ArtificialSkyBlocks {
    static final int MAX_ISOLATED_NODES = 4096;
    static final EnumProperty<Sky> SKY = EnumProperty.create("sky", Sky.class);
    static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = BlockStateProperties.FACING;
    static final net.minecraft.world.level.block.state.properties.BooleanProperty LIT = BlockStateProperties.LIT;
    static PanelBlock panel;
    static Block cable;
    static ReceiverBlock receiver;
    static BlockEntityType<Panel> panelType;
    static BlockEntityType<Receiver> receiverType;

    enum Sky implements StringRepresentable {
        DAWN(13), SUNSET(11), NIGHT(0), SPACE(0), BLACK_HOLE(0);
        final int emission;
        Sky(int emission) { this.emission = emission; }
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static void registerIsolated() {
        panel = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("artificial_sky_panel"),
                new PanelBlock(Block.Properties.of().strength(3).lightLevel(s -> s.getValue(LIT) ? s.getValue(SKY).emission : 0)));
        cable = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("sky_panel_cable"), new CableBlock(Block.Properties.of().strength(2)));
        receiver = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("gravity_panel_receiver"),
                new ReceiverBlock(Block.Properties.of().strength(4)));
        panelType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("artificial_sky_panel"),
                FabricBlockEntityTypeBuilder.create(Panel::new, panel).build());
        receiverType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("gravity_panel_receiver"),
                FabricBlockEntityTypeBuilder.create(Receiver::new, receiver).build());
        EnergyStorage.SIDED.registerForBlockEntity((entity, side) -> entity.inbox, receiverType);
    }

    static final class PanelBlock extends BaseEntityBlock {
        PanelBlock(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN).setValue(SKY, Sky.DAWN).setValue(LIT, false));
        }
        @Override protected MapCodec<PanelBlock> codec() { return simpleCodec(PanelBlock::new); }
        @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, SKY, LIT); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getClickedFace());
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState s) { return new Panel(pos, s); }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            joinSkies(level, pos, placer, 1);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (!player.getMainHandItem().isEmpty() || !player.mayBuild() || !level.mayInteract(player, pos)
                    || ShieldTower.locked(level, pos, player)) return InteractionResult.PASS;
            if (level instanceof ServerLevel server) {
                ArtificialSkySurface.change(server, pos, p -> accessible(server, p, player),
                        s.cycle(SKY).getValue(SKY), MAX_ISOLATED_NODES);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l instanceof ServerLevel ? createTickerHelper(t, panelType, (level, p, state, e) -> e.expire(level, p, state)) : null;
        }
    }

    private static boolean accessible(ServerLevel level, BlockPos pos, Player player) {
        return player.mayBuild() && level.mayInteract(player, pos) && !ShieldTower.locked(level, pos, player);
    }

    private static void joinSkies(Level level, BlockPos pos, LivingEntity placer, int minimumLinks) {
        // Non-player edits have no principal to authorize updates to neighboring machines.
        if (!(level instanceof ServerLevel server) || !(placer instanceof Player player)) return;
        int links = 0;
        for (var side : Direction.values()) {
            var next = pos.relative(side);
            if (!server.isLoaded(next)) continue;
            var state = server.getBlockState(next);
            if (state.is(cable) || minimumLinks == 2 && state.is(panel)) links++;
        }
        if (links >= minimumLinks) {
            ArtificialSkySurface.change(server, pos, p -> accessible(server, p, player), null, MAX_ISOLATED_NODES);
        }
    }

    static final class CableBlock extends Block {
        CableBlock(Properties properties) { super(properties); }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            joinSkies(level, pos, placer, 2);
        }
    }

    static final class ReceiverBlock extends BaseEntityBlock {
        ReceiverBlock(Properties p) { super(p); }
        @Override protected MapCodec<ReceiverBlock> codec() { return simpleCodec(ReceiverBlock::new); }
        @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState s) { return new Receiver(pos, s); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l instanceof ServerLevel server ? createTickerHelper(t, receiverType, (level, p, state, e) -> e.distribute(server)) : null;
        }
    }

    static final class Panel extends BlockEntity {
        private long paid = Long.MIN_VALUE;
        Panel(BlockPos pos, BlockState state) { super(panelType, pos, state); }

        @Override protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            paid = Long.MIN_VALUE;
        }

        void setLit(Level level, BlockPos pos, boolean lit) {
            BlockState state = getBlockState();
            if (state.getValue(LIT) != lit) level.setBlock(pos, state.setValue(LIT, lit), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        void expire(Level level, BlockPos pos, BlockState state) {
            if (state.getValue(LIT) && paid < level.getGameTime() - 1) setLit(level, pos, false);
        }
    }

    static final class Receiver extends BlockEntity {
        private long spent;
        private List<BlockPos> prior = List.of();
        private long want;
        final SimpleEnergyStorage inbox = new SimpleEnergyStorage(MAX_ISOLATED_NODES * ArtificialSkyPower.FE_PER_PANEL,
                MAX_ISOLATED_NODES * ArtificialSkyPower.FE_PER_PANEL, 0) {
            @Override public long insert(long amount, net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx) {
                return super.insert(Math.min(amount, Math.max(0, want - this.amount)), tx);
            }
            @Override protected void onFinalCommit() { setChanged(); }
        };

        Receiver(BlockPos pos, BlockState s) { super(receiverType, pos, s); }

        void distribute(ServerLevel level) {
            var area = new ArtificialSkyPower.Area() {
                @Override public BlockState loaded(BlockPos p) { return level.isLoaded(p) ? level.getBlockState(p) : null; }
                @Override public ArtificialSkyPower.Kind kind(BlockState state) {
                    if (state.is(panel)) return ArtificialSkyPower.Kind.PANEL;
                    if (state.is(cable)) return ArtificialSkyPower.Kind.CABLE;
                    if (state.is(receiver)) return ArtificialSkyPower.Kind.RECEIVER;
                    return ArtificialSkyPower.Kind.NONE;
                }
                @Override public void powered(BlockPos p, boolean on) {
                    if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof Panel target)) return;
                    if (on) target.paid = level.getGameTime();
                    if (on || target.paid < level.getGameTime() - 1) target.setLit(level, p, on);
                }
            };
            var network = ArtificialSkyPower.discover(area, worldPosition, MAX_ISOLATED_NODES);
            want = network.complete() ? network.panels().size() * ArtificialSkyPower.FE_PER_PANEL : 0;
            spent = ArtificialSkyPower.tick(area, network, prior, inbox.amount);
            if (spent > 0) {
                // Fabric sources commit insertion before this tick can recheck the graph.
                // Keep the accepted remainder; never discard partial or detached credit.
                inbox.amount -= spent;
                setChanged();
            }
            prior = network.panels();
        }

        @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (inbox.amount > 0) tag.putLong("SkyPendingFe", inbox.amount);
        }

        @Override protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            inbox.amount = Math.clamp(tag.getLong("SkyPendingFe"), 0, inbox.capacity);
            spent = want = 0;
            prior = List.of();
        }

        long spentLastTick() { return spent; }
    }
}
