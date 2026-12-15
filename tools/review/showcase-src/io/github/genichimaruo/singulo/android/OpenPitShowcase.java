package io.github.genichimaruo.singulo.android;

import static io.github.genichimaruo.singulo.android.ShowcaseHarness.energy;
import static io.github.genichimaruo.singulo.android.ShowcaseHarness.label;
import static io.github.genichimaruo.singulo.android.ShowcaseHarness.set;
import static io.github.genichimaruo.singulo.android.ShowcaseHarness.stack;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.construction.OpenPitPlan;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlock;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.ChestType;

/** 0.29.0 の露天採掘。台地には鉱石・池・溶岩・木・収納を仕込み、その南に地面まで削る小山、北に鉱石の抽出が見える崖、その東に質量ペレットへ変える岩山、東の平地に上限の80×80を用意する。 */
final class OpenPitShowcase {
    static final int X0 = 44, X1 = 84, Z0 = -12, Z1 = 37, HEIGHT = 16;
    /** 地面に置いたステーションで削る小山と、アンドロイドの区画。 */
    static final int MOUND_X0 = 48, MOUND_X1 = 84, MOUND_Z0 = 46, MOUND_Z1 = 80;
    /** 80×80の採掘場とアンドロイドの区画。 */
    static final int WIDE_X0 = 100, WIDE_X1 = 185, WIDE_Z0 = -10, WIDE_Z1 = 84;

    /** 断面の見える崖で鉱石を抜き取る区画。見物台と上り階段も含む。 */
    static final int ORES_X0 = 25, ORES_X1 = 74, ORES_Z0 = -74, ORES_Z1 = -20;
    /** 掘った岩を質量ペレットに変える区画。 */
    static final int PELLETS_X0 = 78, PELLETS_X1 = 110, PELLETS_Z0 = -68, PELLETS_Z1 = -32;
    private static final int GALLERY = ORES_X0 + HEIGHT;

    private OpenPitShowcase() {}

