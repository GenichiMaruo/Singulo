package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 防衛戦の部隊がブロックを壊す決まり（0.25.0）。
 * <ul>
 *   <li>壊せるのは、ビーコンの壊せる区画の中だけ。起動した人の名義で壊す（{@code BlockEvent.BreakEvent}。シールド許可証・ほかの MOD の土地保護・
 *       スポーン保護で起動した人が壊せないブロックは、部隊も壊せない）。ティア4以上のシールドの中では壊せない</li>
 *   <li>部隊の役にかかわらず、プレイヤーが採掘できる障害物を壊す。</li>
 *   <li>壊した物は、壊した個体が持ち去る。中身のあるブロックは、移設レンチで外したときと同じく中身ごと1つのアイテムになる（増えも減りもしない）</li>
 *   <li>自己修復の装甲壁は持ち去れず、少したつとその場で直る</li>
 *   <li>壊したブロックの元の場所と向きは、ビーコンの建て直しの印になる</li>
 * </ul>
 */
public final class RaidBreach {
    private RaidBreach() {}

    public static final TagKey<Block> UNBREAKABLE = TagKey.create(Registries.BLOCK, Singulo.id("raid_unbreakable"));
    /** 破砕型が振り切りの構えになるまでに受ける妨害の数と、振り切りの予告の長さ（tick）。 */
    public static final int SHRUG_AFTER = 3, SHRUG_WARN = 40;

    /** 壁を探す短い視線（最長7ブロック）。clip が端点の外側へ少し伸ばす分も含む。 */
    static boolean rayLoaded(ServerLevel level, Vec3 from, Vec3 to) {
        return LoadedChunks.area(level, Mth.floor(Math.min(from.x, to.x) - 1.0E-6), Mth.floor(Math.min(from.z, to.z) - 1.0E-6),
                Mth.floor(Math.max(from.x, to.x) + 1.0E-6), Mth.floor(Math.max(from.z, to.z) + 1.0E-6));
    }

    static boolean enabled() {
        return !ServerConfig.SPEC.isLoaded() || ServerConfig.RAID_BLOCK_BREAKING.get();
    }

    static boolean otherModContents() {
        return !ServerConfig.SPEC.isLoaded() || ServerConfig.RAID_BREAK_OTHER_MOD_CONTENTS.get();
    }

