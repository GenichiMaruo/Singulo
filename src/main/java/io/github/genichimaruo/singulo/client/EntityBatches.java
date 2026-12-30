package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.Singulo;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/**
 * 続けて描くこの MOD のエンティティ（アンドロイド・ドローン・ボスなど）の体と装備を、描き方（絵）ごとに1回の描画へまとめる。
 * ふつうの入れ物は、別の描き方を引くたびに前の分を描くので、部品ごとに絵と発光を交互に描くと、1体あたり数十回の描画命令になる。
 * <p>
 * 不透明な描き方を先に、透ける描き方をあとに、それぞれ引いた順で描く。ここで扱わない描き方が来たら、それまでの分を先に描いてから
 * ふつうの入れ物へ渡すので、重なりの順は変わらない。ほかのエンティティの前と、エンティティを描き終えた時点でも描き切る。
 */
public final class EntityBatches {
    /** 引いた描き方の種類。 */
    private static final byte OTHER = 0, OPAQUE = 1, TRANSLUCENT = 2;
    /**
     * 飾りの透けるガラス（メガネ・ヘルメット・瓶）。奥行きを書くので、ほかの型の目や服の光より先に描くと、ガラスの奥の光が消える。
     * いつも最後に描く。
     */
    static final String DECOR_GLASS = "singulo_decor_glass";
    /** 足もとの影（entity_shadow）は地面にだけ重なり、体とは深度で決まるので、不透明と一緒に描く。 */
    private static final Set<String> OPAQUE_NAMES = Set.of("entity_solid", "entity_cutout", "entity_cutout_no_cull",
            "entity_cutout_no_cull_z_offset", "entity_smooth_cutout", "armor_cutout_no_cull", "forge_item_entity_cutout",
            "singulo_shine", "entity_shadow");
    private static final Set<String> TRANSLUCENT_NAMES = Set.of("eyes", "entity_translucent", "entity_translucent_cull",
            "entity_translucent_emissive", "item_entity_translucent_cull", "beacon_beam", "lightning", "singulo_exhaust",
            "singulo_rotor_blur", "singulo_drone_glare", DECOR_GLASS, "armor_entity_glint", "forge_text", "forge_text_polygon_offset");
    /** 深度を書かない足し合わせの光。重なる順によらないので、面を並べ替えない（並べ替えは面の多い体の発光で重い）。 */
    private static final Set<String> UNORDERED_NAMES = Set.of("eyes", "singulo_drone_glare");
    /** 描き方ごとの入れ物の上限。超えたら描き切って作り直す。 */
    private static final int LIMIT = 96;

    /** 描き方の種類と、面を遠い順に並べ替えるか、透ける物の最後に描くか。 */
    private record Kind(byte pass, boolean sort, boolean last) {}

    private static final Map<RenderType, Kind> KINDS = new WeakHashMap<>();
    private static final LinkedHashMap<RenderType, BufferBuilder> BUFFERS = new LinkedHashMap<>();
    /** 手放した描き方の入れ物。1.20.1 の BufferBuilder はメモリーを返さないので、次の描き方で使い回す。 */
    private static final List<BufferBuilder> SPARE = new ArrayList<>();
    private static final Queue QUEUE = new Queue(BUFFERS);
    private static final List<RenderType> opaque = new ArrayList<>(), translucent = new ArrayList<>();
    /** 白い不透明の部品（装備の箱・黒い球など）は、形を GPU で作る。 */
    private static final FxBatch SOLID = new FxBatch(FxBatch.Look.SOLID), CULLED = new FxBatch(FxBatch.Look.SOLID);
    private static final Map<EntityType<?>, Boolean> OURS = new IdentityHashMap<>();
    private static final Batched BATCHED = new Batched();
    /** 検査だけが切り替える。 */
    static boolean enabled = true;

    private EntityBatches() {}

    /** 描き方ごとに貯める入れ物。 */
    private static final class Queue extends MultiBufferSource.BufferSource {
        private Queue(Map<RenderType, BufferBuilder> buffers) {
            super(new BufferBuilder(256), buffers);
        }

        private void draw(RenderType type) {
            lastState = Optional.empty();                       // 残すと、次に引いたときに書き始めない
            BufferBuilder builder = fixedBuffers.get(type);
            if (!startedBuffers.remove(builder)) return;
            if (KINDS.get(type).sort) {
                type.end(builder, RenderSystem.getVertexSorting());
                return;
            }
            var mesh = builder.end();
            type.setupRenderState();
            BufferUploader.drawWithShader(mesh);
            type.clearRenderState();
        }
    }

