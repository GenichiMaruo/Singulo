package io.github.genichimaruo.singulo.sky;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.fabric.ShieldTower;
import io.github.genichimaruo.singulo.gravity.GravityPanelBlock;
import io.github.genichimaruo.singulo.gravity.ZeroGravity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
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

/** Receiver and zero-gravity field shared by normal worlds and the isolated sky profile. */
public final class ArtificialSkyBlocks {
    static final int MAX_ISOLATED_NODES = 4096;
    static final EnumProperty<Sky> SKY = EnumProperty.create("sky", Sky.class);
    static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = BlockStateProperties.FACING;
    static final net.minecraft.world.level.block.state.properties.BooleanProperty LIT = BlockStateProperties.LIT;
    static GravityPanelBlock zero;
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

    public static boolean hasIsolatedSkyPanels() { return panel != null; }

    static void registerIsolated() {
        panel = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("artificial_sky_panel"),
                new PanelBlock(Block.Properties.of().strength(3).lightLevel(s -> s.getValue(LIT) ? s.getValue(SKY).emission : 0)));
        cable = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("sky_panel_cable"), new CableBlock(Block.Properties.of().strength(2)));
        panelType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("artificial_sky_panel"),
                FabricBlockEntityTypeBuilder.create(Panel::new, panel).build());
    }

    public static void registerGravity(java.util.List<Item> items) {
        zero = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("zero_gravity_block"),
                new GravityPanelBlock(Block.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                        .strength(4.0F, 12.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)));
        receiver = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("gravity_panel_receiver"),
                new ReceiverBlock(Block.Properties.of().mapColor(MapColor.SNOW).strength(3.5F, 6.0F)
                        .requiresCorrectToolForDrops().sound(SoundType.METAL).lightLevel(s -> s.getValue(LIT) ? 7 : 0)));
        receiverType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("gravity_panel_receiver"),
                FabricBlockEntityTypeBuilder.create(Receiver::new, receiver).build());
        for (Block block : List.of(zero, receiver)) {
            items.add(Registry.register(BuiltInRegistries.ITEM, BuiltInRegistries.BLOCK.getKey(block),
                    new BlockItem(block, new Item.Properties())));
        }
        EnergyStorage.SIDED.registerForBlockEntity((entity, side) -> entity.inbox, receiverType);
        ServerWorldEvents.UNLOAD.register((server, level) -> {
            ZeroGravity.forgetLevel(level);
            RayleighSky.forgetLevel(level);
            REVISIONS.remove(level);
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            for (var be : chunk.getBlockEntities().values()) {
                if (be instanceof Receiver r) r.detach(level);
                if (be instanceof Panel) RayleighSky.unregister(level, be.getBlockPos());
            }
            RayleighSky.chunkChanged(level, chunk.getPos());
            ZeroGravity.forgetChunk(level, chunk.getPos());
            changed(level);
        });
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            changed(level);
            for (var be : chunk.getBlockEntities().values()) {
                if (be instanceof Panel) RayleighSky.update(level, be.getBlockPos(), be.getBlockState());
            }
            RayleighSky.chunkChanged(level, chunk.getPos());
            for (int index = 0; index < chunk.getSections().length; index++) {
                var section = chunk.getSection(index);
                if (!section.maybeHas(state -> state.is(zero) && state.getValue(GravityPanelBlock.POWERED))) continue;
                var origin = new BlockPos(chunk.getPos().getMinBlockX(), chunk.getMinBuildHeight() + 16 * index,
                        chunk.getPos().getMinBlockZ());
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    var state = section.getBlockState(x, y, z);
                    if (state.is(zero) && state.getValue(GravityPanelBlock.POWERED))
                        level.scheduleTick(origin.offset(x, y, z), zero, 2);
                }
            }
        });
    }

    private static final java.util.Map<Level, Long> REVISIONS = new java.util.WeakHashMap<>();
    public static void changed(Level level) {
        if (level instanceof ServerLevel) REVISIONS.merge(level, 1L, Long::sum);
    }

    static final class PanelBlock extends BaseEntityBlock {
        PanelBlock(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN).setValue(SKY, Sky.DAWN).setValue(LIT, false));
        }
        @Override protected void onPlace(BlockState s, Level level, BlockPos p, BlockState old, boolean moving) {
            super.onPlace(s, level, p, old, moving);
            if (!old.is(this)) changed(level);
            RayleighSky.update(level, p, s);
        }
        @Override protected void onRemove(BlockState s, Level level, BlockPos p, BlockState replacement, boolean moving) {
            if (!replacement.is(this)) {
                RayleighSky.unregister(level, p);
                changed(level);
            }
            super.onRemove(s, level, p, replacement, moving);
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
        @Override protected void onPlace(BlockState s, Level level, BlockPos p, BlockState old, boolean moving) {
            super.onPlace(s, level, p, old, moving);
            if (!old.is(this)) changed(level);
        }
        @Override protected void onRemove(BlockState s, Level level, BlockPos p, BlockState replacement, boolean moving) {
            if (!replacement.is(this)) {
                changed(level);
            }
            super.onRemove(s, level, p, replacement, moving);
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            joinSkies(level, pos, placer, 2);
        }
    }

    static final class ReceiverBlock extends BaseEntityBlock {
        ReceiverBlock(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(LIT); }
        @Override protected void onPlace(BlockState s, Level level, BlockPos p, BlockState old, boolean moving) {
            super.onPlace(s, level, p, old, moving);
            if (!old.is(this)) changed(level);
        }
        @Override protected void onRemove(BlockState s, Level level, BlockPos p, BlockState replacement, boolean moving) {
            if (!replacement.is(this)) {
                if (level instanceof ServerLevel server && level.getBlockEntity(p) instanceof Receiver r)
                    r.detach(server);
                changed(level);
            }
            super.onRemove(s, level, p, replacement, moving);
        }

        @Override protected MapCodec<ReceiverBlock> codec() { return simpleCodec(ReceiverBlock::new); }
        @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState s) { return new Receiver(pos, s); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l instanceof ServerLevel server ? createTickerHelper(t, receiverType, (level, p, state, e) -> e.distribute(server)) : null;
        }
    }

    static final class Panel extends BlockEntity {
        @Override public void setBlockState(BlockState state) {
            var old = getBlockState();
            super.setBlockState(state);
            if (level != null && old != state) RayleighSky.update(level, worldPosition, state);
        }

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
        private long revision = -1;
        private ArtificialSkyPower.Discovery network = new ArtificialSkyPower.Discovery(List.of(), false);
        final SimpleEnergyStorage inbox = new SimpleEnergyStorage(MAX_ISOLATED_NODES * ZeroGravity.BASE_COST,
                MAX_ISOLATED_NODES * ZeroGravity.BASE_COST, 0) {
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
                    if (state.is(zero)) return ArtificialSkyPower.Kind.ZERO;
                    if (panel != null && state.is(panel)) return ArtificialSkyPower.Kind.PANEL;
                    if (cable != null && state.is(cable)) return ArtificialSkyPower.Kind.CABLE;
                    if (state.is(receiver)) return ArtificialSkyPower.Kind.RECEIVER;
                    return ArtificialSkyPower.Kind.NONE;
                }
                @Override public void powered(BlockPos p, boolean on) {
                    if (!level.isLoaded(p)) return;
                    var state = level.getBlockState(p);
                    if (state.is(zero)) {
                        if (on) ZeroGravity.put(level, p, ZeroGravity.DEFAULT_HEIGHT);
                        else ZeroGravity.remove(level, p);
                        if (state.getValue(GravityPanelBlock.POWERED) != on)
                            level.setBlock(p, state.setValue(GravityPanelBlock.POWERED, on), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        return;
                    }
                    if (!(level.getBlockEntity(p) instanceof Panel target)) return;
                    if (on) target.paid = level.getGameTime();
                    if (on || target.paid < level.getGameTime() - 1) target.setLit(level, p, on);
                }
            };
            long generation = REVISIONS.getOrDefault(level, 0L);
            if (generation != revision) {
                revision = generation;
                network = ArtificialSkyPower.discover(area, worldPosition, MAX_ISOLATED_NODES);
                want = network.complete() ? network.panels().stream().mapToLong(p -> ArtificialSkyPower.cost(area, p)).sum() : 0;
            }
            spent = ArtificialSkyPower.tick(area, network, prior, inbox.amount);
            if (spent > 0) {
                // Fabric sources commit insertion before this tick can recheck the graph.
                // Keep the accepted remainder; never discard partial or detached credit.
                inbox.amount -= spent;
                setChanged();
            }
            prior = network.panels();
            var state = getBlockState();
            boolean lit = spent > 0;
            if (state.is(receiver) && state.getValue(LIT) != lit)
                level.setBlock(worldPosition, state.setValue(LIT, lit), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (inbox.amount > 0) tag.putLong("SkyPendingFe", inbox.amount);
        }

        @Override protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            inbox.amount = Math.clamp(tag.getLong("SkyPendingFe"), 0, inbox.capacity);
            spent = want = 0;
            revision = -1;
            prior = List.of();
        }

        void detach(ServerLevel level) {
            for (var pos : prior) {
                ZeroGravity.remove(level, pos);
                if (!level.isLoaded(pos)) continue;
                var state = level.getBlockState(pos);
                if (state.is(zero) && state.getValue(GravityPanelBlock.POWERED))
                    level.setBlock(pos, state.setValue(GravityPanelBlock.POWERED, false), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }

        long spentLastTick() { return spent; }
    }
}
