package io.github.genichimaruo.singulo.item;

import com.mojang.datafixers.util.Pair;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.block.Mirror;

/**
 * 探索コンパス（段階1）。探す遺構を選んで右クリックすると、いちばん近いその遺構を探し、針がそちらを向く（距離も出る）。
 * スニークして右クリックすると探す遺構が切り替わる。探すのは少し重いので、使ったあとは数秒待つ。
 * <p>
 * はじめは地表観測拠点しか探せない。攻略した（保管庫を自分で開けた）遺構の保管庫をスニークして右クリックすると、
 * そこに残る記録でコンパスを調整し、次の遺構（研究棟 → 封鎖培養施設 → 最終実験施設 → 沈んだ炉心区画）も探せるようになる。
 * 廃アンドロイド工場は封鎖培養施設と並ぶ分かれ道で、研究棟で調整すると（封鎖培養施設と一緒に）探せるようになる。
 * 機体格納庫はその先の分かれ道で、地下アンドロイド研究所の保管庫で調整すると探せるようになる。
 */
public class ExplorerCompassItem extends SinguloItem {
    public static final String[] TARGETS = {"observation_post", "research_building", "culture_facility", "final_lab", "sunken_reactor"};
    public static final int SEARCH_CHUNKS = 64;
    /** 分かれ道の遺構（封鎖培養施設と同じ段階）。TARGETS のこの段階まで探せるようになると、一緒に探せる。 */
    public static final String BRANCH = "android_lab";
    static final int BRANCH_LEVEL = 3;
    /** 分かれ道の先の遺構（地下アンドロイド研究所の保管庫で調整すると探せる）。 */
    public static final String HANGAR = "hangar";

    public ExplorerCompassItem(Properties properties, int stage) {
        super(properties.stacksTo(1), stage, false);
    }

    /** 探せる遺構の数（1〜5）。TARGETS の先頭からこの数だけ。 */
    public static int level(ItemStack stack) {
        return Math.max(1, Math.min(TARGETS.length, SinguloComponents.getOrDefault(stack, SinguloComponents.COMPASS_LEVEL.get(), 1)));
    }

    /** 今探せる遺構（調整の段階までの TARGETS と、分かれ道の遺構）。 */
    public static List<String> targets(ItemStack stack) {
        int lv = level(stack);
        List<String> out = new java.util.ArrayList<>(java.util.Arrays.asList(TARGETS).subList(0, lv));
        if (lv >= BRANCH_LEVEL) {
            out.add(BRANCH);
            if (SinguloComponents.getOrDefault(stack, SinguloComponents.COMPASS_HANGAR.get(), false)) {
                out.add(HANGAR);
            }
        }
        return out;
    }

    public static int target(ItemStack stack) {
        return Math.floorMod(SinguloComponents.getOrDefault(stack, SinguloComponents.HOLO_SIZE.get(), 0), targets(stack).size());
    }

    /** 今探す遺構のID。 */
    public static String targetId(ItemStack stack) {
        return targets(stack).get(target(stack));
    }