    /**
     * エンティティの描画へ、ふつうの入れ物の代わりに渡す受け口。型を見て描き切る MOD があるので、ふつうの入れ物と同じ型にして、
     * どの描き切りも、まとめた分を先に描いてから元の入れ物へ渡す。
     */
    private static final class Batched extends MultiBufferSource.BufferSource {
        private Batched() {
            super(new BufferBuilder(256), new LinkedHashMap<>());
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return EntityBatches.getBuffer(type);
        }

        @Override
        public void endLastBatch() {
            flush();
            world().endLastBatch();
        }

        @Override
        public void endBatch() {
            flush();
            world().endBatch();
        }

        @Override
        public void endBatch(RenderType type) {
            flush();
            world().endBatch(type);
        }
    }

    private static MultiBufferSource.BufferSource world() {
        return Minecraft.getInstance().renderBuffers().bufferSource();
    }

    /**
     * エンティティを1体描く直前（LevelRenderer.renderEntity の先頭）に、描き込む入れ物を決める。この MOD のエンティティを
     * ふつうの入れ物へ描くときだけまとめ、輪郭を光らせるときやシェーダーパックを使っているときは、もとの入れ物のまま。
     */
    public static MultiBufferSource beforeEntity(Entity entity, MultiBufferSource buffers) {
        if (enabled && buffers == world() && !GravitationalLensing.shaderPackInUse()
                && OURS.computeIfAbsent(entity.getType(), EntityBatches::ours)) return BATCHED;
        flush();
        return buffers;
    }

    private static boolean ours(EntityType<?> type) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace().equals(Singulo.MODID);
    }

    static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) flush();
    }

    private static VertexConsumer getBuffer(RenderType type) {
        if (type == FxBatch.SOLID_TYPE && FxBatch.available()) return SOLID;
        if (type == FxBatch.SOLID_CULLED_TYPE && FxBatch.available()) return CULLED;
        Kind kind = KINDS.computeIfAbsent(type, EntityBatches::kind);
        if (kind.pass == OTHER) {
            flush();
            return world().getBuffer(type);
        }
        if (!BUFFERS.containsKey(type)) {
            if (BUFFERS.size() >= LIMIT) clear();
            BUFFERS.put(type, SPARE.isEmpty() ? new BufferBuilder(type.bufferSize()) : SPARE.remove(SPARE.size() - 1));
        }
        List<RenderType> used = kind.pass == OPAQUE ? opaque : translucent;
        if (!used.contains(type)) used.add(type);
        return QUEUE.getBuffer(type);
    }

    private static Kind kind(RenderType type) {
        String name = name(type.toString());
        byte pass = !type.canConsolidateConsecutiveGeometry() ? OTHER
                : OPAQUE_NAMES.contains(name) ? OPAQUE : TRANSLUCENT_NAMES.contains(name) ? TRANSLUCENT : OTHER;
        return new Kind(pass, !UNORDERED_NAMES.contains(name), name.equals(DECOR_GLASS));
    }

    /** 「RenderType[名前:状態…]」の名前。 */
    static String name(String description) {
        int from = description.indexOf('[') + 1, to = description.indexOf(':', from);
        return to < 0 ? description.substring(from).replace("]", "") : description.substring(from, to);
    }

    /** たまっている分をすべて描く。 */
    static void flush() {
        if (opaque.isEmpty() && translucent.isEmpty() && SOLID.isEmpty() && CULLED.isEmpty()) return;
        world().endLastBatch();                                 // 先に引かれた描き方が先
        opaque.forEach(QUEUE::draw);
        SOLID.draw(FxBatch.SOLID_TYPE, null);
        CULLED.draw(FxBatch.SOLID_CULLED_TYPE, null);
        for (RenderType type : translucent) if (!KINDS.get(type).last) QUEUE.draw(type);
        for (RenderType type : translucent) if (KINDS.get(type).last) QUEUE.draw(type);
        opaque.clear();
        translucent.clear();
    }

    static void clear() {
        flush();
        SPARE.addAll(BUFFERS.values());
        BUFFERS.clear();
        SOLID.close();
        CULLED.close();
    }
}
