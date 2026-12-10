package io.github.genichimaruo.singulo.control;

import io.github.genichimaruo.singulo.android.AndroidProgram;
import io.github.genichimaruo.singulo.android.ProgramServerBudget;
import io.github.genichimaruo.singulo.android.program.Library;
import io.github.genichimaruo.singulo.android.program.Program;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.android.program.ProgramError;
import io.github.genichimaruo.singulo.android.program.Values;
import io.github.genichimaruo.singulo.android.program.Vm;
import io.github.genichimaruo.singulo.android.work.WorkLocationCardItem;
import io.github.genichimaruo.singulo.api.android.AndroidOrders;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.monitor.StatusLampBlock;
import io.github.genichimaruo.singulo.monitor.StatusProbe;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * 制御ターミナル（ファクトリー・コントローラ。0.26.0）。プログラムカードの文を、アンドロイドと同じ言語（{@link Program}・{@link Vm}）で
 * 動かし、工場モニターと同じ範囲（サーバーラックで広がる）の装置・電力網・P リアクター・誘引ビーコン・入れ物を調べ、レッドストーン
 * 信号・装置の電源・作業指令台への注文・アンドロイドへの一斉指令を出す。
 *
 * <ul>
 *   <li>動かす枠・訳す枠・値の量は、アンドロイドと同じサーバー全体の枠（{@link ProgramServerBudget}）を分け合う。</li>
 *   <li>世界には持ち主の名義で触れる（{@code level.mayInteract}、シールドの許可証 {@link ShieldTowerBlockEntity#locked}、
 *       ほかの mod の守りの {@code RightClickBlock}）。読み込まれていない場所は読み込まず、調べると None・0、操作は False。</li>
 *   <li>持ち主のいないターミナルは動かない（最初に開いた人が持ち主になる）。</li>
 *   <li>プログラムが動くあいだ、1 tick に {@value #USE_FE} FE を使う。電力は下の段のどの面からでも入れる（{@value #CAPACITY} FE までためる）。
 *       足りなければ止まって待つ（{@link #S_NO_POWER}。出している信号はそのまま）。</li>
 *   <li>信号は下の段の上の面からは出さない（画面に覆われている）。"up" は {@code top_covered} の誤り。</li>
 *   <li>プログラムの変数は保存しない。読み込み直すと最初から動く。信号の出力と、出した注文の受付番号は保存する。</li>
 * </ul>
 */
public class FactoryControllerBlockEntity extends BlockEntity implements AbstractMachineBlock.MenuOpener,
        AbstractMachineBlock.BreakListener, MachineReport.Source, Vm.Host {
    public static final int SLOT_PROGRAM = 0, POINTS = 8, SLOTS = 1 + POINTS;
    /** 画面へ送る数（ContainerData）。 */
    public static final int D_STATUS = 0, D_LINE = 1, D_RANGE = 2, D_RACKS = 3, D_ENABLED = 4, D_OUT_LO = 5, D_OUT_HI = 6, D_ENERGY = 7, D_COUNT = 8;
    /** 様子。 */
    public static final int S_NONE = 0, S_RUNNING = 1, S_WAITING = 2, S_DONE = 3, S_ERROR = 4, S_OFF = 5, S_NO_CARD = 6, S_NO_POWER = 7;
    /** 電力: ためられる量・1 tick に受け取る量・動くあいだ 1 tick に使う量（画面へは16bitで送るので 32767 未満）。 */
    public static final int CAPACITY = 20_000, MAX_INTAKE = 1_000, USE_FE = 20;
    public static final int BUTTON_RESTART = 0, BUTTON_TOGGLE = 1, BUTTON_WATCH_ON = 2, BUTTON_WATCH_OFF = 3;
    /** 装置の一覧・電力のまとめを取り直す間隔（同じ秒のうちは写しを返す）。 */
    static final int SCAN_TICKS = 20;
    public static final int MAX_MACHINES = 128;
    /** 注文: 1秒に1つ、まだ終わっていない受付は4つまで。終わった受付の結果は16まで覚える。 */
    static final int ORDER_COOLDOWN = 20, MAX_ORDERS = 4, ORDER_RESULTS = 16;
    static final int SAY_BURST = 8, SAY_REFILL = 5, LOG_SIZE = 8;
    /** 画面を開いている人へ様子を送る間隔。 */
    static final int SYNC_TICKS = 10;
    /** 操作のボタンを受け付ける間隔。 */
    static final int BUTTON_COOLDOWN = 10;
    static final int MAX_FILTERS = 64;

    public record Point(String name, BlockPos pos) {}

    private record Pending(UUID request, long ticket) {}

    @Nullable
    private UUID owner;
    private boolean enabled = true;
    private final int[] outputs = new int[6];
    private final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot == SLOT_PROGRAM ? ProgramCardItem.isCard(stack) : WorkLocationCardItem.isCard(stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            configDirty = true;
            setChanged();
        }
    };
    private final List<Pending> orders = new ArrayList<>();
    private final LinkedHashMap<Long, String> orderResults = new LinkedHashMap<>();
    private long nextTicket = 1;

    // ------------------------------------------------------------------ 動かしている様子（保存しない）
    private boolean configDirty = true;
    /** 読み込んだ直後: 動かし直しても、保存してあった面の信号は消さない（つながった仕掛けが一瞬切れないように）。 */
    private boolean keepOutputs;
    private String source = "";
    private List<Point> points = List.of();
    @Nullable
    private Vm vm;
    @Nullable
    private ProgramError failure;
    private int finishedLine;
    private boolean pendingCompile;
    private int waitTicks;
    private int sayTokens = SAY_BURST, sayRefill;
    private String lastSaid = "";
    private final ArrayDeque<String> log = new ArrayDeque<>();
    private final Map<String, Predicate<ItemStack>> itemCache = new HashMap<>();
    private long scanTick = Long.MIN_VALUE / 2;
    @Nullable
    private Scan scan;
    private int racks;
    private long lastOrder = Long.MIN_VALUE / 2, lastButton = Long.MIN_VALUE / 2;
    private int stored;

    /** 受け取るだけの電力の入口（下の段のどの面からでも）。 */
    private final IEnergyStorage energy = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            int take = Math.max(0, Math.min(Math.min(amount, MAX_INTAKE), CAPACITY - stored));
            if (!simulate && take > 0) {
                stored += take;
                setChanged();
            }
            return take;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return stored;
        }

        @Override
        public int getMaxEnergyStored() {
            return CAPACITY;
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    };

    /** 範囲の装置の写し（1秒ごとに取り直す）。 */
    record Scan(List<Values.Info> machines, Values.Info power) {}

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case D_STATUS -> status();
                case D_LINE -> line();
                case D_RANGE -> range();
                case D_RACKS -> racks;
                case D_ENABLED -> enabled ? 1 : 0;
                case D_OUT_LO -> outputs[0] | outputs[1] << 4 | outputs[2] << 8;
                case D_OUT_HI -> outputs[3] | outputs[4] << 4 | outputs[5] << 8;
                case D_ENERGY -> stored;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {}

        @Override
        public int getCount() {
            return D_COUNT;
        }
    };

    public FactoryControllerBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.FACTORY_CONTROLLER.get(), pos, state);
    }

    public IEnergyStorage energy() {
        return energy;
    }

    public int stored() {
        return stored;
    }

    // ------------------------------------------------------------------ 持ち主・中身

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
        setChanged();
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public ItemStackHandler items() {
        return items;
    }

    public ContainerData data() {
        return data;
    }

    /** 画面を開き、プログラムを扱える人: 持ち主と、持ち主と同じチームの人。持ち主がいなければ、だれでも（開いた人が持ち主になる）。 */
    public boolean mayUse(Player player) {
        return owner == null || owner.equals(player.getUUID())
                || io.github.genichimaruo.singulo.item.TeamSharing.sameTeam(level, owner, player);
    }

    public boolean enabled() {
        return enabled;
    }

    /** 面の出力（0〜15）。 */
    public int output(Direction face) {
        return outputs[face.get3DDataValue()];
    }

    /** 範囲（工場モニターと同じ: 16 ブロック、そばのサーバーラック1台ごとに 8 広がる。4台まで）。 */
    public int range() {
        return FactoryMonitor.BASE_RANGE + racks * FactoryMonitor.RACK_RANGE;
    }

    public int racks() {
        return racks;
    }

    /** そばのサーバーラックの数（読み込まれた場所だけ数える）。 */
    private int countRacks(ServerLevel level) {
        int n = 0;
        int r = FactoryMonitor.RACK_REACH;
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-r, -r, -r), worldPosition.offset(r, r, r))) {
            if (level.isLoaded(p) && level.getBlockState(p).is(SinguloBlocks.SERVER_RACK.get()) && ++n >= FactoryMonitor.MAX_RACKS) {
                break;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ 画面

    @Override
    public void openMenu(ServerPlayer player) {
        if (player.isSpectator()) return;
        if (!mayUse(player)) {
            player.displayClientMessage(Component.translatable("gui.singulo.factory_controller.not_yours").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (owner == null) setOwner(player.getUUID());
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new FactoryControllerMenu(id, inv, worldPosition, items, data),
                Component.translatable(getBlockState().getBlock().getDescriptionId())), buf -> buf.writeBlockPos(worldPosition));
    }

    /** 画面のボタン（サーバー。メニューが確かめてから呼ぶ）。 */
    boolean button(int id) {
        if (level == null) return false;
        long now = level.getGameTime();
        if ((id == BUTTON_RESTART || id == BUTTON_TOGGLE) && now - lastButton < BUTTON_COOLDOWN) return false;
        switch (id) {
            case BUTTON_RESTART -> {
                lastButton = now;
                enabled = true;
                restart();
                setChanged();
                return true;
            }
            case BUTTON_TOGGLE -> {
                lastButton = now;
                enabled = !enabled;
                restart();
                setChanged();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** 書く画面から保存（サーバー。メニューが確かめてから呼ぶ）。最初から動かし直す。 */
    void saveProgram(String text) {
        ItemStack card = items.getStackInSlot(SLOT_PROGRAM);
        if (!ProgramCardItem.isCard(card) || text.length() > Program.MAX_SOURCE) return;
        ItemStack copy = card.copy();
        ProgramCardItem.setSource(copy, text);
        items.setStackInSlot(SLOT_PROGRAM, copy);
        configDirty = true;
    }

    @Override
    public void onBroken(Level level) {
        for (int i = 0; i < SLOTS; i++) {
            Block.popResource(level, worldPosition, items.getStackInSlot(i));
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
        stopProgram();
        java.util.Arrays.fill(outputs, 0);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        stopProgram();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        stopProgram();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        configDirty = true;
    }

    // ------------------------------------------------------------------ 動かす

    /** 設定（カードの文と場所）を読み直す。変わっていれば最初から。 */
    private void configure() {
        configDirty = false;
        ItemStack card = items.getStackInSlot(SLOT_PROGRAM);
        String text = ProgramCardItem.source(card);
        List<Point> pts = new ArrayList<>();
        for (int i = 0; i < POINTS; i++) {
            ItemStack c = items.getStackInSlot(1 + i);
            BlockPos p = WorkLocationCardItem.pos(c);
            if (p != null && level != null && WorkLocationCardItem.sameDimension(c, level)) {
                Component custom = c.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
                pts.add(new Point(custom != null ? custom.getString(Values.MAX_STRING).strip() : "p" + (i + 1), p.immutable()));
            }
        }
        boolean keep = keepOutputs;
        keepOutputs = false;
        if (!text.equals(source) || !pts.equals(points) || vm == null && failure == null && finishedLine == 0 && !pendingCompile) {
            source = text;
            points = List.copyOf(pts);
            restart(!keep);
        }
    }

    /** 最初から動かす（信号の出力も消す）。 */
    void restart() {
        restart(true);
    }

    private void restart(boolean clear) {
        stopProgram();
        failure = null;
        finishedLine = 0;
        lastSaid = "";
        log.clear();
        if (clear || !enabled || source.isBlank()) clearOutputs();
        pendingCompile = enabled && !source.isBlank();
    }

    /** 動かしていた値を手放す（何度呼んでもよい）。 */
    private void stopProgram() {
        if (vm != null) vm.close();
        vm = null;
        waitTicks = 0;
        pendingCompile = false;
        itemCache.clear();
        scan = null;
    }

    private void clearOutputs() {
        boolean any = false;
        for (int i = 0; i < outputs.length; i++) {
            any |= outputs[i] != 0;
            outputs[i] = 0;
        }
        if (any) signalChanged();
    }

    private void signalChanged() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
            for (Direction d : Direction.values()) {
                level.updateNeighborsAtExceptFromFacing(worldPosition.relative(d), getBlockState().getBlock(), d.getOpposite());
            }
        }
    }

    public int status() {
        if (failure != null) return S_ERROR;
        if (!ProgramCardItem.isCard(items.getStackInSlot(SLOT_PROGRAM))) return S_NO_CARD;
        if (!enabled) return S_OFF;
        if (finishedLine > 0) return S_DONE;
        if (vm == null && !pendingCompile) return S_NONE;
        if (stored < USE_FE) return S_NO_POWER;
        return waitTicks > 0 ? S_WAITING : S_RUNNING;
    }

    public int line() {
        if (failure != null) return failure.line();
        return vm == null ? finishedLine : vm.line();
    }

    /** 画面に出す一言: 誤りなら「e」＋キーと引数、そうでなければ最後に say した言葉（区切りは \u0001）。 */
    public String message() {
        ProgramError e = failure;
        if (e != null) {
            return "e\u0001" + e.key() + (e.args().length == 0 ? "" : "\u0001" + String.join("\u0001", e.args()));
        }
        return lastSaid.isEmpty() ? "" : "s\u0001" + lastSaid;
    }

    public List<String> logLines() {
        return List.copyOf(log);
    }

    public List<String> watch() {
        return vm == null ? List.of() : vm.watch();
    }

    @Nullable
    public ProgramError failure() {
        return failure;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, FactoryControllerBlockEntity be) {
        if (!(level instanceof ServerLevel server)) return;
        long now = level.getGameTime();
        if ((now + pos.hashCode()) % 20 == 0) {
            int r = be.countRacks(server);
            if (r != be.racks) {
                be.racks = r;
                be.scan = null;
            }
            be.settleOrders(server);
        }
        if (be.configDirty || (now + pos.hashCode()) % 20 == 0) be.configure();
        be.run(server);
        // 画面の灯: 動いている（待っているも含む）あいだだけ点ける。変わったときだけ書く
        int s = be.status();
        boolean lit = s == S_RUNNING || s == S_WAITING;
        if (state.hasProperty(AbstractMachineBlock.LIT) && state.getValue(AbstractMachineBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
        if (now % SYNC_TICKS == 0) be.syncViewers(server);
    }

    private void run(ServerLevel level) {
        if (owner == null || !enabled || vm == null && !pendingCompile) return;
        // 電力がなければ止まって待つ（使うのは動くときだけ。サーバー全体の枠で順番が回ってこなかった tick は使わない）
        if (stored < USE_FE) return;
        ProgramServerBudget budget = ProgramServerBudget.get(level.getServer());
        int tick = level.getServer().getTickCount();
        if (pendingCompile) {
            if (!budget.tryCompile(tick)) return;
            pendingCompile = false;
            try {
                vm = Program.compile(source).start(worldPosition.asLong() ^ level.getGameTime(), budget.memory());
            } catch (ProgramError e) {
                failure = e;
                stopProgram();
                tellOwner(level, e);
                return;
            }
        }
        if (!budget.tryExecute(tick)) return;
        stored -= USE_FE;
        setChanged();
        if (sayTokens < SAY_BURST && ++sayRefill >= SAY_REFILL) {
            sayRefill = 0;
            sayTokens++;
        }
        Vm active = vm;
        if (waitTicks > 0) {
            if (--waitTicks > 0) return;
            active.resume(null);
        }
        Vm.State state = active.run(this, Vm.TICK_BUDGET);
        if (vm == active && (state == Vm.State.ERROR || state == Vm.State.DONE)) {
            failure = active.error();
            finishedLine = active.line();
            stopProgram();
            if (failure != null) tellOwner(level, failure);
        }
    }

    private void tellOwner(ServerLevel level, ProgramError e) {
        ServerPlayer p = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
        if (p != null) {
            p.sendSystemMessage(Component.translatable("program.singulo.stopped",
                    Component.translatable(getBlockState().getBlock().getDescriptionId()), e.describe()).withStyle(ChatFormatting.RED));
        }
    }

    /** 画面を開いている人へ、様子と最近の言葉、（見張りを頼んだ人には）変数を送る。 */
    private void syncViewers(ServerLevel level) {
        List<String> watch = null;
        for (ServerPlayer p : level.players()) {
            if (p.containerMenu instanceof FactoryControllerMenu menu && menu.boundTo(this)) {
                if (watch == null) watch = watch();
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new io.github.genichimaruo.singulo.network.ProgramWatchPayload(
                        menu.containerId, status(), line(), message(), logLines(), menu.watching() ? watch : List.of()));
            }
        }
    }

    // ------------------------------------------------------------------ 関数（Vm.Host）

    @Override
    public Object call(String name, List<Object> args) {
        ServerLevel level = (ServerLevel) this.level;
        if (!Library.available(name, Library.CONTROLLER)) {
            throw Library.FUNCTIONS.containsKey(name) ? new ProgramError("not_here", name) : new ProgramError("unknown_function", name);
        }
        return switch (name) {
            case "wait" -> {
                double s = number(args.get(0));
                waitTicks = (int) Math.max(1, Math.min(20 * 3600, Math.round(s * 20)));
                yield Vm.PENDING;
            }
            case "say", "print" -> {
                say(level, args);
                yield null;
            }
            case "count_at" -> {
                BlockPos p = target(args.get(0));
                Predicate<ItemStack> what = args.size() < 2 ? null : item(args.get(1));
                if (!level.isLoaded(p) || !mayAccessStorage(level, p)) yield 0L;
                IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, p, null);
                if (h == null) yield 0L;
                if (h.getSlots() > 4096) throw new ProgramError("too_big");
                long n = 0;
                for (int i = 0; i < h.getSlots(); i++) {
                    ItemStack s = h.getStackInSlot(i);
                    if (!s.isEmpty() && (what == null || what.test(s))) n += s.getCount();
                }
                yield n;
            }
            case "block" -> {
                BlockPos p = target(args.get(0));
                yield level.isLoaded(p) ? BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).toString() : null;
            }
            case "redstone" -> {
                BlockPos p = target(args.get(0));
                yield (long) (level.hasChunksAt(p.offset(-2, 0, -2), p.offset(2, 0, 2)) ? level.getBestNeighborSignal(p) : 0);
            }
            case "here" -> Values.Pos.of(worldPosition);
            case "point" -> Values.Pos.of(target(args.get(0)));
            case "points" -> {
                List<Object> names = new ArrayList<>();
                for (Point pt : points) names.add(pt.name());
                yield new Values.PList(names);
            }
            case "is_day" -> level.isDay();
            case "time" -> level.getDayTime() % 24000;
            case "raid_wave" -> {
                var b = LureBeaconBlockEntity.activeNear(level, Vec3.atCenterOf(worldPosition));
                yield b == null ? 0L : (long) b.wave();
            }
            case "raid_core" -> {
                var b = LureBeaconBlockEntity.activeNear(level, Vec3.atCenterOf(worldPosition));
                yield b == null ? null : (long) Math.round(100.0 * b.integrity() / LureBeaconBlockEntity.MAX_INTEGRITY);
            }
            case "raid_next" -> {
                var b = LureBeaconBlockEntity.activeNear(level, Vec3.atCenterOf(worldPosition));
                yield b == null ? null : b.secondsToNextWave();
            }
            case "distance" -> Vec3.atCenterOf(target(args.get(0))).distanceTo(Vec3.atCenterOf(target(args.get(1))));
            case "machines" -> new Values.PList(new ArrayList<>(scan(level).machines()));
            case "machine" -> {
                BlockPos p = target(args.get(0));
                if (!level.isLoaded(p)) yield null;
                BlockEntity be = level.getBlockEntity(p);
                MachineReport r = be == null ? null : FactoryMonitor.report(level, be);
                yield r == null ? null : machineInfo(be, r);
            }
            case "power" -> scan(level).power();
            case "set_power" -> {
                BlockPos p = target(args.get(0));
                boolean on = Values.truthy(args.get(1));
                if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof MachineBlockEntity machine) || !mayInteract(level, p)) {
                    yield false;
                }
                if (machine.enabled() != on) {
                    machine.togglePower();
                    scan = null;
                }
                yield true;
            }
            case "reactor" -> {
                BlockPos p = target(args.get(0));
                yield level.isLoaded(p) && level.getBlockEntity(p) instanceof PenroseReactorBlockEntity r ? reactorInfo(level, r) : null;
            }
            case "set_reactor" -> setReactor(level, target(args.get(0)), text(args.get(1)), args.get(2));
            case "beacon" -> {
                LureBeaconBlockEntity b;
                if (args.isEmpty() || args.get(0) == null) {
                    b = LureBeaconBlockEntity.activeNear(level, Vec3.atCenterOf(worldPosition));
                } else {
                    BlockPos p = target(args.get(0));
                    b = level.isLoaded(p) && level.getBlockEntity(p) instanceof LureBeaconBlockEntity l ? l : null;
                }
                yield b == null ? null : beaconInfo(b);
            }
            case "emit" -> {
                emit(args.get(0), Values.integer(args.get(1)));
                yield null;
            }
            case "set_lamp" -> setLamp(level, target(args.get(0)), lampStatus(args.get(1)));
            case "set_sign" -> setSign(level, target(args.get(0)), args);
            case "order" -> order(level, target(args.get(0)), text(args.get(1)), Values.integer(args.get(2)));
            case "order_status" -> orderStatus(level, Values.integer(args.get(0)));
            case "broadcast" -> {
                String topic = text(args.get(0));
                double r = args.size() >= 3 ? number(args.get(2)) : range();
                if (!(r > 0) || r > range()) throw new ProgramError("bad_radius", Values.repr(args.get(2)), range());
                yield AndroidProgram.broadcast(level, Vec3.atCenterOf(worldPosition), owner, topic, args.size() >= 2 ? args.get(1) : null, r,
                        Component.translatable(getBlockState().getBlock().getDescriptionId()).getString(64), worldPosition);
            }
            default -> throw new ProgramError("unknown_function", name);
        };
    }

    // ------------------------------------------------------------------ 引数

    private static double number(Object v) {
        if (v instanceof Long l) return l;
        if (v instanceof Double d) return d;
        throw new ProgramError("not_number", Values.typeName(v));
    }

    private static String text(Object v) {
        if (!(v instanceof String s)) throw new ProgramError("not_text", Values.typeName(v));
        return s;
    }

    /** 場所の引数（場所・場所の名前・場所の番号）を、範囲を確かめてブロックの場所に。 */
    BlockPos target(Object v) {
        BlockPos p = null;
        if (v instanceof Values.Pos pos) {
            p = pos.block();
        } else if (v instanceof String name) {
            for (Point pt : points) {
                if (pt.name().equals(name)) {
                    p = pt.pos();
                    break;
                }
            }
            if (p == null && name.matches("p[1-8]")) {
                int slot = name.charAt(1) - '1';
                BlockPos at = WorkLocationCardItem.pos(items.getStackInSlot(1 + slot));
                if (at != null && level != null && WorkLocationCardItem.sameDimension(items.getStackInSlot(1 + slot), level)) p = at;
            }
            if (p == null) throw new ProgramError("no_point", name);
        } else if (v instanceof Long index) {
            if (index < 1 || index > points.size()) throw new ProgramError("no_point", index);
            p = points.get((int) (index - 1)).pos();
        } else {
            throw new ProgramError("not_position", Values.typeName(v));
        }
        if (!inRange(p)) throw new ProgramError("out_of_range", Values.repr(Values.Pos.of(p)), range());
        return p;
    }

    boolean inRange(BlockPos p) {
        int r = range();
        return Math.abs((long) p.getX() - worldPosition.getX()) <= r && Math.abs((long) p.getY() - worldPosition.getY()) <= r
                && Math.abs((long) p.getZ() - worldPosition.getZ()) <= r;
    }

    @Nullable
    private Predicate<ItemStack> item(@Nullable Object v) {
        if (v == null) return null;
        String s = text(v);
        Predicate<ItemStack> cached = itemCache.get(s);
        if (cached != null) return cached;
        Predicate<ItemStack> p;
        if (s.startsWith("#")) {
            ResourceLocation id = ResourceLocation.tryParse(s.substring(1));
            if (id == null) throw new ProgramError("bad_item", s);
            TagKey<Item> tag = TagKey.create(net.minecraft.core.registries.Registries.ITEM, id);
            p = stack -> stack.is(tag);
        } else {
            Item item = itemById(s);
            p = stack -> stack.is(item);
        }
        if (itemCache.size() < MAX_FILTERS && s.length() <= 256) itemCache.put(s, p);
        return p;
    }

    private static Item itemById(String s) {
        ResourceLocation id = ResourceLocation.tryParse(s.contains(":") ? s : "minecraft:" + s);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) throw new ProgramError("bad_item", s);
        return BuiltInRegistries.ITEM.get(id);
    }

    // ------------------------------------------------------------------ 守り

    /** 持ち主の代わりのプレイヤー（ターミナルの場所に立つ）。 */
    private Player actor(ServerLevel level) {
        UUID id = owner == null ? UUID.nameUUIDFromBytes("singulo:factory_controller".getBytes(java.nio.charset.StandardCharsets.UTF_8)) : owner;
        var as = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(id, "[Singulo Controller]"));
        as.moveTo(worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 0.5, 0, 0);
        return as;
    }

    /** 持ち主として、そのブロックを使ってよいか（保護・シールドの許可証・ほかの mod の守り）。 */
    boolean mayInteract(ServerLevel level, BlockPos p) {
        if (owner == null) return false;
        Player as = actor(level);
        if (!level.mayInteract(as, p) || ShieldTowerBlockEntity.locked(level, p, as)) return false;
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false);
        var event = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
                as, net.minecraft.world.InteractionHand.MAIN_HAND, p, hit);
        return !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled()
                && event.getUseBlock() != net.neoforged.neoforge.common.util.TriState.FALSE;
    }

    private boolean mayAccessStorage(ServerLevel level, BlockPos p) {
        if (!mayInteract(level, p)) return false;
        if (level.getBlockEntity(p) instanceof BaseContainerBlockEntity container && !container.canOpen(actor(level))) return false;
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof net.minecraft.world.level.block.ChestBlock
                && s.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
            BlockPos other = p.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(s));
            return inRange(other) && level.isLoaded(other) && mayInteract(level, other)
                    && !(level.getBlockEntity(other) instanceof BaseContainerBlockEntity c && !c.canOpen(actor(level)));
        }
        return true;
    }

    // ------------------------------------------------------------------ 調べる

    /** 範囲の装置（近い順、{@link #MAX_MACHINES} まで）と電力のまとめ。読み込まれたチャンクだけを見る。1秒のうちは写しを返す。 */
    Scan scan(ServerLevel level) {
        long now = level.getGameTime();
        if (scan != null && now - scanTick < SCAN_TICKS) return scan;
        int r = range();
        record Found(BlockEntity be, MachineReport report, double d) {}
        List<Found> found = new ArrayList<>();
        long produce = 0, consume = 0, stored = 0, capacity = 0;
        int machines = 0, running = 0, stalled = 0;
        for (int cx = (worldPosition.getX() - r) >> 4; cx <= (worldPosition.getX() + r) >> 4; cx++) {
            for (int cz = (worldPosition.getZ() - r) >> 4; cz <= (worldPosition.getZ() + r) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    BlockPos p = be.getBlockPos();
                    if (be == this || !inRange(p)) continue;
                    MachineReport rep = FactoryMonitor.report(level, be);
                    if (rep == null) continue;
                    machines++;
                    if (rep.state() == MachineReport.State.RUN) running++;
                    if (rep.state().stalled()) stalled++;
                    produce += rep.produce();
                    consume += rep.consume();
                    stored += rep.energy();
                    capacity += rep.capacity();
                    found.add(new Found(be, rep, p.distSqr(worldPosition)));
                }
            }
        }
        found.sort(java.util.Comparator.comparingDouble(Found::d).thenComparing(f -> f.be().getBlockPos()));
        List<Values.Info> list = new ArrayList<>();
        for (Found f : found) {
            if (list.size() >= MAX_MACHINES) break;
            list.add(machineInfo(f.be(), f.report()));
        }
        Map<String, Object> pw = new LinkedHashMap<>();
        pw.put("produce", produce);
        pw.put("consume", consume);
        pw.put("stored", stored);
        pw.put("capacity", capacity);
        pw.put("percent", capacity <= 0 ? 0L : Math.round(100.0 * stored / capacity));
        pw.put("machines", (long) machines);
        pw.put("running", (long) running);
        pw.put("stalled", (long) stalled);
        pw.put("range", (long) r);
        scan = new Scan(List.copyOf(list), new Values.Info("power", pw));
        scanTick = now;
        return scan;
    }

    private static Values.Info machineInfo(BlockEntity be, MachineReport r) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("pos", Values.Pos.of(be.getBlockPos()));
        f.put("id", BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString());
        f.put("name", Component.translatable(be.getBlockState().getBlock().getDescriptionId()).getString(64));
        f.put("state", r.state().name().toLowerCase(java.util.Locale.ROOT));
        f.put("running", r.state() == MachineReport.State.RUN);
        f.put("stalled", r.state().stalled());
        f.put("label", r.label().getString(96));
        f.put("energy", r.energy());
        f.put("capacity", r.capacity());
        f.put("produce", (long) r.produce());
        f.put("consume", (long) r.consume());
        f.put("progress", r.maxProgress() > 0 ? (long) Math.round(100.0 * r.progress() / r.maxProgress()) : null);
        f.put("on", !(be instanceof MachineBlockEntity m) || m.enabled());
        return new Values.Info("machine", f);
    }

    private static Values.Info reactorInfo(ServerLevel level, PenroseReactorBlockEntity r) {
        Map<String, Object> f = new LinkedHashMap<>();
        MachineReport rep = r.report();
        f.put("pos", Values.Pos.of(r.getBlockPos()));
        f.put("mass", r.mass());
        f.put("spin", r.spin());
        f.put("output", (long) rep.produce());
        f.put("stored", r.buffer());
        f.put("running", rep.state() == MachineReport.State.RUN);
        f.put("state", rep.state().name().toLowerCase(java.util.Locale.ROOT));
        f.put("spin_target", (long) r.spinTargetIndex());
        f.put("harvest", r.harvestMode());
        f.put("feed", (long) Math.round(r.feedInterval() / 20.0));
        return new Values.Info("reactor", f);
    }

    private static Values.Info beaconInfo(LureBeaconBlockEntity b) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("pos", Values.Pos.of(b.getBlockPos()));
        f.put("active", b.active());
        f.put("wave", (long) b.wave());
        f.put("core", (long) Math.round(100.0 * b.integrity() / LureBeaconBlockEntity.MAX_INTEGRITY));
        f.put("next", b.active() ? (Object) b.secondsToNextWave() : null);
        f.put("stage", (long) b.stage());
        return new Values.Info("beacon", f);
    }

    // ------------------------------------------------------------------ 操作

    /** P リアクターの設定: "spin"（目標の段 0〜4）・"harvest"（回収運転 True / False）・"feed"（ペレットを入れる間隔の秒）。 */
    private Object setReactor(ServerLevel level, BlockPos p, String setting, Object value) {
        if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof PenroseReactorBlockEntity r) || !mayInteract(level, p)) return false;
        switch (setting) {
            case "spin" -> {
                long i = Values.integer(value);
                if (i < 0 || i >= PenroseReactorBlockEntity.SPIN_TARGETS.length) throw new ProgramError("bad_value", "set_reactor");
                r.setSpinTargetIndex((int) i);
            }
            case "harvest" -> {
                if (r.harvestMode() != Values.truthy(value)) r.toggleHarvestMode();
            }
            case "feed" -> {
                double s = number(value);
                if (!(s >= 0) || s * 20 > PenroseReactorBlockEntity.MAX_FEED_INTERVAL) throw new ProgramError("bad_value", "set_reactor");
                r.setFeedInterval((int) Math.round(s * 20));
            }
            default -> throw new ProgramError("bad_setting", Values.repr(setting));
        }
        return true;
    }

    /** 面: 東西南北・上下（"north" など）、ターミナルの向きから "front"・"back"・"left"・"right"、全部の面は "all"。 */
    private void emit(Object side, long power) {
        if (power < 0 || power > 15) throw new ProgramError("bad_value", "emit");
        List<Direction> faces = faces(text(side));
        boolean changed = false;
        for (Direction d : faces) {
            int i = d.get3DDataValue();
            changed |= outputs[i] != power;
            outputs[i] = (int) power;
        }
        if (changed) signalChanged();
    }

    /** 信号を出せる面（上の面は画面に覆われている）。 */
    private static final List<Direction> ALL_FACES = List.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST);

    private List<Direction> faces(String side) {
        Direction facing = getBlockState().hasProperty(AbstractMachineBlock.FACING) ? getBlockState().getValue(AbstractMachineBlock.FACING) : Direction.NORTH;
        return switch (side.toLowerCase(java.util.Locale.ROOT)) {
            case "all" -> ALL_FACES;
            case "up" -> throw new ProgramError("top_covered", Values.repr(side));
            case "front" -> List.of(facing);
            case "back" -> List.of(facing.getOpposite());
            case "left" -> List.of(facing.getClockWise());
            case "right" -> List.of(facing.getCounterClockWise());
            default -> {
                Direction d = Direction.byName(side.toLowerCase(java.util.Locale.ROOT));
                if (d == null) throw new ProgramError("bad_side", Values.repr(side));
                if (d == Direction.UP) throw new ProgramError("top_covered", Values.repr(side));
                yield List.of(d);
            }
        };
    }

    // ------------------------------------------------------------------ 表示灯と看板（0.27.0）

    /**
     * 表示の状態の名前: "off"（消す）・"stop"・"idle"・"run"・"warn"。"auto" は自動に戻す（null を返す）。
     * ほかは誤り bad_status。
     */
    @Nullable
    static StatusProbe.Status lampStatus(Object v) {
        String s = text(v).toLowerCase(java.util.Locale.ROOT);
        return switch (s) {
            case "auto" -> null;
            case "off" -> StatusProbe.Status.NONE;
            case "stop" -> StatusProbe.Status.STOP;
            case "idle" -> StatusProbe.Status.IDLE;
            case "run" -> StatusProbe.Status.RUN;
            case "warn" -> StatusProbe.Status.WARN;
            default -> throw new ProgramError("bad_status", Values.repr(v));
        };
    }

    /** 状態表示灯の色を決める（"auto" で自動に戻す）。灯がない・読み込まれていない・守られている所は False。 */
    private boolean setLamp(ServerLevel level, BlockPos p, @Nullable StatusProbe.Status status) {
        if (!level.isLoaded(p)) return false;
        BlockState state = level.getBlockState(p);
        if (!(state.getBlock() instanceof StatusLampBlock) || !mayInteract(level, p)) return false;
        StatusLampBlock.setManual(level, p, state, status);
        return true;
    }

    /**
     * ホログラム看板を書く: set_sign(p, 名前, 状態, 補足の行)。名前が None なら名前は変えない。状態を省くと表示はそのまま、
     * "auto" で自動（付けた先の装置）に戻し、ほかの状態なら手動でその状態と補足の行を出す。set_sign(p, None) は自動に戻す。
     * 看板がない・読み込まれていない・守られている所は False。
     */
    private boolean setSign(ServerLevel level, BlockPos p, List<Object> args) {
        Object name = args.get(1);
        if (name != null) text(name);
        StatusProbe.Status status = null;
        boolean release = args.size() == 2 && name == null;
        if (args.size() >= 3) {
            if (args.get(2) == null) {
                status = StatusProbe.Status.NONE;
            } else {
                status = lampStatus(args.get(2));
                release = status == null;
            }
        }
        if (args.size() >= 4 && release) throw new ProgramError("bad_value", "set_sign");
        String line = args.size() >= 4 && args.get(3) != null ? Values.str(args.get(3)) : "";
        if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof HoloSignBlockEntity sign) || !mayInteract(level, p)) return false;
        if (name != null) sign.setText((String) name);
        if (release) {
            sign.releaseManual();
        } else if (status != null) {
            sign.setManual(status, line);
        }
        return true;
    }

    /** 作業指令台へ注文する（持ち主の名義）。受け付けたら注文の番号、断られたら None。1秒に1つ、終わっていない受付は4つまで。 */
    @Nullable
    private Object order(ServerLevel level, BlockPos console, String itemId, long count) {
        if (count < 1) throw new ProgramError("bad_value", "order");
        Item item = itemById(itemId);
        long now = level.getGameTime();
        if (owner == null || now - lastOrder < ORDER_COOLDOWN || orders.size() >= MAX_ORDERS) return null;
        lastOrder = now;
        if (!level.isLoaded(console) || !mayInteract(level, console)) return null;
        UUID request = UUID.randomUUID();
        var receipt = AndroidOrders.submit(level, console, owner, request, new ItemStack(item), count, List.of(), null);
        if (receipt.state() != AndroidOrders.State.RUNNING && !receipt.terminal()) return null;
        // Console order numbers are local to each console. Scripts need a ticket unique to this controller.
        long ticket = Math.max(nextTicket, receipt.orderId());
        nextTicket = ticket + 1;
        orders.add(new Pending(request, ticket));
        // 受付の場所は作業指令台に。見失わないよう、ターミナルにも保存する
        consoles.put(request, console.immutable());
        setChanged();
        return ticket;
    }

    private final Map<UUID, BlockPos> consoles = new HashMap<>();

    /** 注文の様子: "running"・"completed"・"cancelled"・"failed"。知らない番号なら None。 */
    @Nullable
    private Object orderStatus(ServerLevel level, long id) {
        String done = orderResults.get(id);
        if (done != null) return done;
        for (Pending p : orders) {
            if (p.ticket() == id) {
                BlockPos c = consoles.get(p.request());
                if (c == null || !level.isLoaded(c)) return "running";
                var r = AndroidOrders.status(level, c, owner, p.request());
                return r.state().name().toLowerCase(java.util.Locale.ROOT);
            }
        }
        return null;
    }

    /** 終わった受付を作業指令台から片づけ、結果だけ覚える（読み込まれた作業指令台だけ）。 */
    private void settleOrders(ServerLevel level) {
        if (orders.isEmpty() || owner == null) return;
        boolean changed = false;
        for (var it = orders.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            BlockPos c = consoles.get(p.request());
            if (c == null) {
                it.remove();
                changed = true;
                continue;
            }
            if (!level.isLoaded(c)) continue;
            var r = AndroidOrders.status(level, c, owner, p.request());
            if (r.terminal() || r.state() == AndroidOrders.State.UNKNOWN || r.state() == AndroidOrders.State.REJECTED
                    || r.state() == AndroidOrders.State.UNAVAILABLE) {
                if (r.terminal()) AndroidOrders.acknowledge(level, c, owner, p.request());
                orderResults.put(p.ticket(), r.terminal() ? r.state().name().toLowerCase(java.util.Locale.ROOT) : "failed");
                while (orderResults.size() > ORDER_RESULTS) orderResults.remove(orderResults.keySet().iterator().next());
                consoles.remove(p.request());
                it.remove();
                changed = true;
            }
        }
        if (changed) setChanged();
    }

    // ------------------------------------------------------------------ 話す

    private void say(ServerLevel level, List<Object> args) {
        StringBuilder b = new StringBuilder();
        for (Object o : args) {
            if (b.length() > 0) b.append(' ');
            b.append(Values.str(o));
            if (b.length() > 256) {
                b.setLength(256);
                break;
            }
        }
        String text = b.toString();
        lastSaid = text.length() > 64 ? text.substring(0, 64) : text;
        log.addLast(text.length() > 120 ? text.substring(0, 120) : text);
        while (log.size() > LOG_SIZE) log.removeFirst();
        if (sayTokens <= 0) return;
        sayTokens--;
        ServerPlayer p = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
        if (p != null) {
            p.sendSystemMessage(Component.translatable("program.singulo.say",
                    Component.translatable(getBlockState().getBlock().getDescriptionId()), text));
        }
    }

    // ------------------------------------------------------------------ 工場モニター・Jade

    @Override
    public MachineReport report() {
        int s = status();
        MachineReport.State state = switch (s) {
            case S_RUNNING, S_WAITING -> MachineReport.State.RUN;
            case S_ERROR -> MachineReport.State.WARN;
            case S_OFF -> MachineReport.State.OFF;
            case S_NO_POWER -> MachineReport.State.NO_POWER;
            default -> MachineReport.State.IDLE;
        };
        Component label = s == S_ERROR && failure != null ? failure.describe()
                : Component.translatable("gui.singulo.factory_controller.status." + s, line());
        return MachineReport.simple(state, label, stored, CAPACITY);
    }

    // ------------------------------------------------------------------ 保存

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putBoolean("enabled", enabled);
        tag.putIntArray("outputs", outputs);
        tag.putInt("energy", stored);
        tag.put("items", items.serializeNBT(registries));
        tag.putLong("next_ticket", nextTicket);
        ListTag list = new ListTag();
        for (Pending p : orders) {
            BlockPos c = consoles.get(p.request());
            if (c == null) continue;
            CompoundTag o = new CompoundTag();
            o.putUUID("request", p.request());
            o.putLong("order", p.ticket());
            o.putLong("console", c.asLong());
            list.add(o);
        }
        tag.put("orders", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        int[] out = tag.getIntArray("outputs");
        for (int i = 0; i < outputs.length; i++) outputs[i] = i < out.length ? Math.clamp(out[i], 0, 15) : 0;
        // 上の面は出さない（2ブロックになる前の世界で "up" に出していた信号も消す）
        outputs[Direction.UP.get3DDataValue()] = 0;
        stored = Math.clamp(tag.getInt("energy"), 0, CAPACITY);
        if (tag.contains("items", Tag.TAG_COMPOUND)) {
            ItemStackHandler loaded = new ItemStackHandler(SLOTS);
            loaded.deserializeNBT(registries, tag.getCompound("items"));
            for (int i = 0; i < SLOTS; i++) {
                items.setStackInSlot(i, i < loaded.getSlots() ? loaded.getStackInSlot(i) : ItemStack.EMPTY);
            }
        }
        orders.clear();
        consoles.clear();
        nextTicket = Math.max(1L, tag.getLong("next_ticket"));
        for (Tag t : tag.getList("orders", Tag.TAG_COMPOUND)) {
            if (orders.size() >= MAX_ORDERS) break;
            CompoundTag o = (CompoundTag) t;
            if (!o.hasUUID("request")) continue;
            long ticket = o.getLong("order");
            orders.add(new Pending(o.getUUID("request"), ticket));
            nextTicket = Math.max(nextTicket, ticket + 1);
            consoles.put(o.getUUID("request"), BlockPos.of(o.getLong("console")));
        }
        configDirty = true;
        keepOutputs = true;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("outputs", outputs);
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    // ------------------------------------------------------------------ テスト用

    /** テスト用: 今の設定ですぐ訳して動かせるようにする（次の tick を待たない）。 */
    public void configureForTest() {
        configure();
    }

    /** テスト用: ためている電力を決める。 */
    public void setStoredForTest(int fe) {
        stored = Math.clamp(fe, 0, CAPACITY);
    }

    /** テスト用: 1 tick ぶん動かす。 */
    public void runForTest(ServerLevel level) {
        run(level);
    }

    /** テスト用: サーバーラックを数え直す。 */
    public void recountRacksForTest(ServerLevel level) {
        racks = countRacks(level);
        scan = null;
    }
}
