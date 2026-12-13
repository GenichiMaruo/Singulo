package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 原本は装置内に保持し、最後の層が読み終わった時だけ更新する。 */
public final class ConstructionScannerBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements MenuProvider {
    public static final int TICKS_PER_LAYER = 10;
    public static final int FE_PER_CELL = 10, CAPACITY = 500_000;
    private static final int MAX_LAYER_TICKS = 200, BASE_RECEIVE = 32_000;
    // ケーブルが受電口を保持していても、設定変更後は同じ受電口で新しい上限を使う。
    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(CAPACITY, BASE_RECEIVE, 0, this::setChanged) {
        private void updateLimits() {
            int rate = costPerCell();
            resizeCapacity(Math.max(CAPACITY, rate * RecordedStructure.MAX_CELLS));
            setReceiveLimit(Math.max(BASE_RECEIVE, rate * RecordedStructure.MAX_SIDE * RecordedStructure.MAX_SIDE));
        }

        @Override public int getMaxEnergyStored() {
            updateLimits();
            return super.getMaxEnergyStored();
        }

        @Override public int receiveEnergy(int amount, boolean simulate) {
            updateLimits();
            return super.receiveEnergy(amount, simulate);
        }

        @Override public long getCapacityAsLong() {
            updateLimits();
            return super.getCapacityAsLong();
        }

        @Override public int insert(int amount, net.neoforged.neoforge.transfer.transaction.TransactionContext transaction) {
            updateLimits();
            return super.insert(amount, transaction);
        }

        @Override public void setEnergy(int value) {
            updateLimits();
            super.setEnergy(value);
        }
    };
    private final ItemStackHandler inventory = new BlueprintSlot(this::setChanged, this::busy);

    public ItemStackHandler inventory() { return inventory; }
    public SinguloEnergyStorage energy() { return energy; }

    /** 最大体積の見積額・受電・保存・メニュー同期をすべて符号付き int に収める。 */
    private static int costPerCell() {
        return Math.clamp(PackBalance.value(ServerConfig.SCAN_FE_PER_CELL), 0, Integer.MAX_VALUE / RecordedStructure.MAX_CELLS);
    }

    /** 両端を含む検証済みの選択範囲。空気を調べる分も含む。 */
    static int cost(BlockPos min, BlockPos max) {
        return (max.getX() - min.getX() + 1) * (max.getZ() - min.getZ() + 1)
                * (max.getY() - min.getY() + 1) * costPerCell();
    }

    private static final String MSG = "message.singulo.construction.";

    private record Session(UUID owner, ItemStack card,
                           ItemStack before, RecordedStructure.Scan scan, int layerCost) {}

    @Nullable private Session session;
    @Nullable private AABB bounds;
    private long started;
    private int ticks;
    private int layerTicks = TICKS_PER_LAYER;

