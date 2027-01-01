package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.world.item.BlockItem;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlock;
import io.github.genichimaruo.singulo.ruin.SealedContainerBlockEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** Tier one is independent of the unported late-game keys and loot. */
public final class SealedContainers {
    public static final SealedContainerBlock TIER_ONE = Registry.register(BuiltInRegistries.BLOCK,
            SinguloFabric.id("sealed_container_1"),
            new SealedContainerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .strength(5.0F, 1200.0F).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK).noOcclusion(), 1));
    public static final BlockEntityType<SealedContainerBlockEntity> TYPE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("sealed_container"),
            FabricBlockEntityTypeBuilder.create(SealedContainerBlockEntity::new, TIER_ONE).build());

    private static final Map<String, SoundEvent> SOUNDS = new HashMap<>();

    private SealedContainers() {}

    static void register(List<Item> tab) {
        tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("sealed_container_1"),
                new BlockItem(TIER_ONE, new Item.Properties()) {
                    @Override public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
                            List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
                        super.appendHoverText(stack, context, tooltip, flag);
                        SinguloItem.addStageLine(tooltip, 2);
                    }
                }));
        for (String cue : List.of("denied", "insert", "scan", "unlock", "vent", "open", "rise", "lock")) {
            String name = "sealed_container." + cue;
            var id = SinguloFabric.id(name);
            SOUNDS.put(name, Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id)));
        }
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player.isSpectator() || !player.isSecondaryUseActive()
                    || !(level.getBlockEntity(hit.getBlockPos()) instanceof SealedContainerBlockEntity container)
                    || container.phase() != SealedContainerBlockEntity.Phase.OPEN) return InteractionResult.PASS;
            var stack = player.getItemInHand(hand);
            if (!SealedContainerBlockEntity.isKey(stack, container.tier())) return InteractionResult.PASS;
            if (!level.isClientSide) container.interact(player, stack);
            return InteractionResult.SUCCESS;
        });
    }

    /** Register only in the isolated Research profile, leaving ordinary worlds unchanged. */
    public static SealedContainerBlock registerTierTwoIsolated() {
        return registerLateTierIsolated(2);
    }

    public static SealedContainerBlock registerTierFourIsolated() {
        return registerLateTierIsolated(4);
    }

    private static SealedContainerBlock registerLateTierIsolated(int tier) {
        var id = SinguloFabric.id("sealed_container_" + tier);
        var block = Registry.register(BuiltInRegistries.BLOCK, id,
                new SealedContainerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                        .strength(5.0F, 1200.0F).requiresCorrectToolForDrops().sound(SoundType.NETHERITE_BLOCK).noOcclusion(), tier));
        ((net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityType) TYPE).addSupportedBlock(block);
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()) {
            @Override public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
                    List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
                super.appendHoverText(stack, context, tooltip, flag);
                SinguloItem.addStageLine(tooltip, tier + 1);
            }
        });
        return block;
    }

    public static SoundEvent sound(String name) { return SOUNDS.get(name); }
}
