package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.android.work.PathRetry;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity.Result;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity.Target;
import io.github.genichimaruo.singulo.construction.PitScaffold;
import io.github.genichimaruo.singulo.gravity.ZeroGravity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.world.MotionChecks;
import java.util.EnumSet;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * 露天採掘。ふつうは入口から昇降路で作業階へ渡り、足場と地山の上を歩いて掘る。反重力モジュールがあれば、掘る場所の上まで飛ぶ。
 * 採掘場の壁は登れないので、担当を終えるときも、充電や修理に戻るときも、先にステーション裏の入口まで出る。
 * 足場が壊されるなどして歩いて戻れないアンドロイドだけは、入口まで飛ばして助ける。洞窟の天井の下などで飛んでも出られなければ、転送する。
 */
final class AndroidMiningGoal extends Goal {
    /** 1ブロック掘るごとの充電。作業指令台の採掘（6）より軽く、満タンから900ブロックほど続く。 */
    static final int CHARGE_COST = 3;
    /** 充電がこの割合を下回ったら、外へ出て充電に戻る。出るまでの自己修理などの分を残す。 */
    private static final float LOW_CHARGE = 0.1F;
    private static final int REST = 600, IDLE_HOVER = 30, STALL_LIMIT = 40, MAROONED = 100, TRAVEL_LIMIT = 600, LEAVE_LIMIT = 2000;
    /** 歩いているアンドロイドが、この間ほとんど動けなければ別の道を取る。 */
    private static final int WALK_STALL = 80;
    private static final double SPEED = 0.45, DESCENT = 0.32, LIFT = 0.5, STEP_OFF = 0.22;
    /** 飛ぶ道に障害物がないか調べる間隔。 */
    private static final double CLEAR_STEP = 0.5;
    /** 鉱石の抜き取りで、区画の真ん中からこの距離まで近づけば届く。 */
    private static final double ORE_REACH = 2.5;

    /** 昇降路の移動。from から column の列を通って to へ渡る（どちらも足のマス）。 */
    private record Ride(BlockPos column, BlockPos to, boolean in) {}

    private final RuinAndroid android;
    private final PathRetry pathRetry = new PathRetry();
    @Nullable private BlockPos station;
    private BlockPos gate = BlockPos.ZERO;
    /** homing は、反重力でも出られない所から入口へ戻る途中。 */
    private boolean flying, braking, homing;
    @Nullable private Ride ride;
    /** 歩いている間の作業階。経路探しで、床の外や下の段へ降りる道を選ばせない。inside は昇降路を渡った後。 */
    private PitScaffold.@Nullable Site confined;
    private boolean inside;
    /** 充電が減ったので外へ出る途中。給電が間に合っても、いったん出るまで続ける。 */
    private boolean exhausted;
    @Nullable private Target target;
    /** 今の直線区間の終点。遠い所まで毎 tick 当たり判定をしない。 */
    @Nullable private Vec3 leg;
    private Vec3 motion = Vec3.ZERO;
    @Nullable private Vec3 lastPosition;
    private int digging, idle, stalled, climb, travel, leaving, walking, strikes;
    /** 今の経路で目的地へいちばん近づいた距離と、経路を探した場所。 */
    private double nearest = Double.MAX_VALUE;
    private Vec3 pathFrom = Vec3.ZERO;
    /** 掘った量（%×tick）。余りは次のブロックへ繰り越す。 */
    private int dug;
    private long lastEffect;

    AndroidMiningGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Nullable
    BlockPos station() {
        return station;
    }

    void assign(BlockPos pos, BlockPos exit) {
        station = pos.immutable();
        gate = exit.immutable();
        exhausted = false;
        leaving = walking = strikes = 0;
        reset();
    }

    void release() {
        station = null;
        stopDigging();
        interrupt();
        reset();
    }

    private void reset() {
        target = null;
        leg = null;
        lastPosition = null;
        confined = null;
        digging = idle = stalled = climb = travel = walking = 0;
        nearest = Double.MAX_VALUE;
        pathRetry.reset();
    }

