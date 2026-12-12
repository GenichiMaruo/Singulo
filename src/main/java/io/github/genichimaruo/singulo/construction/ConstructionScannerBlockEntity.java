package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** 手元の設計図に書く直前まで原本を保持する。機械の撤去・チャンク解放時に失う現物はない。 */
public final class ConstructionScannerBlockEntity extends BlockEntity implements MenuProvider {
    public static final int TICKS_PER_LAYER = 10;
    public static final int FE_PER_CELL = 10, CAPACITY = 500_000;
    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(CAPACITY, 32_000, 0, this::setChanged);
    public SinguloEnergyStorage energy() { return energy; }

    /** 両端を含む検証済みの選択範囲。空気を調べる分も含む。 */
    static int cost(BlockPos min, BlockPos max) {
        return (max.getX() - min.getX() + 1) * (max.getZ() - min.getZ() + 1)
                * (max.getY() - min.getY() + 1) * FE_PER_CELL;
    }
    private static final String MSG = "message.singulo.construction.";

    private record Session(UUID owner, int slot, @Nullable InteractionHand hand, ItemStack card,
                           ItemStack before, RecordedStructure.Scan scan) {}

    @Nullable private Session session;
    @Nullable private AABB bounds;
    private long started;
    private int ticks;

    public ConstructionScannerBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.CONSTRUCTION_SCANNER.get(), pos, state);
    }

    @Nullable
    public AABB scanBounds() { return bounds; }

    public float scanProgress(float partialTick) {
        if (bounds == null || level == null) return 0;
        return Mth.clamp((level.getGameTime() - started + partialTick) / (float) (bounds.getYsize() * TICKS_PER_LAYER), 0, 1);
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
        else sp.displayClientMessage(Component.translatable("item.singulo.facility_imprinter.protected"), true);
    }

    boolean busy() { return session != null; }

    int activeSlot(Player player) {
        return session != null && session.owner().equals(player.getUUID()) ? session.slot() : -1;
    }

    int progressTicks() { return ticks; }

    /** 両端を含む選択範囲の最寄りのマスまで測る。差を取る前に double に変換するので座標端でも折り返さない。 */
    static boolean validPosition(BlockPos scanner, BlockPos min, BlockPos max) {
        double distanceSq = scanner.distToLowCornerSqr(
                Mth.clamp(scanner.getX(), min.getX(), max.getX()),
                Mth.clamp(scanner.getY(), min.getY(), max.getY()),
                Mth.clamp(scanner.getZ(), min.getZ(), max.getZ()));
        return distanceSq >= 1 && distanceSq <= 4;
    }

    boolean cancel(Player player) {
        if (activeSlot(player) < 0 || !allowed(player)) return false;
        stop((ServerLevel) level);
        return true;
    }

    boolean start(ServerLevel server, Player player, InteractionHand hand) {
        if (server != level) return false;
        int slot = hand == InteractionHand.OFF_HAND ? Inventory.SLOT_OFFHAND : player.getInventory().selected;
        return start(player, slot, hand);
    }

    boolean start(Player player, int slot, @Nullable InteractionHand hand) {
        if (!allowed(player) || !ConstructionScannerMenu.validSlot(slot)) return false;
        var server = (ServerLevel) level;
        var card = player.getInventory().getItem(slot);
        if (!(card.getItem() instanceof ConstructionBlueprintItem)) return false;
        if (session != null) {
            player.displayClientMessage(Component.translatable(MSG + "busy"), true);
            return false;
        }
        var a = card.get(SinguloComponents.CONSTRUCTION_CORNER.get());
        var b = card.get(SinguloComponents.CONSTRUCTION_END.get());
        if (a == null || b == null) {
            player.displayClientMessage(Component.translatable(MSG + "scanner_hint"), true);
            return false;
        }
        if (!server.dimension().equals(a.dimension()) || !server.dimension().equals(b.dimension())) {
            player.displayClientMessage(Component.translatable(MSG + "dimension"), true);
            return false;
        }
        var back = card.getOrDefault(SinguloComponents.CONSTRUCTION_BACK.get(), player.getDirection());
        try {
            var scan = new RecordedStructure.Scan(a.pos(), b.pos(), back.getAxis().isHorizontal() ? back : player.getDirection());
            if (!validPosition(worldPosition, scan.min, scan.max)) {
                player.displayClientMessage(ConstructionScannerMenu.POSITION_ISSUE, true);
                return false;
            }
            int cost = cost(scan.min, scan.max);
            if (energy.getEnergyStored() < cost) {
                player.displayClientMessage(Component.translatable(MSG + "scan_power", cost, energy.getEnergyStored()), true);
                return false;
            }
            session = new Session(player.getUUID(), slot, hand, card, card.copy(), scan);
            bounds = AABB.encapsulatingFullBlocks(scan.min, scan.max);
        } catch (RecordedStructure.Invalid error) {
            ConstructionBlueprintItem.reportError(server, player, error);
            return false;
        }
        ticks = 0;
        started = server.getGameTime();
        sync(server);
        player.displayClientMessage(Component.translatable(MSG + "scanning"), true);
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
        if (player == null || !allowed(player) || player.getInventory().getItem(job.slot()) != job.card()
                || job.hand() != null && player.getItemInHand(job.hand()) != job.card()
                || !ItemStack.isSameItemSameComponents(job.card(), job.before())) {
            if (player != null) player.displayClientMessage(Component.translatable(MSG + "interrupted"), true);
            stop(server);
            return;
        }
        if (++ticks % TICKS_PER_LAYER != 0) return;
        if (!validPosition(worldPosition, job.scan().min, job.scan().max)) {
            player.displayClientMessage(ConstructionScannerMenu.POSITION_ISSUE, true);
            stop(server);
            return;
        }
        try {
            var scan = job.scan();
            int layerCost = cost(scan.min, scan.max.atY(scan.min.getY()));
            if (energy.getEnergyStored() < layerCost) {
                player.displayClientMessage(Component.translatable(MSG + "scan_power", layerCost, energy.getEnergyStored()), true);
                stop(server);
                return;
            }
            var result = scan.readLayer(server);
            energy.consume(layerCost);
            if (result == null) return;
            ConstructionBlueprintItem.complete(player, job.card(), result);
            player.getInventory().setChanged();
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

    /** 描画用の両端と開始時刻だけを同期する。設計図、所有者、読みかけの建材は送らない。 */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (session != null) {
            tag.putLong("scanMin", session.scan().min.asLong());
            tag.putLong("scanMax", session.scan().max.asLong());
            tag.putLong("started", started);
        }
        // 空のタグは受信側で読み飛ばされるため、停止も明示する。
        tag.putBoolean("scanning", session != null);
        return tag;
    }

    @Override
    protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (energy.getEnergyStored() == 0) return;
        var tag = new CompoundTag();
        tag.putInt("energy", energy.getEnergyStored());
        BlockEntity.addEntityType(tag, getType());
        components.set(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA,
                net.minecraft.world.item.component.CustomData.of(tag));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energy.getEnergyStored());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("energy")) energy.setEnergy(tag.getInt("energy"));
        session = null;
        bounds = tag.getBoolean("scanning") ? AABB.encapsulatingFullBlocks(
                BlockPos.of(tag.getLong("scanMin")), BlockPos.of(tag.getLong("scanMax"))) : null;
        started = tag.getLong("started");
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
