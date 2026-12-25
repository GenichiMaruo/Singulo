package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.android.work.PathRetry;
import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.construction.ConstructionScaffoldBlock;
import io.github.genichimaruo.singulo.construction.ConstructionSettings;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Instruction;
import io.github.genichimaruo.singulo.gravity.ZeroGravity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.world.MotionChecks;
import java.util.EnumSet;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 機体が手持ちの建材から次の設置先と立ち位置を選ぶ。受け渡しの順番と設置の予約は建設ステーションで共有する。
 * 整地・着工とも地上からは昇降路を使う。整地中の足場の張り替えや掘削時の上下移動は現場内に限る。
 */
final class AndroidConstructionGoal extends Goal {
    private static final int REPEAT_WINDOW = 20;
    private final RuinAndroid android;
    private final AndroidBuilder builderAI = new AndroidBuilder();
    private final PathRetry pathRetry = new PathRetry();
    @Nullable private BlockPos station;
    @Nullable private Instruction current;
    private int travel, failedPaths, facing, placeTicks;
    /** 撤去した量（%×tick）。余りは次のブロックへ繰り越す。 */
    private int removed;
    @Nullable private BlockPos lastStand;
    private long lastPlaced;
    private int sidestepTick = -1;
    private float workYaw;
    /** 最後に降りた階の足の高さ。地上の段差を昇降路に乗ったと取り違えない。 */
    private int floor;
    @Nullable private AABB deck;
    private Vec3 liftMotion = Vec3.ZERO;
    private boolean riding, recovering;
    /** 整地は地上に戻るまで飛行を続ける。経路と着地点は読み込み後の地形に合わせて取り直す。 */
    private boolean clearing;
    @Nullable private BlockPos clearanceShaft;
    @Nullable private BlockPos touchdown;
    @Nullable private Path flightPath;
    @Nullable private Vec3 lastProgress;
    private int stalled, idleFlight;
    /** 新しい足場を待つ間の足の位置。昇降路を移動中の状態とは分ける。 */
    @Nullable private BlockPos rising;
    @Nullable private Instruction reportedRise;
    /** 昇降が途切れたときだけ、最初の着地まで減速する。担当を外れても有効。 */
    private boolean braking;

    AndroidConstructionGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Nullable
    BlockPos station() {
        return station;
    }

    void assign(BlockPos pos) {
        station = pos.immutable();
        floor = pos.getY();
    }

    boolean validStation() {
        if (station == null) return false;
        var chunk = LoadedChunks.get(android.level(), station);
        return chunk == null || chunk.getBlockEntity(station, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.IMMEDIATE)
                instanceof ConstructionStationBlockEntity;
    }

    void release() {
        station = null;
        deck = null;
        liftMotion = Vec3.ZERO;
        builderAI.reset();
        lastStand = null;
        reportedRise = null;
        interruptLift();
        resetTravel();
    }

    void save(CompoundTag tag) {
        if (braking) tag.putBoolean("construction_braking", true);
        if (station == null) return;
        tag.put("construction_station", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(station));
        tag.putString("construction_dimension", android.level().dimension().identifier().toString());
        tag.putInt("construction_floor", floor);
        if (riding) tag.putBoolean("construction_lift", true);
        if (recovering) tag.putBoolean("construction_recovery", true);
        if (clearing) tag.putBoolean("construction_flight", true);
        if (rising != null) tag.put("construction_rise", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(rising));
    }

    boolean load(CompoundTag tag) {
        braking = tag.getBooleanOr("construction_braking", false);
        if (!android.level().dimension().identifier().toString().equals(tag.getStringOr("construction_dimension", ""))) return false;
        station = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(tag, "construction_station").orElse(null);
        if (station == null) return false;
        floor = tag.getIntOr("construction_floor", 0);
        rising = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(tag, "construction_rise").orElse(null);
        riding = rising == null && tag.getBooleanOr("construction_lift", false);
        recovering = riding && tag.getBooleanOr("construction_recovery", false);
        clearing = !riding && rising == null && tag.getBooleanOr("construction_flight", false);
        return true;
    }

    @Override
    public boolean canUse() {
        return station != null && android.active() && android.isGuard() && android.workEnabled()
                && android.mode() != RuinAndroid.MODE_PROGRAM && !android.jammed() && !android.dismantling()
                && android.getTarget() == null && !android.isPassenger();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        lastStand = null;
        reportedRise = null;
        resetTravel();
        android.getNavigation().stop();
        interruptLift();
    }

