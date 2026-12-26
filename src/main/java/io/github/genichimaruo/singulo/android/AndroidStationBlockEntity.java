package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.world.MotionChecks;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.SyncedInts;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * アンドロイド組立ステーション。設計メモリ（型を決める。減らない）とアンドロイドキット（印刷するたびに1つ使う）を入れ、
 * 電力を送ると、上に護衛のアンドロイドを1体（生産アップグレードを積めば2体まで）印刷する。上で充電できるのは1体ずつ。倒されたら、キットが残っていれば少しして印刷し直す。
 * 戻ってきたアンドロイドは、ここで電力を使って修理・充電する。GUI で動き方と、戻ってくる体力の割合を決める。
 */
public class AndroidStationBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements AbstractMachineBlock.MenuOpener,
        AbstractMachineBlock.BreakListener, MenuProvider {
    public static final int CAPACITY = 400_000;
    public static final int MAX_RECEIVE = 4_000;
    /** 1体を印刷する電力。 */
    public static final int PRINT_FE = 40_000;
    /** 上で充電するときの 1 tick の電力（満充電 AndroidChargerItem.PER_ANDROID を 5秒で）。 */
    public static final int FE_PER_CHARGE_TICK = AndroidChargerItem.PER_ANDROID / 100;
    /** 倒されてから印刷し直すまで。 */
    public static final int REPRINT_DELAY = 100;

    /** スロット: 設計メモリ・キット・強化（転送アップグレード）・自己修理キットの補充・シールド許可証・生産アップグレード・巡回路（作業位置カード8枚）。 */
    public static final int SLOT_MEMORY = 0, SLOT_KIT = 1, SLOT_UPGRADE = 2, SLOT_REPAIR_STOCK = 3, SLOT_PERMIT = 4, SLOT_PRODUCTION = 5,
            SLOT_ROUTE = 6, ROUTE_SLOTS = 8;
    /** 経路の決まり（{@link io.github.genichimaruo.singulo.android.work.PathRule}）の欄（巡回の移動に効く）。 */
    public static final int SLOT_RULES = SLOT_ROUTE + ROUTE_SLOTS;
    /** 工場式印刷ユニット（印刷の時間と電力が半分、修理が2倍速）。古い保存と番号がずれないよう、最後に置く。 */
    public static final int SLOT_PRINT_UNIT = SLOT_RULES + io.github.genichimaruo.singulo.android.work.PathRule.SLOTS;
    /** 武装モジュール（0.23.0）: 印刷したアンドロイドのうち、まだ積んでいないものに積む。古い保存と番号がずれないよう、最後に置く。 */
    public static final int SLOT_WEAPON = SLOT_PRINT_UNIT + 1;
    /** プログラムカード（0.24.0）。動き方がプログラムのとき、受け持つアンドロイドがその通りに動く。古い保存と番号がずれないよう、最後に置く。 */
    public static final int SLOT_PROGRAM = SLOT_WEAPON + 1;
    /** 装甲板（0.27.0）: 受け持つアンドロイドのうち、装甲板を積んでいないものに積む。古い保存と番号がずれないよう、最後に置く。 */
    public static final int SLOT_PLATE = SLOT_PROGRAM + 1;
    public static final int SLOTS = SLOT_PLATE + 1;
    /** 巡回の各地点で立ち止まる時間の選び方（秒）。 */
    public static final int[] DWELL_SECONDS = {0, 3, 5, 10, 20};
    /** 警報のレッドストーン信号を出す時間。 */
    public static final int ALARM_TICKS = 100;
    /** 受け持てるアンドロイドの数（生産アップグレードで2）。 */
    public static final int MAX_UNITS = 2;

    /** GUI に送る値。 */
    public static final int D_ENERGY = 0, D_CAPACITY = 1, D_MODE = 2, D_RETREAT = 3, D_STATUS = 4, D_HP = 5, D_CHARGE = 6,
            D_KIND = 7, D_DELAY = 8, D_ESCORT = 9, D_LEADER = 10,
            D_SELECTED = 11, D_UNITS = 12, D_PATROL = 13, D_DWELL = 14, D_PRINT_FE = 15,
            D_PROGRAM = 16, D_PROGRAM_LINE = 17, D_KIT = 18, COUNT = 19;
    /** D_PATROL のビット: 往復する、夜だけ巡回する、警報中。 */
    public static final int PATROL_BACK_AND_FORTH = 1, PATROL_NIGHT = 2, PATROL_ALARM = 4;
    /** 画面に出すモードの番号: 追従（ついていくだけ）。 */
    public static final int MODE_FOLLOW_ONLY = 9;
    /** 状態（GUI の表示）。 */
    public static final int S_NO_MEMORY = 0, S_NO_KIT = 1, S_NO_ENERGY = 2, S_PRINTING = 3, S_ACTIVE = 4, S_RETURNING = 5,
            S_CHARGING = 6, S_WAITING = 7, S_BLOCKED = 8, S_AWAY = 9, S_LOW_POWER = 10, S_ORPHAN = 11, S_JAMMED = 12,
            /** キットはあるが、メモリの改良の段数に合わない（{@link AndroidUpgrades#kitFor}）。 */
            S_WRONG_KIT = 13;
    /** 身寄りのないアンドロイドを探す範囲。 */
    public static final double ORPHAN_RANGE = 24;

    public static final int BUTTON_MODE_GUARD = 0, BUTTON_MODE_WANDER = 1, BUTTON_MODE_FOLLOW = 2, BUTTON_RETREAT_DOWN = 3,
            BUTTON_RETREAT_UP = 4, BUTTON_RECALL = 5, BUTTON_LINK = 6, BUTTON_FOLLOW_ONLY = 7, BUTTON_ESCORT = 8,
            BUTTON_LEADER = 9;
    /** 画面で見るアンドロイドを選ぶ（BUTTON_SELECT + 番号）。 */
    public static final int BUTTON_SELECT = 10;
    /** 巡回: 動き方を巡回に、周回 ⇔ 往復、夜だけ、立ち止まる時間。 */
    public static final int BUTTON_MODE_PATROL = 12, BUTTON_ROUTE_ORDER = 13, BUTTON_NIGHT = 14, BUTTON_DWELL = 15;
    /** 近くのステーション（{@link #RECALL_ALL_RANGE} 以内。操作できるものだけ）のアンドロイドを、みな呼び戻す。 */
    public static final int BUTTON_RECALL_ALL = 16;
    public static final int RECALL_ALL_RANGE = 64;
    /** プログラム: 動き方をプログラムに、受け持つアンドロイドのプログラムを最初から動かし直す。 */
    public static final int BUTTON_MODE_PROGRAM = 18, BUTTON_PROGRAM_RESTART = 19;
    /** 書く画面の変数の見張りを始める・やめる（0.26.0）。 */
    public static final int BUTTON_WATCH_ON = 20, BUTTON_WATCH_OFF = 21;
    private static final int SETTINGS_SYNC_INTERVAL = 10;
    private boolean settingsPending, restartPending;
    private long nextSettingsSync;

    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(this, CAPACITY, MAX_RECEIVE, 0);
    /** 転送アップグレードで預かった持ち物（アンドロイドごと。次にその枠で印刷するアンドロイドに持たせる）。 */
    private final net.minecraft.world.SimpleContainer[] kept = {new net.minecraft.world.SimpleContainer(RuinAndroid.INVENTORY_SIZE),
            new net.minecraft.world.SimpleContainer(RuinAndroid.INVENTORY_SIZE)};
    private final io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler items = new io.github.genichimaruo.singulo.compat.TransactionalItemStackHandler(SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            if (slot == SLOT_PROGRAM) settingsPending = true;
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            if (slot == SLOT_PRINT_UNIT) {
                return isPrintUnit(stack);
            }
            if (slot == SLOT_WEAPON) {
                return RuinAndroid.isWeaponModule(stack);
            }
            if (slot == SLOT_PLATE) {
                return RuinAndroid.isArmorPlate(stack);
            }
            return switch (slot) {
                case SLOT_MEMORY -> memoryKind(stack) != null;
                case SLOT_KIT -> isKit(stack);
                case SLOT_UPGRADE -> isTransferUpgrade(stack);
                case SLOT_PERMIT -> isPermit(stack);
                case SLOT_PRODUCTION -> isProductionUpgrade(stack);
                case SLOT_PROGRAM -> io.github.genichimaruo.singulo.android.program.ProgramCardItem.isCard(stack);
                case SLOT_REPAIR_STOCK -> RuinAndroid.isRepairKit(stack);
                default -> slot >= SLOT_RULES
                        ? io.github.genichimaruo.singulo.android.work.PathRule.fits((slot - SLOT_RULES) % io.github.genichimaruo.singulo.android.work.PathRule.COLS, stack)
                        : io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.isCard(stack);   // 巡回路
            };
        }

        @Override
        public int getSlotLimit(int slot) {
            return slot == SLOT_KIT || slot == SLOT_REPAIR_STOCK ? 64 : 1;
        }
    };

    @Nullable
    private UUID owner;
    /** 受け持つアンドロイド（枠ごと。いなければ null）。 */
    private final UUID[] androids = new UUID[MAX_UNITS];
    private boolean startingPrint;
    private int mode = RuinAndroid.MODE_GUARD;
    private int retreat = 30;
    /** 追従中に戦うか（false なら、ついていくだけ）。 */
    private boolean escort = true;
    /** 追従する人（許可証に登録された人。null は持ち主）。 */
    @Nullable
    private UUID leader;
    private final int[] delays = new int[MAX_UNITS];
    private final int[] statuses = new int[MAX_UNITS];
    private final int[] hps = new int[MAX_UNITS];
    private final int[] charges = new int[MAX_UNITS];
    /** 枠ごとの体力の信号（1〜15。いなければ 0）。 */
    private final int[] signals = new int[MAX_UNITS];
    /** 枠ごとのプログラムの様子・今の行・画面に出す一言（{@link AndroidProgram#message}。一言はクライアントへも送る）。 */
    private final int[] programs = new int[MAX_UNITS], programLines = new int[MAX_UNITS];
    private final String[] programMessages = {"", ""}, programLogs = {"", ""};
    /** アンドロイドに付けた名前（枠ごと。空なら型の愛称）。印刷し直しても同じ名前にする。 */
    private final String[] names = {"", ""};
    /** 画面で見ているアンドロイドの枠。 */
    private int selected;
    /** コンパレーターの出力（アンドロイドの体力の低いほう。0 はいない）。 */
    private int signal;
    /** 巡回: 往復するか（でなければ、最後まで行ったら最初へ）、夜だけ巡回するか、各地点で立ち止まる時間（{@link #DWELL_SECONDS} の番号）。 */
    private boolean backAndForth, nightOnly;
    private int dwell = 2;
    /** 警報のレッドストーン信号を出し終える時刻（出していなければ 0）。 */
    private long alarmUntil;

    /** リンクできる、身寄りのないアンドロイド。 */
    @Nullable
    private UUID orphan;

    private final SyncedInts data = SyncedInts.server(COUNT, i -> switch (i) {
        case D_ENERGY -> energy.getEnergyStored();
        case D_CAPACITY -> energy.getMaxEnergyStored();
        case D_MODE -> mode;
        case D_RETREAT -> retreat;
        case D_STATUS -> statuses[selected];
        case D_HP -> hps[selected];
        case D_CHARGE -> charges[selected];
        case D_KIND -> {
            AndroidKind k = memoryKind(items.getStackInSlot(SLOT_MEMORY));
            yield k == null ? -1 : k.ordinal();
        }
        case D_DELAY -> delays[selected];
        case D_SELECTED -> selected;
        case D_UNITS -> units();
        case D_ESCORT -> escort ? 1 : 0;
        case D_LEADER -> leaderIndex();
        case D_PATROL -> (backAndForth ? PATROL_BACK_AND_FORTH : 0) | (nightOnly ? PATROL_NIGHT : 0) | (alarming() ? PATROL_ALARM : 0);
        case D_DWELL -> DWELL_SECONDS[dwell];
        case D_PRINT_FE -> printFe();
        case D_PROGRAM -> programs[selected];
        case D_PROGRAM_LINE -> programLines[selected];
        case D_KIT -> AndroidUpgrades.kitIndex(AndroidUpgrades.of(items.getStackInSlot(SLOT_MEMORY)).tier());
        default -> 0;
    });

    public AndroidStationBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.ANDROID_STATION.get(), pos, state);
    }

    // ------------------------------------------------------------------ 中身

    /** 設計メモリの型（設計メモリでなければ null）。 */
    @Nullable
    public static AndroidKind memoryKind(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        return memoryType(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    private static final Map<Identifier, AndroidKind> MEMORY_TYPES = java.util.Arrays.stream(AndroidKind.values())
            .collect(java.util.stream.Collectors.toUnmodifiableMap(k -> Singulo.id(k.memoryId()), k -> k));

    @Nullable
    static AndroidKind memoryType(Identifier id) {
        return MEMORY_TYPES.get(id);
    }

    public static boolean isTransferUpgrade(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(io.github.genichimaruo.singulo.Singulo.id("android_transfer_upgrade"));
    }

    public static boolean isProductionUpgrade(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(io.github.genichimaruo.singulo.Singulo.id("android_production_upgrade"));
    }

    public static boolean isPrintUnit(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(io.github.genichimaruo.singulo.Singulo.id("android_factory_print_unit"));
    }

    /** 工場式印刷ユニットを積んでいるか。 */
    public boolean hasPrintUnit() {
        return isPrintUnit(items.getStackInSlot(SLOT_PRINT_UNIT));
    }

    /** 1体の印刷にかかる電力（入れた設計メモリの型の倍率。工場式印刷ユニットで半分）。 */
    public int printFe() {
        AndroidKind kind = memoryKind(items.getStackInSlot(SLOT_MEMORY));
        int fe = PRINT_FE * (kind == null ? 1 : kind.printCost);
        return hasPrintUnit() ? fe / 2 : fe;
    }

    /** 倒されてから印刷し直すまで（工場式印刷ユニットで半分）。 */
    public int reprintDelay() {
        return hasPrintUnit() ? REPRINT_DELAY / 2 : REPRINT_DELAY;
    }

    /** 受け持てるアンドロイドの数（生産アップグレードを積んでいれば2）。 */
    public int units() {
        return isProductionUpgrade(items.getStackInSlot(SLOT_PRODUCTION)) ? MAX_UNITS : 1;
    }

    /** このアンドロイドの枠（受け持っていなければ -1）。 */
    private int unitOf(UUID id) {
        for (int i = 0; i < MAX_UNITS; i++) {
            if (id.equals(androids[i])) {
                return i;
            }
        }
        return -1;
    }

    /** 0.6.0 までの保存では、1体目の UUID のキーが android だった。 */
    @Nullable
    static UUID savedUnit(CompoundTag tag, int slot) {
        String key = slot == 0 && tag.read("android", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? "android" : "android" + slot;
        return tag.read(key, net.minecraft.core.UUIDUtil.CODEC).orElse(null);
    }

    /** 転送アップグレードを積んでいるか。 */
    public boolean hasTransfer() {
        return isTransferUpgrade(items.getStackInSlot(SLOT_UPGRADE));
    }

    /** アンドロイドから転送された持ち物を預かる（slot は持ち物の位置）。預かれなかった分を返す。 */
    public ItemStack keep(UUID id, int slot, ItemStack stack) {
        int unit = unitOf(id);
        if (unit < 0 || slot >= RuinAndroid.INVENTORY_SIZE) {
            return stack;
        }
        net.minecraft.world.SimpleContainer box = kept[unit];
        ItemStack held = box.getItem(slot);
        if (held.isEmpty()) {
            box.setItem(slot, stack);
            setChanged();
            return ItemStack.EMPTY;
        }
        if (ItemStack.isSameItemSameComponents(held, stack)) {
            int move = Math.min(stack.getCount(), held.getMaxStackSize() - held.getCount());
            held.grow(move);
            stack.shrink(move);
            setChanged();
        }
        return stack;
    }

    /** 転送アップグレードで預かった作業（枠ごと。次に印刷するアンドロイドが同じ注文の作業を続ける）。 */
    private final BlockPos[] keptConsole = new BlockPos[MAX_UNITS];
    private final int[] keptOrder = new int[MAX_UNITS];
    private final CompoundTag[] keptWork = new CompoundTag[MAX_UNITS];

    /** 倒れたアンドロイドの作業とタンクの中身を預かる。待機中は指令台がない。 */
    public boolean keepWork(UUID id, @Nullable BlockPos console, int order, CompoundTag state) {
        int unit = unitOf(id);
        if (unit >= 0) {
            keptConsole[unit] = console;
            keptOrder[unit] = order;
            keptWork[unit] = state.copy();
            setChanged();
            return true;
        }
        return false;
    }

    /** 預かっている持ち物（枠ごと）。 */
    public net.minecraft.world.SimpleContainer kept(int unit) {
        return kept[unit];
    }

    public static boolean isPermit(ItemStack stack) {
        return stack.getItem() instanceof io.github.genichimaruo.singulo.item.ShieldPermitItem;
    }

    @Nullable
    private CustomData lastPermitData;
    private java.util.List<UUID> permitMembers = java.util.List.of();

    /** 許可証に登録された人。同じカードの権限を調べるたびにNBT全体を読み直さない。 */
    public java.util.List<UUID> members() {
        ItemStack permit = items.getStackInSlot(SLOT_PERMIT);
        CustomData data = isPermit(permit) ? permit.get(DataComponents.CUSTOM_DATA) : null;
        if (data != lastPermitData) {
            permitMembers = data == null ? java.util.List.of() : io.github.genichimaruo.singulo.item.ShieldPermitItem.members(permit)
                    .stream().map(io.github.genichimaruo.singulo.item.ShieldPermitItem.Member::id).toList();
            lastPermitData = data;
        }
        return permitMembers;
    }

    /**
     * この人がステーションを使えるか。許可証にだれかが登録されていれば、持ち主と登録された人と、持ち主と同じチームの人だけ。
     * なければだれでも。
     */
    public boolean mayOperate(Player player) {
        java.util.List<UUID> members = members();
        return (mode != RuinAndroid.MODE_PROGRAM && (members.isEmpty() || owner == null)) || trustedProgrammer(player, members);
    }

    public boolean mayProgram(Player player) {
        return trustedProgrammer(player, members());
    }

    private boolean trustedProgrammer(Player player, java.util.List<UUID> members) {
        return owner != null && (owner.equals(player.getUUID()) || members.contains(player.getUUID())
                || io.github.genichimaruo.singulo.item.TeamSharing.sameTeam(level, owner, player));
    }

    /** 追従する人に選べる、持ち主のほかの登録者（許可証の順）。 */
    public static java.util.List<io.github.genichimaruo.singulo.item.ShieldPermitItem.Member> leaders(ItemStack permit, @Nullable UUID owner) {
        return io.github.genichimaruo.singulo.item.ShieldPermitItem.members(permit).stream().filter(m -> !m.id().equals(owner)).toList();
    }

    /** 追従する人の番号（0 は持ち主、1〜 は leaders の順）。選んだ人が許可証から外れていれば持ち主。 */
    private int leaderIndex() {
        if (leader == null) {
            return 0;
        }
        var list = leaders(items.getStackInSlot(SLOT_PERMIT), owner);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(leader)) {
                return i + 1;
            }
        }
        return 0;
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    /** このステーションのアンドロイドを、みな呼び戻す。呼び戻した数。 */
    public int recallAll() {
        int n = 0;
        if (level instanceof ServerLevel server) {
            for (UUID unit : androids) {
                if (unit != null && server.getEntity(unit) instanceof RuinAndroid a && linkedHere(a)) {
                    a.recall();
                    n++;
                }
            }
        }
        return n;
    }

    /**
     * player が操作できる、from のまわり range ブロック以内のステーション（読み込まれている所だけ）。
     */
    public static java.util.List<AndroidStationBlockEntity> nearby(Level level, BlockPos from, int range, Player player) {
        java.util.List<AndroidStationBlockEntity> out = new java.util.ArrayList<>();
        int c = (range >> 4) + 1;
        for (int cx = (from.getX() >> 4) - c; cx <= (from.getX() >> 4) + c; cx++) {
            for (int cz = (from.getZ() >> 4) - c; cz <= (from.getZ() >> 4) + c; cz++) {
                var chunk = LoadedChunks.get(level, cx, cz);
                if (chunk == null) continue;
                for (var be : chunk.getBlockEntities().values()) {
                    if (be instanceof AndroidStationBlockEntity s && s.getBlockPos().distSqr(from) <= (double) range * range && s.mayOperate(player)) {
                        out.add(s);
                    }
                }
            }
        }
        return out;
    }

    public boolean escort() {
        return escort;
    }

    /** 追従中に戦うか（アンドロイドの画面で切り替えたとき）。 */
    public void setEscort(boolean escort) {
        if (this.escort != escort) {
            this.escort = escort;
            setChanged();
        }
    }

    /** 巡回路: 巡回路の欄の作業位置カードの場所（左から順。この世界のものだけ）。 */
    public java.util.List<BlockPos> route() {
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        for (int i = 0; i < ROUTE_SLOTS; i++) {
            ItemStack card = items.getStackInSlot(SLOT_ROUTE + i);
            BlockPos p = io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.pos(card);
            if (p != null && level != null && io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.sameDimension(card, level)) {
                out.add(p);
            }
        }
        return out;
    }

    /**
     * プログラムの場所: 巡回路の欄の作業位置カード（この世界のもの）。名前は、金床で付けた名前か p1〜p8（欄の番号）。
     */
    java.util.List<AndroidProgram.Point> points() {
        java.util.List<AndroidProgram.Point> out = new java.util.ArrayList<>();
        for (int i = 0; i < ROUTE_SLOTS; i++) {
            ItemStack card = items.getStackInSlot(SLOT_ROUTE + i);
            BlockPos p = io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.pos(card);
            if (p != null && level != null && io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.sameDimension(card, level)) {
                Component custom = card.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
                out.add(new AndroidProgram.Point(custom != null ? custom.getString(io.github.genichimaruo.singulo.android.program.Values.MAX_STRING).strip()
                        : "p" + (i + 1), p.immutable()));
            }
        }
        return out;
    }

    /** 一言を画面の文に（クライアント）。 */
    public static Component describeProgramMessage(String message) {
        return AndroidProgram.describeMessage(message);
    }

    /** 枠のプログラムの一言（画面に出す。変わったらクライアントへ送る）。 */
    public String programMessage(int unit) {
        return programMessages[unit];
    }

    /** 枠のアンドロイドが最近 say した言葉（古い順）。 */
    /** 選んでいるアンドロイドのプログラムの変数（サーバー。書く画面の見張り）。 */
    java.util.List<String> programWatch() {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server) || androids[selected] == null) return java.util.List.of();
        return server.getEntity(androids[selected]) instanceof RuinAndroid a && linkedHere(a) ? a.programWatch() : java.util.List.of();
    }

    public java.util.List<String> programLog(int unit) {
        return programLogs[unit].isEmpty() ? java.util.List.of() : java.util.List.of(programLogs[unit].split("", -1));
    }

    private void setProgramLog(int unit, String log) {
        if (!programLogs[unit].equals(log)) {
            programLogs[unit] = log;
            if (level != null) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    /** プログラムの欄のカードに文を書く（書く画面から。ステーションの画面を開いている人だけ）。 */
    public void saveProgram(String source) {
        ItemStack card = items.getStackInSlot(SLOT_PROGRAM);
        if (io.github.genichimaruo.singulo.android.program.ProgramCardItem.isCard(card)) {
            ItemStack copy = card.copy();
            io.github.genichimaruo.singulo.android.program.ProgramCardItem.setSource(copy, source);
            if (ItemStack.matches(copy, card)) return;
            items.setStackInSlot(SLOT_PROGRAM, copy);
        }
    }

    private void setProgramMessage(int unit, String message) {
        if (!programMessages[unit].equals(message)) {
            programMessages[unit] = message;
            if (level != null) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    /** 警報: しばらくレッドストーン信号を出す（巡回中のアンドロイドが、敵の群れ・ボスを見つけた）。 */
    public void alarm() {
        if (level == null) {
            return;
        }
        boolean was = alarming();
        alarmUntil = level.getGameTime() + ALARM_TICKS;
        if (!was) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
            level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1.0F, 0.7F);
        }
        setChanged();
    }

    /** 警報のレッドストーン信号を出しているか。 */
    public boolean alarming() {
        return alarmUntil != 0 && level != null && level.getGameTime() < alarmUntil;
    }

    /** アンドロイドに今の設定（動き方・戻る体力・追従中に戦うか・許可証・追従する人・巡回路）を渡す。 */
    private boolean linkedHere(RuinAndroid a) {
        return a.isAlive() && a.isGuard() && worldPosition.equals(a.home());
    }

    private void sync(RuinAndroid a, boolean restartRequested) {
        syncBehavior(a);
        boolean programming = a.mode() == RuinAndroid.MODE_PROGRAM;
        a.setProgram(programming ? io.github.genichimaruo.singulo.android.program.ProgramCardItem.source(items.getStackInSlot(SLOT_PROGRAM)) : "",
                programming ? points() : java.util.List.of(), restartRequested && programming);
    }

    private void syncBehavior(RuinAndroid a) {
        int unitMode = mode == RuinAndroid.MODE_PROGRAM && (owner == null || !owner.equals(a.owner()))
                ? RuinAndroid.MODE_GUARD : mode;
        if (a.mode() == RuinAndroid.MODE_PROGRAM && unitMode != RuinAndroid.MODE_PROGRAM) {
            a.setProgram("", java.util.List.of());
        }
        a.configure(unitMode, retreat);
        a.setPatrol(route(), backAndForth, nightOnly, DWELL_SECONDS[dwell] * 20);
        a.setPatrolRules(level == null ? java.util.List.of() : io.github.genichimaruo.singulo.android.work.PathRule.read(items, SLOT_RULES, level));
        if (!a.escortPending()) {
            a.setEscort(escort);
        }
        a.setMembers(members());
        a.setLeader(leaderIndex() > 0 ? leader : null);
    }

    /** アンドロイドキット（ふつう・改良型・コラプサーのどれか）か。印刷に使えるのは、メモリの改良の段数に合う1種類だけ。 */
    public static boolean isKit(ItemStack stack) {
        return AndroidUpgrades.isAnyKit(stack);
    }

    public SinguloEnergyStorage energy() {
        return energy;
    }

    public ItemStackHandler items() {
        return items;
    }

    /** 外（ホッパー・パイプ）から見た中身: 入れられるが、取り出せない（設計メモリなどが吸い出されないように）。 */
    static boolean programmingSlot(int slot) {
        return slot == SLOT_PERMIT || slot == SLOT_PROGRAM || (slot >= SLOT_ROUTE && slot < SLOT_PRINT_UNIT);
    }

    public net.neoforged.neoforge.items.IItemHandler automationItems() {
        return new net.neoforged.neoforge.items.IItemHandler() {
            @Override
            public int getSlots() {
                return items.getSlots();
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                ItemStack stack = items.getStackInSlot(slot);
                return programmingSlot(slot) ? stack.copy() : stack;
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return programmingSlot(slot) ? stack : items.insertItem(slot, stack, simulate);
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return ItemStack.EMPTY;
            }

            @Override
            public int getSlotLimit(int slot) {
                return items.getSlotLimit(slot);
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return !programmingSlot(slot) && items.isItemValid(slot, stack);
            }
        };
    }

    /** 武装モジュールの枠のモジュールを、まだ積んでいないアンドロイドに積む。積んだら true。 */
    boolean equipWeapon(RuinAndroid android) {
        ItemStack module = items.getStackInSlot(SLOT_WEAPON);
        if (!RuinAndroid.isWeaponModule(module) || !android.inventory().getItem(RuinAndroid.SLOT_WEAPON).isEmpty()) {
            return false;
        }
        android.inventory().setItem(RuinAndroid.SLOT_WEAPON, items.extractItem(SLOT_WEAPON, 1, false));
        return true;
    }

    /** 装甲板の枠の装甲板を、まだ積んでいないアンドロイドに積む。積んだら true。 */
    boolean equipPlate(RuinAndroid android) {
        if (!RuinAndroid.isArmorPlate(items.getStackInSlot(SLOT_PLATE)) || !android.inventory().getItem(RuinAndroid.SLOT_PLATE).isEmpty()) {
            return false;
        }
        android.inventory().setItem(RuinAndroid.SLOT_PLATE, items.extractItem(SLOT_PLATE, 1, false));
        return true;
    }

    /** 自己修理キットをストックから1スタックまで補充し、装甲板の枠に装甲板があれば、積んでいないアンドロイドに積む（毎秒・印刷したとき）。 */
    public void refill(RuinAndroid android) {
        equipPlate(android);
        ItemStack stock = items.getStackInSlot(SLOT_REPAIR_STOCK);
        if (stock.isEmpty()) {
            return;
        }
        ItemStack carried = android.inventory().getItem(RuinAndroid.SLOT_REPAIR);
        if (carried.isEmpty()) {
            android.inventory().setItem(RuinAndroid.SLOT_REPAIR, items.extractItem(SLOT_REPAIR_STOCK, stock.getMaxStackSize(), false));
        } else if (ItemStack.isSameItemSameComponents(carried, stock) && carried.getCount() < carried.getMaxStackSize()) {
            ItemStack moved = items.extractItem(SLOT_REPAIR_STOCK, carried.getMaxStackSize() - carried.getCount(), false);
            carried.grow(moved.getCount());
            android.inventory().setChanged();
        }
    }

    public void setOwner(@Nullable UUID owner) {
        boolean authorityChanged = !java.util.Objects.equals(this.owner, owner);
        this.owner = owner;
        if (authorityChanged && mode == RuinAndroid.MODE_PROGRAM) {
            mode = RuinAndroid.MODE_GUARD;
            restartPending = false;
            syncLinkedBehavior();
        }
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);   // 持ち主はクライアントにも送る
        }
    }

    /** 上で充電するアンドロイドに電力を渡す。足りれば使って true。 */
    public boolean drawCharge(int fe) {
        return energy.consume(fe);
    }

    /** 枠の名前（空なら型の愛称）。 */
    public String name(int unit) {
        return names[unit];
    }

    /** 名前を覚える（アンドロイドの GUI から変えたとき）。 */
    public void rememberName(UUID id, String name) {
        int unit = unitOf(id);
        if (unit < 0) {
            return;
        }
        names[unit] = name;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /** 名前を変える（ステーションの GUI から。見ている枠）。今いるアンドロイドにも付ける。 */
    public void rename(String name) {
        UUID id = androids[selected];
        if (id != null && level instanceof ServerLevel server && server.getEntity(id) instanceof RuinAndroid a && linkedHere(a)) {
            a.rename(name);
        } else {
            names[selected] = name.strip();
            setChanged();
            if (level != null) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    /** このステーションが受け持つアンドロイドか。 */
    public boolean manages(UUID id) {
        return unitOf(id) >= 0;
    }

    /** アンドロイドが体力を知らせる（毎秒）。 */
    public void reportHealth(UUID id, float fraction) {
        int unit = unitOf(id);
        if (unit >= 0) {
            signals[unit] = Math.max(1, (int) Math.ceil(15 * Math.min(1, fraction)));
            updateSignal();
        }
    }

    /** コンパレーターの出力を、受け持つアンドロイドの体力の低いほうにする（いなければ 0）。 */
    private void updateSignal() {
        int value = 0;
        for (int i = 0; i < MAX_UNITS; i++) {
            if (androids[i] != null) {
                value = value == 0 ? signals[i] : Math.min(value, signals[i]);
            }
        }
        setSignal(value);
    }

    /** コンパレーターの出力（0〜15）。 */
    public int signal() {
        return signal;
    }

    private void setSignal(int value) {
        if (value != signal) {
            signal = value;
            setChanged();
            if (level != null) {
                level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            }
        }
    }

    /** 解体されたとき: すぐに印刷し直す（キットと電力があれば）。 */
    public void onAndroidDismantled(UUID id) {
        release(id, 10);
    }

    /** アンドロイドが倒れたとき（RuinAndroid.die から）。 */
    public void onAndroidDied(UUID id) {
        release(id, reprintDelay());
    }

    /** アンドロイドの枠を空ける（delay tick ののち、キットがあれば印刷し直す）。 */
    private void release(UUID id, int delay) {
        int unit = unitOf(id);
        if (unit >= 0) {
            androids[unit] = null;
            signals[unit] = 0;
            delays[unit] = delay;
            updateSignal();
            setChanged();
        }
    }

    // ------------------------------------------------------------------ 毎 tick

    public static void serverTick(Level level, BlockPos pos, BlockState state, AndroidStationBlockEntity be) {
        if (be.isRemoved() || be.startingPrint) return;
        // 電力がたまっている間は、正面の顔が目を開ける
        io.github.genichimaruo.singulo.android.work.AndroidEyes.setLit(level, pos, state, be.energy.getEnergyStored() > 0);
        be.tick((ServerLevel) level);
    }

    private void tick(ServerLevel level) {
        if (alarmUntil != 0 && level.getGameTime() >= alarmUntil) {
            alarmUntil = 0;                          // 警報を止める
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
        if (selected >= units() && androids[selected] == null) {
            selected = 0;
        }
        AndroidKind kind = memoryKind(items.getStackInSlot(SLOT_MEMORY));
        boolean empty = false;
        for (int i = 0; i < units(); i++) {
            empty |= androids[i] == null;
        }
        if (!empty) {
            orphan = null;
        } else if (kind != null && level.getGameTime() % 20 == 0) {
            orphan = findOrphan(level, kind);
        }
        long now = level.getGameTime();
        boolean deliverSettings = now >= nextSettingsSync && (settingsPending || now % 20 == 0);
        boolean restart = deliverSettings && restartPending && mode == RuinAndroid.MODE_PROGRAM;
        if (deliverSettings) {
            nextSettingsSync = now + SETTINGS_SYNC_INTERVAL;
            settingsPending = false;
            restartPending = false;
        }
        boolean printing = false;
        for (int i = 0; i < MAX_UNITS; i++) {
            programs[i] = 0;
            programLines[i] = 0;
            if (androids[i] == null) {
                setProgramMessage(i, "");
                setProgramLog(i, "");
            }
            if (androids[i] != null) {
                Entity e = level.getEntity(androids[i]);
                if (e instanceof RuinAndroid a && linkedHere(a)) {
                    hps[i] = Math.round(100 * a.getHealth() / a.getMaxHealth());
                    charges[i] = Math.round(100 * a.chargeFraction());
                    int s = a.state();
                    statuses[i] = !a.printed() ? S_PRINTING : a.jammed() ? S_JAMMED : s == RuinAndroid.STATE_RETREAT ? S_RETURNING
                            : s == RuinAndroid.STATE_LOW_POWER ? S_LOW_POWER : RuinAndroid.charging(s) ? S_CHARGING : S_ACTIVE;
                    if (deliverSettings) {
                        sync(a, restart);
                    }
                    programs[i] = a.programStatus();
                    programLines[i] = a.programLine();
                    setProgramMessage(i, a.programMessage());
                    setProgramLog(i, a.programLog());
                } else if (e == null || (e instanceof RuinAndroid a && a.isAlive() && a.home() == null && !a.orphan())) {
                    statuses[i] = S_AWAY;                // 読み込まれていない所にいる（追従で遠くへ行った）
                } else {
                    release(androids[i], reprintDelay());
                }
                continue;
            }
            hps[i] = 0;
            charges[i] = 0;
            if (i >= units()) {
                continue;                                // 生産アップグレードがないと、2体目は印刷しない
            }
            if (orphan != null) {
                // 身寄りのないアンドロイドがいる: リンクを待つ（新しく印刷しない）
                statuses[i] = S_ORPHAN;
            } else if (delays[i] > 0) {
                delays[i]--;
                statuses[i] = S_WAITING;
            } else if (kind == null) {
                statuses[i] = S_NO_MEMORY;
            } else if (!AndroidUpgrades.kitFits(items.getStackInSlot(SLOT_MEMORY), items.getStackInSlot(SLOT_KIT))) {
                statuses[i] = isKit(items.getStackInSlot(SLOT_KIT)) ? S_WRONG_KIT : S_NO_KIT;
            } else if (energy.getEnergyStored() < printFe()) {
                statuses[i] = S_NO_ENERGY;
            } else if (printing || !topClear(level)) {
                statuses[i] = S_BLOCKED;                 // 上で印刷中・充電中のアンドロイドがどくのを待つ
            } else if (now % 10 == 0) {
                startingPrint = true;
                try {
                    print(level, kind, i);
                } finally {
                    startingPrint = false;
                }
                printing = true;
            }
        }
    }

    /** 近くの、同じ型で、ステーションを失った護衛（持ち主が同じか、持ち主がいない）。 */
    @Nullable
    private UUID findOrphan(ServerLevel level, AndroidKind kind) {
        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, new AABB(worldPosition).inflate(ORPHAN_RANGE),
                a -> canLink(a, kind))) {
            return a.getUUID();
        }
        return null;
    }

    private boolean canLink(RuinAndroid a, @Nullable AndroidKind kind) {
        return a.isAlive() && a.orphan() && a.kind() == kind && (owner == null || owner.equals(a.owner()))
                && a.getBoundingBox().intersects(new AABB(worldPosition).inflate(ORPHAN_RANGE));
    }

    /** 印刷したいのに、上にだれかいて待っている（上で待機しているアンドロイドは、どく）。 */
    public boolean wantsTop() {
        for (int i = 0; i < units(); i++) {
            if (androids[i] == null && statuses[i] == S_BLOCKED) {
                return true;
            }
        }
        return false;
    }

    private boolean topClear(ServerLevel level) {
        AABB box = new AABB(worldPosition.above()).expandTowards(0, 1, 0).deflate(0.05);
        return MotionChecks.clear(level, null, box) && level.getEntitiesOfClass(Entity.class, box, e -> !e.isSpectator()).isEmpty();
    }

    private void print(ServerLevel level, AndroidKind kind, int unit) {
        statuses[unit] = S_WAITING;
        RuinAndroid a = kind.type().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (a == null) return;
        ItemStack memory = items.getStackInSlot(SLOT_MEMORY).copy();
        if (memoryKind(memory) != kind) return;
        boolean fast = hasPrintUnit();
        a.applyUpgrades(AndroidUpgrades.of(memory));
        Vec3 top = Vec3.atBottomCenterOf(worldPosition.above());
        a.snapTo(top.x, top.y, top.z, level.getRandom().nextFloat() * 360, 0);
        a.startPrinting();
        if (fast) a.skipPrinting(RuinAndroid.PRINT_TICKS / 2);
        a.makeGuard(owner, worldPosition, mode, retreat);
        if (!names[unit].isEmpty()) {
            a.setCustomName(Component.literal(names[unit]));
        }
        // 出現イベントの間に本体や設計メモリが入れ替わることがある。預かり品と作業の引き継ぎも確定後に行う。
        if (!level.addFreshEntity(a) || a.isRemoved()) return;
        if (isRemoved() || LoadedChunks.blockEntity(level, worldPosition) != this || unit >= units() || androids[unit] != null
                || !linkedHere(a) || !java.util.Objects.equals(owner, a.owner()) || fast != hasPrintUnit()
                || !ItemStack.matches(memory, items.getStackInSlot(SLOT_MEMORY))
                || !AndroidUpgrades.kitFits(memory, items.getStackInSlot(SLOT_KIT)) || !energy.consume(printFe())) {
            a.discard();
            return;
        }
        items.extractItem(SLOT_KIT, 1, false);
        // 預かっていた持ち物を持たせ、自己修理キットをストックから補充する
        net.minecraft.world.SimpleContainer box = kept[unit];
        for (int i = 0; i < box.getContainerSize(); i++) {
            if (!box.getItem(i).isEmpty()) {
                a.inventory().setItem(i, box.removeItemNoUpdate(i));
            }
        }
        refill(a);
        equipWeapon(a);
        a.setCharge(a.maxCharge());  // 預かっていた増設電池を装着してから満たす
        if (keptConsole[unit] != null) {
            a.assignWork(keptConsole[unit], keptOrder[unit]);
            keptConsole[unit] = null;
        }
        if (keptWork[unit] != null) {
            a.restoreWorkState(keptWork[unit]);
            keptWork[unit] = null;
        }
        sync(a, false);
        androids[unit] = a.getUUID();
        statuses[unit] = S_PRINTING;
        signals[unit] = 15;
        updateSignal();
        level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8F, 1.6F);
        setChanged();
    }

    // ------------------------------------------------------------------ 外から入れる

    /**
     * しゃがんで手に持った物で右クリックしたときに入れる欄（入れられなければ -1）。設定の欄（許可証・巡回路・経路・プログラム）は、
     * 権限を確かめながら画面で入れる。
     */
    public static int quickSlot(ItemStack stack) {
        if (stack.isEmpty()) return -1;
        if (memoryKind(stack) != null) return SLOT_MEMORY;
        if (RuinAndroid.isRepairKit(stack)) return SLOT_REPAIR_STOCK;
        if (isKit(stack)) return SLOT_KIT;
        if (isTransferUpgrade(stack)) return SLOT_UPGRADE;
        if (isProductionUpgrade(stack)) return SLOT_PRODUCTION;
        if (isPrintUnit(stack)) return SLOT_PRINT_UNIT;
        if (RuinAndroid.isWeaponModule(stack)) return SLOT_WEAPON;
        if (RuinAndroid.isArmorPlate(stack)) return SLOT_PLATE;
        return -1;
    }

    /** しゃがんで右クリック: 手の物を、合う欄へ入れる（画面を開かない）。入らなければ、そう知らせる。 */
    @Override
    public boolean useItem(ServerPlayer player, ItemStack stack, net.minecraft.world.InteractionHand hand) {
        int slot = quickSlot(stack);
        if (!player.isSecondaryUseActive() || slot < 0) {
            return false;
        }
        if (owner == null) {
            setOwner(player.getUUID());
        }
        if (!mayOperate(player)) {
            player.sendOverlayMessage(Component.translatable("gui.singulo.android_station.locked"));
            return true;
        }
        Component name = stack.getHoverName();
        ItemStack rest = items.insertItem(slot, stack.copy(), false);
        int moved = stack.getCount() - rest.getCount();
        if (moved <= 0) {
            player.sendOverlayMessage(Component.translatable("message.singulo.android_station.full", name));
            return true;
        }
        if (!player.hasInfiniteMaterials()) {
            stack.shrink(moved);
        }
        player.sendOverlayMessage(Component.translatable("message.singulo.android_station.inserted", name, moved));
        level.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8F, 1.2F);
        return true;
    }

    /**
     * 物から置き直したとき（防衛戦の部隊に持ち去られた・移設レンチで外した）: 覚えている枠のアンドロイドを確かめる。
     * 生きていて、ほかのステーションに付いていない自分のアンドロイドは付け直す。見つからない枠（ステーションがない間に倒れた・
     * 読み込まれていない）は空けて、印刷し直せるようにする（空けないと、いない個体を「出かけている」と待ち続けて印刷しない）。
     */
    public void reconcileUnits() {
        if (!(level instanceof ServerLevel server)) return;
        for (int i = 0; i < MAX_UNITS; i++) {
            UUID id = androids[i];
            if (id == null) continue;
            if (server.getEntity(id) instanceof RuinAndroid a && a.isAlive() && a.isGuard() && (owner == null || owner.equals(a.owner()))
                    && (a.orphan() || worldPosition.equals(a.home()) || !managedElsewhere(server, a))) {
                a.link(worldPosition, mode, retreat);
                sync(a, false);
            } else {
                release(id, reprintDelay());
            }
        }
    }

    private boolean managedElsewhere(ServerLevel server, RuinAndroid a) {
        BlockPos home = a.home();
        return home != null && server.getBlockEntity(home) instanceof AndroidStationBlockEntity other && other != this && other.manages(a.getUUID());
    }

    // ------------------------------------------------------------------ GUI

    public int mode() {
        return mode;
    }

    public int retreat() {
        return retreat;
    }

    /** GUI のボタン。 */
    public void press(int id) {
        switch (id) {
            case BUTTON_MODE_GUARD, BUTTON_MODE_WANDER, BUTTON_MODE_FOLLOW -> mode = id;
            case BUTTON_MODE_PATROL -> mode = RuinAndroid.MODE_PATROL;
            case BUTTON_MODE_PROGRAM -> mode = RuinAndroid.MODE_PROGRAM;
            case BUTTON_PROGRAM_RESTART -> {
                if (mode != RuinAndroid.MODE_PROGRAM) return;
                restartPending = true;
                settingsPending = true;
                return;
            }
            case BUTTON_ROUTE_ORDER -> backAndForth = !backAndForth;
            case BUTTON_NIGHT -> nightOnly = !nightOnly;
            case BUTTON_DWELL -> dwell = (dwell + 1) % DWELL_SECONDS.length;
            case BUTTON_RETREAT_DOWN -> retreat = Mth.clamp(retreat - 10, 0, 90);
            case BUTTON_RETREAT_UP -> retreat = Mth.clamp(retreat + 10, 0, 90);
            case BUTTON_FOLLOW_ONLY -> escort = false;
            case BUTTON_ESCORT -> escort = true;
            case BUTTON_LEADER -> {
                // 持ち主 → 登録した人（順に）→ 持ち主 …
                var list = leaders(items.getStackInSlot(SLOT_PERMIT), owner);
                int next = (leaderIndex() + 1) % (list.size() + 1);
                leader = next == 0 ? null : list.get(next - 1).id();
            }
            case BUTTON_RECALL -> {
                if (androids[selected] != null && level instanceof ServerLevel server
                        && server.getEntity(androids[selected]) instanceof RuinAndroid a && linkedHere(a)) {
                    a.recall();
                }
            }
            case BUTTON_LINK -> {
                // 見ている枠が空いていればそこへ、埋まっていれば空いている枠へつなぐ
                int unit = selected < units() && androids[selected] == null ? selected : -1;
                for (int i = 0; unit < 0 && i < units(); i++) {
                    if (androids[i] == null) {
                        unit = i;
                    }
                }
                if (unit >= 0 && orphan != null && level instanceof ServerLevel server
                        && server.getEntity(orphan) instanceof RuinAndroid a && canLink(a, memoryKind(items.getStackInSlot(SLOT_MEMORY)))) {
                    a.link(worldPosition, mode, retreat);
                    sync(a, false);
                    androids[unit] = a.getUUID();
                    orphan = null;
                    signals[unit] = Math.max(1, (int) Math.ceil(15 * a.getHealth() / a.getMaxHealth()));
                    updateSignal();
                    rememberName(a.getUUID(), a.hasCustomName() ? a.getCustomName().getString() : "");
                    selected = unit;
                    server.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.8F, 1.6F);
                }
            }
            case BUTTON_SELECT, BUTTON_SELECT + 1 -> {
                int unit = id - BUTTON_SELECT;
                if (unit < units() || androids[unit] != null) {
                    selected = unit;
                }
                return;
            }
            default -> {
                return;
            }
        }
        settingsPending = true;
        syncLinkedBehavior();
        setChanged();
    }

    private void syncLinkedBehavior() {
        if (level instanceof ServerLevel server) {
            for (UUID id : androids) {
                if (id != null && server.getEntity(id) instanceof RuinAndroid a && linkedHere(a)) syncBehavior(a);
            }
        }
    }

    @Override
    public void openMenu(ServerPlayer player) {
        if (owner == null) {
            setOwner(player.getUUID());
        }
        if (!mayOperate(player)) {
            player.sendOverlayMessage(Component.translatable("gui.singulo.android_station.locked"));
            return;
        }
        player.openMenu(this, buf -> buf.writeBlockPos(worldPosition));
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new AndroidStationMenu(id, inventory, worldPosition, items, data);
    }

    /** 壊されたら、中身を落とし、アンドロイドはステーションを失う（その場に残る）。 */
    @Override
    public void onBroken(Level level) {
        // 読み込まれているアンドロイドには、すぐ知らせる（同じ場所に置き直しても、新しいステーションでリンクできるように）
        if (level instanceof ServerLevel server) {
            for (UUID unit : androids) {
                if (unit != null && server.getEntity(unit) instanceof RuinAndroid a && linkedHere(a)) {
                    a.loseStation();
                }
            }
        }
        for (int i = 0; i < items.getSlots(); i++) {
            Block.popResource(level, worldPosition, items.getStackInSlot(i));
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
        for (net.minecraft.world.SimpleContainer box : kept) {
            for (int i = 0; i < box.getContainerSize(); i++) {
                Block.popResource(level, worldPosition, box.removeItemNoUpdate(i));
            }
        }
    }

    // ------------------------------------------------------------------ 保存

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energy.getEnergyStored());
        tag.put("items", io.github.genichimaruo.singulo.compat.NbtCompat.serialize(items, registries));
        if (owner != null) {
            tag.store("owner", net.minecraft.core.UUIDUtil.CODEC, owner);
        }
        for (int i = 0; i < MAX_UNITS; i++) {
            if (androids[i] != null) {
                tag.store("android" + i, net.minecraft.core.UUIDUtil.CODEC, androids[i]);
            }
            tag.putInt("delay" + i, delays[i]);
            tag.putString("name" + i, names[i]);
            tag.putInt("signal" + i, signals[i]);
            net.minecraft.core.NonNullList<ItemStack> list = net.minecraft.core.NonNullList.withSize(RuinAndroid.INVENTORY_SIZE, ItemStack.EMPTY);
            for (int s = 0; s < RuinAndroid.INVENTORY_SIZE; s++) {
                list.set(s, kept[i].getItem(s));
            }
            tag.put("kept" + i, io.github.genichimaruo.singulo.compat.NbtCompat.saveAllItems(new CompoundTag(), list, registries));
        }
        tag.putInt("selected", selected);
        for (int i = 0; i < MAX_UNITS; i++) {
            if (keptConsole[i] != null) {
                tag.put("kept_console" + i, io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(keptConsole[i]));
                tag.putInt("kept_order" + i, keptOrder[i]);
            }
            if (keptWork[i] != null) {
                tag.put("kept_work" + i, keptWork[i]);
            }
        }
        tag.putInt("mode", mode);
        tag.putInt("retreat", retreat);
        tag.putBoolean("escort", escort);
        if (leader != null) {
            tag.store("leader", net.minecraft.core.UUIDUtil.CODEC, leader);
        }
        tag.putInt("signal", signal);
        tag.putBoolean("back_and_forth", backAndForth);
        tag.putBoolean("night_only", nightOnly);
        tag.putInt("dwell", dwell);
    }

    // 名前と持ち主はクライアントにも送る（ステーションの GUI に出すため。追従する人の候補から持ち主を除く）
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        for (int i = 0; i < MAX_UNITS; i++) {
            tag.putString("name" + i, names[i]);
            tag.putString("program_message" + i, programMessages[i]);
            tag.putString("program_log" + i, programLogs[i]);
        }
        if (owner != null) {
            tag.store("owner", net.minecraft.core.UUIDUtil.CODEC, owner);
        }
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.setEnergy(tag.getIntOr("energy", 0));
        CompoundTag inv = tag.getCompoundOrEmpty("items");
        inv.putInt("Size", SLOTS);
        io.github.genichimaruo.singulo.compat.NbtCompat.deserialize(items, registries, inv);
        owner = tag.read("owner", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("owner", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
        for (int i = 0; i < MAX_UNITS; i++) {
            androids[i] = savedUnit(tag, i);
            delays[i] = tag.getIntOr("delay" + i, 0);
            names[i] = tag.getStringOr("name" + i, "");
            signals[i] = tag.getIntOr("signal" + i, 0);
            kept[i].clearContent();
            if (tag.contains("kept" + i)) {
                net.minecraft.core.NonNullList<ItemStack> list = net.minecraft.core.NonNullList.withSize(RuinAndroid.INVENTORY_SIZE, ItemStack.EMPTY);
                io.github.genichimaruo.singulo.compat.NbtCompat.loadAllItems(tag.getCompoundOrEmpty("kept" + i), list, registries);
                for (int s = 0; s < RuinAndroid.INVENTORY_SIZE; s++) {
                    kept[i].setItem(s, list.get(s));
                }
            }
        }
        if (tag.contains("name")) {
            names[0] = tag.getStringOr("name", "");
        }
        if (tag.contains("delay")) {
            delays[0] = tag.getIntOr("delay", 0);
        }
        for (net.minecraft.nbt.Tag t : tag.getListOrEmpty("kept")) {
            io.github.genichimaruo.singulo.compat.NbtCompat.parse(registries, t).ifPresent(stack -> kept[0].setItem(RuinAndroid.isArmorPlate(stack) ? RuinAndroid.SLOT_PLATE
                    : RuinAndroid.SLOT_REPAIR, stack));
        }
        selected = Mth.clamp(tag.getIntOr("selected", 0), 0, MAX_UNITS - 1);
        for (int i = 0; i < MAX_UNITS; i++) {
            keptConsole[i] = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(tag, "kept_console" + i).orElse(null);
            keptOrder[i] = tag.getIntOr("kept_order" + i, 0);
            keptWork[i] = tag.contains("kept_work" + i) ? tag.getCompoundOrEmpty("kept_work" + i).copy() : null;
        }
        mode = Mth.clamp(tag.getIntOr("mode", 0), RuinAndroid.MODE_GUARD, RuinAndroid.MODE_PATROL);
        retreat = tag.contains("retreat") ? Mth.clamp(tag.getIntOr("retreat", 0), 0, 90) : 30;
        escort = !tag.contains("escort") || tag.getBooleanOr("escort", false);
        leader = tag.read("leader", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? tag.read("leader", net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
        signal = tag.getIntOr("signal", 0);
        backAndForth = tag.getBooleanOr("back_and_forth", false);
        nightOnly = tag.getBooleanOr("night_only", false);
        dwell = tag.contains("dwell") ? Mth.clamp(tag.getIntOr("dwell", 0), 0, DWELL_SECONDS.length - 1) : 2;
    }

    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() { return new io.github.genichimaruo.singulo.compat.ItemTransferView(items, (slot,r) -> true, (slot,r) -> false); }
}
