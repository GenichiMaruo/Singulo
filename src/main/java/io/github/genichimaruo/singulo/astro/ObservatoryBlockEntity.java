package io.github.genichimaruo.singulo.astro;

import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import io.github.genichimaruo.singulo.genesis.GenesisGalaxies;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.FormationEffect;
import io.github.genichimaruo.singulo.multiblock.PortLinks;
import io.github.genichimaruo.singulo.multiblock.ShapeSpec;
import io.github.genichimaruo.singulo.multiblock.Shapes;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.energy.IEnergyStorage;

/**
 * 天文観測所のコア（0.26.0）。形ができていて、オーバーワールドの晴れた夜に電波受信機の上に空が見えると、電力を使って空を観測し、
 * 宇宙の記録（{@link SpaceRecords}）を集める。観測するものは、まだ目録にない創世炉の銀河（形と大きさを記録する）、
 * それもなければ今夜の月の満ち欠け。1つにつき {@link #OBSERVE_TICKS} かかる。
 * <p>
 * 記録した銀河の形に「合わせる」と、まわりの人に、その形にちなんだ弱い効果を与え続ける（渦巻: 採掘の速さ、棒渦巻: 足の速さ、
 * 楕円: 暗視、環: コンジットパワー、不規則: 幸運。いずれも I）。大きな銀河を記録していれば範囲が広い。合わせているあいだは
 * 少しずつ電力を使う。
 */
public class ObservatoryBlockEntity extends BlockEntity implements AbstractMachineBlock.MenuOpener, MachineReport.Source {
    public static final int CAPACITY = 4_000_000, MAX_INTAKE = 200_000;
    /** 観測中の電力（FE/t）と、1つの観測にかかる時間（tick）。 */
    public static final int OBSERVE_FE = 20_000, OBSERVE_TICKS = 1200;
    /** 形に合わせているあいだの電力（FE/t）と、効果の届く範囲（ブロック）。 */
    public static final int TUNE_FE = 4_000, RANGE = 32, GRAND_RANGE = 48;
    static final int CHECK_INTERVAL = 40, EFFECT_INTERVAL = 80, EFFECT_TICKS = 260;

    /** 様子。 */
    public static final int S_UNFORMED = 0, S_OFF = 1, S_DIMENSION = 2, S_DAY = 3, S_WEATHER = 4, S_NO_SKY = 5, S_NO_POWER = 6,
            S_OBSERVING = 7, S_DONE = 8;
    /** 画面へ送る数の並び。 */
    public static final int D_STATUS = 0, D_PROGRESS = 1, D_RECORDS = 2, D_TUNE = 3, D_ENERGY = 4, D_TARGET = 5, D_TUNED = 6,
            D_CATALOG = 7, D_ENABLED = 8, D_COUNT = 9;
    /** ボタン: 電源、形に合わせる（TUNE + 0 で外す、TUNE + 1〜5 で形）。 */
    public static final int BUTTON_TOGGLE = 0, BUTTON_TUNE = 10;
    /** 観測しているもの（画面へ送る値）: 0 なし、1〜5 銀河（形 + 1）、10〜17 月（満ち欠け + 10）。 */
    public static final int TARGET_NONE = 0, TARGET_MOON = 10;

    private static final Map<Level, Set<ObservatoryBlockEntity>> LOADED = new WeakHashMap<>();

    private int stored;
    private boolean formed;
    private boolean firstCheck = true;
    private long nextCheck;
    @Nullable
    private BlockPos lens;
    private boolean enabled = true;
    /** 合わせている形（0 なし、1〜5 は形 + 1）。 */
    private int tune;
    private boolean tuned;
    private int progress;
    private int status = S_UNFORMED;
    /** 観測しているもの（{@link #TARGET_NONE} など）と、銀河ならその種。 */
    private int target = TARGET_NONE;
    private long targetSeed;
    private int targetTraits;
    private final PortLinks ports = new PortLinks();
    /** 形ができているときの部品の位置（見た目を組み上がりにしたもの。サーバーだけ、保存しない）。 */
    private final Set<BlockPos> dish = new java.util.HashSet<>();

