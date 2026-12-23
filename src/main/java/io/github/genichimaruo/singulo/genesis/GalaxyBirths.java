package io.github.genichimaruo.singulo.genesis;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** 夜空に昇っている新しい銀河を古い順に1つずつ描く時計。同じ種の再同期で巻き戻さない。 */
public final class GalaxyBirths {
    public static final int DURATION = 30 * 20;
    private List<Long> seeds = List.of();
    private int[] elapsed = new int[0];
    private Vec3[] directions = new Vec3[0];
    private int active = -1;

    public List<Long> seeds() {
        return seeds;
    }

    public boolean pending() {
        for (int ticks : elapsed) if (ticks < DURATION) return true;
        return false;
    }

    /** fresh は末尾の1件だけが誕生。ログイン時の既存分は最初から完成し、空リストで待ち行列を消す。 */
    public void sync(List<Long> incoming, boolean fresh) {
        if (seeds.equals(incoming)) return;
        int[] slots = GalaxySkyLayout.slots(incoming);
        int[] next = new int[incoming.size()];
        directions = new Vec3[incoming.size()];
        for (int i = 0; i < next.length; i++) {
            long seed = incoming.get(i);
            int old = seeds.indexOf(seed);
            if (old >= 0) next[i] = elapsed[old];
            else next[i] = fresh && i == next.length - 1 ? 0 : DURATION;
            directions[i] = GalaxySkyLayout.direction(seed, slots[i]);
        }
        active = active < 0 ? -1 : incoming.indexOf(seeds.get(active));
        elapsed = next;
        seeds = List.copyOf(incoming);
    }

    /** 真夜中は timeOfDay = 0.5。SkyGalaxyRenderer が星空を X 軸で回した後の高さで判定する。 */
    public void tick(boolean visible, float timeOfDay) {
        active = -1;
        if (!visible) return;
        for (int i = 0; i < elapsed.length; i++) {
            if (elapsed[i] >= DURATION) continue;
            Vec3 dir = directions[i];
            double angle = timeOfDay * 2 * Math.PI;
            if (dir.y * Math.cos(angle) - dir.z * Math.sin(angle) <= 0) continue;
            elapsed[i]++;
            active = i;
            return;
        }
    }

    /** 直近に進んだ1 tickだけ補間。待機中・完了後は描画回数や部分tickに依存しない。 */
    public float progress(long seed, float partialTick) {
        int i = seeds.indexOf(seed);
        if (i < 0 || elapsed[i] >= DURATION) return 1;
        return (elapsed[i] - (active == i ? 1 - io.github.genichimaruo.singulo.compat.Legacy.clamp(partialTick, 0F, 1F) : 0)) / DURATION;
    }
}
