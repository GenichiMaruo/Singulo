package io.github.genichimaruo.singulo.android;

import static io.github.genichimaruo.singulo.android.ShowcaseHarness.constructionSite;
import static io.github.genichimaruo.singulo.android.ShowcaseHarness.label;
import static io.github.genichimaruo.singulo.android.ShowcaseHarness.scanSite;
import static io.github.genichimaruo.singulo.android.ShowcaseHarness.set;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.RecordedStructure;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** 西端の大区画。全面の施工と最大リングの施工を同じ現場で選べる。 */
final class LargeConstructionShowcase {
    private static final int SIDE = 32;
    // 32×32の床の北半分。南半分は180度回して、南北どちらからもSが読めるようにする。
    private static final String[] EMBLEM = {
            "+++++---------****---------+++++",
            "+++++......................+++++",
            "++#.........--------.........#++",
            "++........--++####++--........++",
            "++......--++++++++++++--......++",
            "-......-+++++------+++++-......-",
            "-.....-+++---......---+++-.....-",
            "-....-+++--..........--+++-....-",
            "-...-+++-..............-+++-...-",
            "-...-++-....##########..-++-...-",
            "-..-++--...###########..--++-..-",
            "-..-++-...############...-++-..-",
            "-.-+++-...###......***...-+++-.-",
            "-.-++-....###.............-++-.-",
            "*.-##-.....########.......-##-.*",
            "*.-##-......########......-##-.*"
    };

    private LargeConstructionShowcase() {}

    static void build(ServerLevel level, int ground, UUID owner) {
        var station = new BlockPos(-48, ground, 8);
        var floor = floorCard();
        var ring = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        ring.set(SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.PARTICLE_ACCELERATOR.id());
        ring.set(SinguloComponents.HOLO_SIZE.get(), 2);
        ring.set(DataComponents.CUSTOM_NAME, Component.literal("粒子加速器　リング一辺32"));

        var floorPlan = new ConstructionPlan(station, Direction.SOUTH, floor);
        var ringPlan = new ConstructionPlan(station, Direction.SOUTH, ring);
        var bounds = BoundingBox.encapsulatingPositions(floorPlan.drawing().keySet()).orElseThrow();
        var first = new BlockPos(bounds.minX(), ground, bounds.minZ());
        var last = new BlockPos(bounds.maxX(), ground, bounds.maxZ());
        // コントローラーのある加速器は床より1列奥まで使う。外周は足場用に空けておく。
        for (var p : BlockPos.betweenClosed(first.offset(-1, -1, -1), last.offset(1, -1, 2))) {
            int x = p.getX() - first.getX(), z = p.getZ() - first.getZ();
            Block block;
            if (x < 0 || z < 0 || x >= SIDE || z >= SIDE) {
                boolean corner = (x < 0 || x >= SIDE) && (z < 0 || z == SIDE);
                block = corner ? Blocks.YELLOW_CONCRETE : Blocks.POLISHED_DEEPSLATE;
            } else {
                block = (x / 8 + z / 8) % 2 == 0 ? Blocks.SMOOTH_STONE : Blocks.LIGHT_GRAY_CONCRETE;
            }
            set(level, p, block);
        }
        for (var p : BlockPos.betweenClosed(station.offset(-2, -1, -6), station.offset(2, -1, 0))) {
            set(level, p, Blocks.SMOOTH_STONE);
        }
        for (var p : BlockPos.betweenClosed(first.offset(-2, -1, -3), station.offset(-3, -1, 0))) {
            set(level, p, Blocks.SMOOTH_STONE);
        }
        constructionSite(level, station, Direction.NORTH, owner, 6, ConstructionStationBlockEntity.MAX_CREW);
        var plans = (ChestBlockEntity) level.getBlockEntity(station.east(2).north(2));
        plans.setItem(0, floor);
        plans.setItem(1, ring);
        stock((ChestBlockEntity) level.getBlockEntity(station.east()), floorPlan, ringPlan);
        label(level, -51, 4, Direction.NORTH, "32×32の床　完成後は西端のスキャナーで記録");
        label(level, -45, 4, Direction.NORTH, "護衛8体で建設　箱から床か加速器の設計図を選択");
        var scanner = first.west(2);
        scanSite(level, scanner, Direction.NORTH, first, last, Direction.SOUTH);
        Singulo.LOGGER.info("SINGULO_SHOWCASE_LARGE_SITE {} floor {} to {} scanner {}", station, first, last, scanner);
    }

    private static ItemStack floorCard() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) {
            char pixel = z < SIDE / 2 ? EMBLEM[z].charAt(x) : EMBLEM[SIDE - 1 - z].charAt(SIDE - 1 - x);
            var block = switch (pixel) {
                case '+' -> Blocks.LIGHT_BLUE_CONCRETE;
                case '-' -> Blocks.CYAN_CONCRETE;
                case '#' -> Blocks.WHITE_CONCRETE;
                case '*' -> Blocks.ORANGE_CONCRETE;
                case '.' -> Blocks.BLACK_CONCRETE;
                default -> throw new IllegalStateException("Unknown floor pixel " + pixel);
            };
            blocks.put(new BlockPos(x, 0, z), block.defaultBlockState());
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(SIDE, 1, SIDE, Direction.SOUTH, blocks));
        card.set(DataComponents.CUSTOM_NAME, Component.literal("32×32の床　Singulo"));
        return card;
    }

    private static void stock(ChestBlockEntity chest, ConstructionPlan... plans) {
        var counts = new LinkedHashMap<Block, Integer>();
        for (var plan : plans) {
            for (var state : plan.drawing().values()) {
                if (!state.isAir()) counts.merge(state.getBlock(), 1, Integer::sum);
            }
        }
        int slot = 0;
        for (var entry : counts.entrySet()) {
            var item = new ItemStack(entry.getKey());
            int remaining = entry.getValue();
            while (remaining > 0) {
                if (slot >= chest.getContainerSize()) throw new IllegalStateException("Large site material chest full");
                int count = Math.min(item.getMaxStackSize(), remaining);
                chest.setItem(slot++, item.copyWithCount(count));
                remaining -= count;
            }
        }
    }
}
