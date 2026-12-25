package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.drone.CargoDrone;
import io.github.genichimaruo.singulo.android.GunnerAndroid;
import io.github.genichimaruo.singulo.android.MedicAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.ruin.ErgosphereLeviathan;
import io.github.genichimaruo.singulo.ruin.HullRepairer;
import io.github.genichimaruo.singulo.ruin.NineTails;
import io.github.genichimaruo.singulo.ruin.SecurityDrone;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;
import org.joml.Vector3f;

/**
 * 隔離した Review ワールド専用。22種類のMobと機種・段階違いを実クライアントで撮影する。
 * 同期値のタイムラインを再生し、前・横・後・斜め上から同じ動きを見比べる。AIを検査するものではない。
 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class MobMotionReview {
    private static final String DIR = System.getProperty("singulo.mobMotionReview", "");
    private static final Path OUT = Path.of(DIR);
    private static final BlockPos CENTER = new BlockPos(7, 249, 7);
    private static final Vec3 BASE = Vec3.atBottomCenterOf(CENTER);
    private static final String[] VIEWS = {"front", "side", "back", "high"};
    private static final double[] AZIMUTH = {0, 90, 180, -38};
    private static final double[] ELEVATION = {4, 10, 12, 49};
    private static final int FRAMES = 24;
    private static final List<String> SUBJECTS = new ArrayList<>();
    private static int ticks, warmup, shot, settle;
    private static volatile boolean loaded;
    private static boolean capture;
    private static Mob mob;
    private static ArmorStand camera, target;
    private static Path folder;
    private static final long LONG_WORLD = 24_000_000L;
    private static final String SUPPORT = "medic_android.support";
    private static long savedTime;

    private static void prepare(ServerLevel level, ServerPlayer player) {
        player.setGameMode(GameType.SPECTATOR);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
        level.setDayTime(5100);
        level.setWeatherParameters(60000, 0, false, false);
        for (int x = -22; x <= 22; x++) {
            for (int z = -22; z <= 22; z++) {
                var block = ((x & 7) == 4 || (z & 7) == 4) ? Blocks.CYAN_TERRACOTTA : Blocks.GRAY_CONCRETE;
                level.setBlockAndUpdate(CENTER.offset(x, -1, z), block.defaultBlockState());
            }
        }
        player.teleportTo(level, BASE.x, BASE.y + 2, BASE.z + 5, 180, 5);
        loaded = true;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END) return;
        if (DIR.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        // 専用の使い捨てワールドが GameTest の版と異なる場合の確認画面。
        if (mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen
                && Files.isRegularFile(mc.gameDirectory.toPath().resolve("saves/Review/level.dat"))) {
            for (var child : mc.screen.children()) {
                if (child instanceof net.minecraft.client.gui.components.Button button && button.isActive()
                        && button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents label
                        && label.getKey().equals("selectWorld.backupJoinSkipButton")) {
                    button.onPress();
                    return;
                }
            }
        }
        var server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null || mc.screen != null || mc.getOverlay() != null) return;
        if (++ticks == 1) {
            Files.createDirectories(OUT);
            mc.options.hideGui = true;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(46);
            mc.getWindow().setWindowed(640, 480);
            Files.writeString(OUT.resolve("frames.csv"), "subject,view,frame,animation_tick,pose,camera_azimuth,camera_elevation\n");
        }
        if (ticks == 20) {
            if (!server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize()
                    .getFileName().toString().equals("Review")) throw new IllegalStateException("Review world required");
            var id = mc.player.getUUID();
            server.execute(() -> prepare(server.overworld(), server.getPlayerList().getPlayer(id)));
        }
        if (!loaded || camera != null || !mc.level.getBlockState(CENTER.below()).is(Blocks.GRAY_CONCRETE)
                || !mc.player.isSpectator() || ++warmup < 40) return;
        for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
            var key = entry.getKey().location();
            if (key.getNamespace().equals(Singulo.MODID) && entry.getValue().create(mc.level) instanceof Mob) {
                SUBJECTS.add(key.getPath());
            }
        }
        SUBJECTS.sort(String::compareTo);
        Singulo.LOGGER.info("MOB_PREVIEW {} types {}", SUBJECTS.size(), SUBJECTS);
        SUBJECTS.addAll(List.of("cargo_drone.jet", "cargo_drone.gravity", "security_drone.2",
                "security_drone.3", "nine_tails.bells", "last_archivist.wings", "ergosphere_leviathan.full",
                "ergosphere_leviathan.skeleton", "ergosphere_leviathan.void", "echo_sentinel.minion",
                "echo_sentinel.awakened", "gravity_remnant.awakened", "horizon_warden.awakened",
                "foundry_overseer.awakened", "ergosphere_leviathan.void.awakened", SUPPORT));
        String selected = System.getProperty("singulo.mobMotionFilter", ".*");
        SUBJECTS.removeIf(name -> !name.matches(selected));
        if (SUBJECTS.isEmpty()) throw new IllegalStateException("No subjects for " + selected);
        try {
            if (SUBJECTS.stream().anyMatch(name -> name.startsWith("security_drone"))) checkDroneMotion(mc);
            if (SUBJECTS.stream().anyMatch(name -> name.startsWith("cargo_drone"))) checkCargoMotion(mc);
            if (SUBJECTS.contains("hull_repairer")) checkRepairerMotion(mc);
            if (SUBJECTS.contains("medic_android") || SUBJECTS.contains(SUPPORT)) MedicRallyCheck.check();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        camera = new ArmorStand(mc.level, BASE.x, BASE.y, BASE.z + 5);
        camera.setNoGravity(true);
        // 照準の同期値が未設定のまま原点（床のはるか下）を狙わないよう、前方に標的を置く。
        target = new ArmorStand(mc.level, BASE.x + 2, BASE.y + 0.35, BASE.z + 7);
        mc.setCameraEntity(camera);
        // 同じ時点で各角度を描き、描画の合間にクライアントの移動補間が進まないようにする。
        server.execute(() -> server.tickRateManager().setFrozen(true));
    }

    private static final List<String> ERRORS = new ArrayList<>();

    // 箱の吊り点（上面中央）は機体を傾けても動かない。傾ける中心が違うと爪と箱がずれる。
    private static void checkCargoMotion(Minecraft mc) throws ReflectiveOperationException {
        mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(Singulo.id("cargo_drone")).create(mc.level);
        CargoDrone drone = (CargoDrone) mob;
        var renderer = (CargoDroneRenderer) mc.getEntityRenderDispatcher().getRenderer(drone);
        sync("CRATE", 1);
        float anchor = CargoDroneRenderer.CRATE_HALF * 2;
        for (int kind = 0; kind < 3; kind++) {
            sync("KIND", kind);
            drone.zo = drone.getZ() - 0.45;
            drone.yo = drone.getY() - 0.2;
            PoseStack body = new PoseStack();
            renderer.setupRotations(drone, body, 0, 0, 0.5F, 1);
            var from = body.last().pose().transformPosition(new Vector3f(0, anchor, 0));
            float distance = from.distance(0, anchor, 0);
            if (!(distance < 1e-5F)) {
                String msg = drone.kind() + " crate offset " + distance + " blocks";
                Singulo.LOGGER.error("MOB_PREVIEW {}", msg);
                ERRORS.add(msg);
            }
        }
        mob = null;
    }

    // 同じ型を使う修理機も、構え・急降下・停止・修理の切り替わりで輪と羽根が飛ばないこと。
    private static void checkRepairerMotion(Minecraft mc) throws ReflectiveOperationException {
        var model = new HullRepairerRenderer.Model(SecurityDroneRenderer.createLayer().bakeRoot());
        mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(Singulo.id("hull_repairer")).create(mc.level);
        HullRepairer repairer = (HullRepairer) mob;
        var body = model.root().getChild("body");
        var ring = body.getChild("ring");
        var rotor = body.getChild("arm_0").getChild("rotor_0");
        mob.tickCount = 212;
        for (int state : new int[]{HullRepairer.STATE_WINDUP, HullRepairer.STATE_DROP,
                HullRepairer.STATE_GROUNDED, HullRepairer.STATE_REPAIR, HullRepairer.STATE_IDLE}) {
            model.prepareMobModel(repairer, 0, 0, 0);
            model.setupAnim(repairer, 0, 0, mob.tickCount, 0, 0);
            float oldRing = ring.yRot, oldRotor = rotor.yRot;
            sync("STATE", state);
            model.prepareMobModel(repairer, 0, 0, 0);
            model.setupAnim(repairer, 0, 0, mob.tickCount, 0, 0);
            checkStep("repairer ring " + state, ring.yRot - oldRing, 0);
            checkStep("repairer rotor " + state, rotor.yRot - oldRotor, 0);
            mob.tickCount += 16;
        }
        mob = null;
    }

    // 警備ドローンの予備動作で速度が切り替わる瞬間、直前の姿勢を引き継ぐかを測る。
    private static void checkDroneMotion(Minecraft mc) throws ReflectiveOperationException {
        var model = new SecurityDroneRenderer.Model(SecurityDroneRenderer.createLayer().bakeRoot());
        mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(Singulo.id("security_drone")).create(mc.level);
        SecurityDrone drone = (SecurityDrone) mob;
        mob.tickCount = 215;
        float before = ringAngle(model, drone, 0);
        sync("STATE", SecurityDrone.STATE_RAM_WINDUP);
        float after = ringAngle(model, drone, 0);
        checkStep("windup", after - before, 0);
        checkStep("windup speed", ringAngle(model, drone, 0.5F) - after, 0.3);
        mob.tickCount += 12;
        before = ringAngle(model, drone, 0);
        sync("STATE", SecurityDrone.STATE_RAM);
        checkStep("ram", ringAngle(model, drone, 0) - before, 0);
        mob.tickCount = 20_000_000;
        before = ringAngle(model, drone, 0);
        checkStep("long flight", ringAngle(model, drone, 0.5F) - before, 0.025);
        sync("JAMMED", true);
        checkStep("jam", ringAngle(model, drone, 0) - before, 0);
        mob.tickCount += 12;
        checkStep("stop", ringAngle(model, drone, 0.5F) - before, 0);
        sync("JAMMED", false);
        checkStep("resume", ringAngle(model, drone, 0) - before, 0);
        mob = null;
    }

    private static float ringAngle(SecurityDroneRenderer.Model model, SecurityDrone drone, float partial) {
        model.prepareMobModel(drone, 0, 0, partial);
        model.setupAnim(drone, 0, 0, drone.tickCount + partial, 0, 0);
        return model.root().getChild("body").getChild("ring").yRot;
    }

    private static void checkStep(String action, double step, double expected) {
        if (!(Math.abs(Math.IEEEremainder(step - expected, Math.TAU)) < 0.0001)) {
            String msg = action + " " + step + " rad, expected " + expected;
            Singulo.LOGGER.error("MOB_PREVIEW {}", msg);
            ERRORS.add(msg);
        }
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getName().equals(name)) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        throw new NoSuchFieldException(type + " " + name);
    }

    @SuppressWarnings("unchecked")
    private static <T> void sync(String name, T value) throws ReflectiveOperationException {
        var accessor = (EntityDataAccessor<T>) field(mob.getClass(), name).get(null);
        mob.getEntityData().set(accessor, value);
    }

    private static String android(String id, int t) throws ReflectiveOperationException {
        // 歩行の後に各機種の代表攻撃。実際の状態番号と経過tickを同期する。
        int[] seq = switch (id) {
            case "blade_android" -> new int[]{10,12, 11,9, 12,8, 16,7};
            case "whip_android" -> new int[]{20,9, 21,9, 23,14, 24,14};
            case "saber_android" -> new int[]{30,14, 31,8, 32,9, 33,8};
            case "axe_android" -> new int[]{40,11, 41,9, 42,15, 43,12};
            case "bit_android" -> new int[]{50,12, 51,12, 52,10};
            case "gunner_android" -> new int[]{61,16, 62,26, 63,12, 64,12};
            case "katana_android" -> new int[]{70,10, 72,8, 73,8, 71,12};
            case "spark_android" -> new int[]{103,36, 104,18};
            case "shift_android" -> new int[]{114,40};
            case "medic_android" -> new int[]{120,12, 121,14, 122,18, 123,18};
            case "scythe_android" -> new int[]{130,9, 131,9, 137,34};
            default -> throw new IllegalArgumentException(id);
        };
        int state = 0, elapsed = t;
        for (int i = 0, start = 12; i < seq.length; i += 2) {
            if (t >= start && t < start + seq[i + 1]) {
                state = seq[i];
                elapsed = t - start;
            }
            start += seq[i + 1];
        }
        sync("STATE", state);
        field(RuinAndroid.class, "clientStateStart").setInt(mob, mob.tickCount - elapsed);
        if (mob instanceof GunnerAndroid gunner && GunnerAndroid.railOut(state)) {
            gunner.aimAt(target.getBoundingBox().getCenter());
            gunner.aimRail(target);
        }
        if (id.equals("bit_android")) sync("DEPLOYED", t < 12 ? 0 : 4);
        if (id.equals("katana_android")) sync("DRAWN", t >= 22 && t < 46);
        if (id.equals("shift_android")) sync("FORM", t >= 35 && t < 52 ? 2 : t >= 23 && t < 35 ? 1 : 0);
        return state == 0 ? (t < 12 ? "walk" : "idle") : "attack-" + state;
    }

    /** 長期稼働ワールドの支援演出。防具立てを仲間に見立て、送り出し・修理・障壁・鼓舞を撮る。 */
    private static String support(int t) throws ReflectiveOperationException {
        Minecraft.getInstance().level.setGameTime(LONG_WORLD + t);
        String action = android("medic_android", t);
        if (t >= 24) {
            sync("DRONE_TARGET_0", target.getId());
            sync("DRONE_PHASE_0", t < 30 ? MedicAndroid.DRONE_OUT | 6 << 4 : MedicAndroid.DRONE_WORKING);
            sync("DRONE_START_0", LONG_WORLD + (t < 30 ? 24 : 30));
        }
        if (t >= 38) {
            sync("BEAM_TARGET", target.getId());
            sync("BEAM_KIND", MedicAndroid.BEAM_BARRIER);
            sync("BEAM_FLASH", Math.max(0, MedicAndroid.FLASH - (t - 38)));
            sync("BARRIER_TARGET", target.getId());
            sync("BARRIER_LEFT", MedicAndroid.BARRIER_TICKS - (t - 38));
        }
        if (t >= 56) sync("RALLY_AT", LONG_WORLD + 56);
        return action;
    }

    private static String motion(String id, int t) throws ReflectiveOperationException {
        mob.tickCount = 200 + t;
        boolean awakened = id.endsWith(".awakened");
        if (awakened) {
            sync("AWAKENED", true);
            id = id.replace(".awakened", "");
        }
        boolean walk = mob instanceof RuinAndroid && t < 12 || id.equals("containment_hauler") && t < 15;
        mob.walkAnimation.update(walk ? 0.75F : 0, 0.75F);
        var aim = new Vector3f((float) BASE.x, (float) BASE.y + 1, (float) BASE.z + 4);
        if (id.equals(SUPPORT)) return support(t);
        if (mob instanceof RuinAndroid) return android(id, t);
        switch (id) {
            case "security_drone", "security_drone.2", "security_drone.3" -> {
                int tier = id.endsWith(".3") ? 3 : id.endsWith(".2") ? 2 : 1;
                boolean pulse = tier == 3 && t >= 43 && t < 63;
                sync("TIER", tier);
                sync("STATE", t < 15 ? 0 : t < 27 ? 1 : t < 43 ? 2 : pulse ? 3 : 0);
                sync("JAMMED", t >= 63);
                return t >= 63 ? "jammed" : t < 15 ? "orbit" : t < 27 ? "windup" : t < 43 ? "ram" : pulse ? "pulse" : "orbit";
            }
            case "cargo_drone", "cargo_drone.jet", "cargo_drone.gravity" -> {
                sync("KIND", id.endsWith(".gravity") ? 2 : id.endsWith(".jet") ? 1 : 0);
                sync("CRATE", t < 54 ? 1 : 0);
                sync("DOCKED", t < 12);
                return t < 12 ? "docked" : t < 54 ? "transport" : "empty";
            }
            case "echo_sentinel.minion" -> {
                sync("MINION", true);
                sync("STRIKE", t < 12 ? 0 : Math.max(0, 24 - t));
                return t >= 12 && t < 24 ? "strike" : "hover";
            }
            case "echo_sentinel" -> {
                sync("STRIKE", t < 12 ? 0 : Math.max(0, 24 - t));
                sync("LANCE_AT", aim);
                sync("LANCE", t < 30 ? 0 : Math.max(0, 54 - t));
                sync("LANCE_FLASH", t < 54 ? 0 : Math.max(0, 60 - t));
                return t < 12 ? "hover" : t < 30 ? "strike" : "lance";
            }
            case "horizon_warden" -> {
                sync("PHASE", t < 12 ? 1 : awakened ? 3 : 2);
                sync("BEAM_END", aim);
                sync("BEAM_CHARGE", t < 12 ? 0 : Math.max(0, 52 - t));
                sync("BEAM_FLASH", t < 52 ? 0 : Math.max(0, 59 - t));
                return t < 12 ? "hover" : t < 52 ? "charge" : "beam";
            }
            case "gravity_remnant" -> {
                sync("GATHER", t < 12 ? 0 : Math.max(0, 52 - t));
                sync("SHELL", t < 52 ? 8 : 2);
                sync("FLIP", t < 52 ? 0 : 75 - t);
                return t < 12 ? "float" : t < 52 ? "gather" : "flip";
            }
            case "foundry_overseer" -> {
                sync("ARM0_AT", aim);
                sync("ARM0", t < 12 ? 0 : Math.max(0, 66 - t));
                return t < 12 ? "idle" : "arm";
            }
            case "containment_hauler" -> {
                sync("STATE", t < 15 ? 0 : t < 45 ? 1 : 2);
                field(mob.getClass(), "clientStateTicks").setInt(mob, t < 15 ? t : t < 45 ? t - 15 : t - 45);
                return t < 15 ? "walk" : t < 45 ? "windup" : "ram";
            }
            case "hull_repairer" -> {
                sync("STATE", t < 12 ? 0 : t < 38 ? 1 : t < 54 ? 2 : 3);
                sync("SLAM_AT", new Vector3f((float) BASE.x, (float) BASE.y, (float) BASE.z));
                return t < 12 ? "hover" : t < 38 ? "windup" : t < 54 ? "drop" : "grounded";
            }
            case "last_archivist", "last_archivist.wings" -> {
                boolean wings = id.endsWith("wings");
                sync("PHASE", wings ? 3 : 1);
                sync("MOVE", t < 12 ? 0 : wings ? 9 : 6);
                sync("MOVE_TICKS", t < 12 ? 0 : 74 - t);
                if (wings) {
                    // 審判の終盤。床の高さと同じになるようにコンソールを置く。回転角は本体で経過tickから求める。
                    sync("HOME", java.util.Optional.of(CENTER.above(2)));
                    sync("WING_ANGLE", 0F);
                }
                return t < 12 ? "float" : wings ? "wings" : "nova";
            }
            case "nine_tails", "nine_tails.bells" -> {
                boolean bells = id.endsWith("bells");
                sync("PHASE", bells ? 3 : 1);
                sync("TAILS", bells ? 0 : 9);
                sync("ORIGIN", BASE.toVector3f());
                sync("FLOOR", (float) BASE.y);
                sync("AIM", aim);
                var move = bells ? NineTails.Move.BELL_PEAL : NineTails.Move.THRUST;
                sync("MOVE", t < 12 || t >= 12 + move.length ? -1 : move.ordinal());
                sync("MOVE_T", t < 12 || t >= 12 + move.length ? 0 : t - 12);
                return t < 12 || t >= 12 + move.length ? "idle" : move.name();
            }
            case "ergosphere_leviathan", "ergosphere_leviathan.full",
                 "ergosphere_leviathan.skeleton", "ergosphere_leviathan.void" -> {
                boolean wyrm = id.endsWith("void");
                sync("FORM", wyrm ? 3 : id.endsWith("skeleton") ? 2 : 1);
                sync("STATE", t < 12 ? ErgosphereLeviathan.SWIM
                        : t < 52 ? ErgosphereLeviathan.BREATH_CHARGE : ErgosphereLeviathan.BREATH_FIRE);
                int end = 52 + ErgosphereLeviathan.BREATH_FIRE_TICKS + (wyrm ? 12 : 0);
                sync("STATE_TICKS", t < 12 ? 0 : (t < 52 ? 52 : end) - t);
                // 実際のブレスと同じく口の前から床か射程いっぱいまで。通り過ぎた地点を狙わない。
                Vec3 from = ((ErgosphereLeviathan) mob).mouth();
                Vec3 dir = Vec3.directionFromRotation(mob.getXRot(), mob.getYRot());
                double range = dir.y < 0 ? Math.min(ErgosphereLeviathan.BREATH_RANGE, (BASE.y - from.y) / dir.y)
                        : ErgosphereLeviathan.BREATH_RANGE;
                sync("AIM", from.add(dir.scale(range)).toVector3f());
                // 頭の通った経路を用いて、本体のセグメント配置処理を呼ぶ。
                for (String name : List.of("recordTrail", "placeSegments")) {
                    var m = ErgosphereLeviathan.class.getDeclaredMethod(name);
                    m.setAccessible(true);
                    m.invoke(mob);
                }
                return t < 12 ? "swim" : t < 52 ? "charge" : "breath";
            }
            default -> throw new IllegalArgumentException(id);
        }
    }

    // 遊泳から溜めに入ると毎tick減速し、ブレスを吐く間は止まる。
    private static double swimTicks(int t) {
        int elapsed = io.github.genichimaruo.singulo.compat.Legacy.clamp(t - 12, 0, 40);
        return Math.min(t, 12) + (0.03 * elapsed + 0.35 * (1 - Math.pow(0.85, elapsed)) / 0.15) / 0.38;
    }

    private static double height(String id, int t) {
        if (id.startsWith("cargo_drone")) return io.github.genichimaruo.singulo.compat.Legacy.clamp((t - 12) / 16.0, 0, 1) * 0.7;
        if (id.startsWith("security_drone")) return t >= 63 ? Math.max(0, 0.85 - (t - 63) * 0.16) : 0.85 + 0.07 * Math.sin(t * 0.14);
        if (id.startsWith("ergosphere_leviathan")) return 2.6 + Math.sin(swimTicks(t) * 0.12) * 0.3;
        if (id.equals("gravity_remnant") || id.equals("foundry_overseer")) return 0.95;
        if (id.equals("last_archivist.wings")) return 6.5;
        if (id.equals("hull_repairer")) return io.github.genichimaruo.singulo.compat.Legacy.clamp((54 - t) / 16.0, 0, 1) * 1.35;
        return 0;
    }

    private static void place(String id, int t, int view) {
        id = id.replace(".awakened", "").replace(".minion", "");
        double y = height(id, t);
        double z = mob instanceof RuinAndroid ? Math.min(0, (t - 12) * 0.042)
                : id.startsWith("ergosphere_leviathan") ? swimTicks(t) * 0.38
                : id.startsWith("security_drone") ? io.github.genichimaruo.singulo.compat.Legacy.clamp((t - 27) / 16.0, 0, 1) * 1.1 - 0.55
                : id.equals("containment_hauler") ? io.github.genichimaruo.singulo.compat.Legacy.clamp((t - 45) / 22.0, 0, 1) * 1.5 - 0.75 : 0;
        boolean leviathan = id.startsWith("ergosphere_leviathan");
        float pitch = leviathan ? io.github.genichimaruo.singulo.compat.Legacy.clamp(t - 12, 0, 12) : 0;
        mob.moveTo(BASE.x + (leviathan ? Math.sin(swimTicks(t) * 0.12) * 1.3 : 0), BASE.y + y, BASE.z + z, 0, pitch);
        mob.yBodyRotO = mob.yBodyRot = mob.yHeadRotO = mob.yHeadRot = 0;
        mob.setOnGround(y == 0);
        mob.setOldPosAndRot();
        if (id.startsWith("cargo_drone")) {
            mob.yo = BASE.y + height(id, Math.max(0, t - 1));
            mob.zo = mob.getZ() - (t >= 12 && t < 54 ? 0.21 : 0);
        }
        double cy = switch (id) {
            case SUPPORT -> 1.25;
            case "nine_tails" -> 1.9;
            case "horizon_warden" -> 1.8;
            case "last_archivist" -> 2.05;
            case "last_archivist.wings" -> 6.5;
            case "ergosphere_leviathan", "ergosphere_leviathan.full", "ergosphere_leviathan.skeleton", "ergosphere_leviathan.void" -> 3.7;
            case "cargo_drone", "cargo_drone.jet", "cargo_drone.gravity" -> 0.94;
            case "hull_repairer" -> 1.4;
            case "security_drone", "security_drone.2", "security_drone.3" -> 0.89;
            default -> mob.getBbHeight() * 0.54 + y;
        };
        double distance = switch (id) {
            case SUPPORT -> 5.5;
            case "nine_tails" -> 8.1;
            case "nine_tails.bells" -> 4.7;
            case "last_archivist" -> 10;
            case "last_archivist.wings" -> view == 3 ? 7 : 10; // ドーム内から見る。外側では終焉の暗幕に隠れる。
            case "ergosphere_leviathan" -> 7.5;
            case "ergosphere_leviathan.full", "ergosphere_leviathan.skeleton", "ergosphere_leviathan.void" -> 32;
            case "cargo_drone", "cargo_drone.jet", "cargo_drone.gravity" -> 3.25;
            case "security_drone", "security_drone.2", "security_drone.3" -> 2.75;
            case "horizon_warden", "foundry_overseer" -> 6.8;
            case "echo_sentinel", "hull_repairer" -> 4.7;
            case "containment_hauler", "gravity_remnant" -> 5.3;
            default -> 3.65;
        };
        double az = Math.toRadians(AZIMUTH[view]), el = Math.toRadians(ELEVATION[view]);
        double dx = distance * Math.sin(az) * Math.cos(el), dz = distance * Math.cos(az) * Math.cos(el);
        double centerZ = leviathan ? mob.getZ() - (id.contains(".") ? 10 : 0) : BASE.z;
        if (id.equals(SUPPORT)) {
            dx += 0.7;
            centerZ += 0.7;
        }
        camera.moveTo((leviathan && !id.contains(".") ? mob.getX() : BASE.x) + dx, BASE.y + cy + distance * Math.sin(el) - camera.getEyeHeight(), centerZ + dz,
                (float) (180 - AZIMUTH[view]), (float) ELEVATION[view]);
        camera.setYHeadRot(camera.getYRot());
        camera.setOldPosAndRot();
    }

    private static String state;
    @SubscribeEvent
    public static void before(TickEvent.RenderTickEvent event) throws Exception {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        capture = false;
        if (camera == null || mc.screen != null || mc.getOverlay() != null || mc.level == null) return;
        if (shot >= SUBJECTS.size() * VIEWS.length * FRAMES) {
            if (!ERRORS.isEmpty()) throw new AssertionError(ERRORS);
            Singulo.LOGGER.info("MOB_PREVIEW PASS {} frames", shot);
            mc.stop();
            camera = null;
            return;
        }
        int frame = shot % FRAMES, view = (shot / FRAMES) % VIEWS.length;
        String id = SUBJECTS.get(shot / (FRAMES * VIEWS.length));
        if (mob == null) {
            mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(Singulo.id(id.split("\\.")[0])).create(mc.level);
            mob.setNoGravity(true);
            mob.noPhysics = true;
            place(id, 0, view);
            mc.level.addEntity(mob);
            if (id.equals(SUPPORT)) {
                savedTime = mc.level.getGameTime();
                target = new ArmorStand(mc.level, BASE.x + 1.4, BASE.y, BASE.z + 1.4);
                target.setNoGravity(true);
                target.setOldPosAndRot();
                mc.level.addEntity(target);
            }
            folder = OUT.resolve(id).resolve(VIEWS[view]);
            Files.createDirectories(folder);
            settle = 2;
            Singulo.LOGGER.info("MOB_PREVIEW {} {}", id, VIEWS[view]);
        }
        int t = frame * 3;
        place(id, t, view);
        state = motion(id, t);
        capture = settle-- <= 0;
    }

    @SubscribeEvent
    public static void after(TickEvent.RenderTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END) return;
        if (!capture) return;
        capture = false;
        var mc = Minecraft.getInstance();
        int frame = shot % FRAMES, view = (shot / FRAMES) % VIEWS.length;
        String id = SUBJECTS.get(shot / (FRAMES * VIEWS.length));
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(folder.resolve(String.format(Locale.ROOT, "%02d.png", frame)));
        }
        Files.writeString(OUT.resolve("frames.csv"), id + "," + VIEWS[view] + "," + frame + "," + (frame * 3) + ","
                + state + "," + AZIMUTH[view] + "," + ELEVATION[view] + "\n", StandardOpenOption.APPEND);
        if (++shot % FRAMES == 0) {
            if (id.equals(SUPPORT)) {
                mc.level.removeEntity(target.getId(), Entity.RemovalReason.DISCARDED);
                mc.level.setGameTime(savedTime);
            }
            mc.level.removeEntity(mob.getId(), Entity.RemovalReason.DISCARDED);
            mob = null;
        }
    }
}
