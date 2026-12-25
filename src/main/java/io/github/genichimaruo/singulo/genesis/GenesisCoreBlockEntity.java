package io.github.genichimaruo.singulo.genesis;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.energy.LongEnergyStorage;
import io.github.genichimaruo.singulo.energy.PowerCurve;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.machine.TimeFields;
import io.github.genichimaruo.singulo.network.EndingPayload;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloDamageTypes;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import io.github.genichimaruo.singulo.registry.SinguloTriggers;
import io.github.genichimaruo.singulo.ruin.AncientRecords;
import io.github.genichimaruo.singulo.ruin.EchoSentinel;
import io.github.genichimaruo.singulo.ruin.WardenSingularity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 創世炉の核。まわりに創世炉の枠（8）と創世炉の柱（4本×3段）を組むと形ができる（{@link #FRAMES}・{@link #PYLONS}）。
 * 旧文明は「すべての質量をエネルギーに」変えようとして滅んだ。創世炉は逆に、エネルギーから宇宙（質量）を生む。
 * <ol>
 *   <li><b>揺籃</b>: 形ができたら、原初の種を核に使う</li>
 *   <li><b>種火</b>: genesisSeedEnergy（既定 2.25 TFE）を注ぐ。1 tick に受け取るのは genesisMaxInput（既定 1.5 GFE）まで</li>
 *   <li><b>安定化</b>: 定格（genesisUpkeep、既定 150 MFE/t）なら {@value #STABILIZE_TICKS} tick。電力が不足すると供給率の1.5乗で進む。
 *       ときどき暴走の兆し（警報）が来る。そのあいだは<b>投入を止める</b>（素手で核を使って開く画面のスイッチか、核に赤石信号を入れる）と収まり、
 *       止めないと不安定度が跳ね上がる。不安定度が 100% になると崩落し、進みが戻る。重力の漏れ・記録の残響・引力の波も起きる。
 *       シールドの中なら暴走と事件が弱まり、Tシリンダーの加速の場の中なら速く進む</li>
 *   <li><b>誕生</b>: {@value #BIRTH_TICKS} tick の演出（重力崩壊・静寂・閃光・膨張・銀河）。夜空に自分の銀河が昇る</li>
 *   <li><b>完成</b>: 質量生成。手に持った物を核に使うと、それを作る物に決める（{@link MassSynthesis} の表にある物だけ）。
 *       電力を注ぐと作り、画面の出来上がりスロットから受け取れる（下からホッパーなどでも取り出せる）</li>
 * </ol>
 * 0.21.0: 生まれる前（揺籃・種火・安定化）の核に素材を使うと、生まれる銀河の形・腕の色・大きさが決まる（{@link GalaxyTraits}）。
 * 完成した炉にもう一度原初の種を使うと、種火からやり直して次の銀河を生める（夜空には {@link GenesisGalaxies#MAX} 個まで並ぶ。
 * 2つめからはエピローグを出さない）。
 */
public class GenesisCoreBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements io.github.genichimaruo.singulo.machine.MachineReport.Source {
    public static final int UNFORMED = 0, CRADLE = 1, KINDLING = 2, STABILIZING = 3, BIRTH = 4, COMPLETE = 5;

    /** 枠の位置（核と同じ高さ、八角形）。 */
    public static final BlockPos[] FRAMES = {new BlockPos(3, 0, 0), new BlockPos(-3, 0, 0), new BlockPos(0, 0, 3), new BlockPos(0, 0, -3),
            new BlockPos(2, 0, 2), new BlockPos(2, 0, -2), new BlockPos(-2, 0, 2), new BlockPos(-2, 0, -2)};
    /** 柱の位置（斜めの枠の上に3段）。 */
    public static final BlockPos[] PYLONS;
    static {
        PYLONS = new BlockPos[12];
        int i = 0;
        for (int dx = -2; dx <= 2; dx += 4) {
            for (int dz = -2; dz <= 2; dz += 4) {
                for (int y = 1; y <= 3; y++) {
                    PYLONS[i++] = new BlockPos(dx, y, dz);
                }
            }
        }
    }
    /** 宇宙が生まれる場所（核の上）。 */
    public static final double LENS_Y = 5.2;

    public static final int STABILIZE_TICKS = 4800;
    public static final int BIRTH_TICKS = 600;
    /** 誕生の演出の節目: 光が集まって崩れ落ちる・静寂・閃光・膨張・銀河が落ち着く・夜空へ・エピローグ。 */
    public static final int BIRTH_COLLAPSE = 100, BIRTH_BANG = 120, BIRTH_EXPAND = 400, BIRTH_SKY = 420, BIRTH_ENDING = 520;
    /** 暴走の兆し: 警報の長さと、暴走している長さ。 */
    public static final int SURGE_WARN = 80, SURGE_ACTIVE = 200;
    static final int CHECK_INTERVAL = 40;
    static final int SYNC_INTERVAL = 10;

    private int stage = UNFORMED;
    private boolean formed;
    private long nextCheck;
    /** 受けた電力の蓄え（FE）。 */
    private long buffer;
    private long receivedThisTick;
    private long receivedTick = -1;
    /** 核の前回処理から今回までの受電量。送電側の tick が核の前でも後でも一度だけ数える。 */
    private long receivedSinceTick;
    private long stabilizationInput = -1;
    /** 直近の維持費の実支払い。受電量とは別に蓄えから使った分も含む。 */
    private long stabilizationPaid = -1;
    private double stabilizationSpeed;
    /** 直近の消費の速さ（FE/t、ならした値）。 */
    private double intake;
    /** 種火に注いだ電力（FE）。 */
    private long charge;
    /** 安定化の進み（tick）。 */
    private double progress;
    /** 不安定度（0〜100）。 */
    private float instability;
    private int surgeTicks;
    private int nextSurge = 700;
    private int nextEvent = 500;
    private int slamTicks;
    private boolean manualStop;
    private boolean feeding = true;
    private int birthTicks;
    private long galaxySeed;
    /** 生まれる銀河の性質（GalaxyTraits。生まれる前に素材で決める）。 */
    private int galaxyTraits;
    /** 完成したあと、もう一度種を使ってやり直した炉か（エピローグを出さない）。 */
    private boolean reborn;
    /** 質量生成: 作る物（1個）・注いだ電力・出来上がった物。 */
    private ItemStack template = ItemStack.EMPTY;
    private double synthProgress;
    private ItemStack output = ItemStack.EMPTY;
    private boolean pendingSync;
    private boolean dirtySync;
    private int syncTimer;
    private int clientTicks;

    private final Energy energy = new Energy();
    private final Output outputHandler = new Output();

    public GenesisCoreBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.GENESIS_CORE.get(), pos, state);
    }

    // ------------------------------------------------------------------ 設定

    public static long seedEnergy() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.GENESIS_SEED_ENERGY.get() : 2_250_000_000_000L;
    }

    public static long maxInput() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.GENESIS_MAX_INPUT.get() : 1_500_000_000L;
    }

    public static long upkeep() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.GENESIS_UPKEEP.get() : 150_000_000L;
    }

    static boolean endingScreen() {
        return !ServerConfig.SPEC.isLoaded() || ServerConfig.GENESIS_ENDING_SCREEN.get();
    }

    // ------------------------------------------------------------------ 読み取り（描画にも使う）

    public int stage() {
        return stage;
    }

    /** 部品を戻すまで未形成と表示する。再開する段階は stage に残す。 */
    public int statusStage() {
        return formed ? stage : UNFORMED;
    }

    /** 装置の様子（Jade・WTHIT・工場モニター）。画面のヘッダーと同じ分け方。 */
    @Override
    public MachineReport report() {
        int phase = statusStage();
        MachineReport.State state = switch (phase) {
            case UNFORMED -> MachineReport.State.BROKEN;
            case CRADLE -> MachineReport.State.IDLE;
            case STABILIZING -> surgeTicks() > 0 ? MachineReport.State.WARN
                    : !feeding ? MachineReport.State.IDLE : stabilizationOutage() ? MachineReport.State.NO_POWER : MachineReport.State.RUN;
            default -> MachineReport.State.RUN;
        };
        Component issue = phase == STABILIZING ? stabilizationIssue() : null;
        long consumed = phase == STABILIZING ? Math.max(0, stabilizationPaid) : Math.round(intake);
        return new MachineReport(state, Component.translatable("gui.singulo.genesis.phase." + phase),
                issue == null ? List.of() : List.of(issue), 0, 0, buffer,
                energy.capacity(), formed ? (int) Math.min(Integer.MAX_VALUE, consumed) : 0, 0, ItemStack.EMPTY, 0, List.of(), 0);
    }

    public boolean formed() {
        return formed;
    }

    public float chargeFraction() {
        return (float) Math.min(1, (double) charge / Math.max(1, seedEnergy()));
    }

    public float progressFraction() {
        return (float) Math.min(1, progress / STABILIZE_TICKS);
    }

    public float instability() {
        return instability;
    }

    /** 暴走の兆しの残り tick（警報 → 暴走）。0 なら静か。 */
    public int surgeTicks() {
        return surgeTicks;
    }

    /** 暴走している最中か（警報の後）。 */
    public boolean surging() {
        return surgeTicks > 0 && surgeTicks <= SURGE_ACTIVE;
    }

    public boolean feeding() {
        return feeding;
    }

    public int birthTicks() {
        return birthTicks;
    }

    public long galaxySeed() {
        return galaxySeed;
    }

    public int galaxyTraits() {
        return galaxyTraits;
    }

    public ItemStack template() {
        return template;
    }

    public ItemStack output() {
        return output;
    }

    public double intake() {
        return intake;
    }

    /** 直近の安定化 tick で実際に受け取った FE（初回計測前は -1）。 */
    public long stabilizationInput() {
        return stabilizationInput;
    }

    public long stabilizationPaid() {
        return stabilizationPaid;
    }

    public boolean upkeepShortfall() {
        return feeding && stabilizationPaid >= 0 && stabilizationPaid < upkeep();
    }

    public boolean stabilizationOutage() {
        return upkeepShortfall() && stabilizationPaid == 0;
    }

    /** 時間加速まで反映した安定化速度。投入停止中は蓄えがあっても進まない。 */
    public double stabilizationSpeed() {
        return feeding ? stabilizationSpeed : 0;
    }

    public double stabilizationSupply() {
        long need = upkeep();
        return need == 0 ? 1 : Math.max(0, stabilizationPaid) / (double) need;
    }

    /** 時間の場の倍率は電力そのものの変換効率には含めない。 */
    public double stabilizationEfficiency() {
        double ratio = stabilizationSupply();
        return !feeding || ratio == 0 ? 0 : PowerCurve.speed(ratio, 1.5) / ratio;
    }

    public Component stabilizationRate() {
        return Component.translatable("gui.singulo.curve.speed", PowerCurve.percent(stabilizationSpeed()));
    }

    @Nullable
    public Component stabilizationIssue() {
        if (!feeding) {
            return Component.translatable(manualStop ? "gui.singulo.genesis.screen.feed_off" : "gui.singulo.genesis.screen.feed_redstone");
        }
        if (stabilizationOutage()) return Component.translatable("gui.singulo.status.no_power");
        if (upkeepShortfall()) return stabilizationRate();
        return stabilizationInput >= 0 && stabilizationInput < upkeep() ? Component.translatable("gui.singulo.genesis.screen.reserve") : null;
    }

    public float synthFraction() {
        MassSynthesis.Entry e = MassSynthesis.INSTANCE.entry(template);
        return e == null ? 0 : (float) Math.min(1, synthProgress / MassSynthesis.cost(e));
    }

    public Vec3 lens() {
        return Vec3.atBottomCenterOf(worldPosition).add(0, LENS_Y, 0);
    }

    public io.github.genichimaruo.singulo.energy.LongEnergyHandler energy() {
        return energy;
    }

    public IItemHandler items() {
        return outputHandler;
    }

    // ------------------------------------------------------------------ 形

    /** 形ができているか（枠8と柱12）。 */
    public static boolean checkShape(Level level, BlockPos core) {
        Block frame = SinguloBlocks.SIMPLE.get("genesis_frame").get();
        Block pylon = SinguloBlocks.SIMPLE.get("genesis_pylon").get();
        var cursor = new BlockPos.MutableBlockPos();
        return matches(level, core, cursor, FRAMES, frame) && matches(level, core, cursor, PYLONS, pylon);
    }

    private static boolean matches(Level level, BlockPos core, BlockPos.MutableBlockPos cursor, BlockPos[] parts, Block block) {
        net.minecraft.world.level.chunk.LevelChunk chunk = null;
        for (BlockPos part : parts) {
            cursor.setWithOffset(core, part);
            int x = cursor.getX() >> 4, z = cursor.getZ() >> 4;
            if (chunk == null || chunk.getPos().x() != x || chunk.getPos().z() != z) {
                chunk = LoadedChunks.get(level, x, z);
                if (chunk == null) return false;
            }
            if (!chunk.getBlockState(cursor).is(block)) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ 毎 tick

    public static void serverTick(Level level, BlockPos pos, BlockState state, GenesisCoreBlockEntity be) {
        be.tick((ServerLevel) level);
    }

    /** 描き方のための時計（誕生の演出は同期を待たず、毎 tick 進める）。 */
    public static void clientTick(Level level, BlockPos pos, BlockState state, GenesisCoreBlockEntity be) {
        be.clientTicks++;
        if (be.stage == BIRTH && be.birthTicks < BIRTH_TICKS) {
            be.birthTicks++;
        }
    }

    /** 描き方の時計（クライアントだけ）。 */
    public int clientTicks() {
        return clientTicks;
    }

    private void tick(ServerLevel level) {
        if (level.getGameTime() >= nextCheck) {
            nextCheck = level.getGameTime() + CHECK_INTERVAL;
            boolean now = checkShape(level, worldPosition);
            if (now != formed) {
                formed = now;
                if (formed && stage == UNFORMED) {
                    stage = CRADLE;
                    level.playSound(null, worldPosition, SinguloSounds.get("genesis.form"), SoundSource.BLOCKS, 2.0F, 1.0F);
                    tellNear(level, "gui.singulo.genesis.formed", 12);
                    SinguloTriggers.milestoneNear(level, worldPosition, 16, "genesis_formed");
                }
                markSync();
            }
        }
        boolean wasFeeding = feeding;
        boolean advancing = stage == BIRTH || formed && stage == STABILIZING;
        feeding = !manualStop && !level.hasNeighborSignal(worldPosition);
        stabilizationInput = formed && stage == STABILIZING ? receivedSinceTick : -1;
        receivedSinceTick = 0;
        stabilizationPaid = -1;
        stabilizationSpeed = 0;
        double movedThisTick = 0;
        switch (stage) {
            case KINDLING -> movedThisTick = tickKindling(level);
            case STABILIZING -> movedThisTick = tickStabilizing(level);
            case BIRTH -> tickBirth(level);
            case COMPLETE -> movedThisTick = tickSynthesis(level);
            default -> { }
        }
        double previousIntake = intake;
        intake = intake * 0.9 + movedThisTick * 0.1;
        if (intake < 0.000001) intake = 0;
        // 安定化の予告や誕生の時計は受電がなくても進む。形・段階・完成品の変更は markSync からも届く。
        if (advancing || movedThisTick > 0 || feeding != wasFeeding || previousIntake != intake) changed();
        if (slamTicks > 0 && --slamTicks == 0) {
            slamNearby(level);
        }
        // 宇宙を生むまで（種火・安定化）だけ、近くの人に様子を出す。完成した炉の生成は長く続くので出さない（画面で見る）
        if (level.getGameTime() % 10 == 0 && (stage == KINDLING || stage == STABILIZING)) {
            showStatus(level);
        }
        if (stage >= KINDLING && level.getGameTime() % 80 == 0) {
            level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.ambient"), SoundSource.BLOCKS, 1.5F,
                    stage == STABILIZING ? 0.8F : 1.0F);
        }
        if (dirtySync || ++syncTimer >= SYNC_INTERVAL) {
            syncTimer = 0;
            dirtySync = false;
            if (pendingSync) {
                pendingSync = false;
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** 保存は移動・変更の直後。画面への定期同期を待つと、その間のチャンク解放で巻き戻る。 */
    private void changed() {
        if (level == null || level.isClientSide() || isRemoved()) return;
        pendingSync = true;
        level.blockEntityChanged(worldPosition);
    }

    private void markSync() {
        changed();
        dirtySync = true;
    }

    /** 種火に足りない分だけ注ぎ、余った電力は次の安定化で使う。 */
    private double tickKindling(ServerLevel level) {
        if (!formed || !feeding) {
            return 0;
        }
        long target = seedEnergy();
        long moved = Math.min(buffer, Math.max(0, target - charge));
        buffer -= moved;
        charge += moved;
        if (charge >= target) {
            charge = target;
            stage = STABILIZING;
            instability = 0;
            nextSurge = 600;
            level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.ignite"), SoundSource.BLOCKS, 3.0F, 0.9F);
            tellNear(level, "gui.singulo.genesis.kindled", 48);
            markSync();
        }
        return moved;
    }

    /** 安定化: 維持の電力を受けて進む。暴走の兆し・事件・崩落。 */
    private double tickStabilizing(ServerLevel level) {
        if (!formed) {
            return 0;
        }
        boolean shield = ShieldTowerBlockEntity.shielded(level, lens(), 1);
        long need = upkeep();
        long used = Math.min(buffer, need);
        buffer -= used;
        stabilizationPaid = used;
        double ratio = stabilizationSupply();
        double speed = PowerCurve.speed(ratio, 1.5);
        // 暴走の兆し
        if (surgeTicks > 0) {
            surgeTicks--;
            if (surgeTicks <= SURGE_ACTIVE) {
                instability += feeding ? (shield ? 0.18F : 0.3F) : -0.25F;
                if (surgeTicks % 20 == 0) {
                    level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.surge"), SoundSource.BLOCKS, 2.5F, feeding ? 1.2F : 0.8F);
                }
            }
            if (surgeTicks == 0) {
                tellNear(level, "gui.singulo.genesis.surge_end", 48);
                markSync();
            }
        } else {
            // 通常時の進捗1単位当たり、不足率に比例して最大0.008を上乗せ。
            // 定格と完全停電、投入停止、警報中の増減は従来どおり。
            instability += feeding ? 0.008F * (1 + (1 - ratio) * speed) : -0.05F;
            if (--nextSurge <= 0) {
                surgeTicks = SURGE_WARN + SURGE_ACTIVE;
                nextSurge = 600 + level.getRandom().nextInt(300);
                level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.alarm"), SoundSource.BLOCKS, 3.0F, 1.0F);
                tellNear(level, "gui.singulo.genesis.surge", 48);
                markSync();
            }
        }
        instability = Math.max(0, Math.min(100, instability));
        if (instability >= 100) {
            collapse(level);
            return used;
        }
        if (feeding && speed > 0) {
            stabilizationSpeed = speed * (TimeFields.state(level, worldPosition.above(5)) > 0 ? 1.5 : 1.0);
            // 完了する tick だけ、加速込みで実際に使う時間分を切り上げ、余りを蓄えに戻す。
            double remaining = STABILIZE_TICKS - progress;
            if (remaining < stabilizationSpeed) {
                stabilizationPaid = PowerCurve.finalCost(used, remaining / stabilizationSpeed);
                buffer += used - stabilizationPaid;
                used = stabilizationPaid;
            }
            progress += stabilizationSpeed;
        }
        if (--nextEvent <= 0) {
            nextEvent = (shield ? 900 : 600) + level.getRandom().nextInt(300);
            randomEvent(level);
        }
        if (progress >= STABILIZE_TICKS) {
            progress = STABILIZE_TICKS;
            stage = BIRTH;
            birthTicks = 0;
            surgeTicks = 0;
            galaxySeed = worldPosition.asLong() * 31 + level.getGameTime();
            markSync();
        }
        return used;
    }

    /** 崩落: 不安定度が 100% になると、生まれかけの宇宙がつぶれかけ、進みが戻る（地形は壊さない）。 */
    private void collapse(ServerLevel level) {
        progress = Math.max(0, progress - STABILIZE_TICKS * 0.25);
        instability = 40;
        surgeTicks = 0;
        nextSurge = 500;
        Vec3 c = lens();
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 200, 3, 3, 3, 1.2);
        level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), c.x, c.y, c.z, 2, 0.1, 0.1, 0.1, 0);
        level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.collapse"), SoundSource.BLOCKS, 4.0F, 0.6F);
        for (Player p : players(level, 16)) {
            p.hurtOrSimulate(SinguloDamageTypes.tidal(level, null), 8);
            Vec3 push = p.position().subtract(c).multiply(1, 0, 1);
            if (push.lengthSqr() > 1e-4) {
                p.push(push.normalize().x * 1.4, 0.6, push.normalize().z * 1.4);
                p.hurtMarked = true;
            }
        }
        for (int i = 0; i < 3; i++) {
            spawnLeak(level);
        }
        tellNear(level, "gui.singulo.genesis.collapse", 48);
        markSync();
    }

    /** 事件: 重力の漏れ・記録の残響・引力の波のどれか。 */
    private void randomEvent(ServerLevel level) {
        List<Player> players = players(level, 24);
        if (players.isEmpty()) {
            return;
        }
        switch (level.getRandom().nextInt(3)) {
            case 0 -> {
                spawnLeak(level);
                spawnLeak(level);
                tellNear(level, "gui.singulo.genesis.event.leak", 48);
            }
            case 1 -> {
                for (int i = 0; i < 3; i++) {
                    Player target = players.get(level.getRandom().nextInt(players.size()));
                    EchoSentinel echo = SinguloEntities.ECHO_SENTINEL.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
                    if (echo == null) {
                        continue;
                    }
                    echo.makeMinion();
                    double a = level.getRandom().nextDouble() * Math.PI * 2;
                    echo.snapTo(target.getX() + Math.cos(a) * 6, target.getY() + 2, target.getZ() + Math.sin(a) * 6, 0, 0);
                    echo.setTarget(target);
                    level.addFreshEntity(echo);
                    level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), echo.getX(), echo.getY() + 1.2, echo.getZ(), 1, 0, 0, 0, 0);
                }
                level.playSound(null, worldPosition.above(5), SinguloSounds.get("echo_sentinel.summon"), SoundSource.HOSTILE, 2.5F, 0.8F);
                tellNear(level, "gui.singulo.genesis.event.echoes", 48);
            }
            default -> {
                for (Player p : players) {
                    p.setDeltaMovement(p.getDeltaMovement().x * 0.3, 1.1, p.getDeltaMovement().z * 0.3);
                    p.hurtMarked = true;
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.getX(), p.getY() + 0.5, p.getZ(), 20, 0.4, 0.4, 0.4, 0.05);
                }
                slamTicks = 20;
                level.playSound(null, worldPosition.above(5), SinguloSounds.get("gravity_remnant.lift"), SoundSource.HOSTILE, 2.5F, 0.8F);
                tellNear(level, "gui.singulo.genesis.event.wave", 48);
            }
        }
    }

    private void spawnLeak(ServerLevel level) {
        double a = level.getRandom().nextDouble() * Math.PI * 2;
        double r = 4 + level.getRandom().nextDouble() * 4;
        Vec3 at = Vec3.atBottomCenterOf(worldPosition).add(Math.cos(a) * r, 1.2, Math.sin(a) * r);
        level.addFreshEntity(new WardenSingularity(level, null, at));
    }

    private void slamNearby(ServerLevel level) {
        for (Player p : players(level, 26)) {
            if (!p.onGround()) {
                p.setDeltaMovement(p.getDeltaMovement().x, -2.6, p.getDeltaMovement().z);
                p.fallDistance = Math.max(p.fallDistance, 6);
                p.hurtMarked = true;
            }
        }
        level.playSound(null, worldPosition.above(5), SinguloSounds.get("gravity_remnant.slam"), SoundSource.HOSTILE, 2.5F, 0.8F);
    }

    /**
     * 誕生の演出（サーバー側: 音・粒・言葉・夜空・記録・エピローグ）。光の描き方は {@code GenesisCoreRenderer}。
     * 光が集まって一点に崩れ落ち（〜{@value #BIRTH_COLLAPSE}）、静寂のあと閃光（{@value #BIRTH_BANG}）、宇宙が膨らんで
     * 銀河が生まれ（〜{@value #BIRTH_EXPAND}）、夜空へ昇る（{@value #BIRTH_SKY}）。
     */
    private void tickBirth(ServerLevel level) {
        int t = ++birthTicks;
        Vec3 c = lens();
        if (t == 1) {
            level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.birth_collapse"), SoundSource.BLOCKS, 4.0F, 0.7F);
            tellNear(level, "gui.singulo.genesis.birth_1", 64);
            for (ServerPlayer p : serverPlayers(level, 48)) {
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, BIRTH_BANG + 20, 0, false, false));
            }
        }
        if (t < BIRTH_COLLAPSE) {
            for (int i = 0; i < 8; i++) {
                double a = level.getRandom().nextDouble() * Math.PI * 2;
                double b = (level.getRandom().nextDouble() - 0.5) * Math.PI;
                double r = 6 + level.getRandom().nextDouble() * 10;
                Vec3 d = new Vec3(Math.cos(a) * Math.cos(b), Math.sin(b), Math.sin(a) * Math.cos(b));
                level.sendParticles(ParticleTypes.END_ROD, c.x + d.x * r, c.y + d.y * r, c.z + d.z * r, 0, -d.x, -d.y, -d.z, 0.8);
            }
        }
        if (t == BIRTH_BANG) {
            for (ServerPlayer p : serverPlayers(level, 96)) {
                // 見ている人の目の前で閃光（画面いっぱいの光）
                Vec3 eye = p.getEyePosition().add(p.getLookAngle().scale(1.5));
                level.sendParticles(p, net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), true, false, eye.x, eye.y, eye.z, 4, 0.2, 0.2, 0.2, 0);
            }
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 2, 0.5, 0.5, 0.5, 0);
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 400, 0.2, 0.2, 0.2, 1.2);
            level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.big_bang"), SoundSource.BLOCKS, 6.0F, 0.8F);
            for (Player p : players(level, 24)) {
                Vec3 push = p.position().subtract(c).multiply(1, 0, 1);
                if (push.lengthSqr() > 1e-4) {
                    p.push(push.normalize().x * 0.9, 0.4, push.normalize().z * 0.9);
                    p.hurtMarked = true;
                }
            }
        }
        if (t > BIRTH_BANG && t < BIRTH_EXPAND && t % 2 == 0) {
            // 渦の腕に沿って星がこぼれる
            double k = (t - BIRTH_BANG) / (double) (BIRTH_EXPAND - BIRTH_BANG);
            for (int arm = 0; arm < 3; arm++) {
                double a = t * 0.08 + arm * Math.PI * 2 / 3 + k * 4;
                double r = 1 + 7 * k;
                level.sendParticles(ParticleTypes.END_ROD, c.x + Math.cos(a) * r, c.y + (level.getRandom().nextDouble() - 0.5) * 0.5,
                        c.z + Math.sin(a) * r, 1, 0.1, 0.1, 0.1, 0.01);
            }
        }
        if (t == 200) {
            tellNear(level, "gui.singulo.genesis.birth_2", 64);
        }
        if (t == 300) {
            tellNear(level, "gui.singulo.genesis.birth_3", 64);
        }
        if (t == BIRTH_SKY) {
            GenesisGalaxies.add(level.getServer(), galaxySeed, galaxyTraits);
            level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.sky"), SoundSource.BLOCKS, 3.0F, 1.0F);
            tellNear(level, "gui.singulo.genesis.birth_sky", 64);
            SinguloTriggers.milestoneNear(level, worldPosition, 64, "genesis_birth");
            for (ServerPlayer p : serverPlayers(level, 64)) {
                AncientRecords.learn(p, "x02");
                if (AncientRecords.decoded(p).contains("x01")) {
                    AncientRecords.learn(p, "x03");
                }
            }
        }
        if (t == BIRTH_ENDING && endingScreen() && !reborn) {
            for (ServerPlayer p : serverPlayers(level, 64)) {
                if (p.connection != null && p.connection.hasChannel(EndingPayload.TYPE)) {
                    PacketDistributor.sendToPlayer(p, new EndingPayload(AncientRecords.decoded(p).contains("x01")));
                }
            }
        }
        if (t >= BIRTH_TICKS) {
            stage = COMPLETE;
            tellNear(level, "gui.singulo.genesis.complete", 64);
            markSync();
        }
    }

    /** 質量生成: 蓄えを注ぎ、作る物の電力に届いたら1個できる。 */
    private double tickSynthesis(ServerLevel level) {
        MassSynthesis.Entry e = MassSynthesis.INSTANCE.entry(template);
        if (!formed || !feeding || e == null) {
            return 0;
        }
        if (!output.isEmpty() && (!ItemStack.isSameItemSameComponents(output, template) || output.getCount() >= output.getMaxStackSize())) {
            return 0;
        }
        // 1 tick に作れるのは1個。余った整数 FE を次の見本に縛らず、端数と旧版の前払いだけ繰り越す。
        double cost = MassSynthesis.cost(e);
        long needed = (long) Math.ceil(Math.max(0, cost - synthProgress));
        long moved = Math.min(buffer, needed);
        buffer -= moved;
        synthProgress += moved;
        if (synthProgress >= cost) {
            synthProgress -= cost;
            if (output.isEmpty()) {
                output = template.copyWithCount(1);
            } else {
                output.grow(1);
            }
            Vec3 c = lens();
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 2, c.z, 12 + e.tier() * 10, 0.2, 0.2, 0.2, 0.05 + e.tier() * 0.05);
            level.playSound(null, worldPosition.above(6), SinguloSounds.get("genesis.synth"), SoundSource.BLOCKS, 1.0F + e.tier() * 0.3F,
                    1.4F - e.tier() * 0.15F);
            if (e.tier() >= MassSynthesis.MAX_TIER) {
                SinguloTriggers.milestoneNear(level, worldPosition, 16, "synth_legendary");
            }
            markSync();
        }
        return moved;
    }

    // ------------------------------------------------------------------ 使う

    /** 手に持った物を使ったとき。true なら使い終わった（物を減らすかどうかはここで決める）。 */
    public boolean useItem(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ServerLevel level = (ServerLevel) getLevel();
        if (stage == CRADLE && stack.is(primordialSeed())) {
            if (!formed) {
                tell(player, "gui.singulo.genesis.unformed");
                return true;
            }
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            stage = KINDLING;
            charge = 0;
            level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.seed"), SoundSource.BLOCKS, 2.5F, 1.0F);
            tellNear(level, "gui.singulo.genesis.seeded", 32);
            markSync();
            return true;
        }
        if (stage >= CRADLE && stage <= STABILIZING) {
            int next = GalaxyTraits.apply(galaxyTraits, stack);
            if (next < 0 && GalaxyTraits.isSingularityCore(stack)) {
                tell(player, "gui.singulo.genesis.fresh_core");
                return true;
            }
            if (next >= 0) {
                if (next == galaxyTraits) {
                    player.sendOverlayMessage(Component.translatable("gui.singulo.genesis.trait_same", GalaxyTraits.describe(galaxyTraits)));
                    return true;
                }
                galaxyTraits = next;
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                level.playSound(null, worldPosition.above(5), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.5F, 1.2F);
                level.sendParticles(ParticleTypes.END_ROD, worldPosition.getX() + 0.5, worldPosition.getY() + LENS_Y, worldPosition.getZ() + 0.5,
                        24, 0.6, 0.6, 0.6, 0.02);
                player.sendSystemMessage(Component.translatable("gui.singulo.genesis.trait", GalaxyTraits.describe(galaxyTraits))
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                markSync();
                return true;
            }
        }
        if (stage == COMPLETE && stack.is(primordialSeed())) {
            // 次の銀河: 種火からやり直す（作る物と出来上がった物はそのまま）
            if (!formed) {
                tell(player, "gui.singulo.genesis.unformed");
                return true;
            }
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            stage = KINDLING;
            charge = 0;
            progress = 0;
            instability = 0;
            surgeTicks = 0;
            birthTicks = 0;
            galaxyTraits = 0;
            reborn = true;
            level.playSound(null, worldPosition.above(5), SinguloSounds.get("genesis.seed"), SoundSource.BLOCKS, 2.5F, 1.0F);
            tellNear(level, "gui.singulo.genesis.reseeded", 32);
            markSync();
            return true;
        }
        if (stage == COMPLETE) {
            chooseTemplate(player, stack);
            return true;
        }
        return false;
    }

    /** 作る物を決める（核に使う・画面の枠に置く）。表にない物は断る。持っている物は減らない。 */
    public boolean chooseTemplate(ServerPlayer player, ItemStack stack) {
        if (stage != COMPLETE || stack.isEmpty()) {
            return false;
        }
        MassSynthesis.Entry e = MassSynthesis.INSTANCE.entry(stack);
        if (e == null) {
            tell(player, "gui.singulo.genesis.not_synthesizable");
            return false;
        }
        // 作るのはその物の素の形（エンチャント・名前・損傷・中身などは写さない）。見本の付加データまで電力で複製しないように
        ItemStack plain = new ItemStack(stack.getItem());
        if (!ItemStack.isSameItemSameComponents(template, plain)) {
            template = plain;
            synthProgress = 0;
        }
        player.sendOverlayMessage(Component.translatable("gui.singulo.genesis.template", stack.getHoverName(),
                formatFe(MassSynthesis.cost(e)), e.tier()));
        markSync();
        return true;
    }

    /** 作る物を外す（画面の枠を素手でクリック）。 */
    public void clearTemplate() {
        if (!template.isEmpty()) {
            template = ItemStack.EMPTY;
            synthProgress = 0;
            markSync();
        }
    }

    /** 画面の「作る物」の枠。見せるだけで、出し入れはメニューのクリック処理で扱う。 */
    public net.minecraft.world.Container templateContainer() {
        return new net.minecraft.world.SimpleContainer(1) {
            @Override
            public ItemStack getItem(int slot) {
                return template;
            }

            @Override
            public void setItem(int slot, ItemStack stack) {
            }
        };
    }

    // ------------------------------------------------------------------ 宇宙の記憶（壊しても残る）

    /** 宇宙を生んだ炉か（壊すと、その記憶を核のアイテムに宿す）。 */
    public boolean remembersUniverse() {
        return stage == COMPLETE;
    }

    /** 壊したときに落とす核: 完成した炉なら、宇宙の記憶（段階・銀河・作る物）を宿して光る。置き直すとそのまま質量生成を続けられる。 */
    public ItemStack memoryItem(ItemStack drop) {
        if (!remembersUniverse()) {
            return drop;
        }
        CompoundTag tag = new CompoundTag();
        tag.putInt("stage", COMPLETE);
        tag.putLong("galaxy", galaxySeed);
        tag.putInt("galaxy_traits", galaxyTraits);
        if (!template.isEmpty() && level != null) {
            tag.put("template", io.github.genichimaruo.singulo.compat.NbtCompat.save(template, level.registryAccess()));
        }
        drop.set(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(SinguloBlockEntities.GENESIS_CORE.get(), tag));
        drop.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return drop;
    }

    /** 宇宙の記憶を宿した核のアイテムか（説明に使う）。 */
    public static boolean remembersUniverse(ItemStack stack) {
        var data = stack.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA);
        return data != null && data.copyTagWithoutId().getIntOr("stage", 0) == COMPLETE;
    }

    /** クライアント側の見込み（腕を振るかどうか）。 */
    public boolean wouldUseItem(ItemStack stack) {
        return !stack.isEmpty() && (stage == CRADLE && stack.is(primordialSeed()) || stage == COMPLETE
                || stage >= CRADLE && stage <= STABILIZING
                && (GalaxyTraits.isSingularityCore(stack) || GalaxyTraits.apply(galaxyTraits, stack) >= 0));
    }

    /** 素手で使ったとき: 創世炉の画面を開く（段階・進み・不安定度・投入の切り替え・出来上がった物の受け取り）。 */
    public void useEmpty(ServerPlayer player) {
        player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                (id, inventory, p) -> new GenesisCoreMenu(id, inventory, worldPosition, outputContainer(), templateContainer()),
                Component.translatable("multiblock.singulo.genesis_engine")), buf -> buf.writeBlockPos(worldPosition));
    }

    /** 投入を止められる段階か（種火・安定化・質量生成）。 */
    public boolean canToggleFeed() {
        return stage == KINDLING || stage == STABILIZING || stage == COMPLETE;
    }

    /** 投入を止める／再開する（画面のスイッチ）。赤石信号が入っている間は、再開しても止まったまま。 */
    public void toggleFeed(ServerPlayer player) {
        if (!canToggleFeed()) {
            return;
        }
        ServerLevel level = (ServerLevel) getLevel();
        manualStop = !manualStop;
        feeding = !manualStop && !level.hasNeighborSignal(worldPosition);
        level.playSound(null, worldPosition, SinguloSounds.get("genesis.lever"), SoundSource.BLOCKS, 1.2F, manualStop ? 0.7F : 1.2F);
        tell(player, manualStop ? "gui.singulo.genesis.stopped" : "gui.singulo.genesis.resumed");
        markSync();
    }

    /** 手で投入を止めているか（false で feeding も false なら、赤石信号で止まっている）。 */
    public boolean manualStop() {
        return manualStop;
    }

    /** 画面の「出来上がり」スロット。取り出すだけで、入れることはできない。 */
    public net.minecraft.world.Container outputContainer() {
        return new net.minecraft.world.Container() {
            @Override
            public int getContainerSize() {
                return 1;
            }

            @Override
            public boolean isEmpty() {
                return output.isEmpty();
            }

            @Override
            public ItemStack getItem(int slot) {
                return output;
            }

            @Override
            public ItemStack removeItem(int slot, int amount) {
                return outputHandler.extractItem(0, amount, false);
            }

            @Override
            public ItemStack removeItemNoUpdate(int slot) {
                return outputHandler.extractItem(0, output.getCount(), false);
            }

            @Override
            public void setItem(int slot, ItemStack stack) {
                output = stack.isEmpty() ? ItemStack.EMPTY : stack;
                markSync();
            }

            @Override
            public void setChanged() {
                markSync();
            }

            @Override
            public boolean stillValid(Player player) {
                return !isRemoved() && player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 64;
            }

            @Override
            public void clearContent() {
                output = ItemStack.EMPTY;
                markSync();
            }
        };
    }

    /** 近くの人の画面下に、今の様子を出す（種火・安定化の間）。 */
    private void showStatus(ServerLevel level) {
        if (level.players().isEmpty()) return;
        List<ServerPlayer> nearby = serverPlayers(level, 14);
        if (nearby.isEmpty()) return;
        Component msg = stage == KINDLING
                ? Component.translatable("gui.singulo.genesis.bar.kindling", percent(chargeFraction()), formatFe(intake))
                : surgeTicks > 0
                ? Component.translatable(feeding ? "gui.singulo.genesis.bar.surge" : "gui.singulo.genesis.bar.surge_held",
                percent(instability / 100F)).withStyle(feeding ? ChatFormatting.RED : ChatFormatting.AQUA)
                : Component.translatable("gui.singulo.genesis.bar.stabilizing", percent(progressFraction()), percent(instability / 100F));
        if (!feeding && !(stage == STABILIZING && surgeTicks > 0)) {
            msg = Component.translatable("gui.singulo.genesis.bar.paused", msg);
        }
        for (ServerPlayer p : nearby) {
            p.sendOverlayMessage(msg);
        }
    }

    // ------------------------------------------------------------------ 道具

    public static Item primordialSeed() {
        return BuiltInRegistries.ITEM.getValue(Singulo.id("primordial_seed"));
    }

    static String percent(float f) {
        return String.format("%.0f%%", f * 100);
    }

    /** FE を読みやすく（k/M/G/T）。 */
    public static String formatFe(double fe) {
        String[] units = {"", "k", "M", "G", "T", "P"};
        int u = 0;
        while (fe >= 1000 && u < units.length - 1) {
            fe /= 1000;
            u++;
        }
        return String.format(fe >= 100 ? "%.0f %sFE" : "%.1f %sFE", fe, units[u]);
    }

    private List<Player> players(ServerLevel level, double r) {
        return level.getEntitiesOfClass(Player.class, new AABB(worldPosition).inflate(r),
                p -> p.isAlive() && !p.isCreative() && !p.isSpectator());
    }

    private List<ServerPlayer> serverPlayers(ServerLevel level, double r) {
        return level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(r));
    }

    private void tellNear(ServerLevel level, String key, double r) {
        Component msg = Component.translatable(key).withStyle(ChatFormatting.GOLD);
        for (ServerPlayer p : serverPlayers(level, r)) {
            p.sendSystemMessage(msg);
        }
    }

    private static void tell(ServerPlayer player, String key) {
        player.sendOverlayMessage(Component.translatable(key));
    }

    // ------------------------------------------------------------------ 電力と取り出し口

    /** 電力の口。種火・安定化・質量生成のときだけ、genesisMaxInput まで受け取る（投入を止めている間は受け取らない）。 */
    private final class Energy extends net.neoforged.neoforge.transfer.transaction.SnapshotJournal<long[]> implements io.github.genichimaruo.singulo.energy.LongEnergyHandler {
        private long capacity(){long max=maxInput();return max>Long.MAX_VALUE/4?Long.MAX_VALUE:max*4;}
        private boolean accepting(){return !isRemoved()&&formed&&feeding&&(stage==KINDLING||stage==STABILIZING||stage==COMPLETE);}
        @Override protected long[] createSnapshot(){return new long[]{buffer,receivedThisTick,receivedTick,receivedSinceTick};}
        @Override protected void revertToSnapshot(long[] s){buffer=s[0];receivedThisTick=s[1];receivedTick=s[2];receivedSinceTick=s[3];}
        @Override protected void onRootCommit(long[] s){setChanged();}
        @Override public long insertLong(long amount,net.neoforged.neoforge.transfer.transaction.TransactionContext tx){
            if(amount<0)throw new IllegalArgumentException("Negative energy insertion");
            if(!accepting()||amount==0||level==null)return 0;updateSnapshots(tx);
            long now=level.getGameTime();if(now!=receivedTick){receivedTick=now;receivedThisTick=0;}
            long accepted=Math.max(0,Math.min(amount,Math.min(maxInput()-receivedThisTick,capacity()-buffer)));
            buffer+=accepted;receivedThisTick+=accepted;receivedSinceTick+=accepted;return accepted;
        }
        @Override public long extractLong(long amount,net.neoforged.neoforge.transfer.transaction.TransactionContext tx){
            if(amount<0)throw new IllegalArgumentException("Negative energy extraction");return 0;
        }
        @Override public long getAmountAsLong(){return buffer;}
        @Override public long getCapacityAsLong(){return capacity();}
        @Override public boolean canReceive(){return accepting();}
        @Override public boolean canExtract(){return false;}
    }

    /** 出来上がった物の取り出し口（取り出すだけ）。 */
    private final class Output implements IItemHandler {
        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return isRemoved() || slot != 0 ? ItemStack.EMPTY : output;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (isRemoved() || slot != 0 || output.isEmpty() || amount <= 0) {
                return ItemStack.EMPTY;
            }
            ItemStack out = output.copyWithCount(Math.min(amount, output.getCount()));
            if (!simulate) {
                output.shrink(out.getCount());
                if (output.isEmpty()) {
                    output = ItemStack.EMPTY;
                }
                markSync();
            }
            return out;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return false;
        }
    }

    // ------------------------------------------------------------------ 保存と同期

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("stage", stage);
        tag.putBoolean("formed", formed);
        tag.putLong("buffer", buffer);
        tag.putDouble("intake", intake);
        // 従来のキーはそのまま読み書きし、double の整数精度を超える設定だけ正確な FE も残す。
        tag.putDouble("charge", charge);
        if (charge > (1L << 53)) tag.putLong("charge_fe", charge);
        tag.putDouble("progress", progress);
        tag.putFloat("instability", instability);
        tag.putInt("surge", surgeTicks);
        tag.putInt("next_surge", nextSurge);
        tag.putInt("next_event", nextEvent);
        tag.putBoolean("manual_stop", manualStop);
        tag.putBoolean("feeding", feeding);
        tag.putInt("birth", birthTicks);
        tag.putLong("galaxy", galaxySeed);
        tag.putInt("galaxy_traits", galaxyTraits);
        tag.putBoolean("reborn", reborn);
        tag.putDouble("synth", synthProgress);
        if (!template.isEmpty()) {
            tag.put("template", io.github.genichimaruo.singulo.compat.NbtCompat.save(template, registries));
        }
        if (!output.isEmpty()) {
            tag.put("output", io.github.genichimaruo.singulo.compat.NbtCompat.save(output, registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        stage = tag.getIntOr("stage", 0);
        formed = tag.getBooleanOr("formed", false);
        buffer = Math.max(0, tag.getLongOr("buffer", 0L));
        intake = tag.getDoubleOr("intake", 0.0D);
        receivedSinceTick = 0;
        stabilizationInput = tag.contains("stabilizationInput") ? tag.getLongOr("stabilizationInput", 0L) : -1;
        stabilizationPaid = tag.contains("stabilizationPaid") ? tag.getLongOr("stabilizationPaid", 0L) : -1;
        stabilizationSpeed = tag.getDoubleOr("stabilizationSpeed", 0.0D);
        charge = Math.max(0, tag.contains("charge_fe")
                ? tag.getLongOr("charge_fe", 0L) : (long) tag.getDoubleOr("charge", 0.0D));
        progress = tag.getDoubleOr("progress", 0.0D);
        instability = tag.getFloatOr("instability", 0.0F);
        surgeTicks = tag.getIntOr("surge", 0);
        nextSurge = tag.contains("next_surge") ? tag.getIntOr("next_surge", 0) : 700;
        nextEvent = tag.contains("next_event") ? tag.getIntOr("next_event", 0) : 500;
        manualStop = tag.getBooleanOr("manual_stop", false);
        feeding = !tag.contains("feeding") || tag.getBooleanOr("feeding", false);
        birthTicks = tag.getIntOr("birth", 0);
        galaxySeed = tag.getLongOr("galaxy", 0L);
        galaxyTraits = tag.getIntOr("galaxy_traits", 0);
        reborn = tag.getBooleanOr("reborn", false);
        synthProgress = tag.getDoubleOr("synth", 0.0D);
        // 見本は素の形で持つ（以前の版で保存されたエンチャント・名前・損傷つきの見本も、ここで素に戻す。
        // 出来上がった物はプレイヤーの物なので、そのまま残す）
        ItemStack saved = tag.contains("template") ? io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(registries, tag.getCompoundOrEmpty("template")) : ItemStack.EMPTY;
        template = saved.isEmpty() ? ItemStack.EMPTY : new ItemStack(saved.getItem());
        output = tag.contains("output") ? io.github.genichimaruo.singulo.compat.NbtCompat.parseOptional(registries, tag.getCompoundOrEmpty("output")) : ItemStack.EMPTY;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        // 瞬時値は画面への同期だけ。再読み込みで古い電力不足を表示しない。
        if (stage == STABILIZING) {
            tag.putLong("stabilizationInput", stabilizationInput);
            tag.putLong("stabilizationPaid", stabilizationPaid);
            tag.putDouble("stabilizationSpeed", stabilizationSpeed());
        }
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private final net.neoforged.neoforge.transfer.item.ItemStackResourceHandler transferOutput = new net.neoforged.neoforge.transfer.item.ItemStackResourceHandler() {
        @Override protected ItemStack getStack() { return output; }
        @Override protected void setStack(ItemStack stack) { output = stack; }
        @Override protected void onRootCommit(ItemStack original) { markSync(); }
        @Override public int insert(int index, net.neoforged.neoforge.transfer.item.ItemResource resource, int amount,
                net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
            net.neoforged.neoforge.transfer.TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            return 0;
        }
        /** 撤去で中身を渡したあとも、窓口を握っている相手がいる。 */
        @Override public int extract(int index, net.neoforged.neoforge.transfer.item.ItemResource resource, int amount,
                net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
            return isRemoved() ? 0 : super.extract(index, resource, amount, tx);
        }
    };
    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> transferItems() { return transferOutput; }
}