    private void resetTravel() {
        stopPlacing();
        current = null;
        flightPath = null;
        lastProgress = null;
        stalled = 0;
        pathRetry.reset();
        travel = failedPaths = facing = 0;
    }

    private void stopPlacing() {
        if (facing > 0 && (android.state() == RuinAndroid.STATE_CRAFTING || android.state() == RuinAndroid.STATE_MINING)) {
            android.setState(RuinAndroid.STATE_IDLE);
        }
    }

    boolean inLift() {
        return riding || rising != null || clearing;
    }

    boolean clearanceAir(int x, int y, int z) {
        // 掘削時は最上段の上2マスまでが撤去対象。その上に立って下向きにも掘れる。
        return clearing && deck != null && y >= deck.minY && y < deck.maxY + 3 && clearanceColumn(x, z);
    }

    private boolean clearanceColumn(int x, int z) {
        return inside(x + 0.5, z + 0.5)
                || clearanceShaft != null && x == clearanceShaft.getX() && z == clearanceShaft.getZ();
    }

    private void interruptLift() {
        if (!inLift()) return;
        riding = recovering = false;
        if (clearing) {
            clearing = false;
            clearanceShaft = null;
            touchdown = null;
            idleFlight = 0;
            android.setDeltaMovement(Vec3.ZERO);
        }
        if (rising != null) {
            // 新しい床がすでに足元にある場合は、その段から歩き出す。
            if (fullStep(rising) && android.blockPosition().equals(rising)) floor = rising.getY();
            else reportedRise = null;
            rising = null;
        }
        braking = !android.onGround();
    }

    /** 戦闘・充電などに移った後も、移動の直前に処理する。地上での普通のジャンプには効かない。 */
    Vec3 beforeTravel(Vec3 input) {
        if (inLift() && !canUse()) interruptLift();
        if (clearing) {
            android.setDeltaMovement(liftMotion);
            return Vec3.ZERO;
        }
        if (station != null && !inLift() && floor > station.getY() && !android.onGround()
                && android.getY() <= floor + 0.05 && android.getDeltaMovement().y < 0) braking = true;
        if (!braking) {
            if (sidestepTick == android.tickCount && canUse()) {
                // MoveControl の向き・前進入力で、横歩きや後退が上書きされないようにする。
                android.setYRot(workYaw);
                android.setYBodyRot(workYaw);
                return new Vec3(0, input.y, 0);
            }
            return input;
        }
        if (android.onGround() || android.isPassenger() || android.isInWater()
                || ZeroGravity.inZone(android.level(), android.getX(), android.getY(), android.getZ())) {
            braking = false;
            return input;
        }
        android.resetFallDistance();
        Vec3 speed = android.getDeltaMovement();
        if (speed.y < -0.32) android.setDeltaMovement(speed.x, -0.32, speed.z);
        return input;
    }

    private boolean inside(double x, double z) {
        return deck != null && x >= deck.minX && x < deck.maxX && z >= deck.minZ && z < deck.maxZ;
    }

    private boolean onDeck() {
        // 接地フラグは水平移動だけでも外れる。跳躍中も同じ作業階として扱う。
        return station != null && floor > station.getY() && !inLift() && android.getY() >= floor - 0.51
                && inside(android.getX(), android.getZ());
    }

    /** 移動時の落下防止と同じ条件で経路を探す。水面や穴を近道にすると岸で動けなくなる。 */
    boolean outsideDeck(int x, int z) {
        if (clearing) return !clearanceColumn(x, z);
        return onDeck() && (!inside(x, z) || !supported(new BlockPos(x, floor, z)));
    }

