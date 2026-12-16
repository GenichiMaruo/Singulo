package io.github.genichimaruo.singulo.construction;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Fixed owner and card per live scan. Only a fully read blueprint replaces the previous record. */
public final class ConstructionScannerBlockEntity extends BlockEntity implements net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory<BlockPos> {
    static final int FE_PER_CELL = 10, TICKS_PER_LAYER = 10, CAPACITY = 500_000, RECEIVE = 32_000;

    private final BiPredicate<ServerLevel, Player> permission;
    private final net.minecraft.world.inventory.MenuType<ConstructionScannerMenu> menu;
    private final Port power = new Port();
    private ItemStack card = ItemStack.EMPTY;
    @Nullable private Session session;
    private int ticks;
    private long started;

    private record Session(UUID owner, ItemStack card, ItemStack before, RecordedStructure.Scan scan, int layerCost) {}

    ConstructionScannerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state,
                                   BiPredicate<ServerLevel, Player> permission, net.minecraft.world.inventory.MenuType<ConstructionScannerMenu> menu) {
        super(type, pos, state);
        this.permission = permission;
        this.menu = menu;
    }

    @Override public BlockPos getScreenOpeningData(net.minecraft.server.level.ServerPlayer player) { return worldPosition; }

    @Override public net.minecraft.network.chat.Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override public ConstructionScannerMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inventory, Player player) {
        return allowed(player) ? new ConstructionScannerMenu(menu, id, inventory, this) : null;
    }

    EnergyStorage power() { return power; }
    boolean busy() { return session != null; }
    ItemStack cardCopy() { return card.copy(); }

    ItemStack menuCard() { return card; }
    boolean mayChangeCard(Player actor) { return allowed(actor) && !busy(); }

    void setMenuCard(Player actor, ItemStack stack) {
        if (!mayChangeCard(actor) || (!stack.isEmpty() && (stack.getCount() != 1
                || !(stack.getItem() instanceof ConstructionBlueprintItem)))) return;
        card = stack.isEmpty() ? ItemStack.EMPTY : stack;
        setChanged();
    }

    int scanTicks() { return session == null ? 0 : ticks; }
    int scanTotalTicks() { return session == null ? 0 : layers(session.scan()) * TICKS_PER_LAYER; }
    boolean scansFor(Player actor) { return session != null && session.owner().equals(actor.getUUID()); }

    int scanCost() {
        if (session != null) return session.layerCost() * layers(session.scan());
        var a = card.get(ConstructionComponents.CORNER);
        var b = card.get(ConstructionComponents.END);
        if (a == null || b == null || level == null || !level.dimension().equals(a.dimension())
                || !level.dimension().equals(b.dimension())) return 0;
        try {
            RecordedStructure.validateBounds(a.pos(), b.pos());
            var min = BlockPos.min(a.pos(), b.pos());
            var max = BlockPos.max(a.pos(), b.pos());
            return (max.getX()-min.getX()+1) * (max.getY()-min.getY()+1) * (max.getZ()-min.getZ()+1) * FE_PER_CELL;
        } catch (RecordedStructure.Invalid invalid) { return 0; }
    }

    private static int layers(RecordedStructure.Scan scan) { return scan.max.getY() - scan.min.getY() + 1; }

    boolean insert(Player actor, ItemStack source) {
        if (!allowed(actor) || busy() || !card.isEmpty() || !(source.getItem() instanceof ConstructionBlueprintItem)
                || source.isEmpty()) return false;
        card = source.split(1);
        setChanged();
        return true;
    }

    ItemStack take(Player actor) {
        if (!allowed(actor) || busy()) return ItemStack.EMPTY;
        var output = card;
        card = ItemStack.EMPTY;
        setChanged();
        return output;
    }

    boolean allowed(Player actor) {
        return level instanceof ServerLevel server && actor.level() == server && !isRemoved() && actor.isAlive()
                && !actor.isSpectator() && actor.distanceToSqr(worldPosition.getCenter()) <= 64
                && server.getPlayerByUUID(actor.getUUID()) == actor && server.isLoaded(worldPosition)
                && server.getBlockEntity(worldPosition) == this && server.mayInteract(actor, worldPosition)
                && permission.test(server, actor);
    }

    boolean start(Player actor) {
        if (!allowed(actor) || busy() || card.getCount() != 1 || !(card.getItem() instanceof ConstructionBlueprintItem)) return false;
        var server = (ServerLevel) level;
        var a = card.get(ConstructionComponents.CORNER);
        var b = card.get(ConstructionComponents.END);
        if (a == null || b == null || !server.dimension().equals(a.dimension()) || !server.dimension().equals(b.dimension())) return false;
        var back = card.getOrDefault(ConstructionComponents.BACK, actor.getDirection());
        try {
            var scan = new RecordedStructure.Scan(a.pos(), b.pos(), back.getAxis().isHorizontal() ? back : actor.getDirection());
            if (!validPosition(worldPosition, scan.min, scan.max)) return false;
            int layerCost = (scan.max.getX() - scan.min.getX() + 1) * (scan.max.getZ() - scan.min.getZ() + 1) * FE_PER_CELL;
            if (power.getAmount() < layerCost * (scan.max.getY() - scan.min.getY() + 1)) return false;
            session = new Session(actor.getUUID(), card, card.copy(), scan, layerCost);
        } catch (RecordedStructure.Invalid invalid) {
            return false;
        }
        ticks = 0;
        started = server.getGameTime();
        sync(server);
        return true;
    }

    static boolean validPosition(BlockPos scanner, BlockPos min, BlockPos max) {
        double distanceSq = scanner.distToLowCornerSqr(
                Mth.clamp(scanner.getX(), min.getX(), max.getX()),
                Mth.clamp(scanner.getY(), min.getY(), max.getY()),
                Mth.clamp(scanner.getZ(), min.getZ(), max.getZ()));
        return distanceSq >= 1 && distanceSq <= 4;
    }

    boolean cancel(Player actor) {
        if (session == null || !session.owner().equals(actor.getUUID()) || !allowed(actor)) return false;
        stop((ServerLevel) level);
        return true;
    }

    void tick(ServerLevel server) {
        var job = session;
        if (job == null) return;
        var actor = server.getPlayerByUUID(job.owner());
        if (actor == null || !allowed(actor) || card != job.card() || !ItemStack.matches(card, job.before())) {
            stop(server);
            return;
        }
        if (++ticks % TICKS_PER_LAYER != 0) return;
        if (!validPosition(worldPosition, job.scan().min, job.scan().max) || power.getAmount() < job.layerCost()) {
            stop(server);
            return;
        }
        try {
            var result = job.scan().readLayer(server);
            power.pay(job.layerCost());
            if (result == null) return;
            BlueprintSelection.finish(card, result);
            setChanged();
        } catch (RecordedStructure.Invalid invalid) {
            // Scanner diagnostics/menu will map this exception to the original visible reason.
        }
        stop(server);
    }

    private void stop(ServerLevel server) {
        session = null;
        sync(server);
    }

    private void sync(ServerLevel server) {
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (session != null) {
            tag.putLong("scanMin", session.scan().min.asLong());
            tag.putLong("scanMax", session.scan().max.asLong());
            tag.putLong("started", started);
        }
        tag.putBoolean("scanning", session != null);
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        var inventory = new CompoundTag();
        inventory.putInt("Size", 1);
        var items = new ListTag();
        if (!card.isEmpty()) {
            var item = (CompoundTag) card.save(registries);
            item.putInt("Slot", 0);
            items.add(item);
        }
        inventory.put("Items", items);
        tag.put("inventory", inventory);
        tag.putInt("energy", (int) power.getAmount());
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // Live job snapshots are deliberately transient, as in v0.29.0. Paid energy remains paid.
        session = null;
        ticks = 0;
        card = ItemStack.EMPTY;
        for (Tag item : tag.getCompound("inventory").getList("Items", Tag.TAG_COMPOUND)) {
            if (item instanceof CompoundTag entry && entry.getInt("Slot") == 0) {
                var saved = ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY);
                if (saved.getItem() instanceof ConstructionBlueprintItem && saved.getCount() == 1) card = saved;
                break;
            }
        }
        power.restore(tag.getInt("energy"));
    }

    private final class Port extends SimpleEnergyStorage {
        Port() { super(CAPACITY, RECEIVE, 0); }
        @Override protected void onFinalCommit() { setChanged(); }
        void pay(int amount) { this.amount -= amount; setChanged(); }
        void restore(int amount) { this.amount = Math.max(0, amount); }
    }
}
