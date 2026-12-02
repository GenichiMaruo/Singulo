package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.item.NeutrinoScannerItem;
import io.github.genichimaruo.singulo.network.ScanPayload;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.registry.SinguloTags;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * ニュートリノ観測所（設置型のニュートリノ・スキャナー）。電力を使い、半径 RADIUS の中の鉱石と遺構のブロックを
 * 1 tick に1層ずつ調べ続ける。右クリックで表示を入れると、近くのプレイヤー全員に、見つけたものの輪郭が浮かび上がり続ける。
 * 映る鉱石はスキャナーと同じく感度の段階で決まり、ニュートリノ感度モジュールを使って上げる。
 */
public class NeutrinoObservatoryBlockEntity extends BlockEntity implements AbstractMachineBlock.MenuOpener {
    public static final int RADIUS = 48;
    public static final int SHOW_RANGE = 48;
    public static final int FE_PER_TICK = 1_000;
    public static final int MAX_MARKS = 1_500;

    private final SinguloEnergyStorage energy = new SinguloEnergyStorage(400_000, 20_000, 0, this::setChanged);
    private boolean display = true;
    /** 感度の段階（1〜3）。 */
    private int tier = 1;
    private int layer;
    private final List<BlockPos> ores = new ArrayList<>();
    private final List<BlockPos> ruins = new ArrayList<>();
    private int lastOres;
    private int lastRuins;

    public NeutrinoObservatoryBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.NEUTRINO_OBSERVATORY.get(), pos, state);
    }

    public SinguloEnergyStorage energy() {
        return energy;
    }

    public int tier() {
        return tier;
    }

    /** 感度を上げる（ニュートリノ感度モジュールから）。上がったら true。 */
    public boolean raiseTier(int to) {
        if (to <= tier) {
            return false;
        }
        tier = Math.min(NeutrinoScannerItem.MAX_TIER, to);
        setChanged();
        return true;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, NeutrinoObservatoryBlockEntity be) {
        be.tick((ServerLevel) level, pos, state);
    }

    private void tick(ServerLevel level, BlockPos pos, BlockState state) {
        boolean powered = energy.getEnergyStored() >= FE_PER_TICK;
        if (powered) {
            energy.consume(FE_PER_TICK);
            scanLayer(level, pos);
        }
        boolean lit = powered && display;
        if (state.hasProperty(AbstractMachineBlock.LIT) && state.getValue(AbstractMachineBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, lit), Block.UPDATE_ALL);
        }
    }

    /** 1層ぶん調べる。最後の層まで終わったら、見つけたものを近くのプレイヤーに送り、最初からやり直す。 */
    private void scanLayer(ServerLevel level, BlockPos center) {
        collectLayer(level, center, layer - RADIUS, tier, ores, ruins);
        if (++layer > 2 * RADIUS) {
            layer = 0;
            lastOres = ores.size();
            lastRuins = ruins.size();
            if (display) {
                ScanPayload payload = new ScanPayload(List.copyOf(ores), List.copyOf(ruins));
                for (ServerPlayer player : level.players()) {
                    if (player.blockPosition().distSqr(center) <= SHOW_RANGE * SHOW_RANGE && player.connection.hasChannel(ScanPayload.TYPE)) {
                        PacketDistributor.sendToPlayer(player, payload);
                    }
                }
            }
            ores.clear();
            ruins.clear();
            setChanged();
        }
    }

    static void collectLayer(ServerLevel level, BlockPos center, int dy, int tier, List<BlockPos> ores, List<BlockPos> ruins) {
        int y = center.getY() + dy;
        if (ores.size() + ruins.size() >= MAX_MARKS || level.isOutsideBuildHeight(y)) return;

        int radiusSq = RADIUS * RADIUS - dy * dy;
        int span = (int) Math.sqrt(radiusSq);
        int minChunkX = (center.getX() - span) >> 4, maxChunkX = (center.getX() + span) >> 4;
        int minChunkZ = (center.getZ() - span) >> 4, maxChunkZ = (center.getZ() + span) >> 4;
        int columns = maxChunkZ - minChunkZ + 1;
        int sectionIndex = level.getSectionIndex(y);
        LevelChunk[] chunks = new LevelChunk[(maxChunkX - minChunkX + 1) * columns];
        boolean[] checked = new boolean[chunks.length];
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        // Keep the original x-then-z order: the first MAX_MARKS across all layers win.
        for (int dx = -span; dx <= span; dx++) {
            int x = center.getX() + dx;
            int row = ((x >> 4) - minChunkX) * columns;
            int zSpan = (int) Math.sqrt(radiusSq - dx * dx);
            int lastZ = center.getZ() + zSpan;
            for (int z = center.getZ() - zSpan; z <= lastZ;) {
                int index = row + (z >> 4) - minChunkZ;
                if (!checked[index]) {
                    checked[index] = true;
                    chunks[index] = chunkForScan(level, x >> 4, z >> 4, sectionIndex);
                }
                LevelChunk chunk = chunks[index];
                int end = Math.min(z | 15, lastZ);
                if (chunk == null) {
                    z = end + 1;
                    continue;
                }
                LevelChunkSection section = chunk.getSection(sectionIndex);
                boolean useChunkState = level.isDebug() || section.hasOnlyAir();
                for (; z <= end; z++) {
                    BlockState state = useChunkState ? chunk.getBlockState(cursor.set(x, y, z))
                            : section.getBlockState(x & 15, y & 15, z & 15);
                    if (state.is(Tags.Blocks.ORES)) {
                        if (NeutrinoScannerItem.oreTier(state) > tier) continue;
                        ores.add(new BlockPos(x, y, z));
                    } else if (state.is(SinguloTags.RUIN_BLOCKS)) {
                        ruins.add(new BlockPos(x, y, z));
                    } else {
                        continue;
                    }
                    if (ores.size() + ruins.size() == MAX_MARKS) return;
                }
            }
        }
    }

    @Nullable
    private static LevelChunk chunkForScan(ServerLevel level, int cx, int cz, int sectionIndex) {
        if (!level.getChunkSource().hasChunk(cx, cz)) return null;
        LevelChunk chunk = level.getChunk(cx, cz);
        // Debug worlds generate the displayed states on read; all-air sections return ordinary air.
        if (level.isDebug()) return chunk;
        LevelChunkSection section = chunk.getSection(sectionIndex);
        boolean possible = section.hasOnlyAir() ? isTarget(Blocks.AIR.defaultBlockState())
                : section.maybeHas(NeutrinoObservatoryBlockEntity::isTarget);
        return possible ? chunk : null;
    }

    private static boolean isTarget(BlockState state) {
        return state.is(Tags.Blocks.ORES) || state.is(SinguloTags.RUIN_BLOCKS);
    }

    /** 右クリック: 表示を入れたり切ったりする。 */
    @Override
    public void openMenu(ServerPlayer player) {
        display = !display;
        setChanged();
        player.displayClientMessage(Component.translatable(display ? "gui.singulo.observatory.on" : "gui.singulo.observatory.off",
                lastOres, lastRuins).append(Component.translatable("gui.singulo.observatory.tier", tier)), true);
        player.level().playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0F, display ? 0.9F : 0.6F);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energy.getEnergyStored());
        tag.putBoolean("display", display);
        tag.putInt("tier", tier);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.setEnergy(tag.getInt("energy"));
        if (tag.contains("display")) {
            display = tag.getBoolean("display");
        }
        tier = Math.max(1, tag.getInt("tier"));
    }
}
