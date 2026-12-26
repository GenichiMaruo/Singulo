package io.github.genichimaruo.singulo.wormhole;

import io.github.genichimaruo.singulo.storage.FixedInventory;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.item.ExoticCharge;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * ワームホール固定化装置（段階5）。不安定な口を入れると、エキゾチック物質 MATTER_PER_MOUTH 個で喉を支え、
 * 口の筐体 CASING_PER_MOUTH 個に収めて、STABILIZE_TICKS で持ち運べる「ワームホールの口」（設置できる）にする。
 * 口は2つまで同時に扱える。固定化を始める前の口は時間切れで消える（始まれば装置が支える）。
 * 口・エキゾチック物質・筐体は手に持って右クリックか搬入で入れ、できた口は空の手で右クリックか搬出で受け取る。
 */
public class WormholeStabilizerBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements AbstractMachineBlock.MenuOpener,
        AbstractMachineBlock.BreakListener, net.minecraft.world.MenuProvider {
    public static final int STABILIZE_TICKS = 100;
    public static final int MATTER_PER_MOUTH = 2;
    public static final int FE_PER_TICK = 10_000;
    public static final int CASING_PER_MOUTH = 1;
    public static final int SLOT_FUEL = 2;
    public static final int SLOT_CASING = 3;
    public static final int SLOTS = 4;

    private final io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler items = new io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler(SLOTS) {
        @Override
        public boolean isItemValid(int s, ItemStack stack) {
            return s == SLOT_FUEL ? ExoticCharge.isExoticMatter(stack) : s == SLOT_CASING ? isCasing(stack)
                    : stack.getItem() instanceof UnstableMouthItem;
        }

        @Override
        public int getSlotLimit(int s) {
            return s >= SLOT_FUEL ? 64 : 1;
        }

        @Override
        protected void onContentsChanged(int s) {
            if (s < SLOT_FUEL && level != null && !level.isClientSide() && progress[s] > 0) {
                progress[s] = 0;
                refund(s);
            }
            setChanged();
        }
    };
    /** 搬入は不安定な口・燃料・筐体だけ、搬出はできた口だけ。 */
    private final IItemHandler automation = new IItemHandler() {
        @Override
        public int getSlots() {
            return SLOTS;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return items.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (slot < SLOT_FUEL && (level == null || UnstableMouthItem.expired(stack, level))) {
                return stack;
            }
            return items.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot < SLOT_FUEL && isSealed(items.getStackInSlot(slot)) ? items.extractItem(slot, amount, simulate)
                    : ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return items.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return items.isItemValid(slot, stack);
        }
    };
    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(this, 500_000, 50_000, 0);
    private final int[] progress = new int[2];
    private final ItemStackHandler reserved = new ItemStackHandler(4);

    public WormholeStabilizerBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.WORMHOLE_STABILIZER.get(), pos, state);
    }

    public ItemStackHandler items() {
        return items;
    }

    public IItemHandler automationItems() {
        return automation;
    }

    public SinguloEnergyStorage energy() {
        return energy;
    }

    public static boolean isSealed(ItemStack stack) {
        return stack.is(SinguloBlocks.WORMHOLE_MOUTH.get().asItem());
    }

    /** 口の筐体（固定化した喉を収める入れ物）。 */
    public static boolean isCasing(ItemStack stack) {
        return !stack.isEmpty() && stack.is(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                io.github.genichimaruo.singulo.Singulo.id("wormhole_mouth_casing")));
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WormholeStabilizerBlockEntity be) {
        boolean active = false;
        for (int i = 0; i < 2; i++) {
            active |= be.tickSlot(level, i);
        }
        AbstractMachineBlock.updateLit(be, active, Block.UPDATE_ALL);
    }

    private boolean tickSlot(Level level, int i) {
        ItemStack mouth = items.getStackInSlot(i);
        if (!(mouth.getItem() instanceof UnstableMouthItem)) {
            refund(i);
            progress[i] = 0;
            return false;
        }
        if (progress[i] == 0) {
            if (UnstableMouthItem.expired(mouth, level)) {
                items.setStackInSlot(i, ItemStack.EMPTY);
                return false;
            }
            // 満杯で返せなかった材料はこの枠の次の口に使い、返した分だけ取り直す。
            boolean needFuel = reserved.getStackInSlot(i * 2).isEmpty();
            boolean needCasing = reserved.getStackInSlot(i * 2 + 1).isEmpty();
            if ((needFuel && items.getStackInSlot(SLOT_FUEL).getCount() < MATTER_PER_MOUTH)
                    || (needCasing && items.getStackInSlot(SLOT_CASING).getCount() < CASING_PER_MOUTH)
                    || !energy.consume(FE_PER_TICK)) {
                return false;
            }
            if (needFuel) reserved.setStackInSlot(i * 2, items.extractItem(SLOT_FUEL, MATTER_PER_MOUTH, false));
            if (needCasing) reserved.setStackInSlot(i * 2 + 1, items.extractItem(SLOT_CASING, CASING_PER_MOUTH, false));
            progress[i] = 1;
            return true;
        }
        if (!energy.consume(FE_PER_TICK)) {
            return false;
        }
        if (++progress[i] >= STABILIZE_TICKS) {
            ItemStack sealed = new ItemStack(SinguloBlocks.WORMHOLE_MOUTH.get());
            sealed.set(SinguloComponents.WORMHOLE.get(), mouth.get(SinguloComponents.WORMHOLE.get()));
            reserved.setStackInSlot(i * 2, ItemStack.EMPTY);
            reserved.setStackInSlot(i * 2 + 1, ItemStack.EMPTY);
            progress[i] = 0;
            items.setStackInSlot(i, sealed);
            level.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.8F, 1.6F);
        }
        setChanged();
        return true;
    }

    private void refund(int mouth) {
        for (int part = 0; part < 2; part++) {
            int slot = mouth * 2 + part;
            ItemStack stack = reserved.getStackInSlot(slot);
            // 一品目ごとに全量が戻るまで保留。枠が空いたときに tickSlot から再試行する。
            if (!stack.isEmpty() && items.insertItem(SLOT_FUEL + part, stack, true).isEmpty()) {
                reserved.setStackInSlot(slot, ItemStack.EMPTY);
                items.insertItem(SLOT_FUEL + part, stack, false);
            }
        }
    }

    @Override
    public boolean useItem(ServerPlayer player, ItemStack stack, InteractionHand hand) {
        if (stack.getItem() instanceof UnstableMouthItem || ExoticCharge.isExoticMatter(stack) || isCasing(stack)) {
            ItemStack rest = stack.copy();
            for (int i = 0; i < SLOTS && !rest.isEmpty(); i++) {
                rest = automation.insertItem(i, rest, false);
            }
            stack.setCount(rest.getCount());
            return true;
        }
        return false;
    }

    /** 空の手で右クリックすると画面を開く（口や燃料を持っていれば、そのまま入れる＝useItem）。 */
    @Override
    public void openMenu(ServerPlayer player) {
        player.openMenu(this, buf -> buf.writeBlockPos(worldPosition));
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    public net.minecraft.world.inventory.AbstractContainerMenu createMenu(int id, net.minecraft.world.entity.player.Inventory inv,
                                                                          net.minecraft.world.entity.player.Player player) {
        return new WormholeStabilizerMenu(id, inv, worldPosition, items,
                io.github.genichimaruo.singulo.machine.SyncedInts.server(WormholeStabilizerMenu.COUNT, i -> switch (i) {
                    case WormholeStabilizerMenu.D_PROGRESS_0 -> progress[0];
                    case WormholeStabilizerMenu.D_PROGRESS_1 -> progress[1];
                    case WormholeStabilizerMenu.D_ENERGY -> energy.getEnergyStored();
                    case WormholeStabilizerMenu.D_CAPACITY -> energy.getMaxEnergyStored();
                    default -> 0;
                }), this);
    }

    @Override
    public void onBroken(Level level) {
        java.util.Arrays.fill(progress, 0);
        for (int i = 0; i < reserved.getSlots(); i++) {
            Block.popResource(level, worldPosition, reserved.extractItem(i, Integer.MAX_VALUE, false));
        }
        // できた口・燃料・筐体は落とす（不安定な口は装置の外では保てない）
        for (int i = 0; i < SLOTS; i++) {
            ItemStack s = items.getStackInSlot(i);
            if (i >= SLOT_FUEL || isSealed(s)) {
                Block.popResource(level, worldPosition, s);
            }
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("items", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(items, registries));
        tag.putInt("energy", energy.getEnergyStored());
        tag.putIntArray("progress", progress);
        tag.put("reserved", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(reserved, registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // 筐体の枠がなかった頃の保存（3枠）も読めるように、一度別の入れ物に読んでから移す
        java.util.Arrays.fill(progress, 0);
        ItemStackHandler saved = new ItemStackHandler(SLOTS);
        io.github.genichimaruo.singulo.storage.FixedInventory.load(saved, registries, tag.getCompoundOrEmpty("items"));
        for (int i = 0; i < SLOTS; i++) {
            items.setStackInSlot(i, saved.getStackInSlot(i));
        }
        energy.setEnergy(tag.getIntOr("energy", 0));
        FixedInventory.load(reserved, registries, tag.getCompoundOrEmpty("reserved"));
        int[] p = tag.getIntArray("progress").orElseGet(() -> new int[0]);
        for (int i = 0; i < Math.min(2, p.length); i++) {
            progress[i] = p[i];
            if (!tag.contains("reserved") && progress[i] > 0) {
                var registry = net.minecraft.core.registries.BuiltInRegistries.ITEM;
                reserved.setStackInSlot(i * 2, new ItemStack(registry.getValue(io.github.genichimaruo.singulo.Singulo.id("exotic_matter")), MATTER_PER_MOUTH));
                reserved.setStackInSlot(i * 2 + 1, new ItemStack(registry.getValue(io.github.genichimaruo.singulo.Singulo.id("wormhole_mouth_casing")), CASING_PER_MOUTH));
            }
        }
    }

    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() {
        return new io.github.genichimaruo.singulo.compat.ItemTransferView(items, (slot, resource) -> slot >= SLOT_FUEL || (level != null && !UnstableMouthItem.expired(resource.toStack(), level)), (slot, resource) -> slot < SLOT_FUEL && isSealed(resource.toStack()));
    }
}
