package io.github.genichimaruo.singulo.trailer;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 紹介動画の撮影の進行役。場面を建ててカメラを置き、再生でカメラを道筋どおりに動かす。録画は OBS などで行う。
 *
 * <ul>
 *   <li>F7 / F8: 前 / 次の場面を建てる。F9: 今の場面のカメラを最初から再生する</li>
 *   <li>/trailer list・go &lt;場面&gt;・play・free・anchor</li>
 *   <li>/trailer key [秒]・custom・clear: 自分で節を打って道筋を作る（ログに貼り付け用の行を出す）</li>
 * </ul>
 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class TrailerDirector {
    /** 場面どうしの間隔（ブロック）。広い場面でも隣と重ならないように。 */
    static final int SPACING = 4096;

    static final KeyMapping PREV = key("prev", GLFW.GLFW_KEY_F7);
    static final KeyMapping NEXT = key("next", GLFW.GLFW_KEY_F8);
    static final KeyMapping PLAY = key("play", GLFW.GLFW_KEY_F9);

    private static int index = -1;
    private static BlockPos origin;
    /** カメラを動かしている場面（クライアント）。 */
    private static Shot shot;
    private static boolean holding;
    private static boolean playing;
    private static boolean announcedEnd;
    private static long startNanos;
    /** ゲームの tick で進めるか（撮影用）と、再生を始めてからのクライアントの tick。 */
    private static boolean gameClock;
    private static int clockTicks;
    /** 直前のフレームで使ったカメラの時刻（秒）。 */
    private static double lastTime;
    /** 撮影係が次に書くフレームの番号（撮っていないときは -1）。 */
    static volatile int lockedFrame = -1;
    /** 直前のフレームのゲームの時刻（秒。カメラを刻む前）。 */
    private static double lastClock;
    /** 手で打った節。 */
    private static final List<CameraPath.Key> custom = new ArrayList<>();
    /** サーバーで面倒を見ている場面と、建ててからの tick。 */
    private static volatile Shot serverShot;
    private static int serverTicks;
    /**
     * 拠点（base_*）の場面は、どれも同じ拠点の別の所を撮るので、一度だけ平らにして建て、同じ場所で使い回す
     * （TrailerBase.build が同じ場所なら建てた物を返す）。サーバーのスレッドだけが触る。
     */
    private static BlockPos sharedBase;
    private static BlockPos pitSite;
    /** 最後に建てた場面が、建ててあった拠点を使い回したか（待ち時間を短くできる）。 */
    private static volatile boolean reused;

    private TrailerDirector() { }

    private static KeyMapping key(String name, int glfw) {
        return new KeyMapping("key.singulo.trailer_" + name, InputConstants.Type.KEYSYM, glfw, "key.categories.singulo_trailer");
    }

    @SubscribeEvent
    static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(PREV);
        event.register(NEXT);
        event.register(PLAY);
    }

    // ------------------------------------------------------------------ コマンド

    @SubscribeEvent
    static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("trailer")
                .then(Commands.literal("list").executes(c -> list()))
                .then(Commands.literal("go").then(Commands.argument("scene", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(TrailerScenes.ALL.stream().map(TrailerScenes.Scene::id), b))
                        .executes(c -> go(StringArgumentType.getString(c, "scene")))))
                .then(Commands.literal("next").executes(c -> step(1)))
                .then(Commands.literal("prev").executes(c -> step(-1)))
                .then(Commands.literal("play").executes(c -> play()))
                .then(Commands.literal("free").executes(c -> free()))
                .then(Commands.literal("anchor").executes(c -> anchor()))
                .then(Commands.literal("key").executes(c -> key(3))
                        .then(Commands.argument("seconds", DoubleArgumentType.doubleArg(0.1, 120))
                                .executes(c -> key(DoubleArgumentType.getDouble(c, "seconds")))))
                .then(Commands.literal("custom").executes(c -> custom()))
                .then(Commands.literal("clear").executes(c -> {
                    custom.clear();
                    say("手で打った節を消しました。");
                    return 1;
                })));
    }

    private static int list() {
        for (int i = 0; i < TrailerScenes.ALL.size(); i++) {
            TrailerScenes.Scene s = TrailerScenes.ALL.get(i);
            say((i == index ? "> " : "  ") + (i + 1) + ". " + s.id() + " — " + s.note());
        }
        return 1;
    }

    private static int step(int delta) {
        int n = TrailerScenes.ALL.size();
        int next = index < 0 ? (delta > 0 ? 0 : n - 1) : Math.floorMod(index + delta, n);
        return go(TrailerScenes.ALL.get(next).id());
    }

    static int go(String id) {
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            say("シングルプレイのワールドで使ってください。");
            return 0;
        }
        int i = -1;
        for (int k = 0; k < TrailerScenes.ALL.size(); k++) {
            if (TrailerScenes.ALL.get(k).id().equals(id)) {
                i = k;
            }
        }
        if (i < 0) {
            say("その場面はありません: " + id);
            return 0;
        }
        TrailerScenes.Scene scene = TrailerScenes.ALL.get(i);
        BlockPos base = loadAnchor(mc);
        if (base == null) {
            base = saveAnchor(mc, mc.player.blockPosition());
            say("ここを撮影の基準点にしました: " + base.toShortString());
        }
        BlockPos anchor = base;
        int chosen = i;
        UUID uuid = mc.player.getUUID();
        shot = null;
        holding = false;
        playing = false;
        failed = false;
        say("建てています: " + scene.id());
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player == null) {
                return;
            }
            ServerLevel level = server.overworld();
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.setDayTime(scene.dayTime());
            mc.execute(() -> mc.options.cloudStatus().set(scene.clouds() ? net.minecraft.client.CloudStatus.FANCY : net.minecraft.client.CloudStatus.OFF));
            level.setWeatherParameters(24000, 0, false, false);
            player.setGameMode(GameType.SPECTATOR);
            boolean shared = scene.id().startsWith("base_");
            boolean reuse = shared && sharedBase != null;
            // 同じ山並みの前で建設段階だけを変える。単独の撮り直しでも同じ位置を選ぶ。
            boolean pit = Mv2Scenes.isPit(scene.id());
            int site = pit ? 1 : shared ? firstBase() : chosen;
            BlockPos at = reuse ? sharedBase : pit && pitSite != null ? pitSite
                    : TrailerStage.chooseSite(level, anchor.getX() + site * SPACING, anchor.getZ(), pit ? 56 : scene.radius());
            if (pit) pitSite = at;
            player.teleportTo(level, at.getX() + 0.5, at.getY() + 12, at.getZ() + 24.5, 180, 15);
            serverShot = null;
            Shot built;
            try {
                TrailerStage stage = new TrailerStage(level, player, at);
                if (!reuse) {
                    stage.flatten(scene.radius(), scene.height());
                }
                built = scene.prepare().apply(stage);
                if (shared) {
                    sharedBase = at;
                }
            } catch (RuntimeException ex) {
                Singulo.LOGGER.error("Trailer scene {} failed", scene.id(), ex);
                failed = true;
                mc.execute(() -> say("建てられませんでした: " + ex));
                return;
            }
            reused = reuse;
            serverTicks = 0;
            serverOrigin = at;
            itemsCleared = 0;
            clearVanillaMobs(level, at);
            clearDroppedItems(level, at);
            serverShot = built;
            CameraPath.Pose start = built.path().sample(0);
            player.teleportTo(level, start.eye().x, start.eye().y - player.getEyeHeight(), start.eye().z, start.yaw(), start.pitch());
            mc.execute(() -> {
                index = chosen;
                origin = at;
                shot = built;
                holding = true;
                playing = false;
                mc.options.hideGui = true;
                say((chosen + 1) + ". " + scene.id() + " を建てました。F9 で再生（" + String.format(Locale.ROOT, "%.0f", built.path().duration()) + "秒）。");
            });
        });
        return 1;
    }

    private static int play() {
        return play(false);
    }

    /** 再生を始める。gameClock なら、実時間でなくゲームの tick でカメラを進める（遅くした tick での撮影用）。 */
    static int play(boolean gameClock) {
        Minecraft mc = Minecraft.getInstance();
        Shot current = shot;
        var server = mc.getSingleplayerServer();
        if (current == null || server == null) {
            say("先に場面を建ててください（F8 か /trailer go）。");
            return 0;
        }
        holding = true;
        playing = true;
        announcedEnd = false;
        startNanos = System.nanoTime();
        TrailerDirector.gameClock = gameClock;
        clockTicks = 0;
        mc.options.hideGui = true;
        server.execute(current.onPlay());
        return 1;
    }

    private static int free() {
        holding = false;
        playing = false;
        Minecraft.getInstance().options.hideGui = false;
        say("カメラを手放しました。F9 か /trailer play で戻ります。");
        return 1;
    }

    private static int anchor() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        BlockPos at = saveAnchor(mc, mc.player.blockPosition());
        say("撮影の基準点: " + at.toShortString() + "。場面は東へ " + SPACING + " ブロックずつ並びます。");
        return 1;
    }

    // ------------------------------------------------------------------ 手で道筋を作る

    private static int key(double seconds) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = eye.add(mc.player.getLookAngle().scale(16));
        double t = custom.isEmpty() ? 0 : custom.get(custom.size() - 1).t() + seconds;
        custom.add(new CameraPath.Key(t, eye, look));
        String line = origin == null
                ? String.format(Locale.ROOT, ".at(%.1f, new Vec3(%.2f, %.2f, %.2f), new Vec3(%.2f, %.2f, %.2f))",
                        t, eye.x, eye.y, eye.z, look.x, look.y, look.z)
                : String.format(Locale.ROOT, ".at(%.1f, s.at(%.2f, %.2f, %.2f), s.at(%.2f, %.2f, %.2f))", t,
                        eye.x - origin.getX() - 0.5, eye.y - origin.getY(), eye.z - origin.getZ() - 0.5,
                        look.x - origin.getX() - 0.5, look.y - origin.getY(), look.z - origin.getZ() - 0.5);
        Singulo.LOGGER.info("SINGULO_TRAILER_KEY {}", line);
        say("節 " + custom.size() + "（" + String.format(Locale.ROOT, "%.1f", t) + "秒）を打ちました。/trailer custom で確認。");
        return 1;
    }

    private static int custom() {
        if (custom.size() < 2) {
            say("節を2つ以上打ってください（/trailer free で動き、/trailer key）。");
            return 0;
        }
        CameraPath.Builder b = CameraPath.builder();
        for (CameraPath.Key k : custom) {
            b.at(k.t(), k.eye(), k.look());
        }
        Shot base = shot;
        shot = base == null ? new Shot(b.build()) : new Shot(b.build(), base.upkeep(), base.onPlay());
        holding = true;
        playing = false;
        Minecraft.getInstance().options.hideGui = true;
        say("手で打った道筋に切り替えました。F9 で再生。");
        return 1;
    }

    // ------------------------------------------------------------------ 毎フレーム・毎 tick

    @SubscribeEvent
    static void frame(RenderFrameEvent.Pre event) {
        apply();
        if (holding && playing) Mv2Raid.frame();
    }

    @SubscribeEvent
    static void clientTick(ClientTickEvent.Post event) {
        while (PREV.consumeClick()) {
            step(-1);
        }
        while (NEXT.consumeClick()) {
            step(1);
        }
        while (PLAY.consumeClick()) {
            play();
        }
        Minecraft mc = Minecraft.getInstance();
        if (playing && gameClock && mc.level != null && !mc.isPaused()) {
            clockTicks++;
        }
        apply();
    }

    // ------------------------------------------------------------------ 撮影係（TrailerRecorder）から使う

    /** 場面を建て終え、カメラが始めの位置にあるか。 */
    /** 最後に建てようとした場面が建たなかった（自動撮影では飛ばす）。 */
    static volatile boolean failed;

    static boolean failed() {
        return failed;
    }

    static boolean ready() {
        return shot != null && holding;
    }

    static boolean playing() {
        return playing;
    }

    /** 直前のフレームのカメラの時刻と、道筋の長さ（秒）。 */
    static double time() {
        return lastTime;
    }

    /** 再生を始めてからのクライアントの tick の数。 */
    static int clientTicks() {
        return clockTicks;
    }

    static double clock() {
        return lastClock;
    }

    static double duration() {
        Shot current = shot;
        return current == null ? 0 : current.path().duration();
    }

    /** 建ててから撮り始めるまで待つ tick（場面の warm。ふつうの速さの tick で数える）。 */
    static int warmTicks() {
        int i = index;
        double warm = i < 0 || i >= TrailerScenes.ALL.size() ? 5 : TrailerScenes.ALL.get(i).warm();
        // 使い回した拠点では、アンドロイドはもう働いている。カメラの所のチャンクが描き終わるのを待つだけ
        return (int) Math.round((reused ? Math.min(warm, 3) : warm) * 20);
    }

    /** 拠点の場面のうちいちばん前の番号（拠点を建てる場所）。 */
    private static int firstBase() {
        for (int k = 0; k < TrailerScenes.ALL.size(); k++) {
            if (TrailerScenes.ALL.get(k).id().startsWith("base_")) {
                return k;
            }
        }
        return 0;
    }

    /** 再生をやめる（カメラは今の位置で止まる）。 */
    static void stopPlaying() {
        playing = false;
        shot = null;
        holding = false;
        serverShot = null;
    }

    @SubscribeEvent
    public static void lens(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov event) {
        if (holding && shot != null && index >= 0 && index < TrailerScenes.ALL.size() && event.usedConfiguredFov()) {
            Mv2Garden.lens(TrailerScenes.ALL.get(index).id(), lastTime, event);
        }
    }

    private static void apply() {
        Minecraft mc = Minecraft.getInstance();
        Shot current = shot;
        var player = mc.player;
        if (!holding || current == null || player == null) {
            return;
        }
        double t;
        if (!playing) {
            t = 0;
        } else if (gameClock) {
            t = (clockTicks + mc.getTimer().getGameTimeDeltaPartialTick(true)) / 20.0;
        } else {
            t = (System.nanoTime() - startNanos) / 1e9;
        }
        lastClock = t;
        int locked = lockedFrame;
        if (playing && locked >= 0) {
            // 撮影中は、カメラを次に書くフレームの時刻（1/60 秒の刻み）にぴったり置く（TrailerClock で世界も同じ刻み）
            t = locked / 60.0;
        }
        lastTime = t;
        if (playing && t >= current.path().duration() && !announcedEnd) {
            announcedEnd = true;
            Singulo.LOGGER.info("SINGULO_TRAILER_END {}", index);
        }
        CameraPath.Pose pose = current.path().sample(t);
        double x = pose.eye().x, y = pose.eye().y - player.getEyeHeight(), z = pose.eye().z;
        player.setPos(x, y, z);
        player.xo = player.xOld = x;
        player.yo = player.yOld = y;
        player.zo = player.zOld = z;
        player.setDeltaMovement(Vec3.ZERO);
        player.setYRot(pose.yaw());
        player.setXRot(pose.pitch());
        player.yRotO = pose.yaw();
        player.xRotO = pose.pitch();
        player.setYHeadRot(pose.yaw());
        player.yHeadRotO = pose.yaw();
        mc.getToasts().clear();
    }

    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        Shot current = serverShot;
        if (current == null) {
            return;
        }
        BlockPos at = serverOrigin;
        if (at != null && serverTicks % 20 == 0) {
            clearVanillaMobs(event.getServer().overworld(), at);
        }
        if (at != null) {
            clearDroppedItems(event.getServer().overworld(), at);
        }
        try {
            current.upkeep().accept(serverTicks++);
        } catch (RuntimeException ex) {
            Singulo.LOGGER.error("Trailer upkeep failed", ex);
            serverShot = null;
        }
    }

    /** 場面の上で撮影している間のサーバー側の基準（場面を建てたときに決まる）。 */
    private static volatile BlockPos serverOrigin;

    /**
     * 場面のまわり（水平 192 ブロック）のバニラの生き物（豚・羊・コウモリ・魚・敵など）を消す。湧きの gamerule を
     * 止めても、チャンクを作ったときに動物が置かれるため。アンドロイド・ボス・襲撃の部隊など、このmodの実体は残す。
     */
    private static int itemsCleared;

    /** 床に落ちたアイテム（建てたときに壊れたブロックの落とし物など）を毎 tick 片づける。映り込まないように。 */
    private static void clearDroppedItems(ServerLevel level, BlockPos at) {
        var box = new net.minecraft.world.phys.AABB(at).inflate(192, 96, 192);
        var items = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box, e -> true);
        for (var item : items) {
            item.discard();
        }
        if (!items.isEmpty()) {
            itemsCleared += items.size();
            if (serverTicks < 2 || serverTicks % 400 == 0) {
                Singulo.LOGGER.info("Trailer: cleared {} dropped items so far (tick {})", itemsCleared, serverTicks);
            }
        }
    }

    private static void clearVanillaMobs(ServerLevel level, BlockPos at) {
        var box = new net.minecraft.world.phys.AABB(at).inflate(192, 96, 192);
        for (var mob : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, box,
                m -> "minecraft".equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getNamespace()))) {
            mob.discard();
        }
    }

    @SubscribeEvent
    static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
        shot = null;
        serverShot = null;
        holding = false;
        playing = false;
        index = -1;
        origin = null;
        custom.clear();
        sharedBase = null;
        pitSite = null;
        TrailerBase.forget();
    }

    // ------------------------------------------------------------------ 基準点

    private static Path anchorFile(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve("trailer-anchor.txt");
    }

    private static BlockPos loadAnchor(Minecraft mc) {
        try {
            Path file = anchorFile(mc);
            if (!Files.exists(file)) {
                return null;
            }
            String[] p = Files.readString(file).trim().split("\\s+");
            return new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    private static BlockPos saveAnchor(Minecraft mc, BlockPos at) {
        try {
            Files.writeString(anchorFile(mc), at.getX() + " " + at.getY() + " " + at.getZ());
        } catch (IOException ex) {
            Singulo.LOGGER.warn("Could not save the trailer anchor", ex);
        }
        return at;
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal(text), false);
        }
        Singulo.LOGGER.info("SINGULO_TRAILER {}", text);
    }
}
