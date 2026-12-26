package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.world.PendingChunkDeliveries;
import java.util.function.BiFunction;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;

/** 26.1.2 のリストは別の型の要素も持てる。壊れた通知の後に置いた正常な1件だけが戻ることを確かめる。 */
public final class PendingNoticeCheck {
    private PendingNoticeCheck() {}

    public static void check(GameTestHelper h, PendingChunkDeliveries.Delivery notice,
            BiFunction<CompoundTag, HolderLookup.Provider, ? extends PendingChunkDeliveries<?>> load, String... numbers) {
        var registry = h.getLevel().registryAccess();
        var valid = notice.save(registry);
        var saved = new CompoundTag();
        var incoming = new ListTag();
        incoming.add(IntTag.valueOf(0));
        for (var key : numbers) {
            var damaged = valid.copy();
            damaged.putString(key, "broken");
            incoming.add(damaged);
        }
        incoming.add(valid.copy());
        saved.put("pending", incoming);
        var restored = load.apply(saved, registry).save(new CompoundTag(), registry).getListOrEmpty("pending");
        h.assertTrue(restored.size() == 1 && valid.equals(restored.getFirst()), "正常な1件だけを取り出せない " + restored);
    }
}