    void save(CompoundTag tag) {
        if (braking) tag.putBoolean("mining_braking", true);
        if (station == null) return;
        tag.put("mining_station", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(station));
        tag.put("mining_gate", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(gate));
        tag.putString("mining_dimension", android.level().dimension().identifier().toString());
        if (flying) tag.putBoolean("mining_flight", true);
        if (exhausted) tag.putBoolean("mining_exhausted", true);
    }

    boolean load(CompoundTag tag) {
        braking = tag.getBooleanOr("mining_braking", false);
        if (!android.level().dimension().identifier().toString().equals(tag.getStringOr("mining_dimension", ""))) return false;
        var pos = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(tag, "mining_station").orElse(null);
        var exit = io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(tag, "mining_gate").orElse(null);
        if (pos == null || exit == null) return false;
        assign(pos, exit);
        flying = tag.getBooleanOr("mining_flight", false);
        exhausted = tag.getBooleanOr("mining_exhausted", false);
        return true;
    }

    boolean flying() {
        return flying;
    }

    boolean riding() {
        return ride != null;
    }

    /** 採掘場を歩くアンドロイドが入ってはいけないマスか。 */
    boolean offSite(int x, int y, int z) {
        if (confined == null || !(android.level() instanceof ServerLevel level)) return false;
        if (confined.lift() != null && !inside) return !confined.walkway(x, z);
        boolean within = confined.rim().contains(x, z);
        return within ? !confined.floored(level, x, y, z) : inside;
    }

    private void confine(PitScaffold.Site site, boolean onSite) {
        confined = site;
        inside = onSite && site.lift() != null;
    }

    /** 歩いて出られない場所にいるか。この間は充電切れや修理より先に外へ出る。 */
    boolean mustClimb() {
        if (station == null || !able()) return false;
        if (flying || android.getY() < gate.getY() - 1.5 && nearGateHorizontally()) return true;
        var builder = builder();
        var site = builder == null ? null : builder.site();
        return site != null && site.lift() != null && site.rim().contains(android.getBlockX(), android.getBlockZ());
    }

    @Nullable
    private OpenPitStationBlockEntity builder() {
        return station != null && LoadedChunks.blockEntity(android.level(), station) instanceof OpenPitStationBlockEntity be ? be : null;
    }

    /** 高い山から岩盤まで掘ると、採掘場の中でも入口との高低差が256を超える。 */
    private boolean nearGateHorizontally() {
        return Vec3.atBottomCenterOf(gate).subtract(android.position()).horizontalDistanceSqr() < 256 * 256;
    }

    private boolean able() {
        return android.isAlive() && android.printed() && android.isGuard() && !android.jammed() && !android.dismantling()
                && !android.isPassenger() && !android.isNoAi();
    }

    @Override
    public boolean canUse() {
        // 戻る・充電切れの状態でも、底に残っている間だけは動かす。
        return station != null && able() && (android.active() ? android.getTarget() == null : mustClimb());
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
        stopDigging();
        android.getNavigation().stop();
        interrupt();
        reset();
    }

    private void stopDigging() {
        digging = dug = 0;
        if (android.state() == RuinAndroid.STATE_MINING) android.setState(RuinAndroid.STATE_IDLE);
    }

    /** 飛行が途中で切れたら、最初の着地まで減速する。担当を外れても有効。 */
    private void interrupt() {
        ride = null;
        homing = false;
        if (!flying) return;
        flying = false;
        leg = null;
        motion = Vec3.ZERO;
        android.setDeltaMovement(Vec3.ZERO);
        braking = !android.onGround();
    }

    /** 移動の直前に、飛行中の速度を決め直す。途切れた後の落下は減速する。 */
    Vec3 beforeTravel(Vec3 input) {
        if (flying && !canUse()) interrupt();
        if (flying) {
            android.setDeltaMovement(motion);
            return Vec3.ZERO;
        }
        // 足場から落ちたアンドロイドも、ゆっくり降ろす。
        if (station != null && !android.onGround() && android.fallDistance > 1.5F) braking = true;
        if (!braking) return input;
        if (android.onGround() || android.isPassenger() || android.isInWater()
                || ZeroGravity.inZone(android.level(), android.getX(), android.getY(), android.getZ())) {
            braking = false;
            return input;
        }
        android.resetFallDistance();
        Vec3 speed = android.getDeltaMovement();
        if (speed.y < -DESCENT) android.setDeltaMovement(speed.x, -DESCENT, speed.z);
        return input;
    }

