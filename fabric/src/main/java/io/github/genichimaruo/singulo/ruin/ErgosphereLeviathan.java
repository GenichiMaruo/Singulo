package io.github.genichimaruo.singulo.ruin;

import java.util.ArrayDeque;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;

/** Isolated hitboxes and form progression. Entity rewards remain disabled. */
final class ErgosphereLeviathan extends RuinBoss {
    static final int ARENA = 24, EMERGE_TICKS = 230, EMERGE_VORTEX = 30;
    static final int HATCH_SETTLE = 118, RIFT_SNAP = 122, SWALLOW = 125, SWALLOW_END = 135;
    static final double SWIM_SPEED = 0.32, ORBIT = 11, SWIM_HEIGHT = 10, HEALTH = 1600;
    static final int SWIM=0, DIVE_WINDUP=1, DIVE=2, REST=13;
    static final int DIVE_TICKS=40, REST_TICKS=60;
    static final int MOLT = 6, SUBMERGE = 9, ASCEND = 10;
    static final int MOLT_TICKS = 80, MOLT_BURST = 40;
    static final int SUBMERGE_TICKS = 50, ASCEND_TICKS = 80, ASCEND_BURST = 34;
    private static final double ENRAGED_SPEED = 0.42;
    private static final double DIVE_SPEED=1.15;
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(ErgosphereLeviathan.class, EntityDataSerializers.INT);
    private int actionTicks, openingCooldown=80;
    private boolean openingDiveConsumed;
    private Vec3 aim=Vec3.ZERO, restAt;

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, SWIM);
    }

    int state() { return entityData.get(STATE); }
    private void setState(int state, int ticks) { entityData.set(STATE, state); actionTicks=ticks; }
    private Vec3 aim() { return aim; }
    private void setAim(Vec3 at) { aim=at; }
    private Vec3 velocity = Vec3.ZERO;
    private double orbitAngle;
    private int form = 1;
    private boolean loading, finalHit;
    static final int SEGMENTS = 12;
    static final float SPACING = 1.7F, HEAD_GAP = 1.9F;
    private static final float BODY_FACTOR = 0.6F, BODY_FACTOR_2 = 0.9F, TAIL_FACTOR = 1.6F;
    private final LeviathanSegment[] parts = new LeviathanSegment[SEGMENTS];
    private final ArrayDeque<Vec3> trail = new ArrayDeque<>();

    LeviathanSegment segment(int i) { return parts[i]; }
    boolean hasTrail() { return !trail.isEmpty(); }

    static float radius(int i) {
        return 1.15F - 0.62F * i / (SEGMENTS - 1);
    }

    ErgosphereLeviathan(EntityType<? extends ErgosphereLeviathan> type, Level level) {
        super(type, level, BossEvent.BossBarColor.PURPLE);
        for (int i = 0; i < SEGMENTS; i++) parts[i] = new LeviathanSegment(this, i, 2 * radius(i));
        setNoGravity(true);
        noPhysics = true;
        if (!level.isClientSide) setEffectiveHealth(BossScaling.baseHealth(BossScaling.hardMode() ? HEALTH : HEALTH * 0.625));
    }

    static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, MAX_HEALTH_CAP)
                .add(Attributes.ATTACK_DAMAGE, 5).add(Attributes.ARMOR, 10).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 48).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override public int arenaRadius() { return ARENA; }
    @Override public int emergeDuration() { return EMERGE_TICKS; }
    @Override public int deathDuration() { return 120; }
    @Override public double spawnHeight() { return -4; }
    @Override public void travel(Vec3 input) {}
    int form() { return form; }

    boolean transforming() { return state() == MOLT || state() == SUBMERGE || state() == ASCEND; }

    private float threshold() {
        return getMaxHealth() * (form() == 1 ? 2F / 3 : 1F / 3);
    }

    @Override public void setHealth(float health) {
        if (!loading && !level().isClientSide && emergeTicks() <= 0 && form() < 3) {
            float floor = threshold() - 0.01F;
            if (health > 0) health = Math.max(health, Math.min(getHealth(), floor));
            else if (!isDeadOrDying()) health = floor;
        }
        super.setHealth(health);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        // Only ordinary damage is enabled in isolation. A bypass or detached actor cannot authorize a victory.
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || transforming() || !isAlive()) return false;
        if (form() == 3 && (!(level() instanceof ServerLevel server)
                || !(core(server) instanceof GuardianCoreBlockEntity anchor) || anchor.activeLeviathan(server) != this)) {
            return false;
        }
        finalHit = form() == 3 && emergeTicks() == 0;
        try {
            return super.hurt(source, amount);
        } finally {
            finalHit = false;
        }
    }

    // RuinBoss.die notifies the bound core synchronously after vanilla accepts death.
    boolean defeatedInFinalForm() {
        return finalHit && dead && !awakened() && form() == 3 && !transforming();
    }

    @Override protected boolean shouldDropLoot() { return false; }
    @Override protected void dropExperience(net.minecraft.world.entity.Entity killer) {}
    @Override protected void dropFromLootTable(DamageSource source, boolean recentlyHit) {}
    private Vec3 headCenter() { return position().add(0, getBbHeight() / 2.0, 0); }

    @Override
    public void tick() {
        super.tick();
        recordTrail();
        placeSegments();
    }

    private void recordTrail() {
        Vec3 head = headCenter();
        Vec3 last = trail.peekFirst();
        if (last == null) {
            seedTrail(head);
            return;
        }
        if (last.distanceToSqr(head) > 0.01) {
            trail.addFirst(head);
            while (trail.size() > 400) {
                trail.removeLast();
            }
        }
    }

    /** 跡がまだないとき: 出現の途中なら炉心の下へ、そうでなければ後ろへまっすぐ伸ばしておく。 */
    private void seedTrail(Vec3 head) {
        Vec3 back = emergeTicks() > 0 ? new Vec3(0, -1, 0)
                : Vec3.directionFromRotation(getXRot(), getYRot()).scale(-1);
        double length = HEAD_GAP + SPACING * SEGMENTS + 2;
        for (double d = length; d >= 0; d -= 0.5) {
            trail.addFirst(head.add(back.scale(d)));
        }
    }

    /** 跡の上で、頭から道のり distance の位置。跡が足りなければ最後の向きのまま延ばす。 */
    Vec3 alongTrail(double distance) {
        Vec3 prev = null;
        double walked = 0;
        Vec3 lastDir = new Vec3(0, -1, 0);
        for (Vec3 p : trail) {
            if (prev != null) {
                double step = prev.distanceTo(p);
                if (walked + step >= distance && step > 1e-6) {
                    return prev.lerp(p, (distance - walked) / step);
                }
                walked += step;
                lastDir = p.subtract(prev).normalize();
            }
            prev = p;
        }
        return prev == null ? headCenter() : prev.add(lastDir.scale(distance - walked));
    }

    private void placeSegments() {
        for (int i = 0; i < SEGMENTS; i++) {
            LeviathanSegment part = parts[i];
            Vec3 c = alongTrail(HEAD_GAP + SPACING * i);
            part.xo = part.getX();
            part.yo = part.getY();
            part.zo = part.getZ();
            part.xOld = part.getX();
            part.yOld = part.getY();
            part.zOld = part.getZ();
            part.setPos(c.x, c.y - radius(i), c.z);
        }
    }

    /** 体のどこかに当たったとき（部位から呼ばれる）。骨格からは胴も効く。 */
    boolean hurtPart(LeviathanSegment part, DamageSource source, float amount) {
        if (part.index < 0 || part.index >= SEGMENTS || parts[part.index] != part || trail.isEmpty()
                || !(level() instanceof ServerLevel server) || server.getEntity(getUUID()) != this) return false;
        float factor = part.index == SEGMENTS - 1 ? TAIL_FACTOR : form() >= 2 ? BODY_FACTOR_2 : BODY_FACTOR;
        return hurt(source, amount * factor);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (home == null || !isAlive() || emergeTicks() > 0) return;
        var level = (ServerLevel) level();
        if (!transforming() && form() < 3 && getHealth() <= threshold()) {
            setState(form() == 1 ? MOLT : SUBMERGE, form() == 1 ? MOLT_TICKS : SUBMERGE_TICKS);
            broadcastLine(level, form() == 1 ? "gui.singulo.leviathan.molt" : "gui.singulo.leviathan.submerge");
            return;
        }
        if (state() == MOLT) { tickMolt(level, actionTicks--); return; }
        if (state() == SUBMERGE) { tickSubmerge(actionTicks--); return; }
        if (state() == ASCEND) { tickAscend(level, actionTicks--); return; }
        var target = level.getEntitiesOfClass(Player.class, new AABB(home).inflate(ARENA),
                        p -> challenger(p) && p.distanceToSqr(Vec3.atCenterOf(home)) <= ARENA * ARENA)
                .stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        if (state() == DIVE_WINDUP) { tickDiveWindup(level, target, actionTicks--); return; }
        if (state() == DIVE) {
            tickDive(level, actionTicks--);
            if (state() == DIVE) {
                for (Player player : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(0.2),
                        p -> challenger(p) && p.distanceToSqr(Vec3.atCenterOf(home)) <= (ARENA+6) * (ARENA+6))) {
                    if (hurtWith("dive", player, damageSources().mobAttack(this), 14)
                            && velocity.lengthSqr() > 1e-4) {
                        Vec3 direction = velocity.normalize();
                        player.push(direction.x * 1.2, 0.5, direction.z * 1.2);
                        player.hurtMarked = true;
                    }
                }
            }
            return;
        }
        if (state() == REST) { tickRest(level, actionTicks--); return; }
        double speed = swimSpeed();
        orbitAngle += speed / ORBIT;
        Vec3 center = arenaCenter();
        double height = form() == 3 ? SWIM_HEIGHT + 2 : SWIM_HEIGHT;
        steer(center.add(Math.cos(orbitAngle) * ORBIT, height + Math.sin(tickCount * 0.03) * 4,
                Math.sin(orbitAngle) * ORBIT), speed, 0.08);
        if (form() == 1 && !openingDiveConsumed && target != null && --openingCooldown <= 0) {
            openingDiveConsumed = true;
            setState(DIVE_WINDUP, 36);
            playSound(LeviathanEncounter.sound("ergosphere_leviathan.roar"), 3F, 1.1F);
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putDouble("orbit", orbitAngle);
        tag.putInt("form", form());
        tag.putBoolean("fabric_opening_dive_consumed", openingDiveConsumed);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        loading = true;
        try {
            super.readAdditionalSaveData(tag);
        } finally {
            loading = false;
        }
        trail.clear();
        orbitAngle = tag.getDouble("orbit");
        if (!Double.isFinite(orbitAngle)) orbitAngle = 0;
        openingDiveConsumed = tag.getBoolean("fabric_opening_dive_consumed");
        form = Mth.clamp(tag.getInt("form"), 1, 3);
    }

    public static Vec3 hatchlingPos(Vec3 core, float t) {
        float k = Mth.clamp((t - EMERGE_VORTEX) / (HATCH_SETTLE - EMERGE_VORTEX), 0, 1);
        float rise = Mth.clamp(k / 0.1F, 0, 1);              // 渦から勢いよく飛び出す
        float r = 3.0F * Mth.clamp(k / 0.25F, 0, 1) * (1 - Mth.clamp((k - 0.75F) / 0.25F, 0, 1));
        float a = k * Mth.TWO_PI * 2;
        float y = -0.5F + 2.7F * rise + 0.3F * Mth.sin(t * 0.3F);
        return core.add(Mth.cos(a) * r, y, Mth.sin(a) * r);
    }
    @Override
    protected void onEmergeTick(ServerLevel level, int t) {
        if (home == null) {
            return;
        }
        Vec3 core = Vec3.atBottomCenterOf(home).add(0, 1.0, 0);
        emergeBar(t);
        if (t < SWALLOW) {
            // 大蛇の頭はまだ炉心の下。渦が開いて小さな蛇が飛び出し、渦は閉じる。小さな蛇はしばらく漂う
            setPos(core.x, core.y - 4, core.z);
            if (t <= EMERGE_VORTEX) {
                for (int i = 0; i < 4; i++) {
                    double a = random.nextDouble() * Math.PI * 2;
                    double r = 2 + random.nextDouble() * 5;
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, core.x + Math.cos(a) * r, core.y + random.nextDouble(),
                            core.z + Math.sin(a) * r, 0, -Math.cos(a), -0.1, -Math.sin(a), 0.3);
                }
            }
            if (t == 1) {
                level.playSound(null, home, LeviathanEncounter.sound("ergosphere_leviathan.emerge"), SoundSource.HOSTILE, 2.0F, 1.0F);
            }
            if (t == EMERGE_VORTEX) {
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, core.x, core.y + 0.5, core.z, 30, 0.4, 0.4, 0.4, 0.4);
                level.playSound(null, home, LeviathanEncounter.sound("ergosphere_leviathan.hatchling"), SoundSource.HOSTILE, 1.5F, 1.0F);
            }
            if (t > EMERGE_VORTEX && t < HATCH_SETTLE && (t - EMERGE_VORTEX) % 16 == 0) {
                Vec3 h = hatchlingPos(core, t);
                level.playSound(null, h.x, h.y, h.z, LeviathanEncounter.sound("ergosphere_leviathan.hatchling"), SoundSource.HOSTILE, 1.0F,
                        1.05F + 0.15F * random.nextFloat());
            }
            if (t == RIFT_SNAP) {
                // 前ぶれなく渦が開き、床が裂ける
                level.playSound(null, home, LeviathanEncounter.sound("ergosphere_leviathan.burst"), SoundSource.HOSTILE, 4.0F, 1.0F);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE_TILES.defaultBlockState()),
                        core.x, core.y - 0.5, core.z, 40, 2.5, 0.1, 2.5, 0.35);
            }
            return;
        }
        if (t < SWALLOW_END) {
            // 真下から顎がすごい勢いで噴き上がり、小さな蛇を丸呑みにする
            double k = (double) (t - SWALLOW) / (SWALLOW_END - SWALLOW);
            Vec3 at = core.add(0, -2 + 7 * Math.sqrt(k), 0);
            setPos(at.x, at.y - getBbHeight() / 2, at.z);
            setXRot(-80);
            if (t == SWALLOW) {
                level.sendParticles(ParticleTypes.SONIC_BOOM, core.x, core.y + 0.5, core.z, 1, 0, 0, 0, 0);
                level.sendParticles(ParticleTypes.EXPLOSION, core.x, core.y, core.z, 8, 2, 0.3, 2, 0);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE_TILES.defaultBlockState()),
                        core.x, core.y, core.z, 80, 2.5, 0.5, 2.5, 0.5);
                playSound(LeviathanEncounter.sound("ergosphere_leviathan.roar"), 4.0F, 0.7F);
            }
            if (t == SWALLOW + 4) {
                playSound(LeviathanEncounter.sound("ergosphere_leviathan.swallow"), 3.0F, 1.0F);
            }
            return;
        }
        if (t == SWALLOW_END) {
            playSound(LeviathanEncounter.sound("ergosphere_leviathan.rise"), 4.0F, 1.0F);
        }
        // 螺旋を描いて泳ぐ高さまで昇る（体は跡をなぞって炉心から引き出される）
        double k = (double) (t - SWALLOW_END) / (EMERGE_TICKS - SWALLOW_END);
        double ease = k * k * (3 - 2 * k);
        double a = ease * Math.PI * 2.5;
        double r = 0.5 + ORBIT * 0.75 * ease;
        Vec3 at = core.add(Math.cos(a) * r, 5 + (SWIM_HEIGHT - 5) * ease, Math.sin(a) * r);
        Vec3 before = headCenter();
        setPos(at.x, at.y - getBbHeight() / 2, at.z);
        face(at.subtract(before));
        if (t % 3 == 0) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE_TILES.defaultBlockState()),
                    core.x, core.y, core.z, 8, 0.8, 0.2, 0.8, 0.2);
        }
    }

    private static final float[] SWALLOW_BITES = {0.62F, 0.28F, 0.28F, 0.08F, 0.08F, 0F};
    private void emergeBar(int t) {
        if (t == EMERGE_VORTEX) {
            bossBar.setName(Component.translatable("entity.singulo.ergosphere_leviathan.hatchling"));
            bossBar.setProgress(1);
            bossBar.setVisible(true);
        } else if (t > SWALLOW && t <= SWALLOW + SWALLOW_BITES.length) {
            bossBar.setProgress(SWALLOW_BITES[t - SWALLOW - 1]);      // ひと噛みごとに大きく削れる
        } else if (t == SWALLOW_END) {
            refreshBarName();
            bossBar.setProgress(0);
        } else if (t > SWALLOW_END) {
            bossBar.setProgress(Math.min(1, (float) (t - SWALLOW_END) / (EMERGE_TICKS - SWALLOW_END - 10)));
        }
    }
    @Override
    protected void onEmerged(ServerLevel level) {
        velocity = Vec3.directionFromRotation(getXRot(), getYRot()).scale(SWIM_SPEED);
        orbitAngle = home == null ? 0 : Math.atan2(getZ() - (home.getZ() + 0.5), getX() - (home.getX() + 0.5));
        playSound(LeviathanEncounter.sound("ergosphere_leviathan.roar"), 4.0F, 0.9F);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(12), e -> e != this && !RuinGuards.isGuard(e))) {
            Vec3 push = e.position().subtract(position()).multiply(1, 0, 1);
            if (push.lengthSqr() > 1e-4) {
                e.push(push.normalize().x * 0.9, 0.4, push.normalize().z * 0.9);
                e.hurtMarked = true;
            }
        }
    }
    private Vec3 arenaCenter() {
        return Vec3.atBottomCenterOf(home).add(0, 1, 0);
    }
    private void steer(Vec3 goal, double speed, double turn) {
        Vec3 head = headCenter();
        Vec3 c = arenaCenter();
        if (head.subtract(c).horizontalDistance() > ARENA - 5 || head.y < c.y + 2) {
            goal = c.add(0, SWIM_HEIGHT, 0);
            turn = Math.max(turn, 0.15);
        }
        Vec3 to = goal.subtract(head);
        Vec3 cur = velocity.lengthSqr() < 1e-6 ? (to.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : to.normalize()) : velocity.normalize();
        Vec3 want = to.lengthSqr() < 1e-6 ? cur : to.normalize();
        Vec3 dir = cur.scale(1 - turn).add(want.scale(turn));
        dir = dir.lengthSqr() < 1e-6 ? cur : dir.normalize();
        velocity = dir.scale(speed);
        moveBy(velocity);
    }
    private void moveBy(Vec3 v) {
        setDeltaMovement(v);
        move(MoverType.SELF, v);
        face(v);
    }
    private void face(Vec3 dir) {
        if (dir.lengthSqr() < 1e-6) {
            return;
        }
        Vec3 d = dir.normalize();
        float yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Math.asin(Mth.clamp(d.y, -1, 1)) * Mth.RAD_TO_DEG);
        setYRot(yaw);
        setYHeadRot(yaw);
        yBodyRot = yaw;
        setXRot(pitch);
    }
    private void tickDiveWindup(ServerLevel level, LivingEntity target, int ticks) {
        if (target == null) {
            setState(SWIM, 0);
            return;
        }
        Vec3 c = arenaCenter();
        Vec3 out = target.position().subtract(c).multiply(1, 0, 1);
        out = out.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : out.normalize();
        Vec3 perch = target.position().add(out.scale(-6)).add(0, 8, 0);
        steer(perch, SWIM_SPEED * 1.1, 0.14);
        Vec3 head = headCenter();
        level.sendParticles(ParticleTypes.END_ROD, head.x, head.y, head.z, 2, 0.5, 0.5, 0.5, 0.02);
        if (ticks <= 1) {
            Vec3 at = target.getBoundingBox().getCenter();
            setAim(at);
            velocity = at.subtract(head).normalize().scale(DIVE_SPEED);
            setState(DIVE, DIVE_TICKS);
            playSound(LeviathanEncounter.sound("ergosphere_leviathan.dive"), 3.0F, 1.0F);
        }
    }

    /** 突進: 狙った場所を一直線に突き抜ける。部屋の端か床に近づくか、狙いを大きく越えたら終わる。龍は着地点に特異点を残す。 */
    private void tickDive(ServerLevel level, int ticks) {
        Vec3 aim = aim();
        Vec3 head = headCenter();
        moveBy(velocity);
        Vec3 c = arenaCenter();
        boolean past = head.subtract(aim).dot(velocity) > 0 && head.distanceTo(aim) > 6;
        boolean floor = head.y < c.y + 1.5;
        boolean edge = head.subtract(c).horizontalDistance() > ARENA - 6 || floor || head.y > c.y + SWIM_HEIGHT + 12;
        if (tickCount % 2 == 0) {
            level.sendParticles(ParticleTypes.CLOUD, head.x, head.y, head.z, 3, 0.4, 0.4, 0.4, 0.02);
        }
        if (ticks <= 1 || past || edge) {
            if (floor) {
                // 床をかすめて舞い上がる（床に土煙）
                level.sendParticles(ParticleTypes.EXPLOSION, head.x, c.y, head.z, 3, 1, 0.2, 1, 0);
                velocity = new Vec3(velocity.x, Math.abs(velocity.y) * 0.6 + 0.2, velocity.z);
            }
            if (floor) {
                // 床をかすめたら、そこでしばらくとぐろを巻いて止まる（反撃の隙）
                restAt = new Vec3(head.x, c.y, head.z);
                velocity = velocity.multiply(1, 0, 1).scale(0.3);
                setState(REST, REST_TICKS);
            } else {
                backToSwim();
            }
        }
    }

    private void tickRest(ServerLevel level, int ticks) {
        Vec3 at = restAt != null ? restAt : arenaCenter();
        orbitAngle += 0.08;
        Vec3 goal = at.add(Math.cos(orbitAngle) * 3, 1.2, Math.sin(orbitAngle) * 3);
        steer(goal, 0.18, 0.2);
        if (tickCount % 6 == 0) {
            Vec3 h = headCenter();
            level.sendParticles(ParticleTypes.CLOUD, h.x, at.y + 0.2, h.z, 2, 0.6, 0.1, 0.6, 0.01);
        }
        if (ticks <= 1) {
            playSound(LeviathanEncounter.sound("ergosphere_leviathan.roar"), 2.5F, 1.2F);
            restAt = null;
            backToSwim();
        }
    }

    private double swimSpeed() {
        double speed = form() == 3 ? ENRAGED_SPEED * 1.15
                : form() >= 2 || getHealth() <= getMaxHealth() * enrageFraction() ? ENRAGED_SPEED : SWIM_SPEED;
        return awakened() ? speed * 1.15 : speed;
    }

    private void broadcastLine(ServerLevel level, String key) {
        var message = Component.translatable(key);
        for (var player : level.getEntitiesOfClass(net.minecraft.server.level.ServerPlayer.class,
                new AABB(arenaCenter(), arenaCenter()).inflate(ARENA + 16))) {
            player.displayClientMessage(message, false);
        }
    }

    private void tickMolt(ServerLevel level, int ticks) {
        Vec3 c = arenaCenter();
        if (ticks > MOLT_BURST) {
            steer(c.add(Math.cos(orbitAngle) * 5, SWIM_HEIGHT + 3, Math.sin(orbitAngle) * 5), 0.18, 0.12);
            orbitAngle += 0.06;
            return;
        }
        velocity = velocity.scale(0.8);
        moveBy(velocity);
        if (ticks == MOLT_BURST) {
            form = 2;
            // Original close-range burst only. The separate plate projectiles require multipart combat.
            for (Player player : level.getEntitiesOfClass(Player.class, new AABB(c, c).inflate(12), RuinBoss::challenger)) {
                if (player.distanceTo(this) < 10) hurtWith("molt", player, damageSources().mobAttack(this), 8);
            }
        }
        if (ticks <= 1) backToSwim();
    }

    private void tickSubmerge(int ticks) {
        Vec3 c = arenaCenter();
        Vec3 to = c.add(0, -6, 0).subtract(headCenter());
        double speed = Math.min(0.9, 0.3 + (SUBMERGE_TICKS - ticks) * 0.02);
        velocity = to.lengthSqr() < 1e-4 ? Vec3.ZERO : to.normalize().scale(Math.min(speed, to.length()));
        moveBy(velocity);
        if (ticks <= 1) {
            setPos(c.x, c.y - 8, c.z);
            setState(ASCEND, ASCEND_TICKS);
        }
    }

    private void tickAscend(ServerLevel level, int ticks) {
        Vec3 c = arenaCenter();
        int t = ASCEND_TICKS - ticks;
        if (t < ASCEND_BURST) {
            setPos(c.x, c.y - 8, c.z);
            return;
        }
        if (t == ASCEND_BURST) {
            form = 3;
            broadcastLine(level, "gui.singulo.leviathan.ascend");
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(14),
                    e -> e != this && !RuinGuards.isGuard(e))) {
                Vec3 push = e.position().subtract(c).multiply(1, 0, 1);
                if (push.lengthSqr() > 1e-4) {
                    e.push(push.normalize().x * 1.4, 0.7, push.normalize().z * 1.4);
                    e.hurtMarked = true;
                }
            }
        }
        double k = Math.min(1, (t - ASCEND_BURST) / 20.0);
        Vec3 at = c.add(0, -6 + (SWIM_HEIGHT + 8) * Math.sqrt(k), 0);
        Vec3 before = headCenter();
        setPos(at.x, at.y - getBbHeight() / 2, at.z);
        face(at.subtract(before).lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : at.subtract(before));
        if (ticks <= 1) {
            velocity = new Vec3(0.3, 0, 0);
            backToSwim();
        }
    }

    private void backToSwim() {
        Vec3 c = arenaCenter();
        velocity = velocity.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0).scale(swimSpeed()) : velocity.normalize().scale(swimSpeed());
        orbitAngle = Math.atan2(getZ() - c.z, getX() - c.x);
        setState(SWIM, 0);
    }

}
