package io.github.genichimaruo.singulo.platform.client;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

/** The complete model bounds can extend beyond the controller's own block and section. */
public interface BoundedBlockRenderer<T extends BlockEntity> extends BlockEntityRenderer<T> {
    AABB getRenderBoundingBox(T block);
}
