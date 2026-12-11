package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.ruin.RuinSeeding;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 施設転写機（0.27.0、段階2〜5）。古い版で作られたチャンクのために生まれなかった遺構を、今の版の配置で本来の場所に一度だけ生む
 * （{@link RuinSeeding}）。この段階までの遺構を生める（{@link RuinSeeding#TIERS}）。
 * <ul>
 *   <li>何もない所で使う: 近く（{@value RuinSeeding#SEARCH_CHUNKS} チャンク）で、選んだ遺構が生まれなかった所を探し、目印の座標と距離を知らせる。
 *       持っている間、近ければ目印に光の柱が立つ（持つ人だけに見える）。スニークして使うと、生む遺構を切り替える。</li>
 *   <li>目印から {@value RuinSeeding#REACH} ブロック以内のブロックに使う: 生む遺構と上書きする範囲を赤字で警告する。30 秒以内に
 *       同じ所へスニークしながらもう一度使うと生む（1つ使う）。</li>
 *   <li>確かめること: 使ってよい人か（施設再構築装置と同じサーバー設定）、範囲のチャンクがすべて読み込まれている、範囲にほかの人がいない、
 *       範囲にスポーン保護・シールドで守られた所がない。</li>
 * </ul>
 */
public final class FacilityImprinterItem extends SinguloItem {
    private static final long CONFIRM_TICKS = 20 * 30;
    private static final int SEARCH_COOLDOWN = 60;
    /** 目印の光の柱を見せる距離（ブロック、水平）。 */
    private static final int BEAM_RANGE = 64;
    private final int tier;
    private final Map<ServerPlayer, Target> confirmations = new WeakHashMap<>();
    private final Map<ServerPlayer, Object> searches = new WeakHashMap<>();

    private record Target(ServerLevel level, String ruin, ChunkPos chunk, BoundingBox bounds, ItemStack stack, long expiration) {
        boolean matches(ServerLevel actual, RuinSeeding.Site site, ItemStack item) {
            return level == actual && ruin.equals(site.ruin()) && chunk.equals(site.chunk()) && bounds.equals(site.bounds())
                    && stack == item && expiration >= actual.getGameTime();
        }
    }

    public FacilityImprinterItem(Properties properties, int tier) {
        super(properties.stacksTo(1), tier, false);
        this.tier = tier;
    }

    public int tier() {
        return tier;
    }

    /** この段階で生める遺構（並びは選ぶ順）。 */
    public static List<String> targets(int tier) {
        List<String> out = new ArrayList<>();
        RuinSeeding.TIERS.forEach((ruin, t) -> {
            if (t <= tier) out.add(ruin);
        });
        return out;
    }

    public String targetId(ItemStack stack) {
        List<String> list = targets(tier);
        return list.get(Math.floorMod(SinguloComponents.getOrDefault(stack, SinguloComponents.HOLO_SIZE.get(), 0), list.size()));
    }

    private static void clearMarker(ItemStack stack) {
        var tag = stack.getTag();
        if (tag == null) return;
        tag.remove("LodestonePos");
        tag.remove("LodestoneDimension");
        tag.remove("LodestoneTracked");
    }

    private static Component ruinName(String ruin) {
        return Component.translatable("ruin.singulo." + ruin);
    }

    // ------------------------------------------------------------------ 探す・切り替える

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.pass(stack);
        if (player.isShiftKeyDown()) {
            SinguloComponents.set(stack, SinguloComponents.HOLO_SIZE.get(), Math.floorMod(SinguloComponents.getOrDefault(stack, SinguloComponents.HOLO_SIZE.get(), 0) + 1,
                    targets(tier).size()));
            clearMarker(stack);
            confirmations.remove(sp);
            searches.remove(sp);
            sp.displayClientMessage(Component.translatable("item.singulo.facility_imprinter.target", ruinName(targetId(stack))), true);
            return InteractionResultHolder.success(stack);
        }
        String ruin = targetId(stack);
        player.getCooldowns().addCooldown(this, SEARCH_COOLDOWN);
        sp.displayClientMessage(Component.translatable("item.singulo.facility_imprinter.searching", ruinName(ruin)), true);
        Object request = new Object();
        searches.put(sp, request);
        RuinSeeding.findMissing(server, ruin, player.blockPosition()).thenAccept(found -> {
            // 結果が返るまでに対象や持ち物が変わったら、古い目印を付けない。
            if (!searches.remove(sp, request) || sp.isRemoved() || sp.level() != server
                    || sp.getItemInHand(hand) != stack || !targetId(stack).equals(ruin)) return;
            report(server, sp, stack, ruin, found);
        });
        return InteractionResultHolder.consume(stack);
    }

    private static void report(ServerLevel level, ServerPlayer player, ItemStack stack, String ruin, Optional<RuinSeeding.Site> found) {
        if (found.isEmpty()) {
            clearMarker(stack);
            player.displayClientMessage(Component.translatable("item.singulo.facility_imprinter.not_found", ruinName(ruin),
                    RuinSeeding.SEARCH_CHUNKS * 16), false);
            return;
        }
        BlockPos m = found.get().marker();
        stack.getOrCreateTag().put("LodestonePos", net.minecraft.nbt.NbtUtils.writeBlockPos(m));
        stack.getOrCreateTag().putString("LodestoneDimension", level.dimension().location().toString());
        stack.getOrCreateTag().putBoolean("LodestoneTracked", false);
        int dist = (int) Math.sqrt(player.blockPosition().distSqr(new BlockPos(m.getX(), player.getBlockY(), m.getZ())));
        player.displayClientMessage(Component.translatable("item.singulo.facility_imprinter.found", ruinName(ruin),
                m.getX(), m.getZ(), dist, RuinSeeding.REACH).withStyle(ChatFormatting.AQUA), false);
        level.playSound(null, player.blockPosition(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.PLAYERS, 1.0F, 0.8F);
    }

    /** 持っている間、見つけた目印に光の柱を立てる（持つ人だけ。近いときだけ）。 */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!selected || !(level instanceof ServerLevel server) || !(entity instanceof ServerPlayer player)
                || (level.getGameTime() + slot) % 10 != 0) return;
        GlobalPos t = ExplorerCompassItem.pointing(stack);
        if (t == null || !t.dimension().equals(level.dimension())) return;
        BlockPos m = t.pos();
        double dx = m.getX() + 0.5 - player.getX(), dz = m.getZ() + 0.5 - player.getZ();
        if (dx * dx + dz * dz > BEAM_RANGE * BEAM_RANGE) return;
        int base = m.getY();
        for (int i = 0; i < 12; i++) {
            server.sendParticles(player, ParticleTypes.END_ROD, true, m.getX() + 0.5, base + 0.3 + i * 1.5, m.getZ() + 0.5,
                    1, 0.05, 0.2, 0.05, 0);
        }
        server.sendParticles(player, ParticleTypes.ENCHANT, true, m.getX() + 0.5, base + 0.2, m.getZ() + 0.5,
                6, RuinSeeding.REACH * 0.5, 0.1, RuinSeeding.REACH * 0.5, 0.2);
    }

    // ------------------------------------------------------------------ 生む

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(context.getLevel() instanceof ServerLevel level) || !(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.PASS;
        }
        ItemStack stack = context.getItemInHand();
        String ruin = targetId(stack);
        RuinSeeding.Site site = RuinSeeding.siteAt(level, ruin, context.getClickedPos());
        if (site == null) {
            confirmations.remove(player);
            return InteractionResult.PASS;               // 目印の近くでなければ、何もない所で使ったのと同じ（探す・切り替える）
        }
        return imprint(level, player, stack, site, context.getClickedPos());
    }

    /** 目印の近くで使ったとき: 確かめて、警告するか（確認済みなら）生む。 */
    public InteractionResult imprint(ServerLevel level, ServerPlayer player, ItemStack stack, RuinSeeding.Site site, BlockPos clicked) {
        String ruin = site.ruin();
        if (player.isSpectator()) return InteractionResult.FAIL;
        String denial = FacilityReconstructorItem.denial(player);
        if (denial != null) return refuse(player, denial);
        if (!RuinSeeding.ready(level, site)) return refuse(player, "not_loaded");
        if (protectedArea(level, player, site)) return refuse(player, "protected");
        if (!level.getPlayers(p -> p != player && !p.isSpectator() && p.getBoundingBox().intersects(site.area())).isEmpty()) {
            return refuse(player, "occupied");
        }
        var pending = confirmations.remove(player);
        var b = site.bounds();
        if (!player.isSecondaryUseActive() || pending == null || !pending.matches(level, site, stack)) {
            player.sendSystemMessage(Component.translatable("item.singulo.facility_imprinter.warning", ruinName(ruin),
                    b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()).withStyle(ChatFormatting.RED));
            confirmations.put(player, new Target(level, ruin, site.chunk(), b, stack, level.getGameTime() + CONFIRM_TICKS));
            return InteractionResult.CONSUME;
        }
        if (!RuinSeeding.place(level, site)) return refuse(player, "failed");
        if (!player.getAbilities().instabuild) stack.shrink(1);
        player.sendSystemMessage(Component.translatable("item.singulo.facility_imprinter.complete", ruinName(ruin)));
        level.playSound(null, clicked, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 0.7F);
        return InteractionResult.SUCCESS;
    }

    /** 設置範囲にスポーン保護またはシールドの保護が重なるか。 */
    static boolean protectedArea(ServerLevel level, ServerPlayer player, RuinSeeding.Site site) {
        BoundingBox bounds = site.bounds();
        BlockPos spawn = level.getSharedSpawnPos();
        // スポーン保護は X/Z の正方形。スポーンに一番近い範囲内のブロックで判定できる。
        BlockPos closestToSpawn = new BlockPos(Mth.clamp(spawn.getX(), bounds.minX(), bounds.maxX()),
                bounds.minY(), Mth.clamp(spawn.getZ(), bounds.minZ(), bounds.maxZ()));
        return !level.mayInteract(player, closestToSpawn) || ShieldTowerBlockEntity.lockedInBox(level, bounds, player);
    }

    private InteractionResult refuse(ServerPlayer player, String key) {
        confirmations.remove(player);
        player.displayClientMessage(Component.translatable("item.singulo.facility_imprinter." + key), false);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("item.singulo.facility_imprinter.target", ruinName(targetId(stack))).withStyle(ChatFormatting.GRAY));
        List<String> list = targets(tier);
        Component names = Component.empty();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) names = names.copy().append(", ");
            names = names.copy().append(ruinName(list.get(i)));
        }
        tooltip.add(Component.translatable("item.singulo.facility_imprinter.covers", names).withStyle(ChatFormatting.DARK_GRAY));
        GlobalPos t = ExplorerCompassItem.pointing(stack);
        if (t != null) {
            BlockPos m = t.pos();
            tooltip.add(Component.translatable("item.singulo.facility_imprinter.marker", m.getX(), m.getZ()).withStyle(ChatFormatting.AQUA));
        }
    }
}
