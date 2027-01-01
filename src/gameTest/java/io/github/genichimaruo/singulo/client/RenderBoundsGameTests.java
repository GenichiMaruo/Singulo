package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.nature.KeraunosTowerBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 1.20.1 の本体は、ブロックエンティティの {@code getRenderBoundingBox()} が画面にかからないと、その描画をまるごと飛ばす。既定は
 * ブロック1つ分なので、ブロックの外まで描く機械は、本体のブロックが画面の外へ出たとたんに演出が消える（1.0.1 で修正）。
 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RenderBoundsGameTests {
    private RenderBoundsGameTests() {}

    /** 機械ごとの、少なくとも描く範囲（ブロックの位置が原点）。 */
    private static Map<BlockEntityType<?>, AABB> drawn() {
        AABB block = new AABB(BlockPos.ZERO);
        Map<BlockEntityType<?>, AABB> all = new LinkedHashMap<>();
        all.put(SinguloBlockEntities.PENROSE_REACTOR.get(), block.move(0, Structures.CONTROLLER_BELOW_CENTER, 0).inflate(Structures.REACTOR_RADIUS + 7));
        all.put(SinguloBlockEntities.SHIELD_TOWER.get(), block.inflate(12));
        all.put(SinguloBlockEntities.ACCELERATOR_CONTROLLER.get(), block.inflate(32, 0, 32));
        all.put(SinguloBlockEntities.COOLING_TOWER_CONTROLLER.get(), block.inflate(6, 0, 6).expandTowards(0, 20, 0));
        all.put(SinguloBlockEntities.DEGENERATE_COMPACTOR_CONTROLLER.get(), block.inflate(5));
        all.put(SinguloBlockEntities.CASIMIR_CAVITY_CONTROLLER.get(), block.inflate(5));
        all.put(SinguloBlockEntities.DEGENERATE_FURNACE.get(), block.inflate(5, 7, 5));
        all.put(SinguloBlockEntities.TIPLER_CYLINDER.get(), block.inflate(3).expandTowards(0, 8, 0));
        all.put(SinguloBlockEntities.WORMHOLE_GENERATOR.get(), block.move(0, 1, 0).inflate(3));
        all.put(SinguloBlockEntities.WORMHOLE_MOUTH.get(), block.inflate(8));
        all.put(SinguloBlockEntities.KERAUNOS_TOWER.get(), block.inflate(KeraunosTowerBlockEntity.RANGE));
        all.put(SinguloBlockEntities.ECHO_PROJECTOR.get(), block.inflate(24));
        all.put(SinguloBlockEntities.FACTORY_LINE.get(), block.inflate(24));
        all.put(SinguloBlockEntities.SEAL_CONSOLE.get(), block.expandTowards(0, 4, 0).inflate(6));
        all.put(SinguloBlockEntities.CONSTRUCTION_SCAFFOLD.get(), block.expandTowards(0, 1.2, 0));
        all.put(SinguloBlockEntities.SEALED_CONTAINER.get(), block.inflate(0.5));
        all.put(SinguloBlockEntities.FLUID_PIPE.get(), block);
        return all;
    }

    @GameTest(template = "empty")
    public static void machinesStayDrawnWhenTheirBlockLeavesTheScreen(GameTestHelper h) {
        StringBuilder small = new StringBuilder();
        drawn().forEach((type, wanted) -> {
            Block block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.stream()
                    .filter(b -> type.isValid(b.defaultBlockState())).findFirst().orElseThrow();
            BlockPos at = h.absolutePos(new BlockPos(2, 1, 2));
            var machine = type.create(at, block.defaultBlockState());
            machine.setLevel(h.getLevel());
            AABB need = wanted.move(at).deflate(1e-3), box = machine.getRenderBoundingBox();
            if (!box.minmax(need).equals(box)) {
                small.append(BlockEntityType.getKey(type).getPath()).append(' ').append(box.getXsize()).append('x').append(box.getYsize())
                        .append('x').append(box.getZsize()).append("; ");
            }
        });
        h.assertTrue(small.isEmpty(), "描く範囲が狭い: " + small);
        h.succeed();
    }
}
