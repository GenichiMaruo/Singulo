package io.github.genichimaruo.singulo.wormhole;

import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.pipe.PipeFluidFilter;
import io.github.genichimaruo.singulo.pipe.PipeInputOnly;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * ワームホール・ポート（段階5）。ワームホールの口から PORT_RANGE ブロック以内に置くと、向こう側の口の近くにある
 * 同じポート番号（0〜127）の、働いているポートの隣の装置と直結する。このポートにつないだケーブル・パイプからは、向こう側の装置が
 * そのまま隣にあるように見える（エネルギーは向こうの装置へ流れ、アイテムと液体は向こうの入れ物のスロットとして見える）。
 * つながるのは、手前の口と対になった口の近くのポートだけ。
 * 1つの口で働けるポートは喉の大きさで決まる数（口に近い順）まで。通せる量も喉の大きさで決まり、いちばん大きい喉では上限なし
 * （mod のケーブルからは 1 tick に int を超えて送れる）。番号は0〜127（画面の7つの丸のオンオフ）。
 */
public class WormholePortBlockEntity extends BlockEntity implements AbstractMachineBlock.MenuOpener {
    private static final class LoadedPorts {
        final Set<WormholePortBlockEntity> all = Collections.newSetFromMap(new WeakHashMap<>());
        final Long2ObjectOpenHashMap<Set<WormholePortBlockEntity>> byChunk = new Long2ObjectOpenHashMap<>();
    }
    private static final Map<Level, LoadedPorts> LOADED = new WeakHashMap<>();

    /** Release runtime references when this level closes. */
    public static void forgetLevel(Level level) { LOADED.remove(level); }
    /** 転送中に転送を呼び返さないための印（サーバーは1スレッド）。 */
    private static boolean busy;

    private final IEnergyStorage energy = new Energy();
    private final IItemHandler items = new Items();
    private final IFluidHandler fluids = new Fluids(false);
    private final IFluidHandler pipeFluids = new Fluids(true);
    /** ポート番号。向こう側の同じ番号のポートとつながる。 */
    private int channel;
    private long mouthTick = -1;
    private boolean targetsReady;
    @Nullable
    private WormholeMouthBlockEntity cachedMouth;
    /** 手前の口の上限の数に入っていて、働けるか。 */
    private boolean active;
    private List<IEnergyStorage> energyTargets = List.of();
    private List<IItemHandler> itemTargets = List.of();
    private List<IFluidHandler> fluidTargets = List.of();
    private Set<IFluidHandler> pipeInputOnly = Set.of();

