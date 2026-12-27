package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * 続けて描くアンドロイドの体と装備を、描き方（絵）ごとに1回の描画へまとめる。ふつうの入れ物は、別の描き方を引くたびに前の分を描くので、
 * 装備の多いアンドロイドが並ぶと、1体あたり十数回の描画命令になる。
 * <p>
 * 不透明な描き方を先に、透ける描き方をあとに、それぞれ引いた順で描く。ここで扱わない描き方が来たら、それまでの分を先に描いてから
 * ふつうの入れ物へ渡すので、重なりの順は変わらない。アンドロイド以外のエンティティの前と、エンティティを描き終えた時点でも描き切る。
 */
public final class AndroidBatches {
    /** 引いた描き方の種類。 */
    private static final byte OTHER = 0, OPAQUE = 1, TRANSLUCENT = 2;
    private static final java.util.Set<String> OPAQUE_NAMES = java.util.Set.of("entity_solid", "entity_cutout", "entity_cutout_no_cull",
            "armor_cutout_no_cull", "neoforge_item_entity_cutout", "singulo_shine");
    private static final java.util.Set<String> TRANSLUCENT_NAMES = java.util.Set.of("eyes", "entity_translucent", "entity_translucent_cull",
            "entity_translucent_emissive", "item_entity_translucent_cull", "beacon_beam", "lightning", "singulo_exhaust",
            "armor_entity_glint", "neoforge_text", "neoforge_text_polygon_offset");
    /** 描き方ごとの入れ物の上限。超えたら描き切って作り直す。 */
    private static final int LIMIT = 96;

    private static final Map<RenderType, Byte> KINDS = new WeakHashMap<>();
    private static final LinkedHashMap<RenderType, ByteBufferBuilder> BUFFERS = new LinkedHashMap<>();
    private static final MultiBufferSource.BufferSource SOURCE = MultiBufferSource.immediateWithBuffers(BUFFERS, new ByteBufferBuilder(256));
    private static final List<RenderType> opaque = new ArrayList<>(), translucent = new ArrayList<>();
    /** 白い不透明の部品（装備の箱など）は、形を GPU で作る。 */
    private static final FxBatch SOLID = new FxBatch(FxBatch.Look.SOLID);
    /** このフレームで、エンティティを1体ずつ知らせる差し込みが働いているか（働かなければまとめない）。 */
    private static boolean open;
    /** 検査だけが切り替える。 */
    static boolean enabled = true;

    private AndroidBatches() {}

    /** エンティティを1体描く直前（LevelRenderer.renderEntity の先頭）。 */
    public static void beforeEntity(Entity entity) {
        open = true;
        if (!(entity instanceof RuinAndroid)) flush();
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            flush();
            open = false;
        }
    }

    /** buffers がワールドのふつうの入れ物なら、まとめる入れ物から引く。 */
    static VertexConsumer getBuffer(MultiBufferSource buffers, RenderType type) {
        if (!enabled || !open || buffers != Minecraft.getInstance().renderBuffers().bufferSource() || GravitationalLensing.shaderPackInUse()) {
            return buffers.getBuffer(type);
        }
        if (type == FxBatch.SOLID_TYPE && FxBatch.available()) return SOLID;
        byte kind = KINDS.computeIfAbsent(type, AndroidBatches::kind);
        if (kind == OTHER) {
            flush();
            return buffers.getBuffer(type);
        }
        if (!BUFFERS.containsKey(type)) {
            if (BUFFERS.size() >= LIMIT) clear();
            BUFFERS.put(type, new ByteBufferBuilder(type.bufferSize()));
        }
        List<RenderType> used = kind == OPAQUE ? opaque : translucent;
        if (!used.contains(type)) used.add(type);
        return SOURCE.getBuffer(type);
    }

    private static byte kind(RenderType type) {
        if (!type.canConsolidateConsecutiveGeometry()) return OTHER;
        String name = name(type.toString());
        return OPAQUE_NAMES.contains(name) ? OPAQUE : TRANSLUCENT_NAMES.contains(name) ? TRANSLUCENT : OTHER;
    }

    /** 「RenderType[名前:状態…]」の名前。 */
    static String name(String description) {
        int from = description.indexOf('[') + 1, to = description.indexOf(':', from);
        return to < 0 ? description.substring(from).replace("]", "") : description.substring(from, to);
    }

    /** たまっている分をすべて描く。 */
    static void flush() {
        if (opaque.isEmpty() && translucent.isEmpty() && SOLID.isEmpty()) return;
        Minecraft.getInstance().renderBuffers().bufferSource().endLastBatch();  // 先に引かれた描き方が先
        opaque.forEach(SOURCE::endBatch);
        SOLID.draw(FxBatch.SOLID_TYPE, null);
        translucent.forEach(SOURCE::endBatch);
        opaque.clear();
        translucent.clear();
    }

    static void clear() {
        flush();
        open = false;
        BUFFERS.values().forEach(ByteBufferBuilder::close);
        BUFFERS.clear();
        SOLID.close();
    }
}
