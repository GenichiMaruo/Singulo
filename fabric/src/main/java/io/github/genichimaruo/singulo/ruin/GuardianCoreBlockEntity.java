package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Isolated guardian variants share the same persisted core, actor and vault binding.
 */
public final class GuardianCoreBlockEntity extends BlockEntity implements RuinBoss.HomeAnchor {
    static final int VAULT_SEARCH_RADIUS = 16, TRIGGER_RADIUS = 9, TRIGGER_HEIGHT = 8, PROP_RADIUS = 16, MESSAGE_RADIUS = 40;
    static BlockEntityType<GuardianCoreBlockEntity> TYPE;
    static GuardianCoreBlock BLOCK;

    @Nullable private UUID boss;
    private boolean scanned;
    private final List<BlockPos> projectors = new ArrayList<>();
    @Nullable private UUID identity, vaultIdentity;
    @Nullable private BlockPos vaultPos;
    private int vaultRevision;
    private boolean pendingVictory;
    private boolean sunken;
    private boolean culture;

    // Implemented and registered only by the server test mod.
    interface CultureTank {
        void prepare(ServerLevel level, BlockPos home);
        void emerge(ServerLevel level, BlockPos home, float progress);
        void restore(ServerLevel level);
        void save(CompoundTag tag);
        void load(BlockPos home, CompoundTag tag, HolderLookup.Provider registries);
    }
    @Nullable static EntityType<? extends RuinBoss> cultureType;
    @Nullable static java.util.function.Supplier<CultureTank> tankFactory;
    @Nullable private CultureTank tank;

    // Only the isolated registered Sunken profile supplies a handler. The ordinary
    // mod registers neither this block entity nor a tick listener for alarms.
    interface Alarm {
        boolean suppressWake(ServerLevel level, GuardianCoreBlockEntity host);
        void save(CompoundTag tag);
        void load(CompoundTag tag);
    }
    @Nullable static java.util.function.Supplier<Alarm> alarmFactory;
    @Nullable private final Alarm alarm = alarmFactory == null ? null : alarmFactory.get();

    GuardianCoreBlockEntity(BlockPos pos, BlockState state) { super(TYPE, pos, state); }

