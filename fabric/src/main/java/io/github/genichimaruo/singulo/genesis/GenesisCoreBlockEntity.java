package io.github.genichimaruo.singulo.genesis;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import team.reborn.energy.api.EnergyStorage;

/** v0.30.1 server-side first seed, unshielded stabilization and birth. Only the GameTest initializer registers these IDs. */
public final class GenesisCoreBlockEntity extends BlockEntity {
    static final int UNFORMED = 0, CRADLE = 1, KINDLING = 2, STABILIZING = 3, BIRTH = 4, COMPLETE = 5;
    private static final int STABILIZE_TICKS = 4800, SURGE_WARN = 80, SURGE_ACTIVE = 200;
    private static final int BIRTH_SKY = 420, BIRTH_TICKS = 600;
    private static final long UPKEEP = 100_000_000L;
    static final long SEED_ENERGY = 1_500_000_000_000L, MAX_INPUT = 1_000_000_000L;
    private static final List<BlockPos> FRAMES = List.of(
            new BlockPos(3, 0, 0), new BlockPos(-3, 0, 0), new BlockPos(0, 0, 3), new BlockPos(0, 0, -3),
            new BlockPos(2, 0, 2), new BlockPos(2, 0, -2), new BlockPos(-2, 0, 2), new BlockPos(-2, 0, -2));
    static CoreBlock core;
    static Block frame, pylon;
    static Item seed;
    private static BlockEntityType<GenesisCoreBlockEntity> type;

    private final Input input = new Input();
    private int stage, surgeTicks, nextSurge = 700, nextEvent = 500;
    private int birthTicks, galaxyTraits;
    private long nextCheck, buffer, galaxySeed;
    private double charge, intake, progress;
    private float instability;
    private boolean formed, manualStop, feeding = true;
    // Preserve the other original phase fields without driving those phases.
    private CompoundTag later = initialState();

    private GenesisCoreBlockEntity(BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    private static CompoundTag initialState() {
        var later = new CompoundTag();
        later.putBoolean("reborn", false);
        later.putDouble("synth", 0);
        return later;
    }

    static void registerIsolated() {
        frame = part("genesis_frame");
        pylon = part("genesis_pylon");
        var id = SinguloFabric.id("genesis_core");
        core = Registry.register(BuiltInRegistries.BLOCK, id, new CoreBlock(BlockBehaviour.Properties.of()
                .strength(8, 1200).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(core, new Item.Properties()));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(GenesisCoreBlockEntity::new, core).build());
        seed = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("primordial_seed"),
                new SinguloItem(new Item.Properties().rarity(Rarity.EPIC), 5, false));
        EnergyStorage.SIDED.registerForBlockEntity((be, side) -> be.input, type);
    }

