package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A real ticking fuse in the test mod; terrain work requires an explicit fixture scope. */
final class PlacedChargeFixtureEntity extends BlockEntity {
    static final int DEFAULT_SECONDS = 10, MAX_SECONDS = 300, IDLE = -1;
    private int seconds = DEFAULT_SECONDS, fuse = IDLE;
    private boolean powered, silent, guarded;
    private final Pellets pellets = new Pellets();
    private UUID owner;
    private Set<BlockPos> terrainCells = Set.of();
    private PlacedChargeTerrain.Phase phase;
    private PlacedChargeTerrain.TerrainScan scan;
    private PlacedChargeTerrain.Wave wave;

    void confineTerrainTo(Set<BlockPos> cells) {
        if (fuse != IDLE || phase != null) throw new IllegalStateException("Charge already armed");
        terrainCells = Set.copyOf(cells);
    }

    private void resetTerrain() {
        phase = null;
        scan = null;
        wave = null;
    }

    PlacedChargeFixtureEntity(BlockPos pos, BlockState state) {
        super(PlacedChargeGameTestRegistration.TYPE, pos, state);
    }

    int fuse() {
        return fuse;
    }

    void capturePlacement(boolean signal, UUID placer) {
        powered = signal;
        owner = placer;
        setChanged();
    }

    private static Item pelletItem() {
        return BuiltInRegistries.ITEM.get(SinguloFabric.id("mass_pellet"));
    }

    boolean guarded() {
        return guarded && owner != null;
    }

    boolean mayUse(Player player) {
        return !guarded() || player.getUUID().equals(owner);
    }

    boolean toggleGuarded(Player player) {
        UUID actor = player.getUUID();
        if (fuse != IDLE || !(level instanceof ServerLevel) || owner != null && !owner.equals(actor)) {
            return false;
        }
        guarded = !guarded();
        owner = actor;
        setChanged();
        return true;
    }

    boolean toggleSilent(Player player) {
        if (fuse != IDLE || !(level instanceof ServerLevel) || !mayUse(player)) return false;
        silent = !silent;
        setChanged();
        return true;
    }

    SingleVariantStorage<ItemVariant> pellets() {
        return pellets;
    }

    private final class Pellets extends SingleVariantStorage<ItemVariant> {
        @Override protected ItemVariant getBlankVariant() { return ItemVariant.blank(); }
        @Override protected long getCapacity(ItemVariant resource) {
            return !resource.isBlank() && resource.getItem() == pelletItem() ? ChargeYield.MAX_PELLETS : 0;
        }
        @Override public long insert(ItemVariant resource, long count, TransactionContext tx) {
            return fuse == IDLE && level instanceof ServerLevel ? super.insert(resource, count, tx) : 0;
        }
        @Override public long extract(ItemVariant resource, long count, TransactionContext tx) {
            return fuse == IDLE && !guarded() && level instanceof ServerLevel ? super.extract(resource, count, tx) : 0;
        }
        @Override protected void onFinalCommit() { setChanged(); }

        void restore(CompoundTag tag, HolderLookup.Provider registries) {
            amount = Math.clamp(tag.getInt("pellets"), 0, ChargeYield.MAX_PELLETS);
            ItemStack stack = amount == 0 ? ItemStack.EMPTY : ItemStack.parseOptional(registries, tag.getCompound("pelletStack"));
            if (amount > 0 && !stack.is(pelletItem())) stack = new ItemStack(pelletItem());
            variant = ItemVariant.of(stack);
        }

        void save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putInt("pellets", (int) amount);
            if (amount > 0) {
                var stack = variant.toStack((int) amount);
                if (!stack.getComponentsPatch().isEmpty()) tag.put("pelletStack", stack.save(registries));
            }
        }
    }

    void setSeconds(int value) {
        if (fuse == IDLE && level instanceof ServerLevel) {
            seconds = Math.clamp(value, 0, MAX_SECONDS);
            setChanged();
        }
    }

    void onSignal(boolean signal) {
        if (signal != powered && level instanceof ServerLevel) {
            powered = signal;
            setChanged();
            if (signal && fuse == IDLE) {
                changeFuse(seconds * 20);
            }
        }
    }

    void disarm() {
        if (fuse != IDLE && level instanceof ServerLevel) {
            changeFuse(IDLE);
        }
    }

    private void changeFuse(int next) {
        fuse = next;
        if (next == IDLE) resetTerrain();
        setChanged();
        level.setBlock(worldPosition, getBlockState().setValue(PlacedChargeFixtureBlock.LIT, next != IDLE), Block.UPDATE_ALL);
    }

    static void tick(Level level, BlockPos pos, BlockState state, PlacedChargeFixtureEntity charge) {
        if (charge.fuse > 0) {
            charge.fuse--;
            charge.setChanged();
        } else if (charge.fuse == 0 && !charge.terrainCells.isEmpty() && level instanceof ServerLevel server) {
            charge.advanceTerrain(server);
        }
    }

    private void advanceTerrain(ServerLevel server) {
        if (phase == null) phase = PlacedChargeTerrain.Phase.SWALLOW;
        int count = (int) pellets.getAmount();
        long deadline = System.nanoTime() + 1_000_000L;
        if (wave == null) {
            if (scan == null) scan = new PlacedChargeTerrain.TerrainScan(server, worldPosition.getCenter(), count,
                    phase, pos -> !pos.equals(worldPosition) && terrainCells.contains(pos));
            if (!scan.advance(256, deadline)) return;
            // Only copy fixture positions; no final whole-plan allocation in the ticking path.
            wave = new PlacedChargeTerrain.Wave(server, scan.result(), count, phase);
            scan = null;
            return;
        }
        if (!wave.advance(pos -> !pos.equals(worldPosition) && terrainCells.contains(pos), deadline)) return;
        wave = null;
        if (phase == PlacedChargeTerrain.Phase.SWALLOW) {
            phase = PlacedChargeTerrain.Phase.FINAL_WAVE;
        } else {
            // The test block is the scheduler; production removes the source on expiry and
            // lets the black-hole entity drive the waves. That entity is not registered here.
            server.removeBlock(worldPosition, false);
            terrainCells = Set.of();
            resetTerrain();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("seconds", seconds);
        tag.putInt("fuse", fuse);
        tag.putBoolean("powered", powered);
        tag.putBoolean("silent", silent);
        tag.putBoolean("guarded", guarded);
        pellets.save(tag, registries);
        if (owner != null) tag.putUUID("owner", owner);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        seconds = tag.contains("seconds") ? Math.clamp(tag.getInt("seconds"), 0, MAX_SECONDS) : DEFAULT_SECONDS;
        fuse = tag.contains("fuse") ? Math.clamp(tag.getInt("fuse"), IDLE, MAX_SECONDS * 20) : IDLE;
        powered = tag.getBoolean("powered");
        silent = tag.getBoolean("silent");
        guarded = tag.getBoolean("guarded");
        pellets.restore(tag, registries);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }
}
