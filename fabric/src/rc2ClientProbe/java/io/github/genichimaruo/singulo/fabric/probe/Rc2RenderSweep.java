package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidAccessoryItem;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.phys.Vec3;

/** Draws every block entity, entity and android accessory once per graphics mode in the real world pass.
 * Everything exists on the client only, so a boss or black hole cannot change the test world. */
final class Rc2RenderSweep {
    private static final int FRAMES = 8, FIRST_ID = 1_500_000;
    private static final GraphicsStatus[] MODES = {GraphicsStatus.FANCY, GraphicsStatus.FABULOUS, GraphicsStatus.FAST};
    private final List<Entity> entities = new ArrayList<>();
    private final List<Vec3> homes = new ArrayList<>();
    private final List<BlockPos> blocks = new ArrayList<>();
    private final Set<Integer> seen = new HashSet<>();
    private GraphicsStatus before;
    private BlockPos origin;
    private int mode = -1, since, accessories;

    /** Returns true after the last mode. Renderer exceptions crash the client and fail the run. */
    boolean tick(Minecraft client, int worldFrames) {
        if (mode < 0) {
            before = client.options.graphicsMode().get();
            origin = client.player.blockPosition();
            select(client, worldFrames);
            return false;
        }
        var camera = client.gameRenderer.getMainCamera().getPosition();
        for (int i = 0; i < entities.size(); i++) {
            // A block falling into a black hole leaves the view within seconds, before a slow renderer has looked its way.
            var entity = entities.get(i);
            entity.setPos(homes.get(i));
            entity.setOldPosAndRot();
            if (!entity.isRemoved() && client.getEntityRenderDispatcher().shouldRender(entity, client.levelRenderer.cullingFrustum,
                    camera.x, camera.y, camera.z)) seen.add(entity.getId());
        }
        // Nine views per mode. Objects also leave and reenter the frustum.
        int shown = worldFrames - since;
        int view = Math.min(shown / FRAMES, 8);
        client.player.setYRot((view % 3 - 1) * 50);
        client.player.setXRot(20 - view / 3 * 35);
        if (shown < FRAMES * 9) return false;
        var missed = entities.stream().filter(entity -> !seen.contains(entity.getId()))
                .map(entity -> BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) + (entity.isRemoved() ? " removed" : "")).toList();
        if (!missed.isEmpty()) throw new IllegalStateException("Not drawn in " + MODES[mode] + ": " + missed);
        if (mode + 1 < MODES.length) {
            select(client, worldFrames);
            return false;
        }
        client.options.graphicsMode().set(before);
        client.levelRenderer.allChanged();
        clear(client);
        return true;
    }

    private void clear(Minecraft client) {
        entities.forEach(entity -> client.level.removeEntity(entity.getId(), Entity.RemovalReason.DISCARDED));
        blocks.forEach(pos -> client.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16));
    }

    String summary() {
        return "blocks=" + blocks.size() + " entities=" + entities.size() + " accessories=" + accessories + " modes=" + MODES.length;
    }

    private void select(Minecraft client, int worldFrames) {
        client.options.graphicsMode().set(MODES[++mode]);
        client.levelRenderer.allChanged();
        // Fresh copies: some effects fade with age.
        clear(client);
        entities.clear();
        homes.clear();
        blocks.clear();
        accessories = 0;
        place(client);
        since = worldFrames;
        seen.clear();
    }

    private void place(Minecraft client) {
        var level = client.level;
        int index = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof EntityBlock) || !ours(BuiltInRegistries.BLOCK.getKey(block).getNamespace())) continue;
            var pos = origin.offset((index % 15 - 7) * 2, 0, 20 + index / 15 * 2);
            index++;
            level.setBlock(pos, block.defaultBlockState(), 2 | 16);
            blocks.add(pos);
        }
        index = 0;
        var androids = new ArrayList<EntityType<?>>();
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            if (!ours(BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace())) continue;
            var entity = add(client, type, origin.offset((index % 12 - 6) * 2, 1, 6 + index / 12 * 3));
            index++;
            if (entity instanceof RuinAndroid) androids.add(type);
        }
        if (androids.size() != 11) throw new IllegalStateException("Expected 11 androids, found " + androids.size());
        for (var item : BuiltInRegistries.ITEM) {
            if (!(item instanceof AndroidAccessoryItem)) continue;
            var android = (RuinAndroid) add(client, androids.get(accessories % androids.size()),
                    origin.offset((accessories % 15 - 7) * 2, 4 + accessories / 15 * 3, 14));
            var stack = new ItemStack(item);
            for (int part = 0; part < AndroidAccessoryItem.PARTS; part++) {
                if (AndroidAccessoryItem.isAccessory(stack, part)) android.wearSample(part, stack);
            }
            accessories++;
        }
    }

    private Entity add(Minecraft client, EntityType<?> type, BlockPos pos) {
        var entity = type.create(client.level);
        if (entity == null) throw new IllegalStateException("Could not create " + type);
        entity.setId(FIRST_ID + entities.size());
        entity.moveTo(Vec3.atBottomCenterOf(pos));
        entity.setNoGravity(true);
        client.level.addEntity(entity);
        if (client.getEntityRenderDispatcher().getRenderer(entity) == null) throw new IllegalStateException("No renderer for " + type);
        entities.add(entity);
        homes.add(entity.position());
        return entity;
    }

    private static boolean ours(String namespace) { return namespace.equals(Singulo.MODID); }
}