    /** ピストンの移動量補正後、通常の当たり判定の前に身体全体を手すりの内側に収める。 */
    Vec3 stayOnFloor(Vec3 motion, MoverType type) {
        if (station == null || android.isPassenger() || motion.horizontalDistanceSqr() == 0) return motion;
        double dx = motion.x, dz = motion.z;
        if (inLift()) {
            // 手すりの開口を横切るのは昇降用の移動だけ。床の張り替え中も横から押し出されない。
            Vec3 allowed = type == MoverType.SELF ? liftMotion : Vec3.ZERO;
            dx = limit(dx, allowed.x, allowed.x);
            dz = limit(dz, allowed.z, allowed.z);
        } else if (onDeck()) {
            var box = android.getBoundingBox();
            double inset = ConstructionScaffoldBlock.RAIL_WIDTH + 0.025;
            dx = limit(dx, deck.minX + inset - box.minX, deck.maxX - inset - box.maxX);
            dz = limit(dz, deck.minZ + inset - box.minZ, deck.maxZ - inset - box.maxZ);
            // 床自体が欠けた場合にも穴をまたいで歩かない。安全な軸に沿って移動を続ける。
            double x = android.getX(), z = android.getZ();
            if (!supported(BlockPos.containing(x + dx, floor, z + dz))) {
                if (supported(BlockPos.containing(x + dx, floor, z))) dz = 0;
                else if (supported(BlockPos.containing(x, floor, z + dz))) dx = 0;
                else dx = dz = 0;
            }
        } else if (deck == null && floor > station.getY() && android.getY() >= floor - 0.51) {
            // 再読込直後はステーションの設計範囲が復元されるまで待つ。
            dx = dz = 0;
        }
        if (dx == motion.x && dz == motion.z) return motion;
        // 移動量の制限は衝突扱いにならないため、外側に残る慣性だけここで落とす。
        Vec3 v = android.getDeltaMovement();
        android.setDeltaMovement(dx != motion.x && v.x * motion.x > 0 ? 0 : v.x, v.y,
                dz != motion.z && v.z * motion.z > 0 ? 0 : v.z);
        return new Vec3(dx, motion.y, dz);
    }

    /** すでに縁に寄りすぎていても、内側へ戻る動きは許し、座標を強制的には移さない。 */
    private static double limit(double delta, double min, double max) {
        return Mth.clamp(delta, Math.min(0, min), Math.max(0, max));
    }

    @Override
    public void tick() {
        liftMotion = Vec3.ZERO;
        if (station == null) return;
        if (!(LoadedChunks.blockEntity(android.level(), station) instanceof ConstructionStationBlockEntity builder)) {
            if (clearing) interruptLift();
            waitHere();
            return;
        }
        deck = builder.workBounds();
        if (clearing) {
            clearanceShaft = builder.shaft();
            // 以前の保存データには待機台の真上で飛行中の個体もある。その地点から飛行範囲を広げない。
            if (!clearanceAir(android.getBlockX(), android.getBlockY(), android.getBlockZ())) {
                interruptLift();
                resetTravel();
            }
        }
        recognizeFloor(builder);
        Instruction step = builderAI.next(builder, android);
        if (station == null) return; // すでにほかの個体に引き継いだ
        boolean powered = builder.poweredForWork();
        if (builder.demolishing() && !clearing && !braking && android.getY() > station.getY() + 0.5
                && !(builder.status() == ConstructionStationBlockEntity.Status.FULL && android.onGround())
                && inside(android.getX(), android.getZ())
                && (step == null || step.action() != Action.CLEAR)) beginFlight(builder);
        if (clearing && (!powered || step == null || step.action() != Action.CLEAR)) {
            // 次の予約を探す間だけその場に浮く。停電・休止・受け取りへの移行時はすぐ着地する。
            if (powered && step == null && ++idleFlight <= 4) waitHere();
            else land(builder);
            return;
        }
        if (rising != null && (builder.landing().getY() >= rising.getY() || fullStep(rising) || step != null
                && (step.action() != Action.RISE || !step.stand().equals(rising)))) {
            // 元からあった下付きハーフは、段替えが済むまでは前の段の足場（途中停電も同じ）。
            if (builder.landing().getY() >= rising.getY() && android.blockPosition().equals(rising)
                    && hasFloor(rising)) floor = rising.getY();
            interruptLift();
        }
        // 停電時は空中に残さず安全に降ろす。帰還・待機列への退避は電力がなくても行える。
        if (!powered && (step == null || step.action() != Action.RETURN && step.action() != Action.WAIT
                && !(step.action() == Action.RISE && builder.raisingForReturn()))) {
            interruptLift();
            waitHere();
            return;
        }
        if (braking || step == null || !LoadedChunks.at(android.level(), step.stand())) {
            waitHere();
            return;
        }
        if (!step.equals(current)) {
            resetTravel();
            current = step;
            if (step.action() != Action.PLACE) lastStand = null;
            android.getNavigation().stop();
            android.setActivity(switch (step.action()) {
                case WAIT, RISE -> RuinAndroid.ACT_WAIT;
                case CLEAR -> RuinAndroid.ACT_MINE;
                case PICKUP -> RuinAndroid.ACT_FETCH;
                case PLACE -> RuinAndroid.ACT_DELIVER;
                case RETURN -> RuinAndroid.ACT_RETURN;
            });
        }
        if (step.action() == Action.CLEAR) {
            clearBlock(builder, step);
            return;
        }
        boolean reached = step.action() == Action.RISE ? rise(builder, step) : approach(builder, step.stand());
        if (!reached) {
            stopPlacing();
            facing = 0;
            if (++travel > AndroidWorkGoal.GIVE_UP_TICKS || failedPaths >= 2) {
                waitHere();
                android.setStall(RuinAndroid.STALL_UNREACHABLE);
                if (step.action() == Action.PLACE) builderAI.unreachable(builder, android, step);
                else builder.unreachable(android, step);
            }
            return;
        }
        travel = 0;
        // 並んでいる間は作業・到着通知とも行わない。押し出されたら同じ待機位置へ戻る。
        if (step.action() == Action.WAIT) return;
        if (step.action() == Action.RISE) {
            // 同じ座標でもステーションの再読込後に発行された指示には一度だけ再通知する。
            if (reportedRise != step) {
                reportedRise = step;
                builder.arrived(android, step);
            }
            return;
        }
        if (step.action() != Action.RETURN) {
            Vec3 look = Vec3.atCenterOf(step.target());
            android.getLookControl().setLookAt(look.x, look.y, look.z, 90, 90);
            if (step.action() == Action.PLACE && facing == 0) {
                boolean repeat = lastStand != null && lastStand.getY() == step.stand().getY()
                        && lastStand.distSqr(step.stand()) <= 2 && android.level().getGameTime() - lastPlaced <= REPEAT_WINDOW;
                placeTicks = android.workTicks(ConstructionSettings.placeTicks(repeat));
                android.setActivity(RuinAndroid.ACT_CRAFT);
                android.setState(RuinAndroid.STATE_CRAFTING);
            }
            int ticks = step.action() == Action.PLACE ? placeTicks : AndroidWorkGoal.FACE_TICKS;
            if (++facing < ticks) return;
            android.swing(InteractionHand.MAIN_HAND);
        }
        resetTravel();
        var before = step.action() == Action.PLACE ? android.level().getBlockState(step.target()) : null;
        builder.arrived(android, step);
        if (step.action() == Action.PLACE) {
            var after = android.level().getBlockState(step.target());
            boolean placed = after != before && !after.isAir();
            builderAI.reached(step, placed);
            if (!placed) builderAI.avoid(android, step);
            else if (station != null) {
                lastStand = step.stand();
                lastPlaced = android.level().getGameTime();
            }
        }
    }

