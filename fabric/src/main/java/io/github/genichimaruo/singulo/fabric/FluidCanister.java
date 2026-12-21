package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.PlayerInventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.material.Fluids;

public final class FluidCanister extends Item {
    static final long CAPACITY = FluidConstants.BUCKET;
    private static final long MB = CAPACITY / 1000;

    public record Contents(FluidVariant fluid, long amount) {
        private static final Contents EMPTY = new Contents(FluidVariant.blank(), 0);
        static final Codec<Contents> CODEC = RecordCodecBuilder.create(i -> i.group(
                FluidVariant.CODEC.fieldOf("fluid").forGetter(Contents::fluid),
                Codec.intRange(0, (int) CAPACITY).xmap(Integer::longValue, Long::intValue).fieldOf("droplets").forGetter(Contents::amount)
        ).apply(i, Contents::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Contents> STREAM_CODEC =
                StreamCodec.composite(FluidVariant.PACKET_CODEC, Contents::fluid,
                        ByteBufCodecs.VAR_LONG, Contents::amount, Contents::new);

        public Contents {
            amount = fluid.isBlank() ? 0 : Math.clamp(amount, 0, CAPACITY);
            if (amount == 0) fluid = FluidVariant.blank();
        }
    }

    FluidCanister() { super(new Properties().stacksTo(16)); }

    static Contents contents(ItemStack stack) {
        return stack.getOrDefault(SinguloFabric.CANISTER_FLUID, Contents.EMPTY);
    }

    private static Component fluidName(FluidVariant variant) {
        if (variant.isOf(SinguloFabric.HYDROGEN)) return Component.translatable("fluid_type.singulo.hydrogen");
        if (variant.isOf(SinguloFabric.OXYGEN)) return Component.translatable("fluid_type.singulo.oxygen");
        if (variant.isOf(SinguloFabric.NITROGEN)) return Component.translatable("fluid_type.singulo.liquid_nitrogen");
        if (variant.isOf(LaserCooler.HELIUM)) return Component.translatable("fluid_type.singulo.helium");
        if (variant.isOf(LaserCooler.LIQUID_HELIUM)) return Component.translatable("fluid_type.singulo.liquid_helium");
        return FluidVariantAttributes.getName(variant);
    }

    private static int color(FluidVariant variant) {
        if (variant.isOf(Fluids.WATER) || variant.isOf(Fluids.FLOWING_WATER)) return 0x3F76E4;
        if (variant.isOf(Fluids.LAVA) || variant.isOf(Fluids.FLOWING_LAVA)) return 0xFF6A00;
        if (variant.isOf(SinguloFabric.HYDROGEN)) return 0xE6F5FF;
        if (variant.isOf(SinguloFabric.OXYGEN)) return 0xF5E1E1;
        if (variant.isOf(SinguloFabric.NITROGEN)) return 0x9FD8FF;
        return 0x9AD0FF;
    }

    public static int tint(ItemStack stack, int layer) {
        var fluid = contents(stack).fluid();
        return layer != 1 ? -1 : fluid.isBlank() ? 0 : 0xFF000000 | color(fluid);
    }

    @Override public Component getName(ItemStack stack) {
        var fluid = contents(stack).fluid();
        return fluid.isBlank() ? super.getName(stack) : Component.translatable("item.singulo.fluid_canister.filled", fluidName(fluid));
    }

    @Override public boolean isBarVisible(ItemStack stack) { return contents(stack).amount() > 0; }
    @Override public int getBarWidth(ItemStack stack) { return (int) Math.round(13.0 * contents(stack).amount() / CAPACITY); }
    @Override public int getBarColor(ItemStack stack) { return color(contents(stack).fluid()); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        var c = contents(stack);
        var text = c.amount() == 0 ? Component.translatable("tooltip.singulo.fluid_canister.empty", CAPACITY / MB)
                : Component.translatable("tooltip.singulo.fluid_canister.amount",
                        fluidName(c.fluid()), java.math.BigDecimal.valueOf(c.amount()).divide(
                                java.math.BigDecimal.valueOf(MB), 3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(),
                        CAPACITY / MB);
        tooltip.add(text.withStyle(ChatFormatting.GRAY));
    }

    static void registerInteractions() {
        FluidStorage.ITEM.registerForItems((stack, context) -> new Port(context), SinguloFabric.FLUID_CANISTER);
        CoolantCartridges.registerStorage();
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            var item = player.getItemInHand(hand).getItem();
            if (player.isSpectator() || (item != SinguloFabric.FLUID_CANISTER && !CoolantCartridges.isCartridge(item))) {
                return InteractionResult.PASS;
            }
            var pos = hit.getBlockPos();
            if (!level.isLoaded(pos) || !level.mayInteract(player, pos)) return InteractionResult.PASS;
            var storage = FluidStorage.SIDED.find(level, pos, hit.getDirection());
            if (storage == null) return InteractionResult.PASS;
            // Do not predict a tank mutation on the client. UseBlockCallback's
            // SUCCESS sends the normal use packet to the server.
            if (level.isClientSide) return InteractionResult.SUCCESS;
            return interact(player, hand, storage) ? InteractionResult.CONSUME : InteractionResult.PASS;
        });
    }