    @Override
    public void tick() {
        motion = Vec3.ZERO;
        if (station == null) return;
        var builder = builder();
        confined = null;
        if (builder == null && !LoadedChunks.at(android.level(), station)) {
            hover(); // チャンクが戻るまで、その場で待つ
            return;
        }
        boolean stay = builder != null && builder.employs(android) && android.active() && android.workEnabled()
                && android.mode() != RuinAndroid.MODE_PROGRAM;
        if (stay && !exhausted && !builder.modules().wireless()
                && android.charge() < Math.max(CHARGE_COST, android.maxCharge() * LOW_CHARGE)) exhausted = true;
        if (!stay || exhausted) {
            leave(builder);
            return;
        }
        leaving = 0;
        if (ride != null) {
            ride(builder);
            return;
        }
        if (homing || flying && !builder.flight()) {
            // 反重力モジュールが外された。または、足場へ歩いて戻れなかった。
            stopDigging();
            target = null;
            android.setActivity(RuinAndroid.ACT_WAIT);
            if (homeByAir(builder)) {
                homing = false;
                interrupt();
            }
            return;
        }
        if (target == null || android.level().isEmptyBlock(target.block())) {
            stopDigging();
            var next = builder.target(android);
            if (next == null) {
                target = null;
                idle(builder);
                return;
            }
            if (target == null || !next.stand().equals(target.stand())) newRoute();
            target = next;
        }
        idle = 0;
        android.setActivity(RuinAndroid.ACT_MINE);
        if (!builder.flight()) {
            workOnFoot(builder);
            return;
        }
        if (!flying && !takeOff(builder.ceiling())) return;
        if (!flyTo(Vec3.atBottomCenterOf(target.stand()), cruise(builder), 0.3)) {
            stopDigging();
            if (stalled > STALL_LIMIT || ++travel > TRAVEL_LIMIT) {
                double rise = cruise(builder) - android.getY();
                if (strikes == 0 && rise > 0 && !clear(new Vec3(0, rise, 0), rise)) {
                    // ブロックではなく、自分が洞窟などに閉じ込められている。掘る物は諦めず、入口からやり直す。
                    rescue();
                    homing = true;
                    strikes = 1;
                    return;
                }
                builder.unreachable(android, target.block());
                reset();
            }
            return;
        }
        travel = strikes = 0;
        dig(builder);
    }

    /** 歩いて掘る。作業階が地上と違う高さなら、先に昇降路で渡る。 */
    private void workOnFoot(OpenPitStationBlockEntity builder) {
        var site = builder.site();
        if (builder.oresOnly()) {
            double away = Vec3.atBottomCenterOf(target.stand()).subtract(android.position()).horizontalDistanceSqr();
            // 崖や池の向こうの区画は、行けた所から抜き取る。
            boolean there = away < ORE_REACH * ORE_REACH || walkTo(target.stand(), 0.4);
            if (there) strikes = 0;
            else if (stuck()) {
                if (outOfCave()) return;
                there = true;
            }
            if (there) {
                android.getNavigation().stop();
                dig(builder);
            } else if (digging > 0) stopDigging();
            return;
        }
        if (site == null) return;
        boolean there = onSite(site);
        confine(site, there);
        if (!there && lost(site)) {
            rescue();
            return;
        }
        if (site.lift() != null && !there) {
            stopDigging();
            if (walkTo(site.lift().ground(), 0.4)) board(site, true);
            else if (stuck()) giveUp();
            return;
        }
        if (walkTo(target.stand(), 0.4)) {
            strikes = travel = 0;
            dig(builder);
        } else if (stuck()) {
            stopDigging();
            if (!there && outOfCave()) return;
            builder.unreachable(android, target.block());
            reset();
            if (site.lift() != null) giveUp();
        } else if (digging > 0) stopDigging();
    }

    private boolean onSite(PitScaffold.Site site) {
        return site.holds(android.getX(), android.getY(), android.getZ());
    }

