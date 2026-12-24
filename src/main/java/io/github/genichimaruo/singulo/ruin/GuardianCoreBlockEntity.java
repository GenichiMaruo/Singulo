package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/**
 * 番人の封印核。研究棟と封鎖培養施設のボス部屋の床に埋まっていて、壊せない。
 * <ul>
 *   <li>挑戦者が部屋に入ると、近くの封鎖された保管庫の遺構に応じた番人を起こす（研究棟は残響の番人、培養施設は重力の澱、
 *       沈んだ炉心区画はエルゴ球の大蛇）</li>
 *   <li>番人が倒されると保管庫の封鎖を解く。中身が再生すると保管庫はまた封鎖され、次に入ったときに番人が戻ってくる</li>
 *   <li>部屋の仕掛け（残響投影器・封じ込め槽・製造ライン・工場のコンベア）は最初に覚えておき、番人を起こすたびに元の形へ直す</li>
 *   <li>攻略後の再戦: その遺構の覚醒核（覚醒の残響核・覚醒の重力核）を手に持って核に使うと、保管庫が開いていても
 *       覚醒した番人を起こす（{@link #awakenAwakened}）</li>
 * </ul>
 */
public class GuardianCoreBlockEntity extends BlockEntity implements IntrusionAlarm.Host {
    /** 保管庫を探す広さ。 */
    public static final int VAULT_SEARCH_RADIUS = 16;
    /** 挑戦者に気づく広さ（核からの水平距離）と高さ。 */
    public static final int TRIGGER_RADIUS = 9;
    public static final int TRIGGER_HEIGHT = 8;
    /** 残響投影器を探す広さ。 */
    public static final int PROP_RADIUS = 16;
    /** 封じ込め槽（核の真上の円筒）の半径と高さ。 */
    static final double TANK_RADIUS = 2.6;
    static final int TANK_HEIGHT = 9;
    public static final int MESSAGE_RADIUS = 40;

    @Nullable
    private UUID boss;
    private boolean scanned;
    /** 戦闘が終わる瞬間に隣のチャンクが離れても、次に部屋がそろった時に一度だけ処理する。 */
    private boolean pendingUnseal, pendingRestore;
    /** 中継器がそろう前に入り込まれたときの警報（前室のある沈んだ炉心区画の封印核だけ）。 */
    private final IntrusionAlarm alarm = new IntrusionAlarm();
    /** 前室のあるボス部屋の封印核か（部屋がそろった時に決める）。 */
    @Nullable
    private Boolean antechamber;
    /** 残響投影器の位置。 */
    private final List<BlockPos> projectors = new ArrayList<>();
    /** 封じ込め槽のブロック（位置と、元の形）。 */
    private final List<BlockPos> tankPos = new ArrayList<>();
    private final List<BlockState> tankState = new ArrayList<>();
    /** 製造ラインと工場のコンベア（位置と、元の形）。 */
    private final List<BlockPos> linePos = new ArrayList<>();
    private final List<BlockState> lineState = new ArrayList<>();
    private final List<BlockPos> conveyorPos = new ArrayList<>();
    private final List<BlockState> conveyorState = new ArrayList<>();
    /** 地下アンドロイド研究所のボス部屋の核なら、施設の範囲（番人を倒すと、その中の耐圧殻の封じが解ける）。 */
    @Nullable
    private net.minecraft.world.level.levelgen.structure.BoundingBox facility;
    /** 研究所の搬入出の立坑の範囲（ボスを倒すと、ここの溶接も解く）。 */
    @Nullable
    private net.minecraft.world.level.levelgen.structure.BoundingBox access;
    /** 出現の演出で、槽をどこまで壊したか（0: 無傷、1: ひび、2: 砕けた）。 */
    private int tankStage;