    /** 衝突は候補選びで、採掘の可否は起動者の権限で判定する。 */
    public static boolean mayBreak(ServerLevel level, Raider r, LureBeaconBlockEntity beacon, BlockPos pos) {
        long expected = beacon.session();
        if (!enabled() || !beacon.commands(r, expected) || pos.equals(beacon.getBlockPos()) || !beacon.inZone(pos) || !LoadedChunks.at(level, pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.liquid() || state.getDestroySpeed(level, pos) < 0 || state.is(UNBREAKABLE)) {
            return false;
        }
        var contents = level.getBlockEntity(pos);
        if (contents instanceof io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity box
                && box.phase() != io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity.Phase.OPEN) return false;
        if (state.getBlock() instanceof RaidArmorWallBlock && !RaidArmorWallBlock.standing(state)) return false;
        if (!otherModContents() && state.hasBlockEntity()) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (!Singulo.MODID.equals(id.getNamespace()) && !"minecraft".equals(id.getNamespace())) return false;
        }
        var player = beacon.actor(level);
        if (!level.mayInteract(player, pos) || state.getDestroyProgress(player, level, pos) <= 0) return false;
        // シールド: 範囲内のモブはブロックを荒らせない（電力が尽きると壊され始める）
        if (ShieldTowerBlockEntity.shielded(level, r.raidSelf().position(), 4) || ShieldTowerBlockEntity.shielded(level, Vec3.atCenterOf(pos), 4)
                || ShieldTowerBlockEntity.isActiveCrown(level, pos)) {
            return false;
        }
        // 同じ向き・同じ種類のチェストにも別の中身があり得る。許可が出た現物だけを対象にする。
        return !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.neoforged.neoforge.event.level.block.BreakBlockEvent(level, pos, state, player)).isCanceled()
                && beacon.commands(r, expected) && beacon.inZone(pos) && LoadedChunks.state(level, pos) == state
                && level.getBlockEntity(pos) == contents;
    }

    static boolean obstructs(ServerLevel level, BlockPos pos, RuinAndroid android) {
        return !level.getBlockState(pos).getCollisionShape(level, pos,
                net.minecraft.world.phys.shapes.CollisionContext.of(android)).isEmpty();
    }

    /** 壊すのにかかる時間（ふつうの部隊。tick）。硬いほど長い。 */
    public static int breakTicks(ServerLevel level, BlockPos pos) {
        float hardness = Math.max(0, level.getBlockState(pos).getDestroySpeed(level, pos));
        return 30 + Math.round(Math.min(8.5F, hardness) * 20);
    }

    /** 破砕型が壊すのに要る槌の打撃の数。 */
    public static int breakerHits(ServerLevel level, BlockPos pos) {
        float hardness = Math.max(0, level.getBlockState(pos).getDestroySpeed(level, pos));
        return 1 + (int) Math.ceil(Math.min(12.5F, hardness) / 2.5);
    }

    /** 壊して持ち去る（装甲壁は崩すだけ）。壊したら true。 */
    public static boolean breakAndCarry(ServerLevel level, Raider r, LureBeaconBlockEntity beacon, BlockPos pos) {
        long expected = beacon.session();
        if (!mayBreak(level, r, beacon, pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof RaidArmorWallBlock) {
            RaidArmorWallBlock.breach(level, pos, state);
            r.noteRaidProgress();
            return true;
        }
        BlockEntity contents = level.getBlockEntity(pos);
        List<ItemStack> carried = pack(level, pos, state, contents);
        if (!beacon.commands(r, expected) || LoadedChunks.state(level, pos) != state || level.getBlockEntity(pos) != contents) return false;
        boolean packed = contents != null && carried.stream().anyMatch(stack -> stack.is(state.getBlock().asItem()));
        if (packed) level.removeBlockEntity(pos);
        if (!level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_ALL)) {
            if (packed && level.getBlockState(pos) == state) {
                contents.clearRemoved();
                level.setBlockEntity(contents);
            }
            return false;
        }
        if (contents instanceof net.minecraft.world.Container container) container.clearContent();
        if (contents != null) {
            for (var player : level.players()) {
                if (player.containerMenu != player.inventoryMenu && !player.containerMenu.stillValid(player)) player.closeContainer();
            }
        }
        level.levelEvent(2001, pos, Block.getId(state));
        // 撤去に伴う隣接更新で担当者が消えたり、防衛戦が終わったりすることがある。
        if (LoadedChunks.blockEntity(level, beacon.getBlockPos()) != beacon || beacon.isRemoved()) {
            for (var stack : carried) Block.popResource(level, pos, stack);
        } else {
            beacon.mark(pos, state);
            if (beacon.commands(r, expected)) {
                beacon.noteBreach(pos);
                if (!carried.isEmpty()) beacon.rememberSource(r);
                r.raidLoot().addAll(carried);
                r.noteRaidProgress();
            } else {
                for (var stack : carried) beacon.deposit(stack);
            }
        }
        return true;
    }

    /**
     * ブロックを1つのアイテムにする。中身のあるブロックは中身ごと（移設レンチと同じ形）。ブロックエンティティを先に外すので、
     * 外れるときに中身がばらまかれない。アイテムのないブロックは、ふつうの落とし物をすべて持ち去る。
     */
    private static List<ItemStack> pack(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be) {
        ItemStack tool = new ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
        tool.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), 1);
        List<ItemStack> drops = Block.getDrops(state, level, pos, be, null, tool);
        if (be == null || be instanceof io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity) return drops;
        ItemStack item = drops.stream().filter(stack -> stack.is(state.getBlock().asItem())).findFirst().orElse(ItemStack.EMPTY);
        if (item.isEmpty()) return drops;
        return List.of(packContents(level, be, item.copyWithCount(1)));
    }

    /**
     * 中身ごとの物にする（ブロックエンティティの保存と、そのブロックエンティティが物に移す部品）。バニラの入れ物は、置いたときに
     * 物の「中身」の部品（{@code DataComponents.CONTAINER}）で中身を上書きするので、保存だけを入れると、置き直したときに空になる
     * （0.25.0 の不具合。0.26.0 で直した）。保存に加えて、バニラのピックブロックと同じ部品も入れる。
     */
    public static ItemStack packContents(ServerLevel level, BlockEntity be, ItemStack item) {
        // 保存はそのまま全部入れる（移設レンチと同じ。部品と同じ中身を二重に持つが、置くときは上書きなので増えない）
        var tag = be.saveCustomOnly(level.registryAccess());
        if (be instanceof io.github.genichimaruo.singulo.machine.WorldlineAnchorBlockEntity) tag.putInt("radius", -1);
        var components = be.collectComponents();
        if (!tag.isEmpty() || !components.isEmpty()) {
            if (!tag.isEmpty()) item.set(DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(be.getType(), tag));
            item.applyComponents(components);
            item.set(DataComponents.MAX_STACK_SIZE, 1);
        }
        return item;
    }
}