    /** 歩いて入口へ戻れない所（前のベンチの段や、床の外れた底）にいるか。 */
    private boolean lost(PitScaffold.Site site) {
        return android.getY() < gate.getY() - 1.5 && site.rim().contains(android.getBlockX(), android.getBlockZ());
    }

    private boolean stuck() {
        return stalled > WALK_STALL || ++travel > TRAVEL_LIMIT;
    }

    /** 掘る所より低い洞窟などに入り込んで進めないなら、区画を諦める前に一度だけ入口からやり直す。 */
    private boolean outOfCave() {
        if (strikes > 0 || android.getY() >= Math.min(gate.getY(), target.stand().getY()) - 3) return false;
        rescue();
        strikes = 1;
        return true;
    }

    /** 一度目は別の道でやり直す。続けて進めないときだけ飛ばす。 */
    private void giveUp() {
        if (++strikes > 1) rescue();
        else reset();
    }

    /** 入口まで飛ばして、やり直させる。 */
    private void rescue() {
        stopDigging();
        ride = null;
        target = null;
        strikes = 0;
        flying = true;
        braking = false;
        newRoute();
    }

    private void board(PitScaffold.Site site, boolean in) {
        if (!(android.level() instanceof ServerLevel level)) return;
        ride = new Ride(site.lift().column(), in ? site.landing(level) : site.lift().ground(), in);
        android.getNavigation().stop();
        flying = true;
        braking = false;
        newRoute();
    }

    /** 柱の真ん中へ寄せてから縦に動き、降りる側へ渡す。速度を与えるだけなので、障害物はすり抜けない。 */
    private void ride(@Nullable OpenPitStationBlockEntity builder) {
        android.setActivity(ride.in ? RuinAndroid.ACT_MINE : RuinAndroid.ACT_RETURN);
        var site = builder == null ? null : builder.site();
        if (ride.in && site != null && site.lift() != null && site.lift().column().equals(ride.column) && android.level() instanceof ServerLevel level) {
            ride = new Ride(ride.column, site.landing(level), true);   // 乗っている間に、作業階が1段下がることがある
        }
        if (!android.floating()) return;
        Vec3 at = android.position(), axis = Vec3.atBottomCenterOf(ride.column).subtract(at).multiply(1, 0, 1);
        Vec3 exit = Vec3.atBottomCenterOf(ride.to).add(0, 0.03, 0).subtract(at);
        track();
        if (stalled > STALL_LIMIT) {
            rescue();
        } else if (Math.abs(exit.y) > 0.01) {
            if (axis.horizontalDistanceSqr() > 0.05 * 0.05) glide(axis, STEP_OFF);
            else glide(new Vec3(0, exit.y, 0), LIFT);
        } else if (exit.horizontalDistanceSqr() > 0.08 * 0.08) {
            face(exit);
            glide(exit, STEP_OFF);
        } else {
            ride = null;
            flying = false;
            motion = Vec3.ZERO;
            android.setDeltaMovement(Vec3.ZERO);
            newRoute();
        }
    }

    /** 足のマス feet まで歩く。近くまで来たら、経路の端数を残さず真ん中へ寄せる。前の段の床が外れる前後は1段ずれて立つので、それも着いたとみなす。 */
    private boolean walkTo(BlockPos feet, double tolerance) {
        Vec3 goal = Vec3.atBottomCenterOf(feet), delta = goal.subtract(android.position());
        var nav = android.getNavigation();
        if (delta.horizontalDistanceSqr() < tolerance * tolerance && Math.abs(delta.y) < 1.1 && (android.onGround() || android.floating())) {
            nav.stop();
            stalled = 0;
            return true;
        }
        track();
        progress(delta);
        // 角を切ると桟橋や足場の縁から落ちるので、同じ列に来てから直接寄せる。
        boolean aligned = android.getBlockX() == feet.getX() || android.getBlockZ() == feet.getZ();
        if (aligned && delta.horizontalDistanceSqr() < 1.2 * 1.2 && Math.abs(delta.y) < 1.2) {
            nav.stop();
            android.getMoveControl().setWantedPosition(goal.x, goal.y, goal.z, 1.0);
            return false;
        }
        // 一度に探せる距離には限りがある。途中まで来たら、すぐ続きを探す。
        if (nav.isDone() && android.position().distanceToSqr(pathFrom) > 4) pathRetry.reset();
        // 段を降りている間は経路を探せない。
        if ((android.onGround() || android.isInWater()) && pathRetry.allow(feet, android.level().getGameTime(), nav.isDone() ? 10 : 40)) {
            pathFrom = android.position();
            var path = nav.createPath(goal.x, goal.y, goal.z, 0);
            nav.moveTo(path != null && AndroidReturn.leadsBelow(android.position(), path, goal, 0) ? null : path, 1.0);
        }
        return false;
    }