    private void waitHere() {
        android.getNavigation().stop();
        if (inLift()) android.setDeltaMovement(Vec3.ZERO);
        android.setActivity(RuinAndroid.ACT_WAIT);
        resetTravel();
    }

    private boolean hasFloor(BlockPos feet) {
        var below = feet.below();
        var level = android.level();
        return LoadedChunks.at(level, below) && AndroidPathing.blocks(level, below, android);
    }

    /** 下付きハーフの上では足とブロックが同じマスに入る。 */
    private boolean supported(BlockPos cell) {
        return hasFloor(cell) || hasFloor(cell.above());
    }

    private boolean fullStep(BlockPos dest) {
        return ConstructionPlan.standHeight(android.level(), dest.below()) >= dest.getY();
    }

    private void beginFlight(ConstructionStationBlockEntity builder) {
        var shaft = builder.shaft();
        clearanceShaft = shaft;
        floor = shaft.getY();
        android.getNavigation().stop();
        // 着地中は毎 tick 呼ばれる。飛行を続ける間は停滞の計測を引き継ぎ、帰路が塞がれたと判断できるようにする。
        if (clearing) return;
        clearing = true;
        lastProgress = null;
        stalled = 0;
    }

    private boolean approachClearance(ConstructionStationBlockEntity builder, BlockPos stand) {
        var base = builder.shaft();
        if (!clearing) {
            // 待機台や地上の段差から直接飛び立たない。塞がれた入口も地上から歩いて開ける。
            boolean upstairs = android.getY() > base.getY() + 0.5 && inside(android.getX(), android.getZ());
            // 地上の撤去位置へ歩き始めた後、一段の障害物を乗り越える瞬間を上階への到着と誤認しない。
            if (stand.getY() == base.getY() && (!upstairs || travel > 1) && hasFloor(stand)) return walk(builder, stand);
            if (!upstairs) {
                if (!walk(builder, base)) return false;
            }
            beginFlight(builder);
        }
        if (!flyTo(stand)) return false;
        if (stand.getY() == base.getY() && hasFloor(stand)) {
            interruptLift();
            return false;
        }
        return true;
    }