    public WormholePortBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.WORMHOLE_PORT.get(), pos, state);
    }

    public IEnergyStorage energy() {
        return energy;
    }

    public IItemHandler items() {
        return items;
    }

    public IFluidHandler fluids() {
        return fluids;
    }

    /** 液体パイプ用。向こう側の装置にパイプを直接つないだときと同じ投入・排出制限を使う。 */
    public IFluidHandler pipeFluids() {
        return pipeFluids;
    }

    public int channel() {
        return channel;
    }

    public void setChannel(int channel) {
        int c = Math.floorMod(channel, io.github.genichimaruo.singulo.machine.DeviceMenu.Port.MAX_CHANNEL + 1);
        if (c != this.channel) {
            this.channel = c;
            mouthTick = -1;
            setChanged();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            LoadedPorts ports = LOADED.computeIfAbsent(level, l -> new LoadedPorts());
            if (ports.all.add(this)) {
                long chunk = ChunkPos.asLong(worldPosition);
                ports.byChunk.computeIfAbsent(chunk, key -> Collections.newSetFromMap(new WeakHashMap<>())).add(this);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        unregister();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        unregister();
        super.setRemoved();
    }

    private void unregister() {
        if (level != null && !level.isClientSide) {
            LoadedPorts ports = LOADED.get(level);
            if (ports != null && ports.all.remove(this)) {
                long chunk = ChunkPos.asLong(worldPosition);
                Set<WormholePortBlockEntity> bucket = ports.byChunk.get(chunk);
                bucket.remove(this);
                if (bucket.isEmpty()) ports.byChunk.remove(chunk);
            }
        }
    }

    // ------------------------------------------------------------------ 向こう側

    /** 点灯に必要なのは手前の口、その中の順位、対の口だけ。 */
    private void refreshMouth() {
        if (level == null || level.isClientSide) {
            return;
        }
        long now = level.getGameTime();
        if (now == mouthTick) {
            return;
        }
        mouthTick = now;
        targetsReady = false;
        energyTargets = List.of();
        itemTargets = List.of();
        fluidTargets = List.of();
        pipeInputOnly = Set.of();
        cachedMouth = WormholeMouthBlockEntity.near(level, worldPosition);
        active = cachedMouth != null && cachedMouth.portActive(this);
    }

    /** 搬送または接続先の表示で使うときだけ、その tick の向こう側の入れ物を列挙する。 */
    private void refreshTargets() {
        refreshMouth();
        if (level == null || level.isClientSide || targetsReady) return;
        targetsReady = true;
        WormholeMouthBlockEntity remote = active ? cachedMouth.partner() : null;
        if (remote == null || !(remote.getLevel() instanceof ServerLevel other)) return;
        LoadedPorts ports = LOADED.get(other);
        if (ports == null) return;
        List<IEnergyStorage> e = new ArrayList<>();
        List<IItemHandler> it = new ArrayList<>();
        List<IFluidHandler> f = new ArrayList<>();
        Set<IFluidHandler> inputOnly = new HashSet<>();
        for (WormholePortBlockEntity port : remote.rankedPorts()) {
            if (port == this || port.isRemoved() || port.channel != channel || !remote.portActive(port)) continue;
            for (Direction dir : Direction.values()) {
                BlockPos n = port.worldPosition.relative(dir);
                if (!other.isLoaded(n)) continue;
                BlockEntity be = other.getBlockEntity(n);
                if (be instanceof WormholePortBlockEntity || be instanceof WormholeMouthBlockEntity) continue;
                add(e, other, Capabilities.EnergyStorage.BLOCK, n, dir.getOpposite());
                add(it, other, Capabilities.ItemHandler.BLOCK, n, dir.getOpposite());
                IFluidHandler fluid = add(f, other, Capabilities.FluidHandler.BLOCK, n, dir.getOpposite());
                if (fluid != null && be instanceof PipeInputOnly) inputOnly.add(fluid);
            }
        }
        energyTargets = e;
        itemTargets = it;
        fluidTargets = f;
        pipeInputOnly = inputOnly;
    }

    @Nullable
    private static <T> T add(List<T> list, Level level, BlockCapability<T, Direction> cap, BlockPos pos, Direction side) {
        T t = level.getCapability(cap, pos, side);
        if (t != null && !list.contains(t)) {
            list.add(t);
        }
        return t;
    }

    /** 働いている（上限の数に入っている）ときだけ、手前の口。 */
    @Nullable
    private WormholeMouthBlockEntity mouth() {
        refreshTargets();
        return active ? cachedMouth : null;
    }

    public boolean connected() {
        refreshTargets();
        return active && !(energyTargets.isEmpty() && itemTargets.isEmpty() && fluidTargets.isEmpty());
    }

    /** 働いているか（口に近い順で上限の数に入り、口に対がある）。 */
    public boolean active() {
        refreshMouth();
        return active && cachedMouth.partner() != null;
    }

    /** 働いている間は光る（状態の LIT）。 */
    public static void serverTick(Level level, BlockPos pos, BlockState state, WormholePortBlockEntity port) {
        if ((level.getGameTime() + pos.asLong()) % 10 != 0) {
            return;
        }
        boolean lit = port.active();
        if (state.hasProperty(AbstractMachineBlock.LIT) && state.getValue(AbstractMachineBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, lit), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    private int state() {
        if (cachedMouth == null) {
            return io.github.genichimaruo.singulo.machine.DeviceMenu.Port.STATE_NO_MOUTH;
        }
        if (!active) {
            return io.github.genichimaruo.singulo.machine.DeviceMenu.Port.STATE_OVER_LIMIT;
        }
        return cachedMouth.partner() == null ? io.github.genichimaruo.singulo.machine.DeviceMenu.Port.STATE_NO_PARTNER
                : io.github.genichimaruo.singulo.machine.DeviceMenu.Port.STATE_LINKED;
    }

    @Override
    public void openMenu(ServerPlayer player) {
        refreshTargets();
        io.github.genichimaruo.singulo.machine.DeviceMenu.open(player, this, io.github.genichimaruo.singulo.machine.DeviceMenu.Kind.WORMHOLE_PORT, new net.neoforged.neoforge.items.ItemStackHandler(0), i -> {
            refreshTargets();
            return switch (i) {
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.STATE -> state();
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.SIZE -> cachedMouth == null ? 0 : cachedMouth.size();
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.ENERGY -> energyTargets.size();
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.ITEMS -> itemTargets.size();
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.FLUIDS -> fluidTargets.size();
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.CHANNEL -> channel;
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.RANK -> cachedMouth == null ? 0 : cachedMouth.rankOf(this);
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.LIMIT -> cachedMouth == null ? 0 : cachedMouth.portLimit();
                default -> 0;
            };
        }, (p, id) -> onButton(id));
    }

    /** 画面のボタン: 7つの丸（ビット）のオンオフで番号（0〜127）を決める。 */
    boolean onButton(int id) {
        int bit = id - io.github.genichimaruo.singulo.machine.DeviceMenu.Port.BUTTON_BIT;
        if (bit < 0 || bit >= io.github.genichimaruo.singulo.machine.DeviceMenu.Port.BITS) {
            return false;
        }
        setChannel(channel ^ (1 << bit));
        return true;
    }

    /** Gather the ports owned by this mouth from the loaded chunks its reach intersects. */
    static List<WormholePortBlockEntity> portsFor(Level level, WormholeMouthBlockEntity mouth) {
        BlockPos center = mouth.getBlockPos();
        int range = WormholeMouthBlockEntity.PORT_RANGE;
        List<WormholePortBlockEntity> candidates = new ArrayList<>();
        LoadedPorts ports = LOADED.get(level);
        if (ports != null) {
            int lastX = (center.getX() + range) >> 4, lastZ = (center.getZ() + range) >> 4;
            for (int x = (center.getX() - range) >> 4; x <= lastX; x++) {
                for (int z = (center.getZ() - range) >> 4; z <= lastZ; z++) {
                    Set<WormholePortBlockEntity> bucket = ports.byChunk.get(ChunkPos.asLong(x, z));
                    if (bucket == null) continue;
                    for (WormholePortBlockEntity port : bucket) {
                        if (!port.isRemoved() && port.worldPosition.distSqr(center) <= range * range
                                && WormholeMouthBlockEntity.near(level, port.worldPosition) == mouth) {
                            candidates.add(port);
                        }
                    }
                }
            }
        }
        return candidates;
    }

    // ------------------------------------------------------------------ エネルギー（いちばん大きい喉では上限なし）

    private final class Energy implements io.github.genichimaruo.singulo.energy.LongEnergyStorage {
        @Override
        public long receiveLong(long amount, boolean simulate) {
            WormholeMouthBlockEntity m = mouth();
            WormholeMouthBlockEntity partner = m == null ? null : m.partner();
            if (busy || partner == null || amount <= 0) {
                return 0;
            }
            long budget = Math.min(amount, Math.min(m.energyBudget(), partner.energyBudget()));
            long sent = 0;
            busy = true;
            try {
                for (IEnergyStorage t : energyTargets) {
                    if (sent >= budget) {
                        break;
                    }
                    if (t.canReceive()) {
                        sent += io.github.genichimaruo.singulo.energy.LongEnergyStorage.receive(t, budget - sent, simulate);
                    }
                }
            } finally {
                busy = false;
            }
            if (!simulate) {
                m.useEnergy(sent);
                partner.useEnergy(sent);
            }
            return sent;
        }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            return (int) receiveLong(amount, simulate);
        }

        @Override
        public long extractLong(long amount, boolean simulate) {
            WormholeMouthBlockEntity m = mouth();
            WormholeMouthBlockEntity partner = m == null ? null : m.partner();
            if (busy || partner == null || amount <= 0) {
                return 0;
            }
            long budget = Math.min(amount, Math.min(m.energyBudget(), partner.energyBudget()));
            long got = 0;
            busy = true;
            try {
                for (IEnergyStorage t : energyTargets) {
                    if (got >= budget) {
                        break;
                    }
                    if (t.canExtract()) {
                        long want = budget - got;
                        got += t instanceof io.github.genichimaruo.singulo.energy.LongEnergyStorage big
                                ? big.extractLong(want, simulate)
                                : t.extractEnergy((int) Math.min(Integer.MAX_VALUE, want), simulate);
                    }
                }
            } finally {
                busy = false;
            }
            if (!simulate) {
                m.useEnergy(got);
                partner.useEnergy(got);
            }
            return got;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return (int) extractLong(amount, simulate);
        }

        @Override
        public int getEnergyStored() {
            refreshTargets();
            long sum = 0;
            for (IEnergyStorage t : energyTargets) {
                sum += t.getEnergyStored();
            }
            return (int) Math.min(Integer.MAX_VALUE, sum);
        }

        @Override
        public int getMaxEnergyStored() {
            refreshTargets();
            long sum = 0;
            for (IEnergyStorage t : energyTargets) {
                sum += t.getMaxEnergyStored();
            }
            return (int) Math.min(Integer.MAX_VALUE, sum);
        }

        @Override
        public boolean canExtract() {
            return mouth() != null && !energyTargets.isEmpty();
        }

        @Override
        public boolean canReceive() {
            return mouth() != null && !energyTargets.isEmpty();
        }
    }

    // ------------------------------------------------------------------ アイテム（向こうの入れ物のスロットを並べて見せる）

    private final class Items implements IItemHandler {
        /** スロット番号 → (入れ物, その中の番号)。 */
        @Nullable
        private IItemHandler handler(int slot, int[] local) {
            for (IItemHandler h : itemTargets) {
                if (slot < h.getSlots()) {
                    local[0] = slot;
                    return h;
                }
                slot -= h.getSlots();
            }
            return null;
        }

        @Override
        public int getSlots() {
            if (mouth() == null) {
                return 0;
            }
            int n = 0;
            for (IItemHandler h : itemTargets) {
                n += h.getSlots();
            }
            return n;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            refreshTargets();
            int[] local = new int[1];
            IItemHandler h = handler(slot, local);
            return h == null ? ItemStack.EMPTY : h.getStackInSlot(local[0]);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            WormholeMouthBlockEntity m = mouth();
            WormholeMouthBlockEntity partner = m == null ? null : m.partner();
            int[] local = new int[1];
            IItemHandler h = handler(slot, local);
            if (busy || partner == null || h == null || stack.isEmpty()) {
                return stack;
            }
            int budget = Math.min(stack.getCount(), Math.min(m.itemBudget(), partner.itemBudget()));
            if (budget <= 0) {
                return stack;
            }
            busy = true;
            ItemStack rest;
            try {
                rest = h.insertItem(local[0], stack.copyWithCount(budget), simulate);
            } finally {
                busy = false;
            }
            int moved = budget - rest.getCount();
            if (!simulate) {
                m.useItems(moved);
                partner.useItems(moved);
            }
            return stack.copyWithCount(stack.getCount() - moved);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            WormholeMouthBlockEntity m = mouth();
            WormholeMouthBlockEntity partner = m == null ? null : m.partner();
            int[] local = new int[1];
            IItemHandler h = handler(slot, local);
            if (busy || partner == null || h == null) {
                return ItemStack.EMPTY;
            }
            int budget = Math.min(amount, Math.min(m.itemBudget(), partner.itemBudget()));
            if (budget <= 0) {
                return ItemStack.EMPTY;
            }
            busy = true;
            ItemStack out;
            try {
                out = h.extractItem(local[0], budget, simulate);
            } finally {
                busy = false;
            }
            if (!simulate) {
                m.useItems(out.getCount());
                partner.useItems(out.getCount());
            }
            return out;
        }

        @Override
        public int getSlotLimit(int slot) {
            refreshTargets();
            int[] local = new int[1];
            IItemHandler h = handler(slot, local);
            return h == null ? 0 : h.getSlotLimit(local[0]);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            refreshTargets();
            int[] local = new int[1];
            IItemHandler h = handler(slot, local);
            return h != null && h.isItemValid(local[0], stack);
        }
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("channel", channel);
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        channel = tag.getInt("channel");
    }

    // ------------------------------------------------------------------ 液体

    private final class Fluids implements IFluidHandler, PipeFluidFilter {
        private final boolean fromPipe;

        Fluids(boolean fromPipe) {
            this.fromPipe = fromPipe;
        }

        @Override
        public boolean pipeAccepts(FluidStack fluid) {
            refreshTargets();
            for (IFluidHandler h : fluidTargets) {
                if (PipeFluidFilter.accepts(h, fluid)) {
                    return true;
                }
            }
            return false;
        }

        @Nullable
        private IFluidHandler handler(int tank, int[] local) {
            for (IFluidHandler h : fluidTargets) {
                if (tank < h.getTanks()) {
                    local[0] = tank;
                    return h;
                }
                tank -= h.getTanks();
            }
            return null;
        }

        @Override
        public int getTanks() {
            if (mouth() == null) {
                return 0;
            }
            int n = 0;
            for (IFluidHandler h : fluidTargets) {
                n += h.getTanks();
            }
            return n;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            refreshTargets();
            int[] local = new int[1];
            IFluidHandler h = handler(tank, local);
            return h == null ? FluidStack.EMPTY : h.getFluidInTank(local[0]);
        }

        @Override
        public int getTankCapacity(int tank) {
            refreshTargets();
            int[] local = new int[1];
            IFluidHandler h = handler(tank, local);
            return h == null ? 0 : h.getTankCapacity(local[0]);
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            refreshTargets();
            int[] local = new int[1];
            IFluidHandler h = handler(tank, local);
            return h != null && h.isFluidValid(local[0], stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            WormholeMouthBlockEntity m = mouth();
            WormholeMouthBlockEntity partner = m == null ? null : m.partner();
            if (busy || partner == null || resource.isEmpty()) {
                return 0;
            }
            int budget = Math.min(resource.getAmount(), Math.min(m.fluidBudget(), partner.fluidBudget()));
            int filled = 0;
            busy = true;
            try {
                for (IFluidHandler h : fluidTargets) {
                    if (filled >= budget) {
                        break;
                    }
                    if (!fromPipe || PipeFluidFilter.accepts(h, resource)) {
                        filled += h.fill(resource.copyWithAmount(budget - filled), action);
                    }
                }
            } finally {
                busy = false;
            }
            if (action.execute()) {
                m.useFluid(filled);
                partner.useFluid(filled);
            }
            return filled;
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            WormholeMouthBlockEntity m = mouth();
            WormholeMouthBlockEntity partner = m == null ? null : m.partner();
            if (busy || partner == null || resource.isEmpty()) {
                return FluidStack.EMPTY;
            }
            int budget = Math.min(resource.getAmount(), Math.min(m.fluidBudget(), partner.fluidBudget()));
            int drained = 0;
            busy = true;
            try {
                for (IFluidHandler h : fluidTargets) {
                    if (drained >= budget) {
                        break;
                    }
                    if (!fromPipe || !pipeInputOnly.contains(h)) {
                        drained += h.drain(resource.copyWithAmount(budget - drained), action).getAmount();
                    }
                }
            } finally {
                busy = false;
            }
            if (action.execute()) {
                m.useFluid(drained);
                partner.useFluid(drained);
            }
            return drained == 0 ? FluidStack.EMPTY : resource.copyWithAmount(drained);
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            refreshTargets();
            for (IFluidHandler h : fluidTargets) {
                if (fromPipe && pipeInputOnly.contains(h)) {
                    continue;
                }
                FluidStack peek = h.drain(maxDrain, FluidAction.SIMULATE);
                if (!peek.isEmpty()) {
                    return drain(peek.copyWithAmount(maxDrain), action);
                }
            }
            return FluidStack.EMPTY;
        }
    }
}
