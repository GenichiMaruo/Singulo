package io.github.genichimaruo.singulo.item;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.network.ScanPayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.EnergyStorageUtil;

/**
 * ニュートリノ・スキャナー（段階3）。ニュートリノは地面をほぼ素通りするので、使うと半径 RADIUS の中の鉱石（共通タグ c:ores、
 * 他modの鉱石も）と遺構のブロックの輪郭を、地形越しに SHOW_TICKS（10秒）浮かび上がらせる。1回に FE_PER_SCAN を使う。
 * スニークして電力を持つブロックを右クリックすると充電する。
 * <p>
 * 映る鉱石は感度の段階（1〜3）で決まる（{@link #oreTier}）。はじめは段階1で、石炭・銅・鉄・ラピス・レッドストーンなどだけ。
 * ニュートリノ感度モジュールで段階2（金・ダイヤモンド・エメラルド）、段階3（古代の残骸・ダイヤモンドのツルハシが要る鉱石）に上がる。
 */
public final class NeutrinoScannerItem extends SinguloItem {
    public static final int CAPACITY = 200_000;
    public static final int FE_PER_SCAN = 10_000;
    public static final int RADIUS = 24;
    public static final int SHOW_TICKS = 200;
    public static final int MAX_MARKS = 600;
    public static final int MAX_TIER = 3;

    /** 見つけたもの。hidden は、感度が足りず映らなかった鉱石の数。 */
    public record Result(List<BlockPos> ores, List<BlockPos> ruins, int hidden) {}

    /** 鉱石が映るのに要る感度の段階。タグ singulo:scanner_tier_2・3 と、ダイヤモンドのツルハシが要るか（段階3）で決める。 */
    public static int oreTier(BlockState state) {
        if (state.is(SCANNER_TIER_3) || state.is(net.minecraft.tags.BlockTags.NEEDS_DIAMOND_TOOL)) {
            return 3;
        }
        return state.is(SCANNER_TIER_2) ? 2 : 1;
    }

    /** スキャナーの感度の段階。 */
    public static int tier(ItemStack stack) {
        return Math.max(1, Math.min(MAX_TIER, stack.getOrDefault(SCANNER_TIER, 1)));
    }

    private NeutrinoScannerItem(Properties properties, int stage) {
        super(properties.stacksTo(1), stage, false);
    }

