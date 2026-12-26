package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 封印コンソール。触れると守護機ホライズン・ウォーデンを起こす（近くに封鎖された保管庫があるときだけ）。
 * 守護機が倒されると保管庫の力場を消し、挑戦者がいなくなって守護機が封印に戻ると、また触れられる状態に戻る。
 * <p>
 * 攻略後の再戦: 覚醒の記録核を手に持って使うと、保管庫が開いていても覚醒した守護機を呼び出す（記録核を1個使う）。
 * <p>
 * 隠しボス: 終焉の記録を手に持って使うと、最後の記録者が目覚める（{@link #activateArchivist}）。
 */
public class SealConsoleBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity implements IntrusionAlarm.Host {
    public static final int VAULT_SEARCH_RADIUS = 12;
    public static final int MESSAGE_RADIUS = 32;

    @Nullable
    private UUID warden;
    @Nullable
    private UUID archivist;
    /** 撃破直後に部屋の一部が未読込なら、読み込み後に一度だけ封鎖を解く。 */
    private boolean pendingUnseal;
    /** 重力異常点が縮み始めた・戻り始めたゲーム時刻（描画用。0 ならずっと今の状態）。 */
    private long anomalyChangedAt;
    /** 中継器がそろう前に入り込まれたときの警報。 */
    private final IntrusionAlarm alarm = new IntrusionAlarm();
    private final RuinGuards.Summon summon = new RuinGuards.Summon();

    /** ボスが現れてから、重力異常点が縮んで消えるまでの tick。 */
    public static final int ANOMALY_SHRINK_TICKS = 40;
    /** ボスが倒されて（封印に戻って）から、重力異常点が元の大きさに戻るまでの tick。 */
    public static final int ANOMALY_RETURN_TICKS = 60;

    public SealConsoleBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.SEAL_CONSOLE.get(), pos, state);
    }

    void serverTick(ServerLevel level) {
        if (pendingUnseal && roomLoaded(level)) unsealVault(level);
        if (bossAwake() && level.getGameTime() % 20 == 0 && summon.lost(level, worldPosition,
                HorizonWarden.ARENA_RADIUS, activeWarden(level) == null && activeArchivist(level) == null)) {
            warden = null;
            archivist = null;
            anomalyChanged();
        }
        alarm.tick(level, worldPosition, this);
    }

    public IntrusionAlarm alarm() {
        return alarm;
    }

    /** 排除モードの守護機（報酬なし、体力 {@link IntrusionAlarm#HEALTH_MULTIPLIER} 倍）を起こす。 */
    @Override
    @Nullable
    public HorizonWarden spawnIntruderGuard(ServerLevel level) {
        if (!RuinGuards.canSummon(level, null) || pendingUnseal || bossAwake()) return null;
        HorizonWarden w = SinguloEntities.HORIZON_WARDEN.get().create(level, net.minecraft.world.entity.EntitySpawnReason.STRUCTURE);
        if (w == null) {
            return null;
        }
        BlockPos spawn = worldPosition.above();
        w.snapTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0);
        w.awaken(worldPosition, worldPosition);
        w.makeIntruderGuard();
        w.startEmerging();
        if (!summon.add(level, this, w)) return null;
        warden = w.getUUID();
        anomalyChanged();
        return w;
    }

    @Override
    public void dismissIntruderGuard(ServerLevel level) {
        HorizonWarden w = activeWarden(level);
        if (w != null && !w.intruderGuard()) {
            return;                                   // 中継器がそろってから起こした本来の守護機はそのまま
        }
        if (w != null) {
            w.discard();
        }
        if (warden != null) {
            warden = null;
            anomalyChanged();
        }
    }

    @Override
    public void alarmChanged() {
        setChanged();
    }

    /** 近くの、守護機に守られた保管庫。 */
    @Nullable
    public RuinCacheBlockEntity vault(ServerLevel level) {
        return RuinCacheBlockEntity.findGuardedVault(level, worldPosition, VAULT_SEARCH_RADIUS, true);
    }

    private boolean roomLoaded(ServerLevel level) {
        return LoadedChunks.around(level, worldPosition, VAULT_SEARCH_RADIUS);
    }

    @Nullable
    public HorizonWarden activeWarden(ServerLevel level) {
        if (warden == null) {
            return null;
        }
        Entity e = level.getEntity(warden);
        return e instanceof HorizonWarden w && w.isAlive() ? w : null;
    }

    private boolean canActivate(ServerLevel level, @Nullable ServerPlayer player) {
        if (!RuinGuards.canSummon(level, player) || pendingUnseal || !roomLoaded(level)) return false;
        if (RuinRelayBlockEntity.refuseWhileLocked(level, worldPosition, player)) return false;
        if (bossAwake()) {
            tell(player, "gui.singulo.console.active");
            return false;
        }
        return true;
    }

    /**
     * 触れたとき。守護機を起こせたらそれを返す。player は知らせる相手（null でもよい）。
     */
    @Nullable
    public HorizonWarden activate(ServerLevel level, @Nullable ServerPlayer player) {
        if (!canActivate(level, player)) return null;
        RuinCacheBlockEntity vault = vault(level);
        if (vault == null) {
            tell(player, "gui.singulo.console.no_vault");
            return null;
        }
        // 中身の再生が済んでいれば、ここで入れ直して封鎖する
        vault.refillIfDue(level, level.getGameTime());
        if (!vault.isSealed()) {
            tell(player, "gui.singulo.console.open");
            return null;
        }
        HorizonWarden w = SinguloEntities.HORIZON_WARDEN.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (w == null) {
            return null;
        }
        BlockPos spawn = worldPosition.above();
        w.snapTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0);
        w.awaken(worldPosition, worldPosition);
        w.startEmerging();
        if (!summon.add(level, this, w)) return null;
        warden = w.getUUID();
        anomalyChanged();
        broadcast(level, "gui.singulo.console.awakened");
        return w;
    }

    /** 覚醒の記録核（覚醒した守護機を呼び出す）。 */
    public static net.minecraft.world.item.Item awakeningCore() {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id("awakening_record_core"));
    }

    /**
     * 覚醒の記録核を使ったとき。覚醒した守護機を起こせたらそれを返す（呼んだ側が記録核を1個減らす）。
     * 保管庫が封鎖されていてもいなくても呼べる（勝てば封鎖も解ける）。
     */
    @Nullable
    public HorizonWarden activateAwakened(ServerLevel level, @Nullable ServerPlayer player) {
        if (!canActivate(level, player)) return null;
        RuinCacheBlockEntity vault = vault(level);
        if (vault == null) {
            tell(player, "gui.singulo.console.no_vault");
            return null;
        }
        // 通常戦と同じく、中身の再生期限が過ぎていればここで入れ直して封鎖を確定させる（勝てばその封鎖が解ける）。
        // これをしないと、勝ったあとに保管庫を開こうとした時点で入れ直しが起きて、また封鎖されてしまう
        vault.refillIfDue(level, level.getGameTime());
        HorizonWarden w = SinguloEntities.HORIZON_WARDEN.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (w == null) {
            return null;
        }
        BlockPos spawn = worldPosition.above();
        w.snapTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0);
        w.awaken(worldPosition, worldPosition, true);
        w.startEmerging();
        if (!summon.add(level, this, w)) return null;
        warden = w.getUUID();
        anomalyChanged();
        broadcast(level, "gui.singulo.console.awakened_rematch");
        return w;
    }

    // ------------------------------------------------------------------ 隠しボス: 最後の記録者

    /** 終焉の記録（4つの断章から作る。最後の記録者を呼び出す）。 */
    public static net.minecraft.world.item.Item terminusRecord() {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(io.github.genichimaruo.singulo.Singulo.id("terminus_record"));
    }

    @Nullable
    public LastArchivist activeArchivist(ServerLevel level) {
        if (archivist == null) {
            return null;
        }
        Entity e = level.getEntity(archivist);
        return e instanceof LastArchivist a && a.isAlive() ? a : null;
    }

    /**
     * 終焉の記録を使ったとき。最後の記録者を起こせたらそれを返す（呼んだ側が記録を1個減らす）。
     * 守護機と同時には呼べない。保管庫が開いていても呼べる（保管庫の封鎖には関わらない）。
     */
    @Nullable
    public LastArchivist activateArchivist(ServerLevel level, @Nullable ServerPlayer player) {
        if (!canActivate(level, player)) return null;
        if (vault(level) == null) {
            tell(player, "gui.singulo.console.no_vault");
            return null;
        }
        LastArchivist a = SinguloEntities.LAST_ARCHIVIST.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (a == null) {
            return null;
        }
        net.minecraft.world.phys.Vec3 at = LastArchivist.spawnAt(worldPosition);
        a.snapTo(at.x, at.y, at.z, 180, 0);
        a.awaken(worldPosition);
        a.startEmerging();
        if (!summon.add(level, this, a)) return null;
        archivist = a.getUUID();
        anomalyChanged();
        return a;
    }

    boolean finish(ServerLevel level, UUID id, PendingRuinFights.End end) {
        if (!id.equals(warden) && !id.equals(archivist)) return false;
        if (end == PendingRuinFights.End.REMOVED) {
            bossRemoved(id);
        } else if (id.equals(warden)) {
            if (end == PendingRuinFights.End.DEFEATED) onWardenDefeated(level);
            else onWardenReset(level);
        } else {
            if (end == PendingRuinFights.End.DEFEATED) onArchivistDefeated(level);
            else onArchivistReset(level);
        }
        return true;
    }

    private void bossRemoved(UUID id) {
        if (id.equals(warden)) {
            warden = null;
        } else if (id.equals(archivist)) {
            archivist = null;
        } else {
            return;
        }
        anomalyChanged();
    }

    void onArchivistDefeated(ServerLevel level) {
        archivist = null;
        anomalyChanged();
    }

    void onArchivistReset(ServerLevel level) {
        archivist = null;
        anomalyChanged();
        broadcast(level, "gui.singulo.archivist.reset");
    }

    void onWardenDefeated(ServerLevel level) {
        warden = null;
        pendingUnseal = !roomLoaded(level);
        anomalyChanged();
        if (!pendingUnseal) unsealVault(level);
        broadcast(level, "gui.singulo.console.defeated");
    }

    private void unsealVault(ServerLevel level) {
        pendingUnseal = false;
        setChanged();
        RuinCacheBlockEntity vault = vault(level);
        if (vault != null) {
            vault.setSealed(false);
            level.playSound(null, vault.getBlockPos(), io.github.genichimaruo.singulo.registry.SinguloSounds.get("vault.unseal"), net.minecraft.sounds.SoundSource.BLOCKS, 1.5F, 1.0F);
        }
    }

    void onWardenReset(ServerLevel level) {
        warden = null;
        anomalyChanged();
        broadcast(level, "gui.singulo.console.reset");
    }

    /** ボスが起きているか（守護機か最後の記録者）。クライアントでも分かる。 */
    public boolean bossAwake() {
        return warden != null || archivist != null;
    }

    /**
     * 重力異常点の大きさ（0〜1）。ボスが現れると縮んで消え（ボスはこの異常点から生まれる）、
     * 倒される・封印に戻ると、ゆっくり元の大きさへ戻る。time はゲーム時刻（部分 tick を含む）。
     */
    public float anomalyScale(float time) {
        return anomalyScale((double) time);
    }

    public float anomalyScale(double time) {
        float since = anomalyChangedAt <= 0 ? Float.MAX_VALUE : (float) (time - anomalyChangedAt);
        if (bossAwake()) {
            float k = Math.min(1, Math.max(0, since / ANOMALY_SHRINK_TICKS));
            return (1 - k) * (1 - k);                          // 速く縮み始め、最後はすっと消える
        }
        float k = Math.min(1, Math.max(0, since / ANOMALY_RETURN_TICKS));
        // ゆっくり戻り、少しふくらみすぎてから落ち着く
        return k >= 1 ? 1 : k * k * (3 - 2 * k) * (1 + 0.25F * (float) Math.sin(k * Math.PI));
    }

    private void anomalyChanged() {
        anomalyChangedAt = level != null ? level.getGameTime() : 0;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    private void broadcast(ServerLevel level, String key) {
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(MESSAGE_RADIUS))) {
            p.sendSystemMessage(Component.translatable(key));
        }
    }

    private static void tell(@Nullable ServerPlayer player, String key) {
        if (player != null) {
            player.sendOverlayMessage(Component.translatable(key));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (warden != null) {
            tag.store("warden", net.minecraft.core.UUIDUtil.CODEC, warden);
        }
        if (archivist != null) {
            tag.store("archivist", net.minecraft.core.UUIDUtil.CODEC, archivist);
        }
        if (pendingUnseal) tag.putBoolean("pending_unseal", true);
        tag.putLong("anomaly_changed", anomalyChangedAt);
        alarm.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        warden = tag.read("warden", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        archivist = tag.read("archivist", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        pendingUnseal = tag.getBooleanOr("pending_unseal", false);
        anomalyChangedAt = tag.getLongOr("anomaly_changed", 0L);
        alarm.load(tag);
    }
}
