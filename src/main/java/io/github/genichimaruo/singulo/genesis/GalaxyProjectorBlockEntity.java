package io.github.genichimaruo.singulo.genesis;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 銀河ホロ投影台（0.26.0）。創世炉が生んだ銀河（{@link GenesisGalaxies}）の1つを選んで、その種と性質（{@link GalaxyTraits}）を
 * 覚え、縮めた立体の像を上に映し続ける。覚えた銀河は、夜空の銀河が入れ替わって消えても映し続ける（記念の碑）。
 * 素手で使うと次の銀河へ、スニークして使うと映すのを止める・再び映す。
 */
public class GalaxyProjectorBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
    private boolean has;
    private long seed;
    private int traits;
    private boolean on = true;

    public GalaxyProjectorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.GALAXY_PROJECTOR.get(), pos, state);
    }

    public boolean has() {
        return has;
    }

    public long seed() {
        return seed;
    }

    public int traits() {
        return traits;
    }

    public boolean on() {
        return on;
    }

    /** 映しているか（銀河を覚えていて、止めていない）。 */
    public boolean showing() {
        return has && on;
    }

    /** 大型か（像が大きく、遠くからも見える）。 */
    public boolean large() {
        return getBlockState().getBlock() instanceof GalaxyProjectorBlock b && b.large();
    }

    /**
     * 世界の銀河の並びで、今の銀河の次を選ぶ（今の銀河が並びになければ最初）。銀河がまだなければ何もしない。
     * 選んだ銀河の説明（並びの何番目かと性質）を返す。銀河がなければ null。
     */
    @org.jspecify.annotations.Nullable
    public Component cycle(ServerLevel level) {
        GenesisGalaxies data = GenesisGalaxies.get(level.getServer());
        List<Long> seeds = data.seeds();
        List<Integer> all = data.traits();
        if (seeds.isEmpty()) {
            return null;
        }
        int at = has ? seeds.indexOf(seed) : -1;
        int next = (at + 1) % seeds.size();
        choose(seeds.get(next), next < all.size() ? all.get(next) : 0);
        return Component.translatable("message.singulo.galaxy_projector.shown", next + 1, seeds.size(), GalaxyTraits.describe(traits));
    }

    /** 銀河を覚えて映す（テストからも呼ぶ）。 */
    public void choose(long galaxySeed, int galaxyTraits) {
        has = true;
        seed = galaxySeed;
        traits = galaxyTraits;
        on = true;
        changed();
    }

    /** 映すのを止める・再び映す。新しい状態を返す。 */
    public boolean toggle() {
        on = !on;
        changed();
        return on;
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (has) {
            tag.putLong("seed", seed);
            tag.putInt("traits", traits);
        }
        if (!on) {
            tag.putBoolean("off", true);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        has = tag.contains("seed");
        seed = tag.getLongOr("seed", 0L);
        traits = tag.getIntOr("traits", 0);
        on = !tag.getBooleanOr("off", false);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
