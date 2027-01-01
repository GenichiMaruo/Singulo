package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import io.github.genichimaruo.singulo.item.GravityGauntletItem;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineMenu;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** A custom input or transfer can arrive after the player dies or changes game mode. */
public final class InteractionPayloadGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void requireActivePlayerForToolsAndMachineTransfers(GameTestHelper h) {
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, SinguloBlocks.MACHINES.get(MachineType.COMPRESSOR).get());
        var machine = (MachineBlockEntity) h.getBlockEntity(pos);
        var transfer = new MachineRecipeTransferPayload(7, Singulo.id("compressor/carbon_dust"), false);
        var adjust = new GlassesHeightPayload(true, 3);
        for (int phase = 0; phase < 3; phase++) {
            var player = h.makeMockPlayer(phase == 0 ? GameType.SPECTATOR : GameType.SURVIVAL);
            player.setPos(h.absolutePos(pos).getCenter());
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SinguloItems.GRAVITON_MANIPULATOR.get()));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SinguloItems.SURVEY_GLASSES.get()));
            player.getInventory().setItem(10, new ItemStack(Items.CHARCOAL, 3));
            var menu = new MachineMenu(7, player.getInventory(), machine);
            player.containerMenu = menu;
            if (phase == 1) player.setHealth(0);
            boolean active = phase == 2;
            h.assertTrue((!player.isSpectator() && player.isAlive()) == active && menu.stillValid(player),
                    "Invalid player or stale menu in phase " + phase);
            ToggleAreaPayload.handle(ToggleAreaPayload.INSTANCE, () -> player);
            GlassesHeightPayload.handle(adjust, () -> player);
            MachineRecipeTransferPayload.handle(transfer, () -> player);
            h.assertTrue(GravityGauntletItem.cone(player.getMainHandItem()) == active
                            && SurveyGlassesItem.height(player.getOffhandItem()) == (active ? 3 : 0),
                    "Handheld setting change in phase " + phase);
            int moved = active ? 3 : 0;
            h.assertTrue(menu.transferStack(0).getCount() == moved
                            && player.getInventory().countItem(Items.CHARCOAL) == 3 - moved,
                    "Unexpected recipe transfer in phase " + phase);
        }
        h.succeed();
    }
}
