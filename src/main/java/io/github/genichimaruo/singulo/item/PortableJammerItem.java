package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.ruin.AndroidJam;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import io.github.genichimaruo.singulo.compat.ComponentEnergyStorage;

/**
 * 携帯ジャマー（九尾の報酬）。使うと半径 {@value #RADIUS} ブロックの中の遺構のアンドロイド（護衛ではないもの）と警備ドローンを
 * 出身遺構の攻略段階に応じて最大 {@value #JAM_TICKS} tick 止める（{@link AndroidJam#jamFor}）。ボスには効かない。止まっている間も攻撃は通る。
 * 1回に {@value #FE_PER_USE} FE を使い、満タンで {@value #USES} 回。止められるものがいなければ電力を使わない。
 * スニークして電力を持つブロックを右クリックするか、電力ストレージの充電の枠で充電する。
 */
public class PortableJammerItem extends SinguloItem {
    public static final int USES = 3;
    public static final int FE_PER_USE = 40_000;
    public static final int CAPACITY = USES * FE_PER_USE;
    public static final int RADIUS = 12;
    public static final int JAM_TICKS = 200;
    /** 使ったあとの待ち時間（止めている間は次を使えない。続けて使っても止める時間はのびない）。 */
    public static final int COOLDOWN = JAM_TICKS;

    public PortableJammerItem(Properties properties, int stage) {
        super(properties.stacksTo(1), stage, false);
    }

    @Override
    public ICapabilityProvider initCapabilities(ItemStack stack, CompoundTag tag) {
        return new ICapabilityProvider() {
            private final LazyOptional<IEnergyStorage> storedEnergy = LazyOptional.of(() -> energy(stack));

            @Override
            public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
                return ForgeCapabilities.ENERGY.orEmpty(capability, storedEnergy);
            }
        };
    }

    public static IEnergyStorage energy(ItemStack stack) {
        return new ComponentEnergyStorage(stack, SinguloComponents.ENERGY.get(), CAPACITY);
    }

    /** 残りの回数。 */
    public static int usesLeft(ItemStack stack) {
        return energy(stack).getEnergyStored() / FE_PER_USE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            IEnergyStorage e = energy(stack);
            boolean free = sp.getAbilities().instabuild;
            if (!free && e.extractEnergy(FE_PER_USE, true) < FE_PER_USE) {
                sp.displayClientMessage(Component.translatable("gauntlet.singulo.no_energy"), true);
                return InteractionResultHolder.fail(stack);
            }
            ServerLevel server = (ServerLevel) level;
            int n = AndroidJam.jamFor(server, sp.position(), RADIUS, JAM_TICKS);
            if (n == 0) {
                sp.displayClientMessage(Component.translatable("message.singulo.jammer.nothing"), true);
                server.playSound(null, sp.blockPosition(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6F, 1.4F);
                return InteractionResultHolder.fail(stack);
            }
            if (!free) {
                e.extractEnergy(FE_PER_USE, false);
            }
            pulse(server, sp);
            sp.displayClientMessage(Component.translatable("message.singulo.jammer.used", n), true);
            sp.getCooldowns().addCooldown(this, COOLDOWN);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** 妨害波: 持ち主から広がる電気の輪と音。 */
    private static void pulse(ServerLevel level, Player player) {
        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.0F, 1.6F);
        level.playSound(null, player.blockPosition(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 0.4F, 2.0F);
        for (int ring = 1; ring <= 3; ring++) {
            double r = RADIUS * ring / 3.0;
            int points = 12 * ring;
            for (int i = 0; i < points; i++) {
                double a = Math.PI * 2 * i / points;
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX() + Math.cos(a) * r, player.getY() + 0.3,
                        player.getZ() + Math.sin(a) * r, 1, 0.05, 0.1, 0.05, 0.02);
            }
        }
    }

    /** スニークして電力を持つブロックを右クリックすると、そこから充電する。 */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        Level level = context.getLevel();
        var be = level.getBlockEntity(context.getClickedPos());
        IEnergyStorage source = be == null ? null : be.getCapability(ForgeCapabilities.ENERGY, context.getClickedFace()).orElse(null);
        if (source == null || !source.canExtract()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            IEnergyStorage own = energy(context.getItemInHand());
            int got = source.extractEnergy(own.receiveEnergy(Integer.MAX_VALUE, true), false);
            own.receiveEnergy(got, false);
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
        return Math.round(13.0F * energy(stack).getEnergyStored() / CAPACITY);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0x6ED6FA;
    }

    @Override
    public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.singulo.jammer_uses", usesLeft(stack), USES).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.singulo.energy", EnergyText.of(energy(stack).getEnergyStored()), EnergyText.of(CAPACITY))
                .withStyle(ChatFormatting.GRAY));
        if (EnergyText.abbreviated(CAPACITY)) {
            tooltip.add(EnergyText.hint());
        }
    }
}
