package io.github.genichimaruo.singulo.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * 防衛戦の戦況の知らせ（0.27.0）: チャットに流さず、ボスバーのすぐ下に数秒だけ、2 行まで出す。
 * 方向は、知らせの後ろに矢印で示す。矢印は自分の向きから見た向きで、振り向くとそれに合わせて回る。
 */
public final class RaidNoticeOverlay {
    private static final int MAX = 2;
    private static final int LINE = 12, GAP = 1, ARROW = 11;
    private static final long FADE_IN = 150, FADE_OUT = 500;
    /** 色: ふつう（波）・危ない（増援・指揮官）・良い（止めた）。RaidNoticePayload の tone の順。 */
    private static final int[] TONES = {0xFFFFD45A, 0xFFFF6A5A, 0xFF7CE08A};
    private static final int BACK = 0xA00C1014;
    /** ボスバーのいちばん上の行（バニラの BossHealthOverlay と同じ）。 */
    private static final int BOSS_TOP = 12;

    private record Notice(Component text, int tone, List<BlockPos> targets, long start, long end) {}

    private static final List<Notice> shown = new ArrayList<>();
    private static int bossBottom = BOSS_TOP;

    private RaidNoticeOverlay() {}

    /** 知らせを足す。同じ文の知らせは出し直し、2 行を超えたら古いほうから消す。ticks が 0 以下なら、同じ文の知らせを消すだけ。 */
    public static void show(Component text, int tone, List<BlockPos> targets, int ticks) {
        long now = Util.getMillis();
        shown.removeIf(n -> n.text().equals(text));
        if (ticks <= 0) {
            return;
        }
        shown.add(new Notice(text, Mth.clamp(tone, 0, TONES.length - 1), List.copyOf(targets), now, now + ticks * 50L));
        while (shown.size() > MAX) {
            shown.remove(0);
        }
    }

    static void clear() {
        shown.clear();
    }

    static void beforeGui(RenderGuiEvent.Pre event) {
        bossBottom = BOSS_TOP;
    }

    /** ボスバーが 1 本描かれるたびに、次の 1 本が来る高さを覚えておく。知らせはそこへ出す。 */
    static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        bossBottom = Math.max(bossBottom, event.getY() + event.getIncrement());
    }

    static void hud(RenderGuiEvent.Post event) {
        long now = Util.getMillis();
        shown.removeIf(n -> now >= n.end());
        Minecraft mc = Minecraft.getInstance();
        if (shown.isEmpty() || mc.player == null || mc.options.hideGui) {
            return;
        }
        GuiGraphicsExtractor g = event.getGuiGraphics();
        int y = bossBottom - 9;                                         // 次のボスバーの名前の行
        for (Notice n : shown) {
            float a = Math.min(1F, (now - n.start()) / (float) FADE_IN) * Math.min(1F, (n.end() - now) / (float) FADE_OUT);
            if (a > 0.03F) {
                draw(g, mc.font, mc.player, n, y, a);
            }
            y += LINE + GAP;
        }
    }

    private static void draw(GuiGraphicsExtractor g, Font font, Player player, Notice n, int y, float a) {
        int color = TONES[n.tone()];
        int textWidth = font.width(n.text());
        int arrows = n.targets().size() * ARROW;
        int w = 6 + textWidth + (arrows > 0 ? 3 + arrows : 0) + 4;
        int x = g.guiWidth() / 2 - w / 2;
        float scale = Math.min(1F, (g.guiWidth() - 8) / (float) w);    // 狭い画面では、はみ出さないよう縮める
        g.pose().pushMatrix();
        g.pose().translate(g.guiWidth() / 2F, y);
        g.pose().scale(scale, scale);
        g.pose().translate(-g.guiWidth() / 2F, -y);
        g.fill(x, y, x + w, y + LINE, fade(BACK, a));
        g.fill(x, y, x + 2, y + LINE, fade(color, a));
        g.text(font, n.text(), x + 6, y + 2, fade(color, a), true);
        float cx = x + 6 + textWidth + 3 + ARROW / 2F;
        for (BlockPos t : n.targets()) {
            double dx = t.getX() + 0.5 - player.getX(), dz = t.getZ() + 0.5 - player.getZ();
            if (dx * dx + dz * dz < 16) {
                diamond(g, cx, y + LINE / 2F, fade(color, a));                // もう着いている
            } else {
                float bearing = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
                arrow(g, cx, y + LINE / 2F, Mth.wrapDegrees(bearing - player.getYRot()), fade(color, a));
            }
            cx += ARROW;
        }
        g.pose().popMatrix();
    }

    /** 中心 (cx, cy) の矢じり。rel は自分の正面からの角度（0 で上、右回りが正）。 */
    private static void arrow(GuiGraphicsExtractor g, float cx, float cy, float rel, int color) {
        float r = rel * Mth.DEG_TO_RAD;
        float dx = Mth.sin(r), dy = -Mth.cos(r);                        // 指す向き
        float px = -dy, py = dx;                                        // 右手
        quad(g, color,
                cx + dx * 4.5F, cy + dy * 4.5F,
                cx - dx * 3.5F - px * 3.5F, cy - dy * 3.5F - py * 3.5F,
                cx - dx * 1.5F, cy - dy * 1.5F,
                cx - dx * 3.5F + px * 3.5F, cy - dy * 3.5F + py * 3.5F);
    }

    private static void diamond(GuiGraphicsExtractor g, float cx, float cy, int color) {
        quad(g, color, cx, cy - 3, cx - 3, cy, cx, cy + 3, cx + 3, cy);
    }

    /** Small arrow mask using GUI extraction rather than direct buffer writes. */
    private static void quad(GuiGraphicsExtractor g, int color, float... xy) {
        float minX = xy[0], maxX = xy[0], minY = xy[1], maxY = xy[1];
        for (int i = 2; i < xy.length; i += 2) {
            minX = Math.min(minX, xy[i]);
            maxX = Math.max(maxX, xy[i]);
            minY = Math.min(minY, xy[i + 1]);
            maxY = Math.max(maxY, xy[i + 1]);
        }
        for (int y = Mth.floor(minY); y <= Mth.ceil(maxY); y++) {
            for (int x = Mth.floor(minX); x <= Mth.ceil(maxX); x++) {
                boolean inside = false;
                for (int i = 0, j = xy.length - 2; i < xy.length; j = i, i += 2) {
                    float yi = xy[i + 1], yj = xy[j + 1], py = y + 0.5F;
                    if ((yi > py) != (yj > py) && x + 0.5F < (xy[j] - xy[i]) * (py - yi) / (yj - yi) + xy[i]) {
                        inside = !inside;
                    }
                }
                if (inside) g.fill(x, y, x + 1, y + 1, color);
            }
        }
    }

    private static int fade(int argb, float a) {
        return (Math.max(4, (int) ((argb >>> 24) * a)) << 24) | (argb & 0xFFFFFF);
    }
}