    static void hill(ServerLevel level, int ground, UUID owner) {
        var random = RandomSource.create(29);
        int top = ground + HEIGHT - 1;
        for (var p : BlockPos.betweenClosed(X0, ground, Z0, X1, top, Z1)) {
            int depth = top - p.getY();
            Block block = depth == 0 ? Blocks.GRASS_BLOCK : Blocks.STONE;
            if (depth > 1 && random.nextInt(45) == 0) block = ore(random.nextInt(12), depth >= 8);
            level.setBlock(p, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int i = 0; i < HEIGHT; i++) for (int z = -1; z <= 1; z++) {
            for (int y = 0; y < i; y++) set(level, new BlockPos(X0 - HEIGHT + i, ground + y, z), Blocks.SMOOTH_STONE);
            level.setBlock(new BlockPos(X0 - HEIGHT + i, ground + i, z), Blocks.SMOOTH_QUARTZ_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        }

        var station = new BlockPos(64, top + 1, 0);
        var plan = station(level, station, owner, 32, 32, 14, 1, 4, Items.COBBLESTONE);
        var rim = plan.rim;
        // 縁をまたぐ池、縁の外に接する溶岩、底近くの収納、地表の木・花・松明。
        for (var p : BlockPos.betweenClosed(rim.x0() - 3, top - 1, rim.z0() + 6, rim.x0() + 5, top, rim.z0() + 12)) {
            level.setBlock(p, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (var p : BlockPos.betweenClosed(rim.x1() - 2, top - 3, rim.z0() + 14, rim.x1() + 1, top - 2, rim.z0() + 17)) {
            level.setBlock(p, Blocks.LAVA.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var treasure = new BlockPos(rim.x0() + 16, top - 9, rim.z0() + 16);
        set(level, treasure, Blocks.CHEST);
        if (level.getBlockEntity(treasure) instanceof ChestBlockEntity chest) chest.setItem(13, new ItemStack(Items.DIAMOND, 8));
        for (int[] at : new int[][]{{12, 6}, {22, 10}, {15, 25}}) tree(level, new BlockPos(rim.x0() + at[0], top + 1, rim.z0() + at[1]));
        for (int[] at : new int[][]{{10, 18}, {18, 4}, {26, 22}, {9, 28}}) {
            var p = new BlockPos(rim.x0() + at[0], top + 1, rim.z0() + at[1]);
            set(level, p, at[0] % 2 == 0 ? Blocks.POPPY : Blocks.DANDELION);
            set(level, p.east(), Blocks.SHORT_GRASS);
            set(level, p.south(), Blocks.TORCH);
        }
        label(level, new BlockPos(26, ground, 3), Direction.NORTH, "← 東の階段の上　アンドロイドの露天採掘");
        label(level, station.offset(-3, 0, -4), Direction.NORTH, "そのまま開始すると足場を組む　右の箱の反重力モジュールで飛ぶ");
        Singulo.LOGGER.info("SINGULO_SHOWCASE_OPEN_PIT {} rim {}", station, rim);
    }

    /** 足場だけで、ステーションより高い所を上から削る。空洞と、宙に張り出した岩も残す。 */
    static void mound(ServerLevel level, int ground, UUID owner) {
        var station = new BlockPos(66, ground, 56);
        var rim = station(level, station, owner, 16, 16, 2, 0, 4, Items.DIRT).rim;
        var random = RandomSource.create(290);
        double cx = (rim.x0() + rim.x1()) / 2.0, cz = (rim.z0() + rim.z1()) / 2.0;
        for (var p : BlockPos.betweenClosed(rim.x0(), ground, rim.z0(), rim.x1(), ground + 11, rim.z1())) {
            double far = Math.max(Math.abs(p.getX() - cx), Math.abs(p.getZ() - cz));
            int rise = p.getY() - ground;
            if (rise > 12 - far * 1.4) continue;
            Block block = random.nextInt(30) == 0 ? ore(random.nextInt(12), rise < 4) : Blocks.STONE;
            level.setBlock(p, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (var p : BlockPos.betweenClosed(rim.x0() + 5, ground + 1, rim.z0() + 5, rim.x0() + 10, ground + 3, rim.z0() + 10)) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (var p : BlockPos.betweenClosed(rim.x1() - 2, ground + 8, rim.z0() + 1, rim.x1(), ground + 8, rim.z0() + 4)) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        label(level, station.offset(-3, 0, -4), Direction.NORTH, "足場と昇降路で、小山を上から1段ずつ削る");
        Singulo.LOGGER.info("SINGULO_SHOWCASE_OPEN_PIT_MOUND {} rim {}", station, rim);
    }

    /** 崖の断面で、鉱石が石に変わる様子を見る。隣に同じ並びの見本を残し、ボタンで見本を写して元に戻す。 */
    static void ores(ServerLevel level, int ground, UUID owner) {
        int top = ground + HEIGHT - 1;
        for (var p : BlockPos.betweenClosed(GALLERY, ground, ORES_Z0, ORES_X1, top, ORES_Z1)) {
            int z = p.getZ();
            // 北側で崖と見物台をつなぎ、間は地面まで空ける。見物台は床と柱だけにする。
            boolean joined = z < -62, cliff = p.getX() >= 62;
            boolean deck = p.getX() <= GALLERY + 4 && (p.getY() == top || p.getX() == GALLERY + 2 && Math.floorMod(z, 10) == 0);
            if (joined || cliff) level.setBlock(p, strata(p.getY() - ground).defaultBlockState(), Block.UPDATE_CLIENTS);
            // 足元の先まで崖を見下ろせるよう、床の外側はガラスにする。
            if (deck) level.setBlock(p, (joined || p.getX() <= GALLERY + 2 ? Blocks.SMOOTH_STONE : Blocks.GLASS).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int i = 0; i < HEIGHT; i++) for (int z = -70; z <= -68; z++) {
            for (int y = 0; y < i; y++) set(level, new BlockPos(ORES_X0 + i, ground + y, z), Blocks.SMOOTH_STONE);
            level.setBlock(new BlockPos(ORES_X0 + i, ground + i, z), Blocks.SMOOTH_QUARTZ_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        }

        var station = new BlockPos(66, top + 1, -64);
        var rim = station(level, station, owner, 10, 20, HEIGHT, 0, 4, Items.REDSTONE).rim;
        if (level.getBlockEntity(station) instanceof OpenPitStationBlockEntity be) {
            be.modules().setStackInSlot(0, stack("ore_extraction_module"));
            be.modules().setStackInSlot(1, stack("wireless_power_module"));
        }
        // 搬出先は2つ続きのチェスト。鉱石の種類が多いので、1つでは足りないことがある。
        for (int i = 1; i <= 2; i++) {
            level.setBlock(station.east(i), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
                    .setValue(ChestBlock.TYPE, i == 1 ? ChestType.LEFT : ChestType.RIGHT), Block.UPDATE_CLIENTS);
        }

        // アンドロイド4体に積み替えて、幸運とシルクタッチの採れ方を比べる。
        if (level.getBlockEntity(station.east(3).north(4)) instanceof ChestBlockEntity kit) {
            var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            for (int i = 0; i < 8; i++) {
                var upgrade = stack("android_mining_upgrade");
                upgrade.enchant(enchantments.getOrThrow(i < 4 ? Enchantments.FORTUNE : Enchantments.SILK_TOUCH), i < 4 ? 3 : 1);
                kit.setItem(18 + i, upgrade);
            }
        }

        int shift = rim.length() + 3;
        var random = RandomSource.create(2900);
        for (int vein = 0; vein < 110; vein++) {
            // 見物台から見える面に多めに置く。
            int x = random.nextInt(5) < 2 ? rim.x0() : rim.x0() + random.nextInt(rim.width());
            int rise = random.nextInt(HEIGHT - 2), z = rim.z0() + random.nextInt(rim.length()), roll = random.nextInt(8);
            for (int i = 2 + random.nextInt(4); i > 0; i--) {
                var ore = buried(rise, roll).defaultBlockState();
                level.setBlock(new BlockPos(x, ground + rise, z), ore, Block.UPDATE_CLIENTS);
                level.setBlock(new BlockPos(x, ground + rise, z + shift), ore, Block.UPDATE_CLIENTS);
                switch (random.nextInt(4)) {
                    case 0 -> x = Math.min(rim.x1(), x + 1);
                    case 1 -> rise = Math.min(HEIGHT - 3, rise + 1);
                    case 2 -> z = Math.min(rim.z1(), z + 1);
                    default -> z = Math.max(rim.z0(), z - 1);
                }
            }
        }
        // 範囲と見本の境目。
        for (int z = rim.z1() + 1; z <= rim.z1() + 3; z++) for (int y = ground; y <= top; y++) {
            set(level, new BlockPos(rim.x0(), y, z), Blocks.SMOOTH_QUARTZ);
        }

        int rail = GALLERY + 4;
        for (int z = rim.z0(); z <= ORES_Z1; z++) set(level, new BlockPos(rail, top + 1, z), Blocks.GLASS);
        // 案内板は1行に縮めて表示するので、離れて読める長さにする。
        label(level, new BlockPos(rail, top + 1, rim.z1() + 2), Direction.WEST, "← 抽出　見本 →");
        // 夜でも鉱石の色が分かるように、崖の手前へ見えない光源を並べる。
        for (int z = rim.z0() + 2; z <= ORES_Z1; z += 5) for (int rise = 3; rise <= HEIGHT + 2; rise += 5) {
            set(level, new BlockPos(rim.x0() - 2, ground + rise, z), Blocks.LIGHT);
        }
        var restore = new BlockPos(GALLERY, top + 1, rim.z1() + 2);
        set(level, restore, Blocks.COMMAND_BLOCK);
        if (level.getBlockEntity(restore) instanceof CommandBlockEntity be) {
            be.getCommandBlock().setCommand("clone %d %d %d %d %d %d %d %d %d".formatted(rim.x0(), ground, rim.z0() + shift,
                    rim.x1(), top, rim.z1() + shift, rim.x0(), ground, rim.z0()));
        }
        set(level, restore.above(), Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR));
        label(level, restore.north(2), Direction.EAST, "左のボタンで元に戻す");
        label(level, station.offset(-3, 0, -4), Direction.NORTH, "開始したら西の見物台へ");
        Singulo.LOGGER.info("SINGULO_SHOWCASE_OPEN_PIT_ORES {} rim {}", station, rim);
    }

    /** 何種類もの石でできた岩山を、浮いたまま掘って質量ペレットに変える。鉱石の中身は左のチェストに残る。 */
    static void pellets(ServerLevel level, int ground, UUID owner) {
        var station = new BlockPos(94, ground, -56);
        var rim = station(level, station, owner, 16, 16, 2, 0, 4, stack("mass_pellet").getItem()).rim;
        if (level.getBlockEntity(station) instanceof OpenPitStationBlockEntity be) {
            be.modules().setStackInSlot(0, stack("mass_pellet_module"));
            be.modules().setStackInSlot(1, stack("antigravity_module"));
            be.modules().setStackInSlot(2, stack("wireless_power_module"));
            for (int i = 3; i < 5; i++) be.modules().setStackInSlot(i, stack("mining_speed_module"));
        }
        var random = RandomSource.create(16);
        var rocks = new Block[]{Blocks.STONE, Blocks.STONE, Blocks.DEEPSLATE, Blocks.GRANITE, Blocks.ANDESITE, Blocks.TUFF};
        for (var p : BlockPos.betweenClosed(rim.x0(), ground, rim.z0(), rim.x1(), ground + 5, rim.z1())) {
            // 2マス角のかたまりで石を変え、縁は少し崩す。
            int edge = Math.min(Math.min(p.getX() - rim.x0(), rim.x1() - p.getX()), Math.min(p.getZ() - rim.z0(), rim.z1() - p.getZ()));
            if (p.getY() - ground > 3 + edge) continue;
            int patch = Math.floorMod(Integer.hashCode((p.getX() >> 1) * 31 + (p.getZ() >> 1) * 17 + (p.getY() >> 1) * 7), rocks.length);
            var block = random.nextInt(24) == 0 ? ore(random.nextInt(12), p.getY() - ground < 3) : rocks[patch];
            level.setBlock(p, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        label(level, station.offset(-3, 0, -4), Direction.NORTH, "岩を質量ペレットに");
        Singulo.LOGGER.info("SINGULO_SHOWCASE_OPEN_PIT_PELLETS {} rim {}", station, rim);
    }

    /** 崖の地層。下からネザーラック、深層岩、石、土、草。 */
    private static Block strata(int rise) {
        return rise < 4 ? Blocks.NETHERRACK : rise < 8 ? Blocks.DEEPSLATE : rise < HEIGHT - 2 ? Blocks.STONE
                : rise < HEIGHT - 1 ? Blocks.DIRT : Blocks.GRASS_BLOCK;
    }

    private static Block buried(int rise, int roll) {
        if (rise < 4) return roll < 3 ? Blocks.NETHER_QUARTZ_ORE : roll < 6 ? Blocks.NETHER_GOLD_ORE : Blocks.ANCIENT_DEBRIS;
        boolean deep = rise < 8;
        return switch (roll) {
            case 0 -> deep ? Blocks.DEEPSLATE_DIAMOND_ORE : Blocks.COAL_ORE;
            case 1 -> deep ? Blocks.DEEPSLATE_IRON_ORE : Blocks.IRON_ORE;
            case 2 -> deep ? Blocks.DEEPSLATE_GOLD_ORE : Blocks.GOLD_ORE;
            case 3 -> deep ? Blocks.DEEPSLATE_REDSTONE_ORE : Blocks.REDSTONE_ORE;
            case 4 -> deep ? Blocks.DEEPSLATE_LAPIS_ORE : Blocks.LAPIS_ORE;
            case 5 -> deep ? Blocks.DEEPSLATE_DIAMOND_ORE : Blocks.DIAMOND_ORE;
            case 6 -> deep ? Blocks.DEEPSLATE_EMERALD_ORE : Blocks.EMERALD_ORE;
            default -> deep ? Blocks.DEEPSLATE_COPPER_ORE : Blocks.COPPER_ORE;
        };
    }

    static void wide(ServerLevel level, int ground, UUID owner) {
        var station = new BlockPos(142, ground, 0);
        var plan = station(level, station, owner, 80, 80, 3, 0, 8, Items.DIRT);
        label(level, station.offset(-3, 0, -4), Direction.NORTH, "上限の80×80　離れても採掘が続くか確認");
        Singulo.LOGGER.info("SINGULO_SHOWCASE_OPEN_PIT_WIDE {} rim {} chunks {}", station, plan.rim, plan.chunks().size());
    }

    private static OpenPitPlan station(ServerLevel level, BlockPos pos, UUID owner, int width, int length, int depth, int step, int crew, Item bulk) {
        set(level, pos, SinguloBlocks.OPEN_PIT_STATION.get().defaultBlockState().setValue(OpenPitStationBlock.FACING, Direction.NORTH));
        energy(level, pos.below());
        var be = (OpenPitStationBlockEntity) level.getBlockEntity(pos);
        var tag = be.saveWithoutMetadata(level.registryAccess());
        tag.putInt("width", width);
        tag.putInt("length", length);
        tag.putInt("depth", depth);
        tag.putInt("step", step);
        tag.putInt("crewLimit", crew);
        tag.putInt("energy", OpenPitStationBlockEntity.CAPACITY);
        be.loadWithComponents(tag, level.registryAccess());
        be.setOwner(owner);
        // 搬入は西、東の順に試す。量の多い物を先に倉庫へ入れ、残りをチェストへ入れる。
        vault(level, pos.west(), bulk);
        set(level, pos.east(), Blocks.CHEST);
        var kit = pos.east(3).north(4);
        set(level, kit, Blocks.CHEST);
        if (level.getBlockEntity(kit) instanceof ChestBlockEntity chest) {
            chest.setItem(0, stack("wireless_power_module"));
            for (int i = 1; i <= 4; i++) chest.setItem(i, stack("mining_speed_module"));
            chest.setItem(5, stack("antigravity_module"));
            chest.setItem(6, stack("discard_filter_module"));
            chest.setItem(7, stack("ore_extraction_module"));
            chest.setItem(8, stack("mass_pellet_module"));
            chest.setItem(9, stack("android_mining_upgrade"));
        }
        ShowcaseHarness.crew(level, pos, Direction.NORTH, owner, 8, crew);
        return be.plan();
    }

    private static void vault(ServerLevel level, BlockPos pos, Item item) {
        set(level, pos, SinguloBlocks.HORIZON_VAULT.get());
        if (level.getBlockEntity(pos) instanceof HorizonVaultBlockEntity vault) vault.insert(new ItemStack(item), false);
    }

    private static Block ore(int roll, boolean deep) {
        return switch (roll) {
            case 0, 1, 2, 3 -> Blocks.COAL_ORE;
            case 4, 5, 6 -> Blocks.IRON_ORE;
            case 7, 8 -> deep ? Blocks.REDSTONE_ORE : Blocks.COPPER_ORE;
            case 9, 10 -> Blocks.GOLD_ORE;
            default -> deep ? Blocks.DIAMOND_ORE : Blocks.EMERALD_ORE;
        };
    }

    private static void tree(ServerLevel level, BlockPos foot) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 3; y <= 5; y++) {
            int reach = y == 5 ? 1 : 2;
            if (Math.abs(x) > reach || Math.abs(z) > reach || Math.abs(x) == 2 && Math.abs(z) == 2) continue;
            set(level, foot.offset(x, y, z), Blocks.OAK_LEAVES);
        }
        for (int y = 0; y < 5; y++) set(level, foot.above(y), Blocks.OAK_LOG);
    }
}