    private void newRoute() {
        leg = null;
        stalled = climb = travel = 0;
        nearest = Double.MAX_VALUE;
    }

    /** 歩くときも、深い採掘場へ飛び降りるときも、目的地に近づいている間は諦めない。 */
    private void progress(Vec3 delta) {
        double away = delta.length();
        if (away < nearest - 1) {
            nearest = away;
            travel = 0;
        }
    }

    private void dig(OpenPitStationBlockEntity builder) {
        var pos = target.block();
        Vec3 look = Vec3.atCenterOf(pos);
        android.getLookControl().setLookAt(look.x, look.y, look.z, 90, 90);
        if (digging == 0) {
            face(look.subtract(android.position()));
            if (android.state() != RuinAndroid.STATE_MINING) android.setState(RuinAndroid.STATE_MINING);
        }
        digging++;
        int speed = builder.modules().speedPercent(), need = android.workTicks(builder.blockTicks()) * 100;
        dug += speed;
        if (dug < need) return;
        dug = Math.min(dug - need, speed);
        digging = 0;
        long now = android.level().getGameTime();
        boolean effects = now - lastEffect >= 4;
        var result = builder.mine(android, pos, effects);
        if (result == Result.MINED) {
            if (effects) {
                lastEffect = now;
                android.swing(InteractionHand.MAIN_HAND);
            }
            android.spend(CHARGE_COST);
        }
        if (station == null) return; // 破壊イベントの中で担当が外れた
        var next = result == Result.WAIT ? null : builder.target(android);
        if (next == null) {
            target = null;
            stopDigging();
        } else {
            if (!next.stand().equals(target.stand())) newRoute();
            target = next;
        }
    }

    /** 水抜き・停電・空き待ち。しばらく続くなら、真下へ降りて待つ。 */
    private void idle(OpenPitStationBlockEntity builder) {
        stopDigging();
        android.setActivity(RuinAndroid.ACT_WAIT);
        var site = builder.site();
        if (!flying && site != null && site.lift() != null && onSite(site) && !site.area().contains(android.getBlockX(), android.getBlockZ())
                && android.level() instanceof ServerLevel level) {
            // 壁を寄せた段の上に残ると、次の段から戻れなくなる。
            confine(site, true);
            walkTo(site.landing(level), 0.6);
            return;
        }
        if (!flying || ++idle <= IDLE_HOVER) {
            hover();
            return;
        }
        descend();
    }

    private void hover() {
        android.getNavigation().stop();
        if (flying) android.setDeltaMovement(Vec3.ZERO);
    }

    private void descend() {
        if (android.onGround() || android.isInWater()) {
            interrupt();
            return;
        }
        glide(new Vec3(0, -DESCENT, 0), DESCENT);
    }

    /** ステーション裏の入口まで戻って降り、担当を終える。ステーションが壊されていても、覚えている入口へ出る。 */
    private void leave(@Nullable OpenPitStationBlockEntity builder) {
        stopDigging();
        if (leaving == 0) newRoute();
        target = null;
        android.setActivity(RuinAndroid.ACT_RETURN);
        var site = builder == null ? null : builder.site();
        if (++leaving > LEAVE_LIMIT || !nearGateHorizontally()) {
            if (android.getY() < gate.getY() - 1.5) android.homeward().bring(gate);
            finish(builder);
            return;
        }
        if (ride != null) {
            // 降りる途中で呼び戻されたら、その場から引き返す。
            if (ride.in && site != null && site.lift() != null && site.lift().column().equals(ride.column)) {
                ride = new Ride(ride.column, site.lift().ground(), false);
            }
            ride(builder);
            return;
        }
        if (!flying && site != null && site.rim().contains(android.getBlockX(), android.getBlockZ())) {
            leaveOnFoot(site, builder);
            return;
        }
        boolean outside = !flying && android.getY() >= gate.getY() - 1.5;
        if (outside) {
            finish(builder);
            return;
        }
        if (homeByAir(builder)) finish(builder);
    }

