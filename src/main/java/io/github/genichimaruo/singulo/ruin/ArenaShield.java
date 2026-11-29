package io.github.genichimaruo.singulo.ruin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;

/**
 * ボス部屋を包む力場（球か円筒）。張られている間は、中のプレイヤーは外へ出られず、外のプレイヤーは中へ入れない。
 * 歩いて越えようとしたときの押し戻しは張った番人が毎 tick 行い（{@link LastArchivist}・{@link ArenaHold}）、ここではエンダーパールと
 * コーラスフルーツで力場を飛び越えるのを止める。創造・観戦モードとコマンドでの移動は止めない。
 * <p>
 * 張っている間は、守っているブロック（球は床、円筒は床と壁）を壊せない（プレイヤーも爆発も）。
 */
public final class ArenaShield {
    /** 張っている力場（張った番人の UUID → 力場）。 */
    private static final Map<UUID, Field> ACTIVE = new ConcurrentHashMap<>();

    /** 力場の形。 */
    public sealed interface Field permits Sphere, Cylinder {
        ResourceKey<Level> dimension();

        boolean inside(Vec3 p);

        /** 守っている（壊せない）ブロックか。 */
        boolean guards(net.minecraft.core.BlockPos pos);
    }

    public record Sphere(ResourceKey<Level> dimension, Vec3 center, double radius, int floorY, double floorRadius) implements Field {
        @Override
        public boolean inside(Vec3 p) {
            return p.distanceToSqr(center) < radius * radius;
        }

        /** 守っている床のブロックか。 */
        @Override
        public boolean guards(net.minecraft.core.BlockPos pos) {
            double dx = pos.getX() + 0.5 - center.x;
            double dz = pos.getZ() + 0.5 - center.z;
            return pos.getY() == floorY && dx * dx + dz * dz <= floorRadius * floorRadius;
        }
    }

    /**
     * 円筒の力場。base は床の上面の中心（床のブロックは base.y − 1 の段）。中は半径 radius・床から height まで。
     * 守るのは床（半径 + {@link #WALL} まで）と、壁（半径 − 0.5 から + {@link #WALL} の輪。床から天井の上まで）。
     */
    public record Cylinder(ResourceKey<Level> dimension, Vec3 base, double radius, double height) implements Field {
        /** 守る壁の厚さ（半径の外へ）。 */
        public static final double WALL = 2.5;

        @Override
        public boolean inside(Vec3 p) {
            double dx = p.x - base.x, dz = p.z - base.z;
            return dx * dx + dz * dz < radius * radius && p.y >= base.y - 1 && p.y < base.y + height;
        }

        @Override
        public boolean guards(net.minecraft.core.BlockPos pos) {
            double dx = pos.getX() + 0.5 - base.x, dz = pos.getZ() + 0.5 - base.z;
            double d2 = dx * dx + dz * dz;
            double outer = radius + WALL;
            if (d2 > outer * outer) {
                return false;
            }
            int floor = net.minecraft.util.Mth.floor(base.y) - 1;
            if (pos.getY() == floor) {
                return true;
            }
            double inner = radius - 0.5;
            return pos.getY() > floor && pos.getY() <= base.y + height + 1 && d2 >= inner * inner;
        }
    }

    private ArenaShield() {}

    public static void forgetLevel(Level level) {
        ACTIVE.values().removeIf(s -> s.dimension() == level.dimension());
    }

    public static void raise(UUID owner, Level level, Vec3 center, double radius, int floorY, double floorRadius) {
        ACTIVE.put(owner, new Sphere(level.dimension(), center, radius, floorY, floorRadius));
    }

    /** 円筒の力場を張る（{@link Cylinder}）。 */
    public static void raiseCylinder(UUID owner, Level level, Vec3 base, double radius, double height) {
        ACTIVE.put(owner, new Cylinder(level.dimension(), base, radius, height));
    }

    public static void lower(UUID owner) {
        ACTIVE.remove(owner);
    }

    public static boolean active(UUID owner) {
        return ACTIVE.containsKey(owner);
    }

    /** 力場に縛られないプレイヤー（創造・観戦モード）。 */
    public static boolean exempt(Entity e) {
        return !(e instanceof Player p) || p.isCreative() || p.isSpectator();
    }

    /** from から to への移動が、どれかの力場を越えるか。 */
    public static boolean crosses(Level level, Vec3 from, Vec3 to) {
        for (Field s : ACTIVE.values()) {
            if (s.dimension() == level.dimension() && s.inside(from) != s.inside(to)) {
                return true;
            }
        }
        return false;
    }

    /** 張っている力場のどれかが守っているブロック（床・円筒の壁）か。 */
    public static boolean protectedFloor(Level level, net.minecraft.core.BlockPos pos) {
        for (Field s : ACTIVE.values()) {
            if (s.dimension() == level.dimension() && s.guards(pos)) {
                return true;
            }
        }
        return false;
    }

    /** 守っているブロックは、プレイヤーには壊せない（創造モードは除く）。 */
    public static void onBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (!ACTIVE.isEmpty() && event.getLevel() instanceof Level level && protectedFloor(level, event.getPos())
                && (event.getPlayer() == null || !event.getPlayer().isCreative())) {
            event.setCanceled(true);
        }
    }

    /** 守っているブロックは、爆発でも壊れない。 */
    public static void onExplosion(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate event) {
        if (!ACTIVE.isEmpty()) {
            event.getAffectedBlocks().removeIf(pos -> protectedFloor(event.getLevel(), pos));
        }
    }

    /** エンダーパール・コーラスフルーツなどで力場を飛び越えるのを止める（コマンドでの移動は止めない）。 */
    public static void onTeleport(EntityTeleportEvent event) {
        if (event instanceof EntityTeleportEvent.TeleportCommand || event instanceof EntityTeleportEvent.SpreadPlayersCommand) {
            return;
        }
        Entity e = event.getEntity();
        if (exempt(e) || ACTIVE.isEmpty()) {
            return;
        }
        Vec3 from = e.position().add(0, e.getBbHeight() / 2, 0);
        Vec3 to = event.getTarget().add(0, e.getBbHeight() / 2, 0);
        if (crosses(e.level(), from, to)) {
            event.setCanceled(true);
        }
    }
}
