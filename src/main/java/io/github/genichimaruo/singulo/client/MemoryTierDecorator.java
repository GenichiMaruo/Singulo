package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.AndroidUpgrades;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.IItemDecorator;

/**
 * 改良した小型クリスタルメモリの、持ち物の中での段数の印: 絵の左の空いた列に、下から段数だけ光の点を1ドットおきに並べる。
 * 1〜3段は菫、4〜6段は橙（改良台の段数の印と、印刷したアンドロイドの肩の印と同じ色）。
 */
final class MemoryTierDecorator implements IItemDecorator {
    static final MemoryTierDecorator INSTANCE = new MemoryTierDecorator();

    private MemoryTierDecorator() {}

    @Override
    public boolean render(GuiGraphicsExtractor g, Font font, ItemStack stack, int x, int y) {
        int tier = AndroidUpgrades.of(stack).tier();
        if (tier <= 0) {
            return false;
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        for (int i = 0; i < Math.min(tier, AndroidUpgrades.MAX_TIER); i++) {
            int top = y + 11 - 2 * i;
            g.fill(x + 1, top, x + 2, top + 1, 0xFF000000 | (i < 3 ? AndroidRenderer.UpgradeMarks.IMPROVED : AndroidRenderer.UpgradeMarks.COLLAPSAR));
        }
        g.pose().popPose();
        return true;
    }
}