    private void clearBlock(ConstructionStationBlockEntity builder, Instruction step) {
        idleFlight = 0;
        touchdown = null;
        var level = android.level();
        if (!LoadedChunks.at(level, step.target()) || level.isEmptyBlock(step.target())
                || !LoadedChunks.at(level, step.stand()) || !level.isEmptyBlock(step.stand())
                || !level.isEmptyBlock(step.stand().above()) || stalled >= (clearing ? 16 : 40) || failedPaths >= 2 || ++travel > 160) {
            waitHere();
            builderAI.avoid(android, step);
            builder.unreachable(android, step);
            return;
        }
        if (!approachClearance(builder, step.stand())) {
            // 地上で経路を断たれた場合も、掘削位置を長時間占有しない。
            if (!clearing) trackProgress();
            stopPlacing();
            facing = 0;
            return;
        }
        // 長い撤去動作の時間は移動失敗のタイムアウトに含めない。
        travel = stalled = 0;
        if (facing == 0 && !builder.canStartRemoval(android, step)) {
            waitHere();
            return;
        }
        Vec3 look = Vec3.atCenterOf(step.target());
        android.getLookControl().setLookAt(look.x, look.y, look.z, 90, 90);
        if (facing == 0) {
            turnInFlight(look.subtract(android.position()));
            android.setState(RuinAndroid.STATE_MINING);
        }
        int speed = builder.modules().speedPercent(), need = android.workTicks(ConstructionSettings.removeTicks()) * 100;
        if (facing++ == 0) removed = Math.min(removed, speed - 1);   // 途中でやめた分は引き継がない
        removed += speed;
        if (removed < need) return;
        removed -= need;
        resetTravel();
        builder.arrived(android, step);
        // 作業中に最後の空きが埋まった場合も、空振りや到達失敗としての再試行を避ける。
        if (level.isEmptyBlock(step.target())) {
            android.swing(InteractionHand.MAIN_HAND);
        } else if (builder.status() == ConstructionStationBlockEntity.Status.FULL) {
            waitHere();
        } else if (station != null) {
            builderAI.avoid(android, step);
            builder.unreachable(android, step);
        }
    }

    private void turnInFlight(Vec3 direction) {
        if (direction.horizontalDistanceSqr() < 0.001) return;
        float yaw = (float) Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90;
        android.setYRot(yaw);
        android.setYBodyRot(yaw);
        android.setYHeadRot(yaw);
    }

    private void trackProgress() {
        if (lastProgress == null || android.distanceToSqr(lastProgress) >= 0.15 * 0.15) {
            lastProgress = android.position();
            stalled = 0;
        } else stalled++;
    }

    /** 直線で届かないときは飛行ナビで迂回し、各区間も実際の当たり判定で進む。 */
    private boolean flyTo(BlockPos feet) {
        if (!android.floating()) return false; // この tick の updateFlight で飛行ナビに切り替わる
        Vec3 delta = Vec3.atBottomCenterOf(feet).subtract(android.position());
        if (delta.lengthSqr() < 0.02 * 0.02) {
            android.setDeltaMovement(Vec3.ZERO);
            return true;
        }
        trackProgress();
        // 作業階まで昇降口の真上を上がる。手すりの外から縁を越す上昇は行わない。
        if (!inside(android.getX(), android.getZ()) && delta.y > 0.01) {
            var up = delta.multiply(0, 1, 0);
            if (clearRoute(up, false)) {
                flightPath = null;
                glide(up, 0.34);
                return false;
            }
        }
        if (!clearRoute(delta, false)) {
            if (flightPath == null || flightPath.isDone()) {
                if (!pathRetry.allow(feet, android.level().getGameTime(), 6)) return false;
                flightPath = android.getNavigation().createPath(feet, 0);
                // 大きな敷地の反対側へ迂回する場合、飛行ナビにも途中までの経路が返る。
                if (flightPath == null || !flightPath.canReach() && flightPath.getNodeCount() < 2) {
                    flightPath = null;
                    failedPaths++;
                    return false;
                }
            }
            while (!flightPath.isDone() && android.distanceToSqr(flightPath.getNextEntityPos(android)) < 0.04 * 0.04) {
                flightPath.advance();
            }
            if (flightPath.isDone()) return false;
            delta = flightPath.getNextEntityPos(android).subtract(android.position());
            if (!clearRoute(delta, false)) {
                // 段の角に当たる斜め移動は上昇を先に、下降を後に分ける。
                delta = delta.y > 0 ? delta.multiply(0, 1, 0) : delta.multiply(1, 0, 1);
                if (delta.lengthSqr() < 0.001 || !clearRoute(delta, false)) {
                    flightPath = null;
                    return false;
                }
            }
        } else flightPath = null;
        turnInFlight(delta);
        glide(delta, 0.34);
        return false;
    }