    private static Block part(String name) {
        var id = SinguloFabric.id(name);
        var block = Registry.register(BuiltInRegistries.BLOCK, id, new Block(BlockBehaviour.Properties.of()
                .strength(5, 12).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK)));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
        return block;
    }

    private boolean checkShape(Level world) {
        for (BlockPos offset : FRAMES) {
            var pos = worldPosition.offset(offset);
            if (!world.isLoaded(pos) || !world.getBlockState(pos).is(frame)) return false;
            if (offset.getX() == 0 || offset.getZ() == 0) continue;
            for (int y = 1; y <= 3; ++y) {
                var above = pos.above(y);
                if (!world.isLoaded(above) || !world.getBlockState(above).is(pylon)) return false;
            }
        }
        return true;
    }

    private void tick(Level world) {
        if (world.getGameTime() >= nextCheck) {
            nextCheck = world.getGameTime() + 40;
            boolean now = checkShape(world);
            if (formed != now) {
                formed = now;
                if (formed && stage == UNFORMED) stage = CRADLE;
                setChanged();
            }
        }
        boolean active = !manualStop && !world.hasNeighborSignal(worldPosition);
        if (feeding != active) {
            feeding = active;
            setChanged();
        }
        long moved = 0;
        if (stage == KINDLING && formed && feeding) {
            // As in v0.30.1, the entire buffer moves, including any final overshoot.
            moved = buffer;
            buffer = 0;
            charge += moved;
            if (charge >= SEED_ENERGY) {
                charge = SEED_ENERGY;
                stage = STABILIZING;
                instability = 0;
                nextSurge = 600;
                setChanged();
            }
        } else if (stage == STABILIZING && formed) {
            moved = stabilize(world);
            setChanged();
        } else if (stage == BIRTH) {
            // Once birth starts, neither formation nor feed gates the clock.
            if (++birthTicks == BIRTH_SKY) GenesisGalaxies.get(world.getServer()).add(galaxySeed, galaxyTraits);
            if (birthTicks >= BIRTH_TICKS) stage = COMPLETE;
            setChanged();
        }
        double previous = intake;
        intake = intake * 0.9 + moved * 0.1;
        if (moved != 0 || previous != intake && world.getGameTime() % 10 == 0) setChanged();
    }

    // v0.30.1 baseline without a shield tower or a time field. An incomplete shape freezes
    // the entire phase. Stopping the feed only closes the inlet and suspends progress.
    private long stabilize(Level world) {
        long used = Math.min(buffer, UPKEEP);
        buffer -= used;
        if (surgeTicks > 0) {
            // Upstream checks after decrement, including the tick that reaches zero.
            if (--surgeTicks <= SURGE_ACTIVE) instability += feeding ? 0.3F : -0.25F;
        } else {
            instability += feeding ? 0.008F : -0.05F;
            if (--nextSurge <= 0) {
                surgeTicks = SURGE_WARN + SURGE_ACTIVE;
                nextSurge = 600 + world.random.nextInt(300);
            }
        }
        instability = Math.clamp(instability, 0F, 100F);
        if (instability >= 100) {
            progress = Math.max(0, progress - STABILIZE_TICKS * 0.25);
            instability = 40;
            surgeTicks = 0;
            nextSurge = 500;
            return used;
        }
        if (feeding && used >= UPKEEP) progress++;
        // Keep the original countdown even though encounter effects are outside this slice.
        if (--nextEvent <= 0) nextEvent = 600 + world.random.nextInt(300);
        if (progress >= STABILIZE_TICKS) {
            progress = STABILIZE_TICKS;
            stage = BIRTH;
            surgeTicks = 0;
            birthTicks = 0;
            galaxySeed = worldPosition.asLong() * 31 + world.getGameTime();
        }
        return used;
    }

    private boolean acceptsFeed() {
        return stage == KINDLING || stage == STABILIZING;
    }

    // Server half of the original switch. No menu in this slice.
    void toggleFeed() {
        if (level == null || level.isClientSide || !acceptsFeed()) return;
        manualStop = !manualStop;
        feeding = !manualStop && !level.hasNeighborSignal(worldPosition);
        setChanged();
    }

    private record Receipt(long stored, long tick, long received) {}

    private final class Input extends SnapshotParticipant<Receipt> implements EnergyStorage {
        private long receivedTick = -1, received;

        @Override public boolean supportsInsertion() {
            return !isRemoved() && acceptsFeed() && formed && feeding;
        }
        @Override public long insert(long amount, TransactionContext tx) {
            if (amount <= 0 || level == null || !supportsInsertion()) return 0;
            long now = level.getGameTime();
            long used = now == receivedTick ? received : 0;
            long accepted = Math.min(amount, Math.min(MAX_INPUT - used, getCapacity() - buffer));
            if (accepted <= 0) return 0;
            updateSnapshots(tx);
            buffer += accepted;
            receivedTick = now;
            received = used + accepted;
            return accepted;
        }
        @Override public boolean supportsExtraction() { return false; }
        @Override public long extract(long amount, TransactionContext tx) { return 0; }
        @Override public long getAmount() { return buffer; }
        @Override public long getCapacity() { return 4 * MAX_INPUT; }
        @Override protected Receipt createSnapshot() { return new Receipt(buffer, receivedTick, received); }
        @Override protected void readSnapshot(Receipt before) {
            buffer = before.stored();
            receivedTick = before.tick();
            received = before.received();
        }
        @Override protected void onFinalCommit() { setChanged(); }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.merge(later);
        tag.putInt("stage", stage);
        tag.putBoolean("formed", formed);
        tag.putLong("buffer", buffer);
        tag.putDouble("intake", intake);
        tag.putDouble("charge", charge);
        tag.putDouble("progress", progress);
        tag.putFloat("instability", instability);
        tag.putInt("surge", surgeTicks);
        tag.putInt("next_surge", nextSurge);
        tag.putInt("next_event", nextEvent);
        tag.putBoolean("manual_stop", manualStop);
        tag.putBoolean("feeding", feeding);
        tag.putInt("birth", birthTicks);
        tag.putLong("galaxy", galaxySeed);
        tag.putInt("galaxy_traits", galaxyTraits);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        stage = tag.getInt("stage");
        formed = tag.getBoolean("formed");
        buffer = tag.getLong("buffer");
        intake = tag.getDouble("intake");
        charge = tag.getDouble("charge");
        progress = tag.getDouble("progress");
        instability = tag.getFloat("instability");
        surgeTicks = tag.getInt("surge");
        nextEvent = tag.contains("next_event") ? tag.getInt("next_event") : 500;
        nextSurge = tag.contains("next_surge") ? tag.getInt("next_surge") : 700;
        manualStop = tag.getBoolean("manual_stop");
        feeding = !tag.contains("feeding") || tag.getBoolean("feeding");
        birthTicks = tag.getInt("birth");
        galaxySeed = tag.getLong("galaxy");
        galaxyTraits = tag.getInt("galaxy_traits");
        later = initialState();
        nextCheck = 0;
        for (String key : List.of("reborn", "synth", "template", "output")) {
            if (tag.contains(key)) later.put(key, tag.get(key).copy());
        }
    }

    static final class CoreBlock extends BaseEntityBlock {
        CoreBlock(Properties properties) { super(properties); }
        @Override protected MapCodec<CoreBlock> codec() { return simpleCodec(CoreBlock::new); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new GenesisCoreBlockEntity(pos, state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
                Level world, BlockState state, BlockEntityType<T> expected) {
            return world.isClientSide ? null : createTickerHelper(expected, type, (level, pos, s, be) -> be.tick(level));
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level world, BlockPos pos,
                                                            Player player, InteractionHand hand, BlockHitResult hit) {
            if (stack.is(seed) && world.getBlockEntity(pos) instanceof GenesisCoreBlockEntity be && be.stage == CRADLE) {
                if (world.isClientSide) return ItemInteractionResult.SUCCESS;
                if (player instanceof ServerPlayer && !player.isSpectator()) {
                    if (be.formed) {
                        if (!player.getAbilities().instabuild) stack.shrink(1);
                        be.stage = KINDLING;
                        be.charge = 0;
                        be.setChanged();
                    }
                    return ItemInteractionResult.CONSUME;
                }
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        @Override protected float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
            if (!player.getAbilities().instabuild && world.getBlockEntity(pos) instanceof GenesisCoreBlockEntity be
                    && be.stage >= KINDLING && be.stage < COMPLETE) return 0;
            return super.getDestroyProgress(state, player, world, pos);
        }
    }
}