    private final IEnergyStorage energy = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            if (!canReceive()) return 0;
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
            return !isRemoved() && formed;
        }
    };

    public ObservatoryBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.OBSERVATORY.get(), pos, state);
    }

    public IEnergyStorage energy() {
        return energy;
    }

    public boolean formed() {
        return formed;
    }

    public int status() {
        return status;
    }

    public int progress() {
        return progress;
    }

    public int tune() {
        return tune;
    }

    public boolean tuned() {
        return tuned;
    }

    public boolean enabled() {
        return enabled;
    }

    public int target() {
        return target;
    }

    /** 電波受信機の位置（形ができていなければ null）。 */
    @Nullable
    public BlockPos lens() {
        return lens;
    }

    /** 効果の届く範囲（大きな銀河を記録していれば広い）。 */
    public static int range(SpaceRecords records) {
        return records.has(SpaceRecords.GRAND) ? GRAND_RANGE : RANGE;
    }

    /** 形ごとの効果。 */
    public static MobEffect effect(int form) {
        return switch (form) {
            case GalaxyTraits.BARRED -> MobEffects.MOVEMENT_SPEED;
            case GalaxyTraits.ELLIPTICAL -> MobEffects.NIGHT_VISION;
            case GalaxyTraits.RING -> MobEffects.CONDUIT_POWER;
            case GalaxyTraits.IRREGULAR -> MobEffects.LUCK;
            default -> MobEffects.DIG_SPEED;
        };
    }

    // ------------------------------------------------------------------ 読み込まれている観測所

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            LOADED.computeIfAbsent(level, l -> Collections.newSetFromMap(new WeakHashMap<>())).add(this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        ports.onChunkUnloaded();
        forget();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        ports.onRemoved(level);
        forget();
        super.setRemoved();
    }

    private void forget() {
        if (level != null) {
            Set<ObservatoryBlockEntity> set = LOADED.get(level);
            if (set != null) set.remove(this);
        }
    }

    public static void clearLoaded() {
        LOADED.clear();
    }

    /** 重力波を聞いている（形ができていて電源の入った、読み込まれている）観測所。 */
    static List<ObservatoryBlockEntity> listening(MinecraftServer server) {
        List<ObservatoryBlockEntity> out = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            Set<ObservatoryBlockEntity> set = LOADED.get(level);
            if (set == null) continue;
            for (ObservatoryBlockEntity be : set) {
                if (!be.isRemoved() && be.formed && be.enabled && LoadedChunks.blockEntity(level, be.worldPosition) == be) out.add(be);
            }
        }
        return out;
    }

    /** まわり（範囲の中）の人に知らせる。 */
    void tellNearby(Component message) {
        if (!(level instanceof ServerLevel server)) return;
        for (Player p : server.getEntitiesOfClass(Player.class, area(RANGE))) {
            p.displayClientMessage(message, false);
        }
    }

    private AABB area(int range) {
        return new AABB(worldPosition).inflate(range, Math.min(range, 24), range);
    }

    // ------------------------------------------------------------------ 毎 tick

    public static void serverTick(Level level, BlockPos pos, BlockState state, ObservatoryBlockEntity be) {
        if (level instanceof ServerLevel server) be.tick(server, pos, state);
    }

    private void tick(ServerLevel level, BlockPos pos, BlockState state) {
        long now = level.getGameTime();
        if (now >= nextCheck) {
            nextCheck = now + CHECK_INTERVAL;
            checkShape(level, pos);
        }
        SpaceRecords records = SpaceRecords.get(level.getServer());
        // 形に合わせる（昼も夜も。電力が足りなければ止まる）
        int form = tune - 1;
        boolean wantTune = formed && enabled && form >= 0 && records.has(form);
        boolean nowTuned = wantTune && stored >= TUNE_FE;
        if (nowTuned) stored -= TUNE_FE;
        if (nowTuned != tuned) {
            tuned = nowTuned;
            setChanged();
        }
        if (tuned && Math.floorMod(now + pos.hashCode(), EFFECT_INTERVAL) == 0) {
            applyEffects(level, form, range(records));
        }
        // 観測（様子は1秒ごとに見直す）
        if (now % 20 == Math.floorMod(pos.hashCode(), 20)) {
            evaluate(level, records);
        }
        if (status == S_OBSERVING) {
            if (stored >= OBSERVE_FE) {
                stored -= OBSERVE_FE;
                progress++;
                if (progress >= OBSERVE_TICKS) {
                    complete(level, records);
                }
            } else {
                status = S_NO_POWER;
            }
            setChanged();
        }
        boolean lit = status == S_OBSERVING || tuned;
        AbstractMachineBlock.updateLit(this, lit, Block.UPDATE_ALL);
    }

    /** 形を確かめる（テストからも呼ぶ）。 */
    public void checkShape(ServerLevel level, BlockPos pos) {
        boolean was = formed;
        Shapes.Found found = Shapes.find(Blueprints.Kind.OBSERVATORY, level, pos);
        formed = found != null;
        lens = found == null ? null : found.pos(pos, ObservatoryLayout.LENS_X, ObservatoryLayout.LENS_Y, ObservatoryLayout.LENS_Z);
        ports.update(level, pos, found == null ? List.of() : found.ports());
        updateDish(level, pos, found);
        FormationEffect.onChange(level, pos, was, formed, firstCheck, 3, 0, 5);
        firstCheck = false;
        if (was != formed) {
            if (!formed) {
                status = S_UNFORMED;
                tuned = false;
            }
            setChanged();
        }
    }

    /**
     * 部品の見た目を形に合わせる: 形ができていれば部品を組み上がり（見えない。描き手がアンテナを描く）に、崩れたら元に戻す。
     * 変わった位置だけ書く。
     */
    private void updateDish(ServerLevel level, BlockPos pos, @Nullable Shapes.Found found) {
        Set<BlockPos> now = new java.util.HashSet<>();
        if (found != null) {
            ShapeSpec spec = found.spec();
            for (int y = 0; y < spec.height(); y++) {
                for (int x = 0; x < spec.width(); x++) {
                    for (int z = 0; z < spec.depth(); z++) {
                        if (spec.slot(x, y, z).kind() == ShapeSpec.Kind.PART) now.add(found.pos(pos, x, y, z));
                    }
                }
            }
        }
        for (BlockPos p : dish) {
            if (!now.contains(p)) DishPartBlock.set(level, p, false);
        }
        for (BlockPos p : now) DishPartBlock.set(level, p, true);
        dish.clear();
        dish.addAll(now);
    }

    /**
     * この位置の部品を、形のできたコアが受け持っているか（部品の見直しから呼ぶ）。コアは部品より1〜4段下の、
     * 横に2ブロック以内にある。読み込まれていない位置は読まない。ワールドを読み込んだばかりで、コアがまだ形を
     * 確かめていなければ、受け持っているとみなす（読み込みのたびに見た目がちらつかないように）。
     */
    static boolean holds(ServerLevel level, BlockPos part) {
        // 候補の100マスを最大4チャンクに分け、ブロックエンティティのあるマスだけ調べる。
        int x = part.getX(), y = part.getY(), z = part.getZ();
        for (int cx = (x - 2) >> 4; cx <= (x + 2) >> 4; cx++) {
            for (int cz = (z - 2) >> 4; cz <= (z + 2) >> 4; cz++) {
                var chunk = LoadedChunks.get(level, cx, cz);
                if (chunk == null) continue;
                int left = cx << 4, back = cz << 4;
                for (BlockPos c : BlockPos.betweenClosed(Math.max(left, x - 2), y - 4, Math.max(back, z - 2),
                        Math.min(left + 15, x + 2), y - 1, Math.min(back + 15, z + 2))) {
                    if (chunk.getBlockState(c).hasBlockEntity()
                            && chunk.getBlockEntity(c, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.IMMEDIATE)
                                    instanceof ObservatoryBlockEntity be
                            && !be.isRemoved() && (be.firstCheck || be.formed && be.dish.contains(part))) return true;
                }
            }
        }
        return false;
    }

    /** 今夜、観測できるかと、観測するものを決める（テストからも呼ぶ）。 */
    public void evaluate(ServerLevel level, SpaceRecords records) {
        int was = target;
        long wasSeed = targetSeed;
        status = observable(level);
        if (status == S_OBSERVING) {
            chooseTarget(level, records);
            if (target == TARGET_NONE) {
                status = S_DONE;
            } else if (stored < OBSERVE_FE) {
                status = S_NO_POWER;
            }
        }
        if (target != was || targetSeed != wasSeed) {
            progress = 0;
            setChanged();
        }
    }

    private int observable(ServerLevel level) {
        if (!formed || lens == null) return S_UNFORMED;
        if (!enabled) return S_OFF;
        if (level.dimension() != Level.OVERWORLD) return S_DIMENSION;
        if (!level.isNight()) return S_DAY;
        if (level.isRaining()) return S_WEATHER;
        BlockPos sky = lens.above();
        if (!LoadedChunks.at(level, sky) || !level.canSeeSky(sky)) return S_NO_SKY;
        return S_OBSERVING;
    }

    private void chooseTarget(ServerLevel level, SpaceRecords records) {
        GenesisGalaxies galaxies = GenesisGalaxies.get(level.getServer());
        List<Long> seeds = galaxies.seeds();
        List<Integer> traits = galaxies.traits();
        // 今の目標がまだ要るなら続ける（並びの先頭から選び直すと、途中の観測が無駄になる）
        if (target != TARGET_NONE && target < TARGET_MOON) {
            int i = seeds.indexOf(targetSeed);
            if (i >= 0 && wanted(records, targetSeed, targetTraits)) return;
        }
        for (int i = 0; i < seeds.size(); i++) {
            int t = i < traits.size() ? traits.get(i) : 0;
            if (wanted(records, seeds.get(i), t)) {
                target = GalaxyTraits.form(t) + 1;
                targetSeed = seeds.get(i);
                targetTraits = t;
                return;
            }
        }
        int phase = Math.floorMod(level.getMoonPhase(), SpaceRecords.MOON_PHASES);
        targetSeed = 0;
        targetTraits = 0;
        target = records.has(SpaceRecords.MOON + phase) ? TARGET_NONE : TARGET_MOON + phase;
    }

    private static boolean wanted(SpaceRecords records, long seed, int traits) {
        return !records.catalogued(seed) || !records.has(GalaxyTraits.form(traits))
                || GalaxyTraits.grand(traits) && !records.has(SpaceRecords.GRAND);
    }

    /** 観測を終えて記録する（テストからも呼ぶ）。 */
    public void complete(ServerLevel level, SpaceRecords records) {
        List<Integer> fresh = new ArrayList<>();
        if (target >= TARGET_MOON) {
            int r = SpaceRecords.MOON + target - TARGET_MOON;
            if (records.add(r)) fresh.add(r);
        } else if (target != TARGET_NONE) {
            records.catalogue(targetSeed);
            int form = GalaxyTraits.form(targetTraits);
            if (records.add(form)) fresh.add(form);
            if (GalaxyTraits.grand(targetTraits) && records.add(SpaceRecords.GRAND)) fresh.add(SpaceRecords.GRAND);
            tellNearby(Component.translatable("message.singulo.observatory.catalogued", GalaxyTraits.describe(targetTraits),
                    records.catalogSize()));
        }
        for (int r : fresh) tellNearby(SpaceRecords.announce(r));
        level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0F, fresh.isEmpty() ? 1.2F : 0.8F);
        progress = 0;
        target = TARGET_NONE;
        targetSeed = 0;
        targetTraits = 0;
        evaluate(level, records);
        setChanged();
    }

    private void applyEffects(ServerLevel level, int form, int range) {
        MobEffect effect = effect(form);
        for (Player p : level.getEntitiesOfClass(Player.class, area(range))) {
            if (p.isSpectator() || !p.isAlive()) continue;
            p.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, 0, true, false, true));
        }
    }

    // ------------------------------------------------------------------ 画面

    /** 画面のボタン（{@link ObservatoryMenu} が、届く距離にいる生きた人のときだけ呼ぶ）。 */
    public boolean button(int id, ServerPlayer player) {
        if (id == BUTTON_TOGGLE) {
            enabled = !enabled;
            if (!enabled) {
                progress = 0;
                tuned = false;
            }
            setChanged();
            return true;
        }
        int t = id - BUTTON_TUNE;
        if (t < 0 || t > SpaceRecords.FORMS) return false;
        if (t > 0 && !SpaceRecords.get(player.server).has(t - 1)) return false;
        tune = t;
        setChanged();
        return true;
    }

    /** 画面へ送る値。 */
    int value(int index) {
        SpaceRecords records = level instanceof ServerLevel server ? SpaceRecords.get(server.getServer()) : null;
        return switch (index) {
            case D_STATUS -> status;
            case D_PROGRESS -> progress;
            case D_RECORDS -> records == null ? 0 : records.bits();
            case D_TUNE -> tune;
            case D_ENERGY -> stored / 1000;
            case D_TARGET -> target;
            case D_TUNED -> tuned ? 1 : 0;
            case D_CATALOG -> records == null ? 0 : records.catalogSize();
            case D_ENABLED -> enabled ? 1 : 0;
            default -> 0;
        };
    }

    @Override
    public void openMenu(ServerPlayer player) {
        ContainerData data = new ContainerData() {
            @Override
            public int get(int index) {
                return value(index);
            }

            @Override
            public void set(int index, int value) {}

            @Override
            public int getCount() {
                return D_COUNT;
            }
        };
        net.minecraftforge.network.NetworkHooks.openScreen(player, new SimpleMenuProvider((id, inv, p) -> new ObservatoryMenu(id, inv, worldPosition, data),
                Component.translatable(getBlockState().getBlock().getDescriptionId())), worldPosition);
    }

    @Override
    public MachineReport report() {
        Component label = Component.translatable("gui.singulo.observatory.status." + status, progress * 100 / OBSERVE_TICKS);
        MachineReport.State state = switch (status) {
            case S_UNFORMED -> MachineReport.State.BROKEN;
            case S_OBSERVING -> MachineReport.State.RUN;
            case S_NO_POWER -> MachineReport.State.NO_POWER;
            case S_OFF -> MachineReport.State.OFF;
            default -> tuned ? MachineReport.State.RUN : MachineReport.State.IDLE;
        };
        return MachineReport.simple(state, label, stored, CAPACITY);
    }

    // ------------------------------------------------------------------ 保存

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("energy", stored);
        if (!enabled) tag.putBoolean("off", true);
        tag.putInt("tune", tune);
        tag.putInt("progress", progress);
        tag.putInt("target", target);
        tag.putLong("target_seed", targetSeed);
        tag.putInt("target_traits", targetTraits);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        stored = io.github.genichimaruo.singulo.compat.Legacy.clamp(tag.getInt("energy"), 0, CAPACITY);
        enabled = !tag.getBoolean("off");
        tune = io.github.genichimaruo.singulo.compat.Legacy.clamp(tag.getInt("tune"), 0, SpaceRecords.FORMS);
        progress = io.github.genichimaruo.singulo.compat.Legacy.clamp(tag.getInt("progress"), 0, OBSERVE_TICKS);
        target = tag.getInt("target");
        targetSeed = tag.getLong("target_seed");
        targetTraits = tag.getInt("target_traits");
        firstCheck = true;
    }
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(3, 0, 3).expandTowards(0, 6, 0);
    }
}