    /** 整地完了・一時停止・停電時は、近くで地上まで降りられる所を優先。難しければ昇降口へ戻る。 */
    private void land(ConstructionStationBlockEntity builder) {
        if (current != null) resetTravel();
        beginFlight(builder);
        android.setActivity(RuinAndroid.ACT_RETURN);
        BlockPos base = builder.shaft();
        if (touchdown == null) {
            touchdown = base;
            for (var p : BlockPos.withinManhattan(android.blockPosition().atY(base.getY()), 2, 0, 2)) {
                var level = android.level();
                if (!LoadedChunks.at(level, p) || !hasFloor(p) || level.getBlockState(p.below()).is(Blocks.MAGMA_BLOCK)
                        || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                        || !level.isEmptyBlock(p) || !level.isEmptyBlock(p.above())) continue;
                if (clearRoute(Vec3.atBottomCenterOf(p).subtract(android.position()), false)) {
                    touchdown = p.immutable();
                    break;
                }
            }
        }
        if (stalled >= 16 || failedPaths >= 2 || ++travel > 160) {
            // 帰路をふさがれた場合も、滞空し続けず通常の減速降下に切り替える。
            if (touchdown.equals(base)) interruptLift();
            else touchdown = base;
            resetTravel();
        } else if (flyTo(touchdown)) {
            interruptLift();
            resetTravel();
        }
    }