    /**
     * コンパスの調整: 攻略した遺構の保管庫をスニークして右クリックする。調整できるのは、いま探せるいちばん奥の遺構の
     * 保管庫で、その遺構の保管庫を自分で開けたことがある（RuinDiscovery）ときだけ。
     */
    @Override
    public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player == null || !player.isSecondaryUseActive()
                || !(level.getBlockEntity(context.getClickedPos()) instanceof io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity cache)) {
            return net.minecraft.world.InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        ItemStack stack = context.getItemInHand();
        int lv = level(stack);
        if (BRANCH.equals(cache.ruin()) && lv >= BRANCH_LEVEL) {
            return tuneHangar(player, level, context.getClickedPos(), stack);
        }
        if (lv >= TARGETS.length) {
            player.displayClientMessage(Component.translatable("compass.singulo.max"), true);
            return net.minecraft.world.InteractionResult.FAIL;
        }
        String deepest = TARGETS[lv - 1];
        Component deepestName = Component.translatable("ruin.singulo." + deepest);
        if (!deepest.equals(cache.ruin())) {
            player.displayClientMessage(Component.translatable("compass.singulo.wrong_cache", deepestName), true);
            return net.minecraft.world.InteractionResult.FAIL;
        }
        boolean cleared = io.github.genichimaruo.singulo.ruin.RuinDiscovery.discovered(player).stream()
                .anyMatch(d -> d.ruin().equals(deepest));
        if (!cleared) {
            player.displayClientMessage(Component.translatable("compass.singulo.not_cleared", deepestName), true);
            return net.minecraft.world.InteractionResult.FAIL;
        }
        upgrade(stack);
        player.displayClientMessage(lv + 1 == BRANCH_LEVEL
                ? Component.translatable("compass.singulo.upgraded_branch", Component.translatable("ruin.singulo." + TARGETS[lv]),
                        Component.translatable("ruin.singulo." + BRANCH))
                : Component.translatable("compass.singulo.upgraded", Component.translatable("ruin.singulo." + TARGETS[lv])), true);
        level.playSound(null, context.getClickedPos(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1.0F, 0.7F);
        level.playSound(null, context.getClickedPos(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.2F);
        if (level instanceof ServerLevel server) {
            BlockPos p = context.getClickedPos();
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT, p.getX() + 0.5, p.getY() + 1.2, p.getZ() + 0.5,
                    30, 0.4, 0.4, 0.4, 0.6);
        }
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    /** 地下アンドロイド研究所の保管庫での調整: 機体格納庫も探せるようにして、それを選ぶ。 */
    private static net.minecraft.world.InteractionResult tuneHangar(Player player, Level level, BlockPos at, ItemStack stack) {
        Component labName = Component.translatable("ruin.singulo." + BRANCH);
        if (SinguloComponents.getOrDefault(stack, SinguloComponents.COMPASS_HANGAR.get(), false)) {
            player.displayClientMessage(Component.translatable("compass.singulo.already_tuned"), true);
            return net.minecraft.world.InteractionResult.FAIL;
        }
        boolean cleared = io.github.genichimaruo.singulo.ruin.RuinDiscovery.discovered(player).stream()
                .anyMatch(d -> d.ruin().equals(BRANCH));
        if (!cleared) {
            player.displayClientMessage(Component.translatable("compass.singulo.not_cleared", labName), true);
            return net.minecraft.world.InteractionResult.FAIL;
        }
        SinguloComponents.set(stack, SinguloComponents.COMPASS_HANGAR.get(), true);
        SinguloComponents.set(stack, SinguloComponents.HOLO_SIZE.get(), targets(stack).indexOf(HANGAR));
        player.displayClientMessage(Component.translatable("compass.singulo.upgraded", Component.translatable("ruin.singulo." + HANGAR)), true);
        level.playSound(null, at, SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1.0F, 0.7F);
        level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.2F);
        if (level instanceof ServerLevel server) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5,
                    30, 0.4, 0.4, 0.4, 0.6);
        }
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    /** 調整段階を1つ上げ、新しく探せるようになった遺構を選ぶ。 */
    public static void upgrade(ItemStack stack) {
        int lv = Math.min(TARGETS.length, level(stack) + 1);
        SinguloComponents.set(stack, SinguloComponents.COMPASS_LEVEL.get(), lv);
        SinguloComponents.set(stack, SinguloComponents.HOLO_SIZE.get(), lv - 1);
        stack.getOrCreateTag().remove("LodestonePos"); stack.getOrCreateTag().remove("LodestoneDimension");
    }

    /** 今の針の向き先（なければ null）。クライアントの針の角度にも使う。 */
    public static GlobalPos pointing(ItemStack stack) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains("LodestonePos")) return null;
        return net.minecraft.world.level.Level.RESOURCE_KEY_CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag.get("LodestoneDimension"))
                .result().map(d -> GlobalPos.of(d, io.github.genichimaruo.singulo.compat.Legacy.readBlockPos(tag, "LodestonePos").orElse(BlockPos.ZERO))).orElse(null);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (player.isShiftKeyDown()) {
            SinguloComponents.set(stack, SinguloComponents.HOLO_SIZE.get(), target(stack) + 1);
            stack.getOrCreateTag().remove("LodestonePos"); stack.getOrCreateTag().remove("LodestoneDimension");
            player.displayClientMessage(Component.translatable("compass.singulo.target",
                    Component.translatable("ruin.singulo." + targetId(stack))), true);
            return InteractionResultHolder.success(stack);
        }
        ServerLevel server = (ServerLevel) level;
        String rid = targetId(stack);
        Optional<Holder.Reference<Structure>> holder = server.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolder(ResourceKey.create(Registries.STRUCTURE, Singulo.id(rid)));
        Pair<BlockPos, Holder<Structure>> found = holder.isEmpty() ? null : server.getChunkSource().getGenerator()
                .findNearestMapStructure(server, HolderSet.direct(holder.get()), player.blockPosition(), SEARCH_CHUNKS, false);
        player.getCooldowns().addCooldown(this, 60);
        if (found == null) {
            stack.getOrCreateTag().remove("LodestonePos"); stack.getOrCreateTag().remove("LodestoneDimension");
            player.displayClientMessage(Component.translatable("compass.singulo.not_found",
                    Component.translatable("ruin.singulo." + rid)), true);
            return InteractionResultHolder.fail(stack);
        }
        // 地下アンドロイド研究所は、施設の真ん中ではなく主立坑（探す位置そのもの）を指す。前室のある遺構は入口の真上を指す
        BlockPos p = rid.equals(BRANCH) ? found.getFirst() : ENTRANCES.containsKey(rid)
                ? entrance(server, found.getFirst(), holder.get().value(), rid)
                : center(server, found.getFirst(), holder.get().value());
        stack.getOrCreateTag().put("LodestonePos", net.minecraft.nbt.NbtUtils.writeBlockPos(p));
        stack.getOrCreateTag().put("LodestoneDimension", net.minecraft.world.level.Level.RESOURCE_KEY_CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, level.dimension()).result().orElseThrow());
        stack.getOrCreateTag().putBoolean("LodestoneTracked", false);
        int dist = (int) Math.sqrt(player.blockPosition().distSqr(new BlockPos(p.getX(), player.getBlockY(), p.getZ())));
        player.displayClientMessage(Component.translatable("compass.singulo.found",
                Component.translatable("ruin.singulo." + rid), dist), true);
        level.playSound(null, player.blockPosition(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1.0F, 1.0F);
        return InteractionResultHolder.success(stack);
    }

    /**
     * 前室のある遺構の入口（構造物の型紙の中の位置。tools/ruins.py の FL_ENTRANCE・SR_ENTRANCE と同じ）。
     * 最終実験施設は西の連絡坑道の、岩に埋もれた端。沈んだ炉心区画は、崩れた昇降機の立坑の上の端。機体格納庫は、崩れた
     * 搬入昇降機の立坑の上の端（tools/hangar_ruin.py の HG_ENTRANCE）。
     */
    static final java.util.Map<String, BlockPos> ENTRANCES = java.util.Map.of(
            "final_lab", new BlockPos(0, 6, 65),
            "sunken_reactor", new BlockPos(48, 35, 82),
            "hangar", new BlockPos(29, 35, 78));

    /**
     * 見つかった遺構の入口の真上（地面の高さはそのまま）。構造物の始まりの型紙の位置と向きから、型紙の中の入口の位置を
     * 実際の位置に直す（読めなければ建物全体の中心）。
     */
    static BlockPos entrance(ServerLevel server, BlockPos found, Structure structure, String ruinId) {
        net.minecraft.world.level.ChunkPos cp = new net.minecraft.world.level.ChunkPos(found);
        var start = server.getChunk(cp.x, cp.z, net.minecraft.world.level.chunk.ChunkStatus.STRUCTURE_STARTS)
                .getStartForStructure(structure);
        if (start == null || !start.isValid() || start.getPieces().isEmpty()
                || !(start.getPieces().get(0) instanceof PoolElementStructurePiece piece)) {
            return center(server, found, structure);
        }
        return antechamberEntrance(server, piece, found, ruinId)
                .orElseGet(() -> center(server, found, structure));
    }

    /** 前室のある遺構の入口の真上（高さは found のまま）。施設転写機（0.27.0）が、まだ置いていない始まりの型紙から目印を求める。 */
    public static Optional<BlockPos> entranceOf(ServerLevel server, PoolElementStructurePiece piece, BlockPos found, String ruinId) {
        return antechamberEntrance(server, piece, found, ruinId);
    }

    static Optional<BlockPos> antechamberEntrance(ServerLevel server, PoolElementStructurePiece piece, BlockPos found, String ruinId) {
        // Jigsaw pieces persist their template ID, even when the active start pool changes.
        // A legacy piece or a data pack's different piece has no 0.22 entrance to target.
        boolean expanded = StructurePoolElement.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, server.registryAccess()), piece.getElement())
                .result().filter(CompoundTag.class::isInstance).map(CompoundTag.class::cast)
                .map(tag -> tag.getString("location").equals(Singulo.id("ruins/" + ruinId + "_antechamber").toString()))
                .orElse(false);
        if (!expanded || !ENTRANCES.containsKey(ruinId)) return Optional.empty();
        BlockPos at = piece.getPosition().offset(StructureTemplate.transform(
                ENTRANCES.get(ruinId), Mirror.NONE, piece.getRotation(), BlockPos.ZERO));
        if (!piece.getBoundingBox().isInside(at)) return Optional.empty();
        return Optional.of(new BlockPos(at.getX(), found.getY(), at.getZ()));
    }

    /**
     * 見つかった遺構の、建物全体の中心（地面の高さはそのまま）。見つけた位置は配置の基準のチャンクなので、
     * その構造物の始まりを読み、全体を囲む範囲の中心にする（読めなければ見つけた位置のまま）。
     */
    static BlockPos center(ServerLevel server, BlockPos found, Structure structure) {
        net.minecraft.world.level.ChunkPos cp = new net.minecraft.world.level.ChunkPos(found);
        var start = server.getChunk(cp.x, cp.z, net.minecraft.world.level.chunk.ChunkStatus.STRUCTURE_STARTS)
                .getStartForStructure(structure);
        if (start == null || !start.isValid()) {
            return found;
        }
        BlockPos c = start.getBoundingBox().getCenter();
        return new BlockPos(c.getX(), found.getY(), c.getZ());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("compass.singulo.target", Component.translatable("ruin.singulo." + targetId(stack)))
                .withStyle(ChatFormatting.GRAY));
        int lv = level(stack);
        tooltip.add(Component.translatable("compass.singulo.level", lv, TARGETS.length).withStyle(ChatFormatting.GRAY));
        if (lv < TARGETS.length) {
            tooltip.add(Component.translatable("compass.singulo.hint",
                    Component.translatable("ruin.singulo." + TARGETS[lv - 1])).withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