    /** 作業階から昇降路へ、桟橋や地上から入口へ歩く。 */
    private void leaveOnFoot(PitScaffold.Site site, OpenPitStationBlockEntity builder) {
        BlockPos goal = gate;
        boolean board = site.lift() != null && onSite(site);
        confine(site, board);
        if (board && android.level() instanceof ServerLevel level) goal = site.landing(level);
        if (!board && lost(site)) rescue();
        else if (walkTo(goal, 0.5)) {
            if (board) board(site, false);
            else finish(builder);
        } else if (stuck()) giveUp();
    }

    /** 入口の真上まで飛んで降りる。着いたら true。 */
    private boolean homeByAir(@Nullable OpenPitStationBlockEntity builder) {
        int top = builder == null ? gate.getY() : Math.max(gate.getY(), builder.ceiling() + 1);
        if (!flying && !takeOff(top)) return false;
        Vec3 over = Vec3.atBottomCenterOf(gate);
        Vec3 offset = over.subtract(android.position());
        if (offset.horizontalDistanceSqr() > 0.15 * 0.15) {
            if (stalled > MAROONED || ++travel > TRAVEL_LIMIT) {
                if (android.homeward().bring(gate)) return true;
                newRoute();
            }
            flyTo(over, Math.max(gate.getY(), top) + 1.5, 0.15);
            return false;
        }
        // 入口に何か置かれていても、その上に降りる。
        if (android.onGround() || offset.y > -0.05) return true;
        glide(new Vec3(0, Math.max(offset.y, -DESCENT), 0), DESCENT);
        return false;
    }

    private void finish(@Nullable OpenPitStationBlockEntity builder) {
        // 充電や修理に戻るときは、遠くのステーションからでも後で呼び直してもらう。
        boolean back = exhausted || !android.active();
        android.homeward().depart();
        android.clearMining();
        if (builder != null) builder.dismiss(android.getUUID(), back ? REST : 0);
    }