    public GuardianCoreBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.GUARDIAN_CORE.get(), pos, state);
    }

    /** 遺構ID → 起こす番人。番人のいない遺構は null。 */
    @Nullable
    public static EntityType<? extends RuinBoss> bossFor(String ruin) {
        return switch (ruin) {
            case "research_building" -> SinguloEntities.ECHO_SENTINEL.get();
            case "culture_facility" -> SinguloEntities.GRAVITY_REMNANT.get();
            case "sunken_reactor" -> SinguloEntities.ERGOSPHERE_LEVIATHAN.get();
            case "android_lab" -> SinguloEntities.FOUNDRY_OVERSEER.get();
            case "hangar" -> SinguloEntities.NINE_TAILS.get();
            default -> null;
        };
    }

    /** 遺構ID → 覚醒した番人を呼ぶ覚醒核のアイテムID。番人のいない遺構は null。 */
    @Nullable
    public static String awakeningCoreId(String ruin) {
        return switch (ruin) {
            case "research_building" -> "awakening_echo_core";
            case "culture_facility" -> "awakening_gravity_core";
            case "sunken_reactor" -> "awakening_ergosphere_core";
            case "android_lab" -> "awakening_foundry_core";
            case "hangar" -> "awakening_fusion_core";
            default -> null;
        };
    }

    /** 番人の種類 → その覚醒核。 */
    @Nullable
    public static net.minecraft.world.item.Item awakeningCoreFor(EntityType<?> type) {
        String id = type == SinguloEntities.ECHO_SENTINEL.get() ? "awakening_echo_core"
                : type == SinguloEntities.GRAVITY_REMNANT.get() ? "awakening_gravity_core"
                : type == SinguloEntities.ERGOSPHERE_LEVIATHAN.get() ? "awakening_ergosphere_core"
                : type == SinguloEntities.FOUNDRY_OVERSEER.get() ? "awakening_foundry_core"
                : type == SinguloEntities.NINE_TAILS.get() ? "awakening_fusion_core" : null;
        return id == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.Singulo.id(id));
    }

    /** どれかの番人の覚醒核か。 */
    public static boolean isAwakeningCore(net.minecraft.world.item.ItemStack stack) {
        return stack.is(awakeningCoreFor(SinguloEntities.ECHO_SENTINEL.get())) || stack.is(awakeningCoreFor(SinguloEntities.GRAVITY_REMNANT.get()))
                || stack.is(awakeningCoreFor(SinguloEntities.ERGOSPHERE_LEVIATHAN.get()))
                || stack.is(awakeningCoreFor(SinguloEntities.FOUNDRY_OVERSEER.get()))
                || stack.is(awakeningCoreFor(SinguloEntities.NINE_TAILS.get()));
    }

    public List<BlockPos> projectors() {
        return projectors;
    }

    public List<BlockPos> tank() {
        return tankPos;
    }

    /** 研究所の範囲を覚える（生成のとき）。 */
    public void setFacility(net.minecraft.world.level.levelgen.structure.BoundingBox box) {
        facility = box;
        setChanged();
    }

    @Nullable
    public net.minecraft.world.level.levelgen.structure.BoundingBox facility() {
        return facility;
    }

    /** 研究所の搬入出の立坑の範囲を覚える（生成のとき。なければ null）。 */
    public void setAccess(@Nullable net.minecraft.world.level.levelgen.structure.BoundingBox box) {
        access = box;
        setChanged();
    }

    @Nullable
    public net.minecraft.world.level.levelgen.structure.BoundingBox access() {
        return access;
    }

    /** 覚えた製造ラインの位置（読み取り専用。減らすときは {@link #keepPropsWithin}）。 */
    public List<BlockPos> lines() {
        return java.util.Collections.unmodifiableList(linePos);
    }

    /** 覚えたコンベアの位置（読み取り専用。減らすときは {@link #keepPropsWithin}）。 */
    public List<BlockPos> conveyors() {
        return java.util.Collections.unmodifiableList(conveyorPos);
    }

    /**
     * 覚えた製造ライン・コンベアのうち、inside に入るものだけを残す。位置と元の形は同じ番号で対応しているので、
     * 一緒に取り除く（位置だけを減らすと、直すときに別のブロックの形で置いてしまう）。
     */
    public void keepPropsWithin(java.util.function.Predicate<BlockPos> inside) {
        retain(linePos, lineState, inside);
        retain(conveyorPos, conveyorState, inside);
        setChanged();
    }

    private static void retain(List<BlockPos> pos, List<BlockState> states, java.util.function.Predicate<BlockPos> inside) {
        for (int i = pos.size() - 1; i >= 0; i--) {
            if (!inside.test(pos.get(i))) {
                pos.remove(i);
                states.remove(i);
            }
        }
    }

    /** その位置の製造ラインの、元の形（覚えていなければ null）。 */
    @Nullable
    public BlockState lineStateAt(BlockPos p) {
        int i = linePos.indexOf(p);
        return i < 0 ? null : lineState.get(i);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GuardianCoreBlockEntity be) {
        be.tick((ServerLevel) level);
    }

    private boolean roomLoaded(ServerLevel level) {
        int x = worldPosition.getX(), z = worldPosition.getZ();
        int r = Math.max(PROP_RADIUS, VAULT_SEARCH_RADIUS);
        return level.hasChunksAt(x - r, z - r, x + r, z + r);
    }

    private void tick(ServerLevel level) {
        if ((antechamber == null || !scanned || pendingUnseal || pendingRestore) && !roomLoaded(level)) return;
        if (pendingUnseal) unsealVault(level);
        if (pendingRestore) restoreProps(level);
        if (antechamber == null) {
            RuinCacheBlockEntity vault = vault(level);
            PressureRoomSeal.Room room = PressureRoomSeal.Room.of(level, worldPosition);
            antechamber = PressureRoomSeal.pressureRoom(level, worldPosition, room) && vault != null && room.ruin.equals(vault.ruin());
        }
        if (antechamber) {
            alarm.tick(level, worldPosition, this);
        }
        if (!scanned) {
            scan(level);
            if (!scanned) return;
        }
        RuinBoss active = activeBoss(level);
        if (active != null) {
            if (active instanceof GravityRemnant && active.emergeTicks() > 0) {
                shatterTank(level, active.emergeProgress(0));
            }
            return;
        }
        if (level.getGameTime() % 10 != 0) {
            return;
        }
        AABB room = new AABB(worldPosition).inflate(TRIGGER_RADIUS, 0, TRIGGER_RADIUS).expandTowards(0, TRIGGER_HEIGHT, 0);
        if (!level.getEntitiesOfClass(ServerPlayer.class, room, RuinBoss::challenger).isEmpty()) {
            awaken(level);
        }
    }

    /** 部屋の仕掛けを覚える（最初の1回だけ）。 */
    public void scan(ServerLevel level) {
        // チャンクが1つでも欠けていれば、保存済みの仕掛けには触れない。
        int r = PROP_RADIUS;
        int x0 = (worldPosition.getX() - r) >> 4, z0 = (worldPosition.getZ() - r) >> 4;
        int width = ((worldPosition.getX() + r) >> 4) - x0 + 1;
        int depth = ((worldPosition.getZ() + r) >> 4) - z0 + 1;
        var source = level.getChunkSource();
        LevelChunk[] chunks = new LevelChunk[width * depth];
        for (int i = 0; i < chunks.length; i++) {
            int x = x0 + i % width, z = z0 + i / width;
            if (!source.hasChunk(x, z)) return;
            chunks[i] = source.getChunkNow(x, z);
            if (chunks[i] == null) return;
        }
        scanned = true;
        projectors.clear();
        tankPos.clear();
        tankState.clear();
        linePos.clear();
        lineState.clear();
        conveyorPos.clear();
        conveyorState.clear();
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-r, -2, -r), worldPosition.offset(r, 10, r))) {
            int x = (p.getX() >> 4) - x0, z = (p.getZ() >> 4) - z0;
            BlockState s = chunks[z * width + x].getBlockState(p);
            if (s.isAir()) continue;
            if (s.is(SinguloBlocks.ECHO_PROJECTOR.get())) {
                projectors.add(p.immutable());
            } else if (s.is(SinguloBlocks.FACTORY_LINE.get())) {
                linePos.add(p.immutable());
                lineState.add(s);
            } else if (s.is(SinguloBlocks.FACTORY_CONVEYOR.get())) {
                conveyorPos.add(p.immutable());
                // 覚えるのは止まった形（戦いの途中で読み込み直しても、動いたままにしない）
                conveyorState.add(s.setValue(FactoryConveyorBlock.RUNNING, false).setValue(FactoryConveyorBlock.WARN, false));
            }
            int dx = p.getX() - worldPosition.getX(), dz = p.getZ() - worldPosition.getZ();
            int dy = p.getY() - worldPosition.getY();
            if (dy >= 1 && dy <= TANK_HEIGHT && dx * dx + dz * dz <= TANK_RADIUS * TANK_RADIUS && glassLike(s)) {
                tankPos.add(p.immutable());
                tankState.add(s);
            }
        }
        setChanged();
    }

    private static boolean glassLike(BlockState s) {
        return s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS) || s.is(SinguloBlocks.INTACT_RUIN_GLASS.get())
                || s.is(SinguloBlocks.RUIN_GLASS.get());
    }

    /** いちばん近い、番人に守られた保管庫。 */
    @Nullable
    public RuinCacheBlockEntity vault(ServerLevel level) {
        var source = level.getChunkSource();
        int r = VAULT_SEARCH_RADIUS;
        int x = worldPosition.getX(), y = worldPosition.getY(), z = worldPosition.getZ();
        RuinCacheBlockEntity best = null;
        int bestDist = Integer.MAX_VALUE;
        for (int cx = (x - r) >> 4; cx <= (x + r) >> 4; cx++) {
            for (int cz = (z - r) >> 4; cz <= (z + r) >> 4; cz++) {
                if (!source.hasChunk(cx, cz)) continue;
                LevelChunk chunk = source.getChunkNow(cx, cz);
                if (chunk == null) continue;
                // NBT から実体化する前の保管庫も含め、ブロックエンティティのある位置だけを調べる。
                for (BlockPos p : chunk.getBlockEntitiesPos()) {
                    int dx = p.getX() - x, dy = p.getY() - y, dz = p.getZ() - z;
                    if (Math.abs(dx) > r || Math.abs(dz) > r || dy < -4 || dy > 8) continue;
                    int d = dx * dx + dy * dy + dz * dz;
                    if (d > bestDist || d == bestDist && !before(p, best.getBlockPos())) continue;
                    if (chunk.getBlockState(p).is(SinguloBlocks.RUIN_CACHE.get())
                            && chunk.getBlockEntity(p) instanceof RuinCacheBlockEntity cache
                            && cache.guarded() && bossFor(cache.ruin()) != null) {
                        best = cache;
                        bestDist = d;
                    }
                }
            }
        }
        return best;
    }

    /** 同距離なら従来の探索順（x、y、z の昇順）で選ぶ。 */
    private static boolean before(BlockPos a, BlockPos b) {
        if (a.getX() != b.getX()) return a.getX() < b.getX();
        if (a.getY() != b.getY()) return a.getY() < b.getY();
        return a.getZ() < b.getZ();
    }

    @Nullable
    public RuinBoss activeBoss(ServerLevel level) {
        if (boss == null) {
            return null;
        }
        Entity e = level.getEntity(boss);
        return e instanceof RuinBoss b && b.isAlive() ? b : null;
    }

    /** 番人を起こす（保管庫が封鎖されていて、まだ起きていないときだけ）。起こしたらそれを返す。 */
    @Nullable
    public RuinBoss awaken(ServerLevel level) {
        if (!RuinGuards.canSummon(level, null) || activeBoss(level) != null) {
            return null;
        }
        if (RuinRelayBlockEntity.refuseWhileLocked(level, worldPosition, null)) {
            return null;                              // 前室の中継器がそろうまで起きない（壁を掘って入っても戦えない）
        }
        RuinCacheBlockEntity vault = vault(level);
        if (vault == null) {
            return null;
        }
        vault.refillIfDue(level, level.getGameTime());
        if (!vault.isSealed()) {
            return null;
        }
        RuinBoss b = spawn(level, vault, false);
        if (b != null) {
            broadcast(level, "gui.singulo.guardian.awakened." + typeName(b.getType()));
        }
        return b;
    }

    /**
     * 覚醒核を使ったとき。覚醒した番人を起こせたらそれを返す（呼んだ側が覚醒核を1個減らす）。
     * 保管庫が封鎖されていてもいなくても呼べる（勝てば封鎖も解ける）。core は使われた覚醒核で、この遺構のものでなければ断る。
     */
    @Nullable
    public RuinBoss awakenAwakened(ServerLevel level, @Nullable ServerPlayer player, net.minecraft.world.item.ItemStack core) {
        if (!RuinGuards.canSummon(level, player)) return null;
        if (RuinRelayBlockEntity.refuseWhileLocked(level, worldPosition, player)) return null;
        if (activeBoss(level) != null) {
            tell(player, "gui.singulo.guardian.active");
            return null;
        }
        RuinCacheBlockEntity vault = vault(level);
        if (vault == null) {
            tell(player, "gui.singulo.guardian.no_vault");
            return null;
        }
        String id = awakeningCoreId(vault.ruin());
        if (id == null || !core.is(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.Singulo.id(id)))) {
            tell(player, "gui.singulo.guardian.wrong_core");
            return null;
        }
        // 封印コンソールと同じく、中身の再生期限が過ぎていればここで入れ直して封鎖を確定させる（勝てばその封鎖が解ける）
        vault.refillIfDue(level, level.getGameTime());
        RuinBoss b = spawn(level, vault, true);
        if (b != null) {
            broadcast(level, "gui.singulo.guardian.awakened_rematch." + typeName(b.getType()));
        }
        return b;
    }

    @Nullable
    private RuinBoss spawn(ServerLevel level, RuinCacheBlockEntity vault, boolean awakened) {
        return spawn(level, vault, awakened, false);
    }

    @Nullable
    private RuinBoss spawn(ServerLevel level, RuinCacheBlockEntity vault, boolean awakened, boolean intruderGuard) {
        if (pendingUnseal || !roomLoaded(level)) return null;
        if (!scanned) {
            scan(level);
            if (!scanned) return null;
        }
        EntityType<? extends RuinBoss> type = bossFor(vault.ruin());
        RuinBoss b = type == null ? null : type.create(level);
        if (b == null) {
            return null;
        }
        restoreProps(level);
        tankStage = 0;
        b.moveTo(worldPosition.getX() + 0.5, worldPosition.getY() + 1.0 + b.spawnHeight(), worldPosition.getZ() + 0.5, 0, 0);
        b.awaken(worldPosition);
        if (awakened) {
            b.makeAwakened();
        }
        if (intruderGuard) {
            b.makeIntruderGuard();
        }
        if (b instanceof EchoSentinel s) {
            s.setProjectors(projectors);
        }
        if (b instanceof FoundryOverseer f) {
            f.setLines(linePos);
            f.setConveyors(conveyorPos);
        }
        b.startEmerging();
        if (!level.addFreshEntity(b)) return null;
        boss = b.getUUID();
        setChanged();
        level.playSound(null, worldPosition, io.github.genichimaruo.singulo.registry.SinguloSounds.get("guardian_core.awaken"), SoundSource.HOSTILE, 2.0F,
                awakened ? 0.8F : 1.0F);
        return b;
    }

    /** 部屋の仕掛けを元の形へ直す。 */
    public void restoreProps(ServerLevel level) {
        boolean wait = !roomLoaded(level);
        if (pendingRestore != wait) {
            pendingRestore = wait;
            setChanged();
        }
        if (wait) return;
        BlockState projector = SinguloBlocks.ECHO_PROJECTOR.get().defaultBlockState();
        for (BlockPos p : projectors) {
            if (!level.getBlockState(p).is(projector.getBlock())) {
                level.setBlock(p, projector, Block.UPDATE_ALL);
            }
        }
        restore(level, tankPos, tankState);
        restore(level, linePos, lineState);
        restore(level, conveyorPos, conveyorState);
    }

    private static void restore(ServerLevel level, List<BlockPos> pos, List<BlockState> states) {
        for (int i = 0; i < pos.size(); i++) {
            if (level.getBlockState(pos.get(i)) != states.get(i)) {
                level.setBlock(pos.get(i), states.get(i), Block.UPDATE_ALL);
            }
        }
    }

    /** 重力の澱の出現: 35% で槽のガラスにひびが走り、75% で砕け散る。 */
    private void shatterTank(ServerLevel level, float progress) {
        if (tankStage == 2 || progress < 0.35F) return;
        int r = (int) Math.ceil(TANK_RADIUS);
        int x = worldPosition.getX(), z = worldPosition.getZ();
        if (!level.hasChunksAt(x - r, z - r, x + r, z + r)) return;
        if (tankStage == 0 && progress >= 0.35F) {
            tankStage = 1;
            BlockState cracked = SinguloBlocks.RUIN_GLASS.get().defaultBlockState();
            for (BlockPos p : tankPos) {
                if (!level.getBlockState(p).isAir()) {
                    level.setBlock(p, cracked, Block.UPDATE_ALL);
                }
            }
            level.playSound(null, worldPosition.above(4), io.github.genichimaruo.singulo.registry.SinguloSounds.get("containment_tank.crack"), SoundSource.HOSTILE, 2.0F, 1.0F);
        } else if (tankStage == 1 && progress >= 0.75F) {
            tankStage = 2;
            for (BlockPos p : tankPos) {
                if (!level.getBlockState(p).isAir()) {
                    level.destroyBlock(p, false);
                }
            }
            level.playSound(null, worldPosition.above(4), io.github.genichimaruo.singulo.registry.SinguloSounds.get("containment_tank.shatter"), SoundSource.HOSTILE, 3.0F, 1.0F);
        }
    }

    /** 排除モードの番人（報酬なし、体力 {@link IntrusionAlarm#HEALTH_MULTIPLIER} 倍）を起こす。 */
    @Override
    @Nullable
    public RuinBoss spawnIntruderGuard(ServerLevel level) {
        if (!RuinGuards.canSummon(level, null) || activeBoss(level) != null) {
            return null;
        }
        RuinCacheBlockEntity vault = vault(level);
        return vault == null ? null : spawn(level, vault, false, true);
    }

    @Override
    public void dismissIntruderGuard(ServerLevel level) {
        RuinBoss b = activeBoss(level);
        if (b != null && !b.intruderGuard()) {
            return;                                   // 中継器がそろってから起こした本来の番人はそのまま
        }
        if (b != null) {
            b.discard();
        }
        boss = null;
        setChanged();
    }

    @Override
    public void alarmChanged() {
        setChanged();
    }

    public IntrusionAlarm alarm() {
        return alarm;
    }

    private void unsealVault(ServerLevel level) {
        pendingUnseal = false;
        setChanged();
        RuinCacheBlockEntity vault = vault(level);
        if (vault != null) {
            vault.setSealed(false);
            level.playSound(null, vault.getBlockPos(), io.github.genichimaruo.singulo.registry.SinguloSounds.get("vault.unseal"), SoundSource.BLOCKS, 1.5F, 1.0F);
        }
    }

    void onBossDefeated(ServerLevel level) {
        EntityType<?> type = bossType(level);
        boss = null;
        pendingUnseal = !roomLoaded(level);
        if (pendingUnseal) setChanged();
        else unsealVault(level);
        if (facility != null) {
            // 研究所: 耐圧殻の封じが解ける（黒曜石より硬いが、掘れるようになる）
            io.github.genichimaruo.singulo.ruin.lab.LabPower.unseal(level, facility);
            if (access != null) {
                io.github.genichimaruo.singulo.ruin.lab.LabPower.unseal(level, access);   // 搬入出の立坑の溶接された蓋
            }
            broadcast(level, "lab.singulo.hull_unsealed");
        }
        broadcast(level, "gui.singulo.guardian.defeated." + typeName(type));
    }

    /** 挑戦者がいなくなって番人が戻ったとき。覚醒戦なら、核に手が届くように部屋の仕掛け（割れた槽）は直さない。 */
    void onBossReset(ServerLevel level, boolean awakened) {
        EntityType<?> type = bossType(level);
        boss = null;
        setChanged();
        if (!awakened) {
            restoreProps(level);
        }
        broadcast(level, "gui.singulo.guardian.reset." + typeName(type));
    }

    @Nullable
    private EntityType<?> bossType(ServerLevel level) {
        RuinBoss b = activeBoss(level);
        if (b != null) {
            return b.getType();
        }
        RuinCacheBlockEntity vault = vault(level);
        return vault == null ? null : bossFor(vault.ruin());
    }

    private static String typeName(@Nullable EntityType<?> type) {
        if (type == null) {
            return "echo_sentinel";
        }
        var key = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return key.getPath();
    }

    private static void tell(@Nullable ServerPlayer player, String key) {
        if (player != null) {
            player.displayClientMessage(Component.translatable(key), true);
        }
    }

    private void broadcast(ServerLevel level, String key) {
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(MESSAGE_RADIUS))) {
            p.displayClientMessage(Component.translatable(key), false);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (boss != null) {
            tag.putUUID("boss", boss);
        }
        tag.putBoolean("scanned", scanned);
        if (pendingUnseal) tag.putBoolean("pending_unseal", true);
        if (pendingRestore) tag.putBoolean("pending_restore", true);
        alarm.save(tag);
        ListTag props = new ListTag();
        for (BlockPos p : projectors) {
            props.add(NbtUtils.writeBlockPos(p));
        }
        tag.put("projectors", props);
        ListTag tank = new ListTag();
        for (int i = 0; i < tankPos.size(); i++) {
            CompoundTag t = new CompoundTag();
            t.put("pos", NbtUtils.writeBlockPos(tankPos.get(i)));
            t.put("state", NbtUtils.writeBlockState(tankState.get(i)));
            tank.add(t);
        }
        tag.put("tank", tank);
        tag.put("lines", writeStates(linePos, lineState));
        if (facility != null) {
            tag.putIntArray("facility", io.github.genichimaruo.singulo.ruin.lab.LabPower.write(facility));
        }
        if (access != null) {
            tag.putIntArray("access", io.github.genichimaruo.singulo.ruin.lab.LabPower.write(access));
        }
        tag.put("conveyors", writeStates(conveyorPos, conveyorState));
    }

    private static ListTag writeStates(List<BlockPos> pos, List<BlockState> states) {
        ListTag out = new ListTag();
        for (int i = 0; i < pos.size(); i++) {
            CompoundTag t = new CompoundTag();
            t.put("pos", NbtUtils.writeBlockPos(pos.get(i)));
            t.put("state", NbtUtils.writeBlockState(states.get(i)));
            out.add(t);
        }
        return out;
    }

    private static void readStates(ListTag in, HolderLookup.Provider registries, List<BlockPos> pos, List<BlockState> states) {
        pos.clear();
        states.clear();
        var blocks = registries.lookupOrThrow(Registries.BLOCK);
        for (Tag t : in) {
            CompoundTag c = (CompoundTag) t;
            BlockState s = NbtUtils.readBlockState(blocks, c.getCompound("state"));
            if (!s.isAir()) {
                pos.add(NbtUtils.readBlockPos(c, "pos").orElse(BlockPos.ZERO));
                states.add(s);
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boss = tag.hasUUID("boss") ? tag.getUUID("boss") : null;
        scanned = tag.getBoolean("scanned");
        pendingUnseal = tag.getBoolean("pending_unseal");
        pendingRestore = tag.getBoolean("pending_restore");
        antechamber = null;
        alarm.load(tag);
        projectors.clear();
        for (Tag t : tag.getList("projectors", Tag.TAG_INT_ARRAY)) {
            projectors.add(NbtUtils.readBlockPos(wrap(t), "p").orElse(BlockPos.ZERO));
        }
        tankPos.clear();
        tankState.clear();
        var blocks = registries.lookupOrThrow(Registries.BLOCK);
        for (Tag t : tag.getList("tank", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            BlockState s = NbtUtils.readBlockState(blocks, c.getCompound("state"));
            if (s.isAir()) {
                s = Blocks.GLASS.defaultBlockState();
            }
            tankPos.add(NbtUtils.readBlockPos(c, "pos").orElse(BlockPos.ZERO));
            tankState.add(s);
        }
        readStates(tag.getList("lines", Tag.TAG_COMPOUND), registries, linePos, lineState);
        int[] f = tag.getIntArray("facility");
        facility = f.length == 6 ? io.github.genichimaruo.singulo.ruin.lab.LabPower.read(f) : null;
        int[] a = tag.getIntArray("access");
        access = a.length == 6 ? io.github.genichimaruo.singulo.ruin.lab.LabPower.read(a) : null;
        readStates(tag.getList("conveyors", Tag.TAG_COMPOUND), registries, conveyorPos, conveyorState);
    }

    private static CompoundTag wrap(Tag t) {
        CompoundTag c = new CompoundTag();
        c.put("p", t);
        return c;
    }
}
