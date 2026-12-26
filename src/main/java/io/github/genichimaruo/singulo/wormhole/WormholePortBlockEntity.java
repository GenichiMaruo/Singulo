package io.github.genichimaruo.singulo.wormhole;

import io.github.genichimaruo.singulo.energy.LongEnergyHandler;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.pipe.PipeFluidFilter;
import io.github.genichimaruo.singulo.pipe.PipeInputOnly;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/**
 * ワームホール・ポート（段階5）。ワームホールの口から PORT_RANGE ブロック以内に置くと、向こう側の口の近くにある
 * 同じポート番号（0〜127）の、働いているポートの隣の装置と直結する。このポートにつないだケーブル・パイプからは、向こう側の装置が
 * そのまま隣にあるように見える（エネルギーは向こうの装置へ流れ、アイテムと液体は向こうの入れ物のスロットとして見える）。
 * つながるのは、手前の口と対になった口の近くのポートだけ。
 * 1つの口で働けるポートは喉の大きさで決まる数（口に近い順）まで。通せる量も喉の大きさで決まり、いちばん大きい喉では上限なし
 * （mod のケーブルからは 1 tick に int を超えて送れる）。番号は0〜127（画面の7つの丸のオンオフ）。
 */
public class WormholePortBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements AbstractMachineBlock.MenuOpener {
    private static final class LoadedPorts {
        final Set<WormholePortBlockEntity> all = Collections.newSetFromMap(new WeakHashMap<>());
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Set<WormholePortBlockEntity>> byChunk = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    }
    private static final Map<Level, LoadedPorts> LOADED = new WeakHashMap<>();

    /** Release runtime references when this level closes. */
    public static void forgetLevel(Level level) { LOADED.remove(level); }
    /** 転送中に転送を呼び返さないための印（サーバーは1スレッド）。 */
    private static boolean busy;

    private final Energy energy = new Energy();
    private final Items items = new Items();
    private final Fluids fluids = new Fluids(false);
    private final Fluids pipeFluids = new Fluids(true);
    /** ポート番号。向こう側の同じ番号のポートとつながる。 */
    private int channel;
    private long mouthTick = -1;
    private boolean targetsReady;
    @Nullable
    private WormholeMouthBlockEntity cachedMouth;
    /** 手前の口の上限の数に入っていて、働けるか。 */
    private boolean active;
    private boolean loaded;
    private long routeRevision;
    private PortTargets targets = PortTargets.EMPTY;
    private PortTargets.@Nullable Neighbors neighbors;

