package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.android.work.ProcedureStep;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.android.work.WorkJob;
import io.github.genichimaruo.singulo.android.work.WorkLocationCardItem;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** A real single-slot bulk source exposes its full count but dispenses one stack per extraction. */
public final class AndroidProgramStorageGameTests implements FabricGameTest {
    public static RuinAndroid farmWorker(WorkConsoleBlockEntity console, UUID owner, BlockPos pos) {
        var worker = SinguloEntities.BLADE_ANDROID.get().create(console.getLevel());
        worker.makeGuard(owner, console.getBlockPos(), RuinAndroid.MODE_GUARD, 0);
        worker.moveTo(Vec3.atBottomCenterOf(pos), 0, 0);
        worker.setCharge(worker.maxCharge());
        return worker;
    }

    /** Execute exactly one work action while a synchronous test shield is powered. */
    public static void harvestPumpkin(RuinAndroid worker, WorkConsoleBlockEntity console, BlockPos target) {
        var goal = new AndroidWorkGoal(worker);
        var job = WorkJob.simple(WorkJob.Type.CRAFT, worker.workOrder());
        var step = new ProcedureStep(ProcedureStep.HARVEST, target, target, ItemStack.EMPTY);
        var product = new ItemStack(Items.PUMPKIN);
        for (int i = 0; i < worker.workTicks(AndroidWorkGoal.HARVEST_TICKS); i++) {
            goal.harvest((net.minecraft.server.level.ServerLevel) worker.level(), console, job, step, product);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
    public void programCarriesTwoStacksFromOneVaultSlot(GameTestHelper h) {
        var level = h.getLevel();
        var at = new BlockPos(2, 1, 2);
        var stock = at.east();
        h.setBlock(stock, SinguloBlocks.HORIZON_VAULT.get());
        HorizonVaultBlockEntity vault = h.getBlockEntity(stock);
        var items = ItemStorage.SIDED.find(level, vault.getBlockPos(), Direction.DOWN);
        h.assertTrue(items != null, "Vault has no Fabric storage");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(items.insert(ItemVariant.of(Items.IRON_INGOT), 150, tx) == 150, "Vault refused bulk input");
            tx.commit();
        }
        h.assertTrue(vault.count() == 150 && items.iterator().next().getAmount() == 150, "Wrong bulk count");

        h.setBlock(at.below(), SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = h.getBlockEntity(at.below());
        var android = SinguloEntities.BLADE_ANDROID.get().create(level);
        var owner = UUID.randomUUID();
        var saved = station.saveWithoutMetadata(level.registryAccess());
        saved.putUUID("android0", android.getUUID());
        station.loadWithComponents(saved, level.registryAccess());
        station.setOwner(owner);
        var card = new ItemStack(SinguloItems.PROGRAM_CARD.get());
        ProgramCardItem.setSource(card, "say(take('source', 'iron_ingot', 128))");
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PROGRAM, card);
        var source = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
        WorkLocationCardItem.record(source, level, vault.getBlockPos(), vault.getBlockState().getBlock());
        source.set(DataComponents.CUSTOM_NAME, Component.literal("source"));
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_ROUTE, source);
        station.press(AndroidStationBlockEntity.BUTTON_MODE_PROGRAM);
        android.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        android.makeGuard(owner, station.getBlockPos(), RuinAndroid.MODE_PROGRAM, 0);
        android.setCharge(android.maxCharge());
        level.addFreshEntity(android);
        int[] slots = android.carrySlots();
        for (int i = 2; i < slots.length; i++) {
            android.inventory().setItem(slots[i], new ItemStack(Items.STONE, 64));
        }
        h.succeedWhen(() -> {
            h.assertTrue(android.programStatus() == AndroidProgram.P_DONE, "Program did not finish");
            h.assertTrue(android.programLog().contains("128") && vault.count() == 22
                    && items.iterator().next().getAmount() == 22, "Lost cargo or bypassed the requested quantity");
            for (int i = 0; i < 2; i++) {
                ItemStack stack = android.inventory().getItem(slots[i]);
                h.assertTrue(stack.is(Items.IRON_INGOT) && stack.getCount() == 64, "Missing stack in cargo slot " + i);
            }
            android.discard();
        });
    }
}