    private static ContainerItemContext context(Player player, InteractionHand hand) {
        var inventory = PlayerInventoryStorage.of(player);
        return new ContainerItemContext() {
            @Override public SingleSlotStorage<ItemVariant> getMainSlot() { return inventory.getHandSlot(hand); }
            @Override public List<SingleSlotStorage<ItemVariant>> getAdditionalSlots() { return inventory.getSlots(); }
            @Override public long insertOverflow(ItemVariant item, long amount, TransactionContext tx) {
                // No offerOrDrop: failure to fit the changed canister cancels the fluid move.
                return inventory.offer(item, amount, tx);
            }
        };
    }

    static boolean interact(Player player, InteractionHand hand, Storage<FluidVariant> block) {
        var port = context(player, hand).find(FluidStorage.ITEM);
        if (port == null) return false;
        for (var view : block.nonEmptyViews()) {
            var fluid = view.getResource();
            try (Transaction tx = Transaction.openOuter()) {
                long take = StorageUtil.simulateExtract(view, fluid, CAPACITY, tx);
                long accepted = port.insert(fluid, take, tx);
                if (accepted <= 0 || view.extract(fluid, accepted, tx) != accepted) continue;
                tx.commit();
            }
            play(player, fluid, true);
            return true;
        }
        var contents = port.nonEmptyViews().iterator();
        if (!contents.hasNext()) return false;
        var view = contents.next();
        var fluid = view.getResource();
        try (Transaction tx = Transaction.openOuter()) {
            long accepted = block.insert(fluid, view.getAmount(), tx);
            if (accepted <= 0 || port.extract(fluid, accepted, tx) != accepted) return false;
            tx.commit();
        }
        play(player, fluid, false);
        return true;
    }

    private static void play(Player player, FluidVariant fluid, boolean fill) {
        var sound = fill ? FluidVariantAttributes.getFillSound(fluid) : FluidVariantAttributes.getEmptySound(fluid);
        player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1, 1);
    }

    private record Port(ContainerItemContext context) implements SingleSlotStorage<FluidVariant> {
        private Contents content() { return contents(context.getItemVariant().toStack()); }
        @Override public FluidVariant getResource() { return content().fluid(); }
        @Override public long getAmount() { return content().amount(); }
        @Override public long getCapacity() { return CAPACITY; }
        @Override public boolean isResourceBlank() { return getResource().isBlank(); }

        @Override public long insert(FluidVariant resource, long max, TransactionContext tx) {
            if (max <= 0 || resource.isBlank()) return 0;
            var current = content();
            if (!current.fluid().isBlank() && !current.fluid().equals(resource)) return 0;
            long moved = Math.min(max, CAPACITY - current.amount());
            return moved > 0 && exchange(new Contents(resource, current.amount() + moved), tx) ? moved : 0;
        }

        @Override public long extract(FluidVariant resource, long max, TransactionContext tx) {
            if (max <= 0 || resource.isBlank()) return 0;
            var current = content();
            if (!current.fluid().equals(resource)) return 0;
            long moved = Math.min(max, current.amount());
            return moved > 0 && exchange(new Contents(resource, current.amount() - moved), tx) ? moved : 0;
        }

        private boolean exchange(Contents result, TransactionContext tx) {
            if (!context.getItemVariant().isOf(SinguloFabric.FLUID_CANISTER)) return false;
            var next = context.getItemVariant().toStack();
            if (result.amount() == 0) next.remove(SinguloFabric.CANISTER_FLUID);
            else next.set(SinguloFabric.CANISTER_FLUID, result);
            return context.exchange(ItemVariant.of(next), 1, tx) == 1;
        }
    }
}