    public ConstructionScannerBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.CONSTRUCTION_SCANNER.get(), pos, state);
    }

    @Nullable
    public AABB scanBounds() { return bounds; }

    public float scanProgress(float partialTick) {
        if (bounds == null || level == null) return 0;
        return Mth.clamp((level.getGameTime() - started + partialTick) / totalTicks(), 0, 1);
    }

    @Override
    public Component getDisplayName() { return getBlockState().getBlock().getName(); }

    @Override
    public ConstructionScannerMenu createMenu(int id, Inventory inv, Player player) {
        return new ConstructionScannerMenu(id, inv, this);
    }

    void open(Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        if (allowed(player)) sp.openMenu(this, worldPosition);
        else sp.sendOverlayMessage(Component.translatable("item.singulo.facility_imprinter.protected"));
    }

    boolean busy() { return session != null; }

    boolean scanningFor(Player player) {
        return session != null && session.owner().equals(player.getUUID());
    }

    int progressTicks() { return ticks; }
    int totalTicks() { return bounds == null ? 0 : (int) bounds.getYsize() * layerTicks; }

    /** 稼働中は開始時の見積額を表示する。新しい設定を適用するのは次の走査から。 */
    int scanCost() {
        if (session != null) return session.layerCost() * (int) bounds.getYsize();
        var card = inventory.getStackInSlot(0);
        var a = card.get(SinguloComponents.CONSTRUCTION_CORNER.get());
        var b = card.get(SinguloComponents.CONSTRUCTION_END.get());
        if (a == null || b == null || !a.dimension().equals(b.dimension())) return 0;
        try {
            RecordedStructure.validateBounds(a.pos(), b.pos());
            return cost(BlockPos.min(a.pos(), b.pos()), BlockPos.max(a.pos(), b.pos()));
        } catch (RecordedStructure.Invalid invalid) { return 0; }
    }

    /** 両端を含む選択範囲の最寄りのマスまで測る。差を取る前に double に変換するので座標端でも折り返さない。 */
    static boolean validPosition(BlockPos scanner, BlockPos min, BlockPos max) {
        double distanceSq = scanner.distToLowCornerSqr(
                Mth.clamp(scanner.getX(), min.getX(), max.getX()),
                Mth.clamp(scanner.getY(), min.getY(), max.getY()),
                Mth.clamp(scanner.getZ(), min.getZ(), max.getZ()));
        return distanceSq >= 1 && distanceSq <= 4;
    }

    boolean cancel(Player player) {
        if (!scanningFor(player) || !allowed(player)) return false;
        stop((ServerLevel) level);
        return true;
    }

    boolean start(Player player) {
        if (!allowed(player)) return false;
        var server = (ServerLevel) level;
        var card = inventory.getStackInSlot(0);
        if (card.getCount() != 1 || !(card.getItem() instanceof ConstructionBlueprintItem)) return false;
        if (session != null) {
            player.sendOverlayMessage(Component.translatable(MSG + "busy"));
            return false;
        }
        var a = card.get(SinguloComponents.CONSTRUCTION_CORNER.get());
        var b = card.get(SinguloComponents.CONSTRUCTION_END.get());
        if (a == null || b == null) {
            player.sendOverlayMessage(Component.translatable(MSG + "scanner_hint"));
            return false;
        }
        if (!server.dimension().equals(a.dimension()) || !server.dimension().equals(b.dimension())) {
            player.sendOverlayMessage(Component.translatable(MSG + "dimension"));
            return false;
        }
        var back = card.getOrDefault(SinguloComponents.CONSTRUCTION_BACK.get(), player.getDirection());
        try {
            var scan = new RecordedStructure.Scan(a.pos(), b.pos(), back.getAxis().isHorizontal() ? back : player.getDirection());
            if (!validPosition(worldPosition, scan.min, scan.max)) {
                player.sendOverlayMessage(ConstructionScannerMenu.POSITION_ISSUE);
                return false;
            }
            int cost = cost(scan.min, scan.max);
            if (energy.getEnergyStored() < cost) {
                player.sendOverlayMessage(Component.translatable(MSG + "scan_power", cost, energy.getEnergyStored()));
                return false;
            }
            layerTicks = Math.clamp(PackBalance.value(ServerConfig.SCAN_TICKS_PER_LAYER), 1, MAX_LAYER_TICKS);
            int layers = scan.max.getY() - scan.min.getY() + 1;
            session = new Session(player.getUUID(), card, card.copy(), scan, cost / layers);
            bounds = AABB.encapsulatingFullBlocks(scan.min, scan.max);
        } catch (RecordedStructure.Invalid error) {
            ConstructionBlueprintItem.reportError(server, player, error);
            return false;
        }
        ticks = 0;
        started = server.getGameTime();
        sync(server);
        player.sendOverlayMessage(Component.translatable(MSG + "scanning"));
        return true;
    }

    boolean allowed(Player player) {
        return !isRemoved() && player.level() == level && ConstructionScannerMenu.allowedAt(player, worldPosition)
                && level.getBlockEntity(worldPosition) == this;
    }

    void tick(ServerLevel server) {
        var job = session;
        if (job == null) return;
        var player = server.getPlayerByUUID(job.owner());
        if (player == null || !allowed(player) || inventory.getStackInSlot(0) != job.card()
                || !ItemStack.matches(job.card(), job.before())) {
            if (player != null) player.sendOverlayMessage(Component.translatable(MSG + "interrupted"));
            stop(server);
            return;
        }
        if (++ticks % layerTicks != 0) return;
        if (!validPosition(worldPosition, job.scan().min, job.scan().max)) {
            player.sendOverlayMessage(ConstructionScannerMenu.POSITION_ISSUE);
            stop(server);
            return;
        }
        try {
            var scan = job.scan();
            int layerCost = job.layerCost();
            if (energy.getEnergyStored() < layerCost) {
                player.sendOverlayMessage(Component.translatable(MSG + "scan_power", layerCost, energy.getEnergyStored()));
                stop(server);
                return;
            }
            var result = scan.readLayer(server);
            energy.consume(layerCost);
            if (result == null) return;
            ConstructionBlueprintItem.complete(player, job.card(), result);
            setChanged();
        } catch (RecordedStructure.Invalid error) {
            if (player.containerMenu instanceof ConstructionScannerMenu menu && menu.scanner().equals(worldPosition)) {
                menu.failed(error);
            }
            ConstructionBlueprintItem.reportError(server, player, error);
        }
        stop(server);
    }

    private void stop(ServerLevel server) {
        session = null;
        bounds = null;
        sync(server);
    }

    private void sync(ServerLevel server) {
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** 描画用の範囲・開始時刻・速度だけを同期する。設計図、所有者、読みかけの建材は送らない。 */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (session != null) {
            tag.putLong("scanMin", session.scan().min.asLong());
            tag.putLong("scanMax", session.scan().max.asLong());
            tag.putLong("started", started);
            if (layerTicks != TICKS_PER_LAYER) tag.putInt("layerTicks", layerTicks);
        }
        // 空のタグは受信側で読み飛ばされるため、停止も明示する。
        tag.putBoolean("scanning", session != null);
        return tag;
    }

    @Override
    protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (energy.getEnergyStored() == 0 && inventory.getStackInSlot(0).isEmpty()) return;
        var tag = new CompoundTag();
        tag.putInt("energy", energy.getEnergyStored());
        if (level != null) tag.put("inventory", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(inventory, level.registryAccess()));

        components.set(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA,
                net.minecraft.world.item.component.TypedEntityData.of(getType(), tag));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("inventory", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(inventory, registries));
        tag.putInt("energy", energy.getEnergyStored());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("inventory")) io.github.genichimaruo.singulo.storage.FixedInventory.load(inventory, registries, tag.getCompoundOrEmpty("inventory"));
        // 単価を下げても蓄電済みの分は残す。容量を下回るまで新しい受電は止まる。
        if (tag.contains("energy")) energy.restoreEnergy(tag.getIntOr("energy", 0));
        session = null;
        bounds = tag.getBooleanOr("scanning", false) ? AABB.encapsulatingFullBlocks(
                BlockPos.of(tag.getLongOr("scanMin", 0L)), BlockPos.of(tag.getLongOr("scanMax", 0L))) : null;
        started = tag.getLongOr("started", 0L);
        layerTicks = tag.contains("layerTicks") ? Math.clamp(tag.getIntOr("layerTicks", 0), 1, MAX_LAYER_TICKS) : TICKS_PER_LAYER;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