    static void registerIsolated() {
        RuinResetPolicy.register();
        var key = SinguloFabric.id("guardian_core");
        BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new GuardianCoreBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.SAND).strength(-1.0F, 3_600_000.0F).noLootTable().sound(SoundType.STONE).lightLevel(s -> 9)));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, key,
                FabricBlockEntityTypeBuilder.create(GuardianCoreBlockEntity::new, BLOCK).build());
    }

    static boolean isAwakeningCore(ItemStack item) { return item.is(EchoEncounter.awakeningCore(EchoEncounter.TYPE)); }

    static void serverTick(Level level, BlockPos pos, BlockState state, GuardianCoreBlockEntity core) {
        core.tick((ServerLevel) level);
    }

    private void tick(ServerLevel level) {
        if (pendingVictory) {
            finishBoundVictory(level);
            return;
        }
        if (culture && tank != null && boss != null && level.getEntity(boss) instanceof RuinBoss actor
                && exactActor(level, actor) && actor.isAlive() && actor.emergeTicks() > 0) {
            tank.emerge(level, worldPosition, actor.emergeProgress(0));
        }
        if (level.getGameTime() % 10 != 0) return;
        if (alarm != null && alarm.suppressWake(level, this)) return;
        if (boss != null) return;
        var room = new AABB(worldPosition).inflate(TRIGGER_RADIUS, 0, TRIGGER_RADIUS).expandTowards(0, TRIGGER_HEIGHT, 0);
        if (level.getEntitiesOfClass(ServerPlayer.class, room, RuinBoss::challenger).isEmpty()) return;
        if (PressureRoomSeal.wiredRoute(level, worldPosition) != PressureRoomSeal.Route.UNRECOGNIZED || sunken) {
            awakenSunken(level);
        } else {
            awaken(level);
        }
    }

    @Nullable
    EchoSentinel activeBoss(ServerLevel level) {
        return boss != null && level.getEntity(boss) instanceof EchoSentinel actor && exactActor(level, actor) && actor.isAlive() ? actor : null;
    }

    @Nullable
    ErgosphereLeviathan activeLeviathan(ServerLevel level) {
        return sunken && boss != null && level.getEntity(boss) instanceof ErgosphereLeviathan actor
                && exactActor(level, actor) && actor.isAlive() ? actor : null;
    }

    @Nullable UUID encounterId() { return boss; }
    @Nullable BlockPos linkedVault() { return vaultPos; }

    private boolean activeCore(ServerLevel level) {
        return getLevel() == level && !isRemoved() && level.isLoaded(worldPosition)
                && level.getBlockEntity(worldPosition) == this && level.getBlockState(worldPosition).is(BLOCK);
    }

    private boolean exactActor(ServerLevel level, RuinBoss actor) {
        return (sunken ? actor instanceof ErgosphereLeviathan : culture ? actor.getType() == cultureType : actor instanceof EchoSentinel) && !actor.isMinion() && actor.level() == level && level.getEntity(actor.getUUID()) == actor
                && boss != null && boss.equals(actor.getUUID()) && actor.belongsToGuardian(identity) && worldPosition.equals(actor.home());
    }

    private boolean eligible(RuinCacheBlockEntity cache) {
        if (cache.isRemoved() || cache.placedByPlayer() || !cache.guarded()) return false;
        if (sunken) return cache.ruin().equals("sunken_reactor");
        if (cache.ruin().equals("culture_facility"))
            return cultureType != null && tankFactory != null && (vaultPos == null || culture);
        return !culture && cache.ruin().equals("research_building");
    }

    private int distanceSquared(BlockPos pos) {
        int dx = pos.getX() - worldPosition.getX(), dy = pos.getY() - worldPosition.getY(), dz = pos.getZ() - worldPosition.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    private boolean inVaultSearch(BlockPos pos) {
        return Math.abs((long)pos.getX() - worldPosition.getX()) <= VAULT_SEARCH_RADIUS
                && Math.abs((long)pos.getZ() - worldPosition.getZ()) <= VAULT_SEARCH_RADIUS
                && pos.getY() >= worldPosition.getY() - 4 && pos.getY() <= worldPosition.getY() + 8;
    }

    @Nullable
    private RuinCacheBlockEntity boundVault(ServerLevel level) {
        return vaultPos != null && identity != null && inVaultSearch(vaultPos) && level.isLoaded(vaultPos)
                && level.getBlockEntity(vaultPos) instanceof RuinCacheBlockEntity cache && eligible(cache)
                && cache.reconstructionRevision() == vaultRevision && cache.hasGuardianVault(identity, vaultIdentity) ? cache : null;
    }

    @Nullable
    private RuinCacheBlockEntity findVault(ServerLevel level) {
        // A saved association never falls back to a different or newly placed cache at this or another location.
        if (vaultPos != null) return boundVault(level);
        RuinCacheBlockEntity best = null;
        int min = Integer.MAX_VALUE;
        int r = VAULT_SEARCH_RADIUS;
        for (BlockPos pos : BlockPos.betweenClosed(worldPosition.offset(-r, -4, -r), worldPosition.offset(r, 8, r))) {
            int distance = distanceSquared(pos);
            if (distance < min && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof RuinCacheBlockEntity cache
                    && eligible(cache)) {
                best = cache;
                min = distance;
            }
        }
        return best;
    }

    private void rememberProps(ServerLevel level) {
        if (scanned) return;
        int r = PROP_RADIUS;
        projectors.clear();
        for (BlockPos pos : BlockPos.betweenClosed(worldPosition.offset(-r, -2, -r), worldPosition.offset(r, 10, r))) {
            if (level.isLoaded(pos) && level.getBlockState(pos).is(EchoEncounter.PROJECTOR)) projectors.add(pos.immutable());
        }
        scanned = true;
        setChanged();
    }

    private void restoreProps(ServerLevel level) {
        for (BlockPos pos : projectors) {
            // Original saved places are restored, but never write into an unloaded chunk or replace unrelated blocks.
            if (level.isLoaded(pos) && level.getBlockState(pos).isAir())
                level.setBlock(pos, EchoEncounter.PROJECTOR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    @Nullable
    private RuinBoss awaken(ServerLevel level) {
        if (!activeCore(level) || boss != null || pendingVictory || !RuinGuards.canSummon(level, null)) return null;
        var cache = findVault(level);
        if (cache == null) return null;
        cache.refillIfDue(level, level.getGameTime());
        return cache.isSealed() ? spawn(level, cache, false) : null;
    }

    private void awakenSunken(ServerLevel level) {
        if (LeviathanEncounter.TYPE == null || !activeCore(level) || boss != null || pendingVictory
                || !RuinGuards.canSummon(level, null) || vaultPos != null && !sunken) return;
        var gate = PressureRoomSeal.openWiredGate(level, worldPosition);
        if (gate == null || !RuinRelayBlockEntity.completedForGate(level, worldPosition, gate)) return;
        var cache = sunkenCache(level, gate);
        if (cache == null) return;
        awakenSunken(level, cache);
    }

    @Nullable
    RuinCacheBlockEntity sunkenCache(ServerLevel level, BlockPos gate) {
        // Authored Sunken cache is fourteen cells opposite the gate and two above the core.
        var at = worldPosition.offset(-14 * Integer.signum(gate.getX() - worldPosition.getX()), 2,
                -14 * Integer.signum(gate.getZ() - worldPosition.getZ()));
        if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof RuinCacheBlockEntity cache)
                || cache.isRemoved() || cache.placedByPlayer() || !cache.guarded() || vaultPos == null && !cache.isSealed()
                || !"sunken_reactor".equals(cache.ruin()) || vaultPos != null && (!vaultPos.equals(at) || boundVault(level) != cache)) return null;
        return cache;
    }

    // Purge mode never binds, rolls or refills a cache, including on retry.
    void spawnIntruderGuard(ServerLevel level) {
        if (alarm == null || !activeCore(level) || boss != null || pendingVictory || !RuinGuards.canSummon(level, null)) return;
        var actor = LeviathanEncounter.TYPE.create(level);
        if (actor == null) return;
        if (identity == null) identity = UUID.randomUUID();
        sunken = true;
        setChanged();
        spawnSunken(level, actor, true);
    }

    void dismissIntruderGuard(ServerLevel level) {
        if (boss == null) return;
        var entity = level.getEntity(boss);
        if (entity != null) {
            if (!(entity instanceof ErgosphereLeviathan actor) || !exactActor(level, actor) || !actor.intruderGuard()) return;
            if (actor.isAlive()) actor.discard();
        }
        boss = null;
        setChanged();
    }

    private void awakenSunken(ServerLevel level, RuinCacheBlockEntity cache) {
        // v0.30.1 GuardianCoreBlockEntity.awaken rolls the cache before spawning the guard.
        // Only an already bound cache may come back unsealed and wait for its normal refill date.
        cache.refillIfDue(level, level.getGameTime());
        if (!cache.isSealed()) return;
        var actor = LeviathanEncounter.TYPE.create(level);
        if (actor == null) return;
        if (identity == null) identity = UUID.randomUUID();
        UUID vault = cache.bindGuardianVault(identity);
        if (vault == null) return;
        sunken = true;
        vaultPos = cache.getBlockPos().immutable();
        vaultIdentity = vault;
        vaultRevision = cache.reconstructionRevision();
        setChanged();
        spawnSunken(level, actor, false);
    }

    private void spawnSunken(ServerLevel level, ErgosphereLeviathan actor, boolean intruder) {
        actor.moveTo(worldPosition.getX()+0.5, worldPosition.getY()+1+actor.spawnHeight(), worldPosition.getZ()+0.5, 0, 0);
        actor.awaken(worldPosition);
        if (intruder) actor.makeIntruderGuard();
        actor.bindGuardian(identity);
        actor.startEmerging();
        if (!level.addFreshEntity(actor)) return;
        boss = actor.getUUID();
        setChanged();
        level.playSound(null, worldPosition, EchoEncounter.sound("guardian_core.awaken"), SoundSource.HOSTILE, 2, 1);
        if (!intruder) broadcast(level, "gui.singulo.guardian.awakened.ergosphere_leviathan");
    }

    @Nullable
    EchoSentinel awakenAwakened(ServerLevel level, ServerPlayer player, ItemStack key) {
        if (sunken || PressureRoomSeal.wiredRoute(level, worldPosition) != PressureRoomSeal.Route.UNRECOGNIZED || !activeCore(level) || player.level() != level || player.isSpectator() || !player.isAlive()
                || !RuinGuards.canSummon(level, player) || !player.canInteractWithBlock(worldPosition, 1)
                || !isAwakeningCore(key)) return null;
        if (boss != null || pendingVictory) {
            player.displayClientMessage(Component.translatable("gui.singulo.guardian.active"), true);
            return null;
        }
        var cache = findVault(level);
        if (cache == null || !cache.ruin().equals("research_building")) {
            player.displayClientMessage(Component.translatable("gui.singulo.guardian.no_vault"), true);
            return null;
        }
        cache.refillIfDue(level, level.getGameTime());
        return spawn(level, cache, true) instanceof EchoSentinel echo ? echo : null;
    }

    @Nullable
    private RuinBoss spawn(ServerLevel level, RuinCacheBlockEntity cache, boolean awakened) {
        if (boss != null || pendingVictory || !activeCore(level) || !eligible(cache)) return null;
        if (identity == null) identity = UUID.randomUUID();
        boolean isCulture = cache.ruin().equals("culture_facility");
        if (isCulture && awakened) return null;
        UUID target = cache.bindGuardianVault(identity);
        if (target == null) return null;  // A different existing core already owns this vault.
        if (vaultPos != null && !target.equals(vaultIdentity)) return null;
        vaultPos = cache.getBlockPos().immutable();
        culture = isCulture;
        vaultIdentity = target;
        vaultRevision = cache.reconstructionRevision();
        setChanged();

        RuinBoss actor = culture ? cultureType.create(level) : EchoEncounter.TYPE.create(level);
        if (actor == null) return null;
        if (culture) {
            if (tank == null) tank = tankFactory.get();
            tank.prepare(level, worldPosition);
        } else {
            rememberProps(level);
            restoreProps(level);
        }
        actor.moveTo(worldPosition.getX() + 0.5, worldPosition.getY() + 1.0 + actor.spawnHeight(), worldPosition.getZ() + 0.5, 0, 0);
        actor.awaken(worldPosition);
        actor.bindGuardian(identity);
        if (actor instanceof EchoSentinel echo) echo.setProjectors(projectors);
        if (awakened) actor.makeAwakened();
        actor.startEmerging();
        if (!level.addFreshEntity(actor)) return null;
        boss = actor.getUUID();
        setChanged();
        level.playSound(null, worldPosition, EchoEncounter.sound("guardian_core.awaken"), SoundSource.HOSTILE, 2.0F, awakened ? 0.8F : 1);
        broadcast(level, culture ? "gui.singulo.guardian.awakened.gravity_remnant"
                : awakened ? "gui.singulo.guardian.awakened_rematch.echo_sentinel" : "gui.singulo.guardian.awakened.echo_sentinel");
        return actor;
    }

    @Override
    public void onBossReset(ServerLevel level, RuinBoss actor) {
        if (!activeCore(level) || pendingVictory || !exactActor(level, actor) || !actor.isAlive()) return;
        boss = null;
        setChanged();
        if (culture && tank != null) tank.restore(level);
        else if (!sunken && !actor.awakened()) restoreProps(level);
        broadcast(level, culture ? "gui.singulo.guardian.reset.gravity_remnant"
                : sunken ? "gui.singulo.guardian.reset.ergosphere_leviathan" : "gui.singulo.guardian.reset.echo_sentinel");
    }

    @Override
    public void onBossDefeated(ServerLevel level, RuinBoss actor) {
        if (!activeCore(level) || pendingVictory || !exactActor(level, actor)
                || actor.intruderGuard() || actor.emergeTicks() > 0 || !actor.isDeadOrDying()) return;
        if (sunken && (!(actor instanceof ErgosphereLeviathan leviathan) || !leviathan.defeatedInFinalForm())) return;
        pendingVictory = true;
        setChanged();
        finishBoundVictory(level);
    }

    private void finishBoundVictory(ServerLevel level) {
        if (!pendingVictory || !activeCore(level)) return;
        var cache = boundVault(level);
        if (cache == null) return;  // Wait for the exact saved vault. Never unseal a substitute.
        cache.setSealed(false);
        boss = null;
        pendingVictory = false;
        setChanged();
        level.playSound(null, cache.getBlockPos(), EchoEncounter.sound("vault.unseal"), SoundSource.BLOCKS, 1.5F, 1.0F);
        broadcast(level, culture ? "gui.singulo.guardian.defeated.gravity_remnant"
                : sunken ? "gui.singulo.guardian.defeated.ergosphere_leviathan"
                : "gui.singulo.guardian.defeated.echo_sentinel");
    }

    private void broadcast(ServerLevel level, String key) {
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(MESSAGE_RADIUS))) {
            player.displayClientMessage(Component.translatable(key), false);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (boss != null) tag.putUUID("boss", boss);
        tag.putBoolean("scanned", scanned);
        if (sunken) tag.putBoolean("fabric_sunken", true);
        if (culture) {
            tag.putBoolean("fabric_culture", true);
            if (tank != null) tank.save(tag);
        }
        if (alarm != null) alarm.save(tag);
        var props = new ListTag();
        for (BlockPos pos : projectors) props.add(NbtUtils.writeBlockPos(pos));
        tag.put("projectors", props);
        if (identity != null) tag.putUUID("fabric_core_identity", identity);
        if (vaultPos != null && vaultIdentity != null) {
            tag.put("fabric_vault_pos", NbtUtils.writeBlockPos(vaultPos));
            tag.putUUID("fabric_vault_identity", vaultIdentity);
            tag.putInt("fabric_vault_revision", vaultRevision);
        }
        if (pendingVictory) tag.putBoolean("fabric_pending_victory", true);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boss = tag.hasUUID("boss") ? tag.getUUID("boss") : null;
        scanned = tag.getBoolean("scanned");
        sunken = tag.getBoolean("fabric_sunken");
        culture = !sunken && tag.getBoolean("fabric_culture");
        tank = culture && tankFactory != null ? tankFactory.get() : null;
        if (tank != null) tank.load(worldPosition, tag, registries);
        if (alarm != null) alarm.load(tag);
        identity = tag.hasUUID("fabric_core_identity") ? tag.getUUID("fabric_core_identity") : null;
        vaultPos = NbtUtils.readBlockPos(tag, "fabric_vault_pos").orElse(null);
        vaultIdentity = tag.hasUUID("fabric_vault_identity") ? tag.getUUID("fabric_vault_identity") : null;
        vaultRevision = tag.getInt("fabric_vault_revision");
        pendingVictory = boss != null && identity != null && vaultPos != null && vaultIdentity != null && tag.getBoolean("fabric_pending_victory");
        projectors.clear();
        for (Tag entry : tag.getList("projectors", Tag.TAG_INT_ARRAY)) {
            var wrap = new CompoundTag();
            wrap.put("p", entry);
            NbtUtils.readBlockPos(wrap, "p").filter(this::inPropSearch).ifPresent(projectors::add);
        }
    }

    private boolean inPropSearch(BlockPos pos) {
        return Math.abs((long)pos.getX() - worldPosition.getX()) <= PROP_RADIUS
                && Math.abs((long)pos.getZ() - worldPosition.getZ()) <= PROP_RADIUS
                && pos.getY() >= worldPosition.getY() - 2 && pos.getY() <= worldPosition.getY() + 10;
    }
}
