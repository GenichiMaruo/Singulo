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
import net.minecraft.world.InteractionHand;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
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
    void confineTerrainTo(Set<BlockPos> cells) {
        if (fuse != IDLE) throw new IllegalStateException("Charge already armed");
        terrainCells = cells.stream().map(BlockPos::immutable).collect(java.util.stream.Collectors.toUnmodifiableSet());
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

    private boolean canOperate(Player actor) {
        return level instanceof ServerLevel server && actor.level() == server && actor.isAlive()
                && !actor.isSpectator() && actor.getAbilities().mayBuild
                && server.hasChunkAt(worldPosition) && server.getBlockEntity(worldPosition) == this
                && actor.canInteractWithBlock(worldPosition, 1.0) && server.mayInteract(actor, worldPosition)
                && mayUse(actor);
    }

    // Button numbering mirrors the original screen. The screen is not yet registered on Fabric.
    boolean applyControl(Player actor, int button) {
        if (!canOperate(actor)) return false;
        if (button == 1) {
            if (fuse == IDLE) return false;
            disarm();
            return true;
        }
        if (fuse != IDLE) return false;
        return switch (button) {
            case 0 -> { arm(); yield true; }
            case 2, 3, 4, 5 -> {
                setSeconds(seconds + switch (button) {
                    case 2 -> -10;
                    case 3 -> -1;
                    case 4 -> 1;
                    default -> 10;
                });
                yield true;
            }
            case 6 -> toggleSilent(actor);
            case 7 -> toggleGuarded(actor);
            default -> false;
        };
    }

    // Test the player-side transfer contract without conflating it with the sided automation rules.
    int loadFromHand(Player actor, InteractionHand hand) {
        if (!canOperate(actor) || fuse != IDLE) return 0;
        ItemStack held = actor.getItemInHand(hand);
        if (!held.is(pelletItem())) return 0;
        try (var tx = Transaction.openOuter()) {
            int accepted = (int) pellets.insert(ItemVariant.of(held), held.getCount(), tx);
            if (accepted > 0) {
                tx.commit();
                held.shrink(accepted);
            }
            return accepted;
        }
    }

    int unloadToEmptyHand(Player actor, InteractionHand hand) {
        if (!canOperate(actor) || fuse != IDLE || !actor.getItemInHand(hand).isEmpty()) return 0;
        ItemVariant resource = pellets.getResource();
        if (resource.isBlank()) return 0;
        try (var tx = Transaction.openOuter()) {
            int extracted = (int) pellets.extractForPlayer(resource, resource.toStack(1).getMaxStackSize(), tx);
            if (extracted > 0) {
                ItemStack output = resource.toStack(extracted);
                tx.commit();
                actor.setItemInHand(hand, output);
            }
            return extracted;
        }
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
        long extractForPlayer(ItemVariant resource, long count, TransactionContext tx) {
            return super.extract(resource, count, tx);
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
                arm();
            }
        }
    }

    private void arm() {
        if (fuse == IDLE && level instanceof ServerLevel) changeFuse(seconds * 20);
    }

    void disarm() {
        if (fuse != IDLE && level instanceof ServerLevel) {
            changeFuse(IDLE);
        }
    }

    private void changeFuse(int next) {
        fuse = next;
        setChanged();
        level.setBlock(worldPosition, getBlockState().setValue(PlacedChargeFixtureBlock.LIT, next != IDLE), Block.UPDATE_ALL);
    }

    static void tick(Level level, BlockPos pos, BlockState state, PlacedChargeFixtureEntity charge) {
        if (charge.fuse > 0) {
            charge.fuse--;
            charge.setChanged();
        } else if (charge.fuse == 0 && !charge.terrainCells.isEmpty() && level instanceof ServerLevel server) {
            charge.handoffTerrain(server);
        }
    }

    private void handoffTerrain(ServerLevel level) {
        var driver = new PlacedChargeTerrainDriver(PlacedChargeGameTestRegistration.DRIVER, level);
        driver.configure(worldPosition, (int) pellets.getAmount(), terrainCells);
        // Only turn over terrain work once both the entity and block removal succeed.
        if (!level.addFreshEntity(driver)) return;
        if (!level.removeBlock(worldPosition, false)) driver.discard();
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