    /** 頭上が空いていれば、その場で飛び立つ。屋根の下にいるときは入口まで歩く。 */
    private boolean takeOff(int top) {
        double height = Math.max(gate.getY(), top + 1) + 1.5 - android.getY();
        if (walking % 5 == 0 && (height <= 0 || clear(new Vec3(0, height, 0), height))) {
            android.getNavigation().stop();
            flying = true;
            braking = false;
            walking = 0;
            newRoute();
            return false; // この tick の updateFlight で重力が切れる
        }
        Vec3 goal = Vec3.atBottomCenterOf(gate);
        if (android.position().distanceToSqr(goal) < 0.7 * 0.7 || android.getY() < gate.getY() - 1.5) {
            // 入口か底で頭上がふさがっている。斜めに出られるかもしれないので、飛行側の迂回に任せる。
            flying = true;
            braking = false;
            newRoute();
            return false;
        }
        if (pathRetry.allow(gate, android.level().getGameTime(), 20)) {
            android.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0);
        }
        if (++walking > AndroidWorkGoal.GIVE_UP_TICKS) {
            android.setStall(RuinAndroid.STALL_UNREACHABLE);
            exhausted = true; // 600 tick 置いてから、空いていれば呼び直される
            walking = 0;
        }
        return false;
    }

    /** 採掘場の中を横切る高さ。外にいる間は縁を越え、中にいれば今のベンチのすぐ上を通る。 */
    private double cruise(OpenPitStationBlockEntity builder) {
        int floor = builder.ceiling() + 1;
        boolean inside = builder.plan().covers(builder.lift(), android.getBlockX(), android.getBlockZ());
        return (inside ? floor : Math.max(gate.getY(), floor)) + 1.2;
    }

    /** 上昇・水平・下降の順に進む。真っすぐ行けるときは斜めに飛ぶ。 */
    private boolean flyTo(Vec3 goal, double cruise, double tolerance) {
        if (!android.floating()) return false;
        Vec3 delta = goal.subtract(android.position());
        if (delta.lengthSqr() < tolerance * tolerance) {
            leg = null;
            stalled = 0;
            return true;
        }
        track();
        progress(delta);
        if (leg != null && leg.distanceToSqr(android.position()) < 0.05 * 0.05) leg = null;
        if (leg == null) leg = chooseLeg(goal, delta, cruise + climb);
        if (leg == null) return false;
        Vec3 step = leg.subtract(android.position());
        if (!clear(step, Math.min(step.length(), 1.5))) {
            leg = null;
            climb = Math.min(climb + 4, 16);
            return false;
        }
        face(step);
        glide(step, SPEED);
        return false;
    }

    @Nullable
    private Vec3 chooseLeg(Vec3 goal, Vec3 delta, double cruise) {
        if (clear(delta, delta.length())) return goal;
        Vec3 here = android.position();
        boolean above = delta.horizontalDistanceSqr() < 0.05 * 0.05;
        if (!above && here.y < cruise - 0.05) {
            Vec3 up = new Vec3(0, cruise - here.y, 0);
            if (clear(up, up.y)) return here.add(up);
        }
        Vec3 across = delta.multiply(1, 0, 1);
        if (!above && clear(across, across.length())) return here.add(across);
        // 残した収納などに当たった。次はもう少し高い所を通る。
        if (stalled % 10 == 9) climb = climb >= 16 ? 0 : climb + 4;
        return null;
    }

    private void track() {
        if (lastPosition == null || android.distanceToSqr(lastPosition) >= 0.1 * 0.1) {
            lastPosition = android.position();
            stalled = 0;
        } else stalled++;
    }

    private void face(Vec3 direction) {
        if (direction.horizontalDistanceSqr() < 0.01) return;
        float yaw = (float) Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90;
        android.setYRot(yaw);
        android.setYBodyRot(yaw);
        android.setYHeadRot(yaw);
    }

    private void glide(Vec3 delta, double speed) {
        motion = delta.lengthSqr() > speed * speed ? delta.normalize().scale(speed) : delta;
        android.setDeltaMovement(motion);
    }

    /**
     * direction の向きに distance だけ、体が通れて進入禁止ゾーンにも入らないか。調べる点は距離によらず手前から同じ間隔に置く。
     * 目的地までの判定と目の前だけの判定で点がずれると、角をかすめる道を選んでは取り消し、その場から動けなくなる。
     */
    private boolean clear(Vec3 direction, double distance) {
        double length = direction.length();
        if (length < 1.0E-4) return true;
        var level = android.level();
        double reach = Math.min(distance, length);
        int count = Math.max(1, Mth.ceil(reach / CLEAR_STEP));
        var start = android.position();
        var box = android.getBoundingBox();
        // 飛行中は目の前の障害物で止まることが多い。長い区間を調べる前に最初の一歩だけ確かめる。
        boolean probe = count >= 4;
        var feet = new BlockPos.MutableBlockPos();
        for (int i = 1; i <= count; i++) {
            double scale = Math.min(reach, i * CLEAR_STEP) / length;
            double dx = direction.x * scale, dy = direction.y * scale, dz = direction.z * scale;
            int x = Mth.floor(start.x + dx), y = Mth.floor(start.y + dy + 0.01), z = Mth.floor(start.z + dz);
            if (i == 1 || feet.getX() != x || feet.getY() != y || feet.getZ() != z) {
                feet.set(x, y, z);
                if (!LoadedChunks.at(level, feet) || android.forbidden(x, y, z)) return false;
            }
            if (probe && i == 1 && !MotionChecks.clear(level, android, box.move(dx, dy, dz).deflate(0.001))) return false;
        }
        return MotionChecks.clearPath(level, android, probe ? 2 : 1, count, i -> {
            double scale = Math.min(reach, i * CLEAR_STEP) / length;
            return box.move(direction.x * scale, direction.y * scale, direction.z * scale).deflate(0.001);
        });
    }
}