    public WormholePortBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.WORMHOLE_PORT.get(), pos, state);
    }

    public LongEnergyHandler energy() {
        return energy;
    }

    public IItemHandler items() {
        return items;
    }

    public Fluids fluids() {
        return fluids;
    }

    /** 液体パイプ用。向こう側の装置にパイプを直接つないだときと同じ投入・排出制限を使う。 */
    public Fluids pipeFluids() {
        return pipeFluids;
    }

    public int channel() {
        return channel;
    }

    public void setChannel(int channel) {
        int c = Math.floorMod(channel, io.github.genichimaruo.singulo.machine.DeviceMenu.Port.MAX_CHANNEL + 1);
        if (c != this.channel) {
            this.channel = c;
            if (loaded) PortTargets.routesChanged();
            mouthTick = -1;
            setChanged();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) {
            LoadedPorts ports = LOADED.computeIfAbsent(level, l -> new LoadedPorts());
            if (ports.all.add(this)) {
                loaded = true;
                PortTargets.routesChanged();
                long chunk = ChunkPos.pack(worldPosition);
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
        if (!loaded) return;
        loaded = false;
        PortTargets.routesChanged();
        if (neighbors != null) {
            neighbors.detach();
            neighbors = null;
        }
        targets = PortTargets.EMPTY;
        cachedMouth = null;
        active = false;
        if (level != null && !level.isClientSide()) {
            LoadedPorts ports = LOADED.get(level);
            if (ports != null && ports.all.remove(this)) {
                long chunk = ChunkPos.pack(worldPosition.getX() >> 4, worldPosition.getZ() >> 4);
                Set<WormholePortBlockEntity> bucket = ports.byChunk.get(chunk);
                if (bucket != null && bucket.remove(this) && bucket.isEmpty()) ports.byChunk.remove(chunk);
            }
        }
    }

    // ------------------------------------------------------------------ 向こう側

    /** 1 tick に1回、手前の口と、向こう側のポートの隣の入れ物を調べ直す。 */
    private void refreshMouth() {
        if (!loaded || isRemoved() || level == null) return;
        long now = level.getGameTime();
        if (now == mouthTick && routeRevision == PortTargets.revision()) return;
        mouthTick = now;
        routeRevision = PortTargets.revision();
        targetsReady = false;
        targets = PortTargets.EMPTY;
        cachedMouth = WormholeMouthBlockEntity.near(level, worldPosition);
        active = cachedMouth != null && cachedMouth.portActive(this);
    }

    /** 搬送または接続先の表示で必要になったときだけ、同じ口・同じ番号の一覧を取得する。 */
    private void refreshTargets() {
        refreshMouth();
        if (!active || (targetsReady && targets.valid())) return;
        targetsReady = true;
        targets = PortTargets.EMPTY;
        WormholeMouthBlockEntity remote = cachedMouth.partner();
        if (remote != null && remote.getLevel() instanceof ServerLevel other) {
            targets = remote.targetsFor(other, channel);
        }
    }

    void collectTargets(ServerLevel server, int requested, PortTargets result) {
        if (!loaded || isRemoved() || channel != requested) return;
        if (neighbors == null) neighbors = new PortTargets.Neighbors(server, worldPosition);
        result.collect(server, worldPosition, neighbors);
    }

    /** 働いている（上限の数に入っている）ときだけ、手前の口。 */
    @Nullable
    private WormholeMouthBlockEntity mouth() {
        refreshTargets();
        return active ? cachedMouth : null;
    }

    public boolean connected() {
        refreshTargets();
        return active && !(targets.energy.isEmpty() && targets.items.isEmpty() && targets.fluids.isEmpty());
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
        AbstractMachineBlock.updateLit(port, lit, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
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
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.ENERGY -> targets.energy.size();
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.ITEMS -> targets.items.size();
                case io.github.genichimaruo.singulo.machine.DeviceMenu.Port.FLUIDS -> targets.fluids.size();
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
                    Set<WormholePortBlockEntity> bucket = ports.byChunk.get(ChunkPos.pack(x, z));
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

    /** 別の搬送先の撤去で一覧全体が無効になっても、両端の口と今回の窓口が残れば受け渡せる。 */
    private PortTargets currentTargets(WormholeMouthBlockEntity local, WormholeMouthBlockEntity remote) {
        return mouth() == local && local.partner() == remote ? targets : PortTargets.EMPTY;
    }

    private final class Energy implements LongEnergyHandler {
        @Override
        public long insertLong(long amount, TransactionContext tx) {
            return transfer(amount, tx, true);
        }

        @Override
        public long extractLong(long amount, TransactionContext tx) {
            return transfer(amount, tx, false);
        }

        private long transfer(long amount, TransactionContext tx, boolean insert) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy transfer");
            if (busy || amount == 0) return 0;
            var local = mouth();
            var remote = local == null ? null : local.partner();
            if (remote == null) return 0;
            var route = targets;
            long limit = Math.min(amount, Math.min(local.energyBudget(), remote.energyBudget()));
            long moved = 0;
            busy = true;
            try {
                for (var target : route.energy) {
                    if (moved >= limit || !route.valid()) break;
                    try (var step = Transaction.open(tx)) {
                        long room = limit - moved;
                        long sent = insert ? LongEnergyHandler.insert(target, room, step)
                                : LongEnergyHandler.extract(target, room, step);
                        if (sent <= 0 || sent > room) continue;
                        if (!route.valid() && !currentTargets(local, remote).energy.contains(target)) break;
                        step.commit();
                        moved += sent;
                    }
                }
                if (moved > 0) {
                    local.useEnergy(moved, tx);
                    remote.useEnergy(moved, tx);
                }
                return moved;
            } finally {
                busy = false;
            }
        }

        public long getAmountAsLong(){refreshTargets();long sum=0;for(var t:targets.energy){long n=t.getAmountAsLong();sum=Long.MAX_VALUE-sum<n?Long.MAX_VALUE:sum+n;}return sum;}
        public long getCapacityAsLong(){refreshTargets();long sum=0;for(var t:targets.energy){long n=t.getCapacityAsLong();sum=Long.MAX_VALUE-sum<n?Long.MAX_VALUE:sum+n;}return sum;}
        public boolean canReceive(){return mouth()!=null&&!targets.energy.isEmpty();}
        public boolean canExtract(){return mouth()!=null&&!targets.energy.isEmpty();}
    }

    // ------------------------------------------------------------------ アイテム（向こうの入れ物のスロットを並べて見せる）


    private final class Items implements IItemHandler, ResourceHandler<ItemResource> {
        private ResourceHandler<ItemResource> handler(int index,int[] local) {
            if(index < 0) return null;
            for(var h:targets.items) { int count=h.size(); if(index<count){local[0]=index;return h;} index-=count; }
            return null;
        }
        public int size(){if(mouth()==null)return 0;return targets.items.stream().mapToInt(ResourceHandler::size).sum();}
        public ItemResource getResource(int index){refreshTargets();int[] local={0};var h=handler(index,local);return h==null?ItemResource.EMPTY:h.getResource(local[0]);}
        public long getAmountAsLong(int index){refreshTargets();int[] local={0};var h=handler(index,local);return h==null?0:h.getAmountAsLong(local[0]);}
        public long getCapacityAsLong(int index,ItemResource resource){refreshTargets();int[] local={0};var h=handler(index,local);return h==null?0:h.getCapacityAsLong(local[0],resource);}
        public boolean isValid(int index,ItemResource resource){refreshTargets();int[] local={0};var h=handler(index,local);return h!=null&&h.isValid(local[0],resource);}
        @Override
        public int insert(int index, ItemResource resource, int amount, TransactionContext tx) {
            return transfer(index, resource, amount, tx, true);
        }

        @Override
        public int extract(int index, ItemResource resource, int amount, TransactionContext tx) {
            return transfer(index, resource, amount, tx, false);
        }

        private int transfer(int index, ItemResource resource, int amount, TransactionContext tx, boolean insert) {
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            if (busy || amount == 0) return 0;
            var local = mouth();
            var remote = local == null ? null : local.partner();
            if (remote == null) return 0;
            int limit = Math.min(amount, Math.min(local.itemBudget(), remote.itemBudget()));
            if (limit <= 0) return 0;
            var route = targets;
            int[] slot = {0};
            var target = handler(index, slot);
            if (target == null || !route.valid()) return 0;
            busy = true;
            try (var step = Transaction.open(tx)) {
                int moved = insert ? target.insert(slot[0], resource, limit, step)
                        : target.extract(slot[0], resource, limit, step);
                if (moved <= 0 || moved > limit) return 0;
                if (!route.valid() && !currentTargets(local, remote).items.contains(target)) return 0;
                local.useItems(moved, step);
                remote.useItems(moved, step);
                step.commit();
                return moved;
            } finally {
                busy = false;
            }
        }

        public int getSlots(){return size();}
        public ItemStack getStackInSlot(int index){return getResource(index).toStack(getAmountAsInt(index));}
        public ItemStack insertItem(int index,ItemStack stack,boolean simulate){return new io.github.genichimaruo.singulo.compat.ItemResourceView(this).insertItem(index,stack,simulate);}
        public ItemStack extractItem(int index,int amount,boolean simulate){return new io.github.genichimaruo.singulo.compat.ItemResourceView(this).extractItem(index,amount,simulate);}
        public int getSlotLimit(int index){return getCapacityAsInt(index,ItemResource.EMPTY);}
        public boolean isItemValid(int index,ItemStack stack){return !stack.isEmpty()&&isValid(index,ItemResource.of(stack));}
    }
    public ResourceHandler<ItemResource> transferItems(){return items;}

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("channel", channel);
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int value = Math.floorMod(tag.getIntOr("channel", 0), io.github.genichimaruo.singulo.machine.DeviceMenu.Port.MAX_CHANNEL + 1);
        if (loaded && channel != value) PortTargets.routesChanged();
        channel = value;
    }

    // ------------------------------------------------------------------ 液体

    public final class Fluids implements IFluidHandler,
            ResourceHandler<FluidResource>,
            io.github.genichimaruo.singulo.pipe.PipeFluidFilter {
        private final boolean fromPipe;
        Fluids(boolean fromPipe) { this.fromPipe = fromPipe; }
        private final IFluidHandler legacy = new io.github.genichimaruo.singulo.compat.FluidResourceView(this);
        public boolean pipeAccepts(FluidStack fluid) {
            refreshTargets();
            for (var h : targets.fluids) if (PipeFluidFilter.accepts(h, fluid)) return true;
            return false;
        }
        private record Slot(ResourceHandler<FluidResource> handler, int local) {}
        private Slot slot(int index) {
            if (index < 0 || mouth() == null) return null;
            for (var h : targets.fluids) { int count = h.size(); if (index < count) return new Slot(h, index); index -= count; }
            return null;
        }
        public int size() { if (mouth() == null) return 0; return targets.fluids.stream().mapToInt(ResourceHandler::size).sum(); }
        public FluidResource getResource(int index) {
            var s = slot(index); return s == null ? FluidResource.EMPTY : s.handler.getResource(s.local);
        }
        public long getAmountAsLong(int index) { var s = slot(index); return s == null ? 0 : s.handler.getAmountAsLong(s.local); }
        public long getCapacityAsLong(int index, FluidResource fluid) { var s = slot(index); return s == null ? 0 : s.handler.getCapacityAsLong(s.local, fluid); }
        public boolean isValid(int index, FluidResource fluid) { var s = slot(index); return s != null && s.handler.isValid(s.local, fluid); }
        public int insert(int index, FluidResource fluid, int amount, TransactionContext tx) { return transfer(index, fluid, amount, tx, true); }
        public int extract(int index, FluidResource fluid, int amount, TransactionContext tx) { return transfer(index, fluid, amount, tx, false); }
        public int insert(FluidResource fluid, int amount, TransactionContext tx) { return transfer(-1, fluid, amount, tx, true); }
        public int extract(FluidResource fluid, int amount, TransactionContext tx) { return transfer(-1, fluid, amount, tx, false); }
        private int transfer(int index, FluidResource fluid, int amount, TransactionContext tx, boolean insert) {
            TransferPreconditions.checkNonEmptyNonNegative(fluid, amount);
            var mouth = mouth();
            var partner = mouth == null ? null : mouth.partner();
            if (busy || partner == null || amount == 0) return 0;
            int limit = Math.min(amount, Math.min(mouth.fluidBudget(), partner.fluidBudget())), moved = 0;
            if (limit <= 0) return 0;
            var route = targets;
            Slot selected = index < 0 ? null : slot(index);
            if (index >= 0 && selected == null) return 0;
            busy = true;
            try {
                if (selected != null) {
                    moved = move(route, mouth, partner, selected.handler, selected.local, fluid, limit, tx, insert);
                } else {
                    for (var target : route.fluids) {
                        if (moved >= limit || !route.valid()) break;
                        moved += move(route, mouth, partner, target, -1, fluid, limit - moved, tx, insert);
                    }
                }
                if (moved > 0) {
                    mouth.useFluid(moved, tx);
                    partner.useFluid(moved, tx);
                }
                return moved;
            } finally {
                busy = false;
            }
        }

        private int move(PortTargets route, WormholeMouthBlockEntity local, WormholeMouthBlockEntity remote,
                         ResourceHandler<FluidResource> target, int index, FluidResource fluid, int limit,
                         TransactionContext tx, boolean insert) {
            if (fromPipe && (insert ? !PipeFluidFilter.accepts(target, fluid.toStack(1)) : route.pipeInputOnly.contains(target))) return 0;
            if (!route.valid()) return 0;
            try (var step = Transaction.open(tx)) {
                int sent;
                if (index < 0) {
                    sent = insert ? target.insert(fluid, limit, step) : target.extract(fluid, limit, step);
                } else {
                    sent = insert ? target.insert(index, fluid, limit, step) : target.extract(index, fluid, limit, step);
                }
                if (sent <= 0 || sent > limit) return 0;
                if (!route.valid() && !currentTargets(local, remote).fluids.contains(target)) return 0;
                step.commit();
                return sent;
            }
        }

        public int getTanks() { return size(); }
        public FluidStack getFluidInTank(int index) { return legacy.getFluidInTank(index); }
        public int getTankCapacity(int index) { return legacy.getTankCapacity(index); }
        public boolean isFluidValid(int index, FluidStack stack) { return legacy.isFluidValid(index, stack); }
        public int fill(FluidStack stack, FluidAction action) { return legacy.fill(stack, action); }
        public FluidStack drain(FluidStack stack, FluidAction action) { return legacy.drain(stack, action); }
        public FluidStack drain(int amount, FluidAction action) { return legacy.drain(amount, action); }
    }
}
