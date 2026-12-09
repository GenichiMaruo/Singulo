package io.github.genichimaruo.singulo.genesis;

import com.mojang.serialization.MapCodec;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 銀河ホロ投影台（卓上型・大型。0.26.0）。創世炉が生んだ銀河を選んで、上に立体の像を映す飾り。
 * 素手で使うと次の銀河を選び、スニークして使うと映すのを止める・再び映す。
 */
public class GalaxyProjectorBlock extends Block implements EntityBlock {
    public static final MapCodec<GalaxyProjectorBlock> CODEC = simpleCodec(p -> new GalaxyProjectorBlock(p, false));
    private static final VoxelShape SMALL = Block.box(2, 0, 2, 14, 7, 14);
    private static final VoxelShape LARGE = Block.box(0, 0, 0, 16, 9, 16);

    private final boolean large;

    public GalaxyProjectorBlock(Properties properties, boolean large) {
        super(properties);
        this.large = large;
    }

    public boolean large() {
        return large;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return large ? LARGE : SMALL;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) {
            return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(level.isClientSide());
        }
        if (sp.isSpectator() || !sp.isAlive() || !server.mayInteract(sp, pos)
                || io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity.locked(server, pos, sp)
                || !(level.getBlockEntity(pos) instanceof GalaxyProjectorBlockEntity be)) {
            return InteractionResult.PASS;
        }
        if (sp.isShiftKeyDown()) {
            if (!be.has()) {
                sp.sendOverlayMessage(Component.translatable("message.singulo.galaxy_projector.empty"));
                return InteractionResult.CONSUME;
            }
            boolean on = be.toggle();
            sp.sendOverlayMessage(Component.translatable(on ? "message.singulo.galaxy_projector.on" : "message.singulo.galaxy_projector.off"));
            server.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.4F, on ? 1.6F : 1.2F);
            return InteractionResult.CONSUME;
        }
        Component shown = be.cycle(server);
        if (shown == null) {
            sp.sendOverlayMessage(Component.translatable("message.singulo.galaxy_projector.no_galaxies").withStyle(ChatFormatting.GRAY));
            return InteractionResult.CONSUME;
        }
        sp.sendOverlayMessage(shown);
        server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, 1.4F);
        return InteractionResult.CONSUME;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GalaxyProjectorBlockEntity(pos, state);
    }
}
