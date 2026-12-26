package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlockEntity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** 充電中の連続する 1/8 tick の間に、輪の頂点が飛んだり全体が止まったりしないことを確かめる。 */
final class ChargeMotion implements VertexConsumer {
    private final List<Vec3> points = new ArrayList<>();

    private boolean checkNormals;
    private int outward;
    private int minSky = Integer.MAX_VALUE;

    /** 晴天の屋外でスプール・押し板・液体が制御卓内の暗さを引き継いでいないことを頂点から確かめる。 */
    static boolean checkChamberLight(CosmicChamberBlockEntity be) {
        var level = be.getLevel();
        var pos = be.getBlockPos();
        var center = be.kind() == CosmicChamberBlockEntity.SPINDLE
                ? pos.relative(be.back(), 12).above(3) : pos.relative(be.back(), 3).above(4);
        int controller = LevelRenderer.getLightColor(level, pos);
        int expected = LightTexture.sky(LevelRenderer.getLightColor(level, center));
        var body = new ChargeMotion();
        var effects = new ChargeMotion();
        var material = be.kind() == CosmicChamberBlockEntity.RESERVOIR
                ? RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS) : RenderType.entitySolid(FxDraw.WHITE);
        var renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
        renderer.render(be, 0.375F, new PoseStack(), type -> type == material ? body : effects, controller, 0);
        Singulo.LOGGER.info("SINGULO_DYNAMIC light {} controller={} center={} minSky={}",
                DynamicReview.name, LightTexture.sky(controller), expected, body.minSky);
        return expected > 0 && body.minSky == expected;
    }

    /** 側面16枚と上下の扇形32枚。頂点の順序から求めた向きと指定法線を実描画の座標で比較する。 */
    static boolean checkCylinder(BlockEntity be) {
        var body = new ChargeMotion();
        body.checkNormals = true;
        var effects = new ChargeMotion();
        var renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
        var solid = RenderType.entitySolid(Singulo.id("textures/misc/white.png"));
        renderer.render(be, 0.375F, new PoseStack(), type -> type == solid ? body : effects, LightTexture.FULL_BRIGHT, 0);
        Singulo.LOGGER.info("SINGULO_DYNAMIC cylinder outward={} vertices={}", body.outward, body.points.size());
        return body.points.size() == 48 * 4 && body.outward == 48;
    }

    private static List<Vec3> sample(BlockEntity be, float partial) {
        var probe = new ChargeMotion();
        var renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
        renderer.render(be, partial, new PoseStack(), type -> probe, LightTexture.FULL_BRIGHT, 0);
        return probe.points;
    }

    /** 長時間稼働したワールドでも、防衛装置の描画時刻に 1/8 tick が残るか。 */
    static boolean checkClock(ClientLevel level, BlockEntity be, String clock) throws Exception {
        long saved = level.getGameTime();
        var field = DynamicReview.field(be, clock);
        double previous = field.getDouble(be);
        try {
            level.setGameTime(24_000_000L);
            DynamicReview.configure();
            sample(be, .25F);
            double first = field.getDouble(be);
            sample(be, .375F);
            double delta = field.getDouble(be) - first;
            boolean ok = delta == .125;
            if (be instanceof BlackHoleChargeBlockEntity) {
                var charge = new BlackHoleChargeBlockEntity(be.getBlockPos(), be.getBlockState());
                float last = charge.spin(0, 45);
                // 外輪と内輪が、それぞれ二軸とも折り返しで跳ばないこと。
                for (int i = 1; i <= 401; i++) {
                    float spin = charge.spin(i, 45);
                    for (double axis : new double[]{1, 0.7, -1.6, -1.12}) {
                        double error = (spin - last - 45) * axis / 360;
                        if (Math.abs(error - Math.round(error)) > 1e-6) ok = false;
                    }
                    last = spin;
                }
            }
            Singulo.LOGGER.info("SINGULO_DYNAMIC clock {} delta={} ok={}", DynamicReview.name, delta, ok);
            return ok;
        } finally {
            level.setGameTime(saved);
            field.setDouble(be, previous);
            DynamicReview.configure();
        }
    }

    static boolean check(ClientLevel level, BlockEntity be, String start) throws Exception {
        long saved = level.getGameTime();
        try {
            boolean ok = true;
            for (long base : new long[]{24_000, 24_000_000}) {
                level.setGameTime(base + 17);
                DynamicReview.values(be, start, base);
                var a = sample(be, .25F);
                var b = sample(be, .375F);
                if (a.size() < 100 || a.size() != b.size()) throw new IllegalStateException("頂点数 " + a.size() + "/" + b.size());
                var shifts = new ArrayList<Double>();
                for (int i = 0; i < a.size(); i++) shifts.add(a.get(i).distanceTo(b.get(i)));
                Collections.sort(shifts);
                // 光の粒など循環の境目で戻るものを除いて、輪の移動量を調べる。
                double p95 = shifts.get(shifts.size() * 95 / 100);
                Singulo.LOGGER.info("SINGULO_DYNAMIC motion {} base={} vertices={} p95={}", be.getType(), base, a.size(), p95);
                if (p95 < .0001 || p95 > .08) ok = false;
            }
            if (be instanceof ShieldTowerBlockEntity) ok &= toggleShield(level, be);
            return ok;
        } finally {
            level.setGameTime(saved);
        }
    }

    /** 充電の中断、再開、稼働中の段階変更、展開後の停止で結晶と輪の位相を引き継ぐ。 */
    private static boolean toggleShield(ClientLevel level, BlockEntity be) {
        var tower = new ShieldTowerBlockEntity(be.getBlockPos(), be.getBlockState());
        tower.setLevel(level);
        boolean ok = true;
        for (var step : new int[][]{{0, 1}, {17, 0}, {33, 1}, {55, 5}, {96, 0}}) {
            level.setGameTime(24_000_017L + step[0]);
            double before = tower.activeTicks(0);
            float phase = tower.chargeTurns(0);
            var tag = new CompoundTag();
            tag.putInt("protection", step[1]);
            tower.loadCustomOnly(tag, level.registryAccess());
            double delta = tower.chargeTurns(0) - phase;
            if (before != tower.activeTicks(0) || Math.abs(delta - Math.round(delta)) > 1e-6) ok = false;
        }
        ok &= tower.activeTicks(0) == 80;
        Singulo.LOGGER.info("SINGULO_DYNAMIC shield-toggle {} activeTicks={}", ok, tower.activeTicks(0));
        return ok;
    }

    @Override public VertexConsumer addVertex(float x, float y, float z) { points.add(new Vec3(x, y, z)); return this; }
    @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
    @Override public VertexConsumer setUv(float u, float v) { return this; }
    @Override public VertexConsumer setUv1(int u, int v) { return this; }
    @Override public VertexConsumer setUv2(int u, int v) { minSky = Math.min(minSky, v >> 4); return this; }
    @Override public VertexConsumer setNormal(float x, float y, float z) {
        int n = points.size();
        if (checkNormals && n % 4 == 3) {
            Vec3 a = points.get(n - 3);
            Vec3 normal = points.get(n - 2).subtract(a).cross(points.get(n - 1).subtract(a));
            if (normal.dot(new Vec3(x, y, z)) > 0) outward++;
        }
        return this;
    }
}