    /** 現在のマスの中央に寄り、次の段の床を置ける高さで止まる。床ができたら同じ指示の間も着地する。 */
    private boolean rise(ConstructionStationBlockEntity builder, Instruction step) {
        BlockPos dest = step.stand();
        if (!dest.equals(step.target().above())) return false;
        if (fullStep(dest)) {
            // 既設の部材に登っていれば、今いる場所が次の段。昇降口まで引き返す必要はない。
            if (floor == dest.getY()) return walk(builder, dest);
            if (!approach(builder, step.target())) return false;
            floor = dest.getY();
            return true;
        }
        if (rising == null) {
            if (!approach(builder, step.target())) return false;
            rising = dest;
        }
        Vec3 delta = Vec3.atBottomCenterOf(dest).add(0, 0.04, 0).subtract(android.position());
        // 下付きハーフの上からは 1.5 マスと足場生成用の余白だけ上がる。
        if (delta.horizontalDistanceSqr() > 1 || Math.abs(delta.y) > 1.55) {
            interruptLift();
            return false;
        }
        android.getNavigation().stop();
        if (delta.lengthSqr() > 0.01 * 0.01) {
            glide(delta, 0.26);
            return false;
        }
        android.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    /** 下の段に落ちたとき、既に撤去された足場の踊り場へ歩こうとしない。 */
    private void recognizeFloor(ConstructionStationBlockEntity builder) {
        if (inLift() || !android.onGround()) return;
        if (android.getY() < floor && onDeck()) return; // 下段のハーフに乗っても作業階は変わらない。
        int ground = builder.shaft().getY();
        int here = android.getBlockY();
        int previous = floor;
        if (here <= ground || here < floor) floor = ground;
        if (here > ground && here == builder.landing().getY()
                && (previous > ground || android.level().getBlockState(android.blockPosition().below())
                        .getBlock() instanceof ConstructionScaffoldBlock)) {
            floor = here;
        }
        if (floor != previous) {
            android.getNavigation().stop();
            pathRetry.reset();
            travel = failedPaths = 0;
        }
    }

    private boolean approach(ConstructionStationBlockEntity builder, BlockPos stand) {
        BlockPos base = builder.shaft();
        int ground = base.getY();
        // 退避先が一段低い場合も、昇降口では地表まで降り、残りは歩く。
        int dest = Math.max(ground, stand.getY());
        BlockPos landing = builder.landing();
        // 足場のない中段の上に取り残され、地上へ歩けない場合だけ、同じ高さの昇降路へ戻る。
        if (!riding && floor == ground && android.onGround() && android.getY() > ground + 0.5
                // 反対側の退避先へステーションを乗り越えている最中に、昇降口へ引き戻さない。
                && !(dest == ground && android.blockPosition().below().equals(station))
                && android.getY() < landing.getY() - 0.5 && travel >= 20 && travel % 10 == 0
                && (android.getNavigation().isDone() || travel >= 60)) {
            Vec3 across = Vec3.atBottomCenterOf(base).subtract(android.position()).multiply(1, 0, 1);
            if (across.horizontalDistanceSqr() <= 32 * 32 && clearRoute(across, false)) {
                android.getNavigation().stop();
                riding = recovering = true;
            }
        }
        if (!riding && floor == dest) return walk(builder, stand);
        if (!riding) {
            if (!walk(builder, floor == ground ? base : landing.atY(floor))) return false;
            riding = true;
        }
        // 上の階の床は下に1マス出っ張る。横へ出る前に、足を床の上面まで上げ切る。
        BlockPos exit = dest == ground ? base : landing.atY(dest);
        Vec3 goal = Vec3.atBottomCenterOf(exit).add(0, 0.03, 0);
        Vec3 axis = Vec3.atBottomCenterOf(base.atY(dest)).add(0, 0.03, 0);
        Vec3 toAxis = axis.subtract(android.position());
        if (recovering) {
            if (toAxis.horizontalDistanceSqr() > 0.05 * 0.05) {
                if (android.horizontalCollision) interruptLift();
                else glide(toAxis.multiply(1, 0, 1), 0.2);
                return false;
            }
            recovering = false;
        }
        if (toAxis.horizontalDistanceSqr() > 1.6 * 1.6 || android.getY() < ground - 0.5
                || android.getY() > ground + builder.height() + 1) {
            interruptLift(); // 途中で昇降路の外へ押し出された
            return false;
        }
        android.getNavigation().stop();
        if (Math.abs(toAxis.y) > 0.01) {
            // まず真ん中へ寄せてから縦に移動する。速度を与えるだけなので障害物をすり抜けない。
            if (toAxis.horizontalDistanceSqr() > 0.05 * 0.05) glide(toAxis.multiply(1, 0, 1), 0.2);
            else glide(toAxis, 0.32);
            return false;
        }
        Vec3 toExit = goal.subtract(android.position());
        if (toExit.horizontalDistanceSqr() > 0.1 * 0.1) {
            glide(toExit, 0.2);
            return false;
        }
        android.setDeltaMovement(Vec3.ZERO);
        riding = false;
        floor = dest;
        pathRetry.reset();
        return false;
    }

    private void glide(Vec3 delta, double speed) {
        liftMotion = delta.lengthSqr() > speed * speed ? delta.normalize().scale(speed) : delta;
        android.setDeltaMovement(liftMotion);
    }

    /** 体が通る幅・頭上・進入禁止ゾーンと、歩く場合は足元も途中のマスごとに調べる。 */
    boolean clearRoute(Vec3 delta, boolean walking) {
        var level = android.level();
        int count = Math.max(1, Mth.ceil(delta.length() * 3));
        var start = android.position();
        var box = android.getBoundingBox();
        // 飛行中は目の前の障害物で止まることが多い。長い区間を調べる前に最初の一歩だけ確かめる。
        boolean probe = !walking && count >= 4;
        // 短い歩行では足元の確認が必要。空きが分かれば、歩ごとの箱を作らずに済む。
        boolean clearWalk = walking && count >= 2 && count <= 32
                && MotionChecks.clear(level, android, box.expandTowards(delta).deflate(0.001));
        var feet = new BlockPos.MutableBlockPos();
        for (int i = 1; i <= count; i++) {
            double scale = (double) i / count;
            double dx = delta.x * scale, dy = delta.y * scale, dz = delta.z * scale;
            int x = Mth.floor(start.x + dx), y = Mth.floor(start.y + dy + 0.01), z = Mth.floor(start.z + dz);
            if (i == 1 || feet.getX() != x || feet.getY() != y || feet.getZ() != z) {
                feet.set(x, y, z);
                if (!LoadedChunks.at(level, feet) || android.forbidden(x, y, z)
                        || clearing && !clearanceAir(x, y, z) || walking && !supported(feet)) return false;
            }
            if ((walking ? !clearWalk : probe && i == 1)
                    && !MotionChecks.clear(level, android, box.move(dx, dy, dz).deflate(0.001))) return false;
        }
        if (walking) return true;
        return MotionChecks.clearPath(level, android, probe ? 2 : 1, count, i -> {
            double scale = (double) i / count;
            return box.move(delta.x * scale, delta.y * scale, delta.z * scale).deflate(0.001);
        });
    }

    /** 同じ列で手を伸ばす間は体を列の奥に向け、左右の設置先だけを目で追う。 */
    private void faceWork(ConstructionStationBlockEntity builder, Instruction step) {
        var forward = builder.landing().subtract(builder.shaft());
        var reach = step.target().subtract(step.stand());
        var direction = forward.getX() * reach.getX() + forward.getZ() * reach.getZ() > 0 ? forward : reach;
        float yaw = (float) Math.toDegrees(Math.atan2(direction.getZ(), direction.getX())) - 90;
        sidestepTick = android.tickCount;
        workYaw = Mth.approachDegrees(android.getYRot(), yaw, 45);
        android.setYRot(workYaw);
        android.setYBodyRot(workYaw);
        Vec3 look = Vec3.atCenterOf(step.target());
        android.getLookControl().setLookAt(look.x, look.y, look.z, 60, 60);
    }

    /** 隣のマスへの段差は、体が高い側の高さで通れるときだけ通常の乗り越えと重力に任せる。 */
    private boolean canStep(BlockPos pos, Vec3 d) {
        if (android.floating() || Math.abs(d.y) > android.maxUpStep() || d.horizontalDistanceSqr() > 1.2 * 1.2
                || Math.min(Math.abs(d.x), Math.abs(d.z)) > 0.25 || d.y > 0 && !android.onGround()
                || android.forbidden(pos.getX(), Mth.floor(android.getY() + d.y), pos.getZ())) return false;
        var high = android.getBoundingBox().move(0, Math.max(0, d.y), 0);
        return MotionChecks.clear(android.level(), android, high.expandTowards(d.x, 0, d.z).deflate(0.001));
    }

    /** 近場なら前を向いたまま横移動・後退する。間に障害物や穴があれば経路を探す。 */
    private boolean walk(ConstructionStationBlockEntity builder, BlockPos pos) {
        double surface = ConstructionPlan.standHeight(android.level(), pos);
        Vec3 goal = new Vec3(pos.getX() + 0.5, Double.isFinite(surface) ? surface : pos.getY(), pos.getZ() + 0.5);
        Vec3 d = goal.subtract(android.position());
        var nav = android.getNavigation();
        boolean placing = current != null && current.action() == Action.PLACE && pos.equals(current.stand());
        // 受取・退避も施工と同じく、平らで障害物のない短い区間は経路を引き直さずに進む。
        boolean sameHeight = Math.abs(d.y) < 0.1;
        if (sameHeight ? d.horizontalDistanceSqr() <= 4 * 4 && clearRoute(d, true)
                : Double.isFinite(surface) && canStep(pos, d)) {
            nav.stop();
            failedPaths = 0;
            if (placing) faceWork(builder, current);
            boolean centered = d.horizontalDistanceSqr() <= 0.02 * 0.02;
            double speed = Math.min(0.32, android.getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.8);
            Vec3 move = centered ? Vec3.ZERO : d.multiply(1, 0, 1);
            if (move.lengthSqr() > speed * speed) move = move.normalize().scale(speed);
            android.setDeltaMovement(move.x, android.getDeltaMovement().y, move.z);
            return centered && sameHeight && (android.onGround() || android.floating());
        }
        if (pathRetry.allow(pos, android.level().getGameTime(), nav.isDone() ? 10 : 20)) {
            boolean moving = nav.moveTo(goal.x, Math.ceil(goal.y), goal.z, 0, 1.0);
            // 追跡距離を超える現場では、経路の終点は途中のマスになる。進める間は予約を維持し、
            // 終点から続きを探す。動けない経路は AndroidBuilder の移動量の監視でも検出する。
            if (placing && android.onGround() && Math.abs(d.y) < 0.1) {
                failedPaths = moving && !nav.isDone() ? 0 : failedPaths + 1;
            }
        }
        return false;
    }
}