    private static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "ores"));
    private static final TagKey<Block> RUIN_BLOCKS = TagKey.create(Registries.BLOCK, SinguloFabric.id("ruin_blocks"));
    private static final TagKey<Block> SCANNER_TIER_2 = TagKey.create(Registries.BLOCK, SinguloFabric.id("scanner_tier_2"));
    private static final TagKey<Block> SCANNER_TIER_3 = TagKey.create(Registries.BLOCK, SinguloFabric.id("scanner_tier_3"));
    public static final DataComponentType<Integer> ENERGY = component("energy");
    public static final DataComponentType<Integer> SCANNER_TIER = component("scanner_tier");

    private static DataComponentType<Integer> component(String id) {
        return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, SinguloFabric.id(id),
                DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    }

    public static NeutrinoScannerItem register() {
        var item = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("neutrino_scanner"),
                new NeutrinoScannerItem(new Properties().rarity(Rarity.RARE), 3));
        EnergyStorage.ITEM.registerForItems((stack, context) -> new Battery(context), item);
        PayloadTypeRegistry.playS2C().register(ScanPayload.TYPE, ScanPayload.STREAM_CODEC);
        return item;
    }

    public static int energy(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(ENERGY, 0), 0, CAPACITY);
    }

    // Use the original integer component. Exchange the whole nonstackable scanner
    // through the transaction so SMES simulations and aborted transfers keep both sides intact.
    private record Battery(ContainerItemContext context) implements EnergyStorage {
        @Override public long getAmount() { return energy(context.getItemVariant().toStack()); }
        @Override public long getCapacity() { return CAPACITY; }
        @Override public long insert(long maxAmount, TransactionContext tx) { return move(maxAmount, true, tx); }
        @Override public long extract(long maxAmount, TransactionContext tx) { return move(maxAmount, false, tx); }

        private long move(long limit, boolean charging, TransactionContext tx) {
            if (limit < 0) throw new IllegalArgumentException("Negative energy transfer");
            var stack = context.getItemVariant().toStack();
            if (!(stack.getItem() instanceof NeutrinoScannerItem)) return 0;
            int stored = energy(stack);
            int amount = (int) Math.min(limit, charging ? CAPACITY - stored : stored);
            if (amount == 0) return 0;
            stack.set(ENERGY, charging ? stored + amount : stored - amount);
            try (var exchange = tx.openNested()) {
                if (context.exchange(ItemVariant.of(stack), 1, exchange) != 1) return 0;
                exchange.commit();
                return amount;
            }
        }
    }

    /** 感度 tier で、鉱石と遺構のブロックを探す。 */
    public static Result scan(Level level, BlockPos center, int tier) {
        List<BlockPos> ores = new ArrayList<>();
        List<BlockPos> ruins = new ArrayList<>();
        int hidden = 0;
        int minY = Math.max(level.getMinBuildHeight(), center.getY() - RADIUS);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, center.getY() + RADIUS);
        if (minY > maxY) return new Result(ores, ruins, hidden);
        int minChunkX = (center.getX() - RADIUS) >> 4, minChunkZ = (center.getZ() - RADIUS) >> 4;
        int width = ((center.getX() + RADIUS) >> 4) - minChunkX + 1;
        int depth = ((center.getZ() + RADIUS) >> 4) - minChunkZ + 1;
        LevelChunk[] chunks = new LevelChunk[width * depth * ((maxY >> 4) - (minY >> 4) + 1)];
        boolean[] checked = new boolean[chunks.length];
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // Match betweenClosed's order (x changes fastest) so the cap and hidden count have the same cutoff.
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            int z = center.getZ() + dz;
            int sliceSq = RADIUS * RADIUS - dz * dz;
            int ySpan = (int) Math.sqrt(sliceSq);
            int lastY = Math.min(maxY, center.getY() + ySpan);
            for (int y = Math.max(minY, center.getY() - ySpan); y <= lastY; y++) {
                int dy = y - center.getY();
                int xSpan = (int) Math.sqrt(sliceSq - dy * dy);
                int lastX = center.getX() + xSpan;
                int sectionIndex = level.getSectionIndex(y);
                int row = (((y >> 4) - (minY >> 4)) * depth + (z >> 4) - minChunkZ) * width;
                for (int x = center.getX() - xSpan; x <= lastX;) {
                    int index = row + (x >> 4) - minChunkX;
                    if (!checked[index]) {
                        checked[index] = true;
                        chunks[index] = chunkForScan(level, x >> 4, z >> 4, sectionIndex);
                    }
                    int end = Math.min(x | 15, lastX);
                    LevelChunk chunk = chunks[index];
                    if (chunk == null) {
                        x = end + 1;
                        continue;
                    }
                    LevelChunkSection section = chunk.getSection(sectionIndex);
                    boolean useChunkState = level.isDebug() || section.hasOnlyAir();
                    for (; x <= end; x++) {
                        BlockState state = useChunkState ? chunk.getBlockState(cursor.set(x, y, z))
                                : section.getBlockState(x & 15, y & 15, z & 15);
                        if (state.is(ORES)) {
                            if (oreTier(state) > tier) {
                                hidden++;
                                continue;
                            }
                            ores.add(new BlockPos(x, y, z));
                        } else if (state.is(RUIN_BLOCKS)) {
                            ruins.add(new BlockPos(x, y, z));
                        } else {
                            continue;
                        }
                        if (ores.size() + ruins.size() == MAX_MARKS) return new Result(ores, ruins, hidden);
                    }
                }
            }
        }
        return new Result(ores, ruins, hidden);
    }

    /** A loaded chunk whose section might contain a scanner target. Debug worlds generate states on read. */
    @Nullable
    public static LevelChunk chunkForScan(Level level, int cx, int cz, int sectionIndex) {
        var source = level.getChunkSource();
        LevelChunk chunk = source.hasChunk(cx, cz) ? source.getChunkNow(cx, cz) : null;
        if (chunk == null) return null;
        if (level.isDebug()) return chunk;
        LevelChunkSection section = chunk.getSection(sectionIndex);
        boolean possible = section.hasOnlyAir() ? isTarget(Blocks.AIR.defaultBlockState())
                : section.maybeHas(NeutrinoScannerItem::isTarget);
        return possible ? chunk : null;
    }

    private static boolean isTarget(BlockState state) {
        return state.is(ORES) || state.is(RUIN_BLOCKS);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            int stored = energy(stack);
            if (!sp.getAbilities().instabuild && stored < FE_PER_SCAN) {
                sp.displayClientMessage(Component.translatable("gauntlet.singulo.no_energy"), true);
                return InteractionResultHolder.fail(stack);
            }
            if (!sp.getAbilities().instabuild) {
                stack.set(ENERGY, stored - FE_PER_SCAN);
            }
            Result found = scan(level, sp.blockPosition(), tier(stack));
            if (ServerPlayNetworking.canSend(sp, ScanPayload.TYPE)) {
                ServerPlayNetworking.send(sp, new ScanPayload(found.ores(), found.ruins()));
            }
            var message = Component.translatable("message.singulo.neutrino_scan", found.ores().size(), found.ruins().size());
            if (found.hidden() > 0) {
                message.append(Component.translatable("message.singulo.neutrino_hidden", found.hidden()));
            }
            sp.displayClientMessage(message, true);
            ((ServerLevel) level).playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.7F);
            sp.getCooldowns().addCooldown(this, 40);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** スニークして電力を持つブロックを右クリックすると、そこから充電する。 */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        Level level = context.getLevel();
        var source = EnergyStorage.SIDED.find(level, context.getClickedPos(), context.getClickedFace());
        if (source == null || !source.supportsExtraction()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            var own = ContainerItemContext.ofPlayerHand(player, context.getHand()).find(EnergyStorage.ITEM);
            if (own == null) return InteractionResult.PASS;
            long got = EnergyStorageUtil.move(source, own, CAPACITY, null);
            player.displayClientMessage(Component.translatable("gauntlet.singulo.charged", got), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0F * energy(stack) / CAPACITY);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xB48CFF;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.singulo.energy", io.github.genichimaruo.singulo.energy.EnergyText.of(energy(stack)), io.github.genichimaruo.singulo.energy.EnergyText.of(CAPACITY))
                .withStyle(ChatFormatting.GRAY));
        if (io.github.genichimaruo.singulo.energy.EnergyText.abbreviated(CAPACITY)) {
            tooltip.add(io.github.genichimaruo.singulo.energy.EnergyText.hint());
        }
        tooltip.add(Component.translatable("tooltip.singulo.scanner_tier", tier(stack), MAX_TIER).withStyle(ChatFormatting.GRAY));
    }
}
