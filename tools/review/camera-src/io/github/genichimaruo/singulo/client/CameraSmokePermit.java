package io.github.genichimaruo.singulo.client;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity.Access;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Use the live inventory and menus in CameraSmoke's private world. The desired card is not the first slot. */
final class CameraSmokePermit {
    private static final int OTHER = 15, COPY = 23;
    private enum Stage { SETUP, CANCEL, EDIT, COPY_TO, SAVE_COPY, SYNC, ROSTER, REMOVE, CAMERA, DECOY, UNDO, IMPORT, ACCESS, APPLY, VERIFY }
    private final int source;
    private final BlockPos pos;
    private CompletableFuture<Void> pending;
    private Stage stage = Stage.SETUP;
    private ItemStack previous, previousOffhand;

    CameraSmokePermit(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        source = mc.player.getInventory().selected;
        pos = mc.player.blockPosition().offset(3, 1, 0);
        pending = CompletableFuture.runAsync(() -> {
            var level = server.overworld();
            var player = server.getPlayerList().getPlayer(id);
            var inventory = player.getInventory();
            if (inventory.selected != source || !inventory.getItem(OTHER).isEmpty() || !inventory.getItem(COPY).isEmpty())
                throw new AssertionError("unexpected permit test inventory");
            previous = inventory.getItem(source);
            previousOffhand = inventory.getItem(Inventory.SLOT_OFFHAND);
            for (int slot : new int[] {source, OTHER, COPY, Inventory.SLOT_OFFHAND}) {
                inventory.setItem(slot, new ItemStack(SinguloItems.SHIELD_PERMIT.get()));
            }
            player.inventoryMenu.broadcastChanges();
            level.setBlockAndUpdate(pos.east(), Blocks.STONE.defaultBlockState());
            var state = SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST);
            level.setBlockAndUpdate(pos, state);
            state.getBlock().setPlacedBy(level, pos, state, player, new ItemStack(state.getBlock()));
        }, server);
    }

    boolean step(Minecraft mc) {
        if (!pending.isDone()) return false;
        pending.join();
        var player = mc.player;
        if (!(mc.level.getBlockEntity(pos) instanceof CameraBlockEntity camera) || !camera.owns(player)) return false;
        var original = ShieldPermitItem.slot(player, source);
        var other = ShieldPermitItem.slot(player, OTHER);
        var copy = ShieldPermitItem.slot(player, COPY);
        switch (stage) {
            case SETUP -> {
                if (original.isEmpty() || other.isEmpty() || copy.isEmpty()
                        || ShieldPermitItem.slot(player, Inventory.SLOT_OFFHAND).isEmpty()) return false;
                original.use(mc.level, player, InteractionHand.MAIN_HAND);
                stage = Stage.CANCEL;
            }
            case CANCEL -> {
                if (!(mc.screen instanceof ShieldPermitScreen)) throw new AssertionError("permit editor did not open");
                checkCompactLayout(mc);
                click(mc, Component.translatable("gui.singulo.permit.members", 1));
                search(mc, player.getGameProfile().getName());
                if (button(mc, Component.translatable("gui.singulo.permit.self")).active)
                    throw new AssertionError("editor can remove the holder");
                click(mc, Component.translatable("gui.cancel"));
                stage = Stage.EDIT;
            }
            case EDIT -> {
                if (mc.screen != null || !ShieldPermitItem.members(original).isEmpty())
                    throw new AssertionError("cancelling altered the permit");
                original.use(mc.level, player, InteractionHand.MAIN_HAND);
                click(mc, Component.translatable("gui.singulo.permit.copy"));
                stage = Stage.COPY_TO;
            }
            case COPY_TO -> {
                click(mc, PermitPickerScreen.slotName(Inventory.SLOT_OFFHAND));
                pick(mc, source, COPY);
                stage = Stage.SAVE_COPY;
            }
            case SAVE_COPY -> {
                if (!ShieldPermitItem.members(copy).isEmpty()) throw new AssertionError("copy applied before save");
                checkCompactLayout(mc);
                click(mc, Component.translatable("gui.singulo.permit.save_copy"));
                stage = Stage.SYNC;
            }
            case SYNC -> {
                if (!ShieldPermitItem.members(other).isEmpty() || !ShieldPermitItem.members(player.getOffhandItem()).isEmpty())
                    throw new AssertionError("copied to the wrong slot");
                if (!ShieldPermitItem.allows(original, player) || !ShieldPermitItem.allows(copy, player)) return false;
                if (!ShieldPermitItem.members(original).equals(ShieldPermitItem.members(copy)))
                    throw new AssertionError("copied roster differs");
                // Fill a second page on the original without changing its copy.
                var server = mc.getSingleplayerServer();
                var id = player.getUUID();
                pending = CompletableFuture.runAsync(() -> {
                    var owner = server.getPlayerList().getPlayer(id);
                    var decoy = owner.getInventory().getItem(source);
                    for (int i = 1; i <= 6; i++) {
                        var profile = new GameProfile(new UUID(0, i), "PermitGuest" + i);
                        ShieldPermitItem.add(decoy, FakePlayerFactory.get(server.overworld(), profile));
                    }
                    owner.inventoryMenu.broadcastChanges();
                }, server);
                stage = Stage.ROSTER;
            }
            case ROSTER -> {
                if (ShieldPermitItem.members(original).size() != 7) return false;
                original.use(mc.level, player, InteractionHand.MAIN_HAND);
                stage = Stage.REMOVE;
            }
            case REMOVE -> {
                checkEditorPage(mc, 4); // The first page shows the holder and four guests.
                click(mc, Component.literal("▶"));
                checkEditorPage(mc, 2);
                if (button(mc, Component.literal("▶")).active) throw new AssertionError("unexpected third editor page");
                click(mc, Component.literal("◀"));
                var first = button(mc, Component.translatable("gui.singulo.permit.self"));
                var target = button(mc, Component.translatable("gui.singulo.permit.copy"));
                mc.screen.mouseScrolled(first.getX(), target.getY() + 2, 0, -1);
                checkEditorPage(mc, 4);
                mc.screen.mouseScrolled(first.getX(), first.getY() + 2, 0, -1);
                checkEditorPage(mc, 2);
                search(mc, "PermitGuest6");
                checkEditorPage(mc, 1);
                click(mc, Component.translatable("gui.singulo.permit.remove"));
                checkEditorPage(mc, 0);
                button(mc, Component.translatable("gui.singulo.permit.members", 6));
                click(mc, Component.translatable("gui.cancel"));
                if (mc.screen != null || ShieldPermitItem.members(original).size() != 7)
                    throw new AssertionError("cancelling removed a registered member");
                // Leave both hands free and move the seven-member permit into the first available test slot.
                var server = mc.getSingleplayerServer();
                var id = player.getUUID();
                pending = CompletableFuture.runAsync(() -> {
                    var owner = server.getPlayerList().getPlayer(id);
                    var inventory = owner.getInventory();
                    inventory.setItem(OTHER, inventory.getItem(source));
                    inventory.setItem(source, previous);
                    inventory.setItem(Inventory.SLOT_OFFHAND, previousOffhand);
                    owner.inventoryMenu.broadcastChanges();
                }, server);
                stage = Stage.CAMERA;
            }
            case CAMERA -> {
                if (!original.isEmpty() || ShieldPermitItem.members(other).size() != 7) return false;
                if (player.getOffhandItem().getItem() instanceof ShieldPermitItem) throw new AssertionError("permit in off hand");
                var hit = new BlockHitResult(pos.getCenter(), Direction.WEST, pos, false);
                mc.level.getBlockState(pos).useWithoutItem(mc.level, player, hit);
                checkCompactLayout(mc);
                click(mc, Component.translatable("gui.singulo.permit.choose"));
                stage = Stage.DECOY;
            }
            case DECOY -> {
                pick(mc, source, OTHER);
                stage = Stage.UNDO;
            }
            case UNDO -> {
                checkCompactLayout(mc);
                click(mc, Component.translatable("gui.singulo.camera.permit.keep", 0));
                if (camera.memberCount() != 0) throw new AssertionError("undo changed the saved list");
                click(mc, Component.translatable("gui.singulo.permit.choose"));
                stage = Stage.IMPORT;
            }
            case IMPORT -> {
                pick(mc, source, COPY);
                click(mc, CameraAccessScreen.access(Access.PUBLIC).copy().append("  ▶"));
                stage = Stage.ACCESS;
            }
            case ACCESS -> {
                checkCompactLayout(mc);
                // The first column sets viewing. Leave control restricted to the owner.
                click(mc, CameraAccessScreen.access(Access.PERMIT));
                click(mc, Component.translatable("gui.done"));
                stage = Stage.APPLY;
            }
            case APPLY -> {
                checkCompactLayout(mc);
                if (camera.memberCount() != 0) throw new AssertionError("camera changed before apply");
                click(mc, Component.translatable("gui.singulo.camera.apply"));
                stage = Stage.VERIFY;
            }
            case VERIFY -> {
                if (camera.memberCount() == 0) return false;
                if (camera.memberCount() != 1 || !ShieldPermitItem.allows(copy, player))
                    throw new AssertionError("camera imported the wrong permit or consumed it");
                if (camera.viewing() != Access.PERMIT || camera.operating() != Access.PRIVATE)
                    throw new AssertionError("camera did not retain separate permissions");
                return true;
            }
        }
        return false;
    }

    static void checkAccessButton(Minecraft mc) {
        var screen = mc.screen;
        click(mc, Component.translatable("gui.singulo.camera.permissions"));
        if (!(mc.screen instanceof CameraAccessScreen)) throw new AssertionError("missing camera permissions");
        click(mc, Component.translatable("gui.cancel"));
        if (mc.screen != screen) throw new AssertionError("permissions did not return to the controls");
    }

    private static void search(Minecraft mc, String query) {
        mc.screen.children().stream().filter(EditBox.class::isInstance)
                .map(EditBox.class::cast).findFirst().orElseThrow().setValue(query);
    }

    private static void checkEditorPage(Minecraft mc, int guests) {
        checkCompactLayout(mc);
        String remove = Component.translatable("gui.singulo.permit.remove").getString();
        long count = mc.screen.children().stream().filter(child -> child instanceof Button b
                && b.visible && b.getMessage().getString().equals(remove)).count();
        if (count != guests) throw new AssertionError("expected " + guests + " removable guests, found " + count);
    }

    private static void checkCompactLayout(Minecraft mc) {
        var screen = mc.screen;
        int height = switch (screen) {
            case ShieldPermitScreen editor -> 190;
            case PermitPickerScreen picker -> 166;
            case CameraAccessScreen access -> 174;
            default -> throw new AssertionError("unexpected screen " + screen);
        };
        var bounds = new ScreenRectangle((screen.width - 176) / 2, (screen.height - height) / 2, 176, height);
        var controls = screen.children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).filter(widget -> widget.visible).toList();
        for (int i = 0; i < controls.size(); i++) {
            var widget = controls.get(i);
            var rect = widget.getRectangle();
            if (!rect.equals(bounds.intersection(rect)))
                throw new AssertionError("control outside compact panel: " + widget.getMessage() + " " + rect);
            for (int j = 0; j < i; j++) {
                var other = controls.get(j);
                if (rect.overlaps(other.getRectangle()))
                    throw new AssertionError("overlapping controls: " + widget.getMessage() + " and " + other.getMessage());
            }
        }
    }

    private static void pick(Minecraft mc, int excluded, int selected) {
        if (!(mc.screen instanceof PermitPickerScreen)) throw new AssertionError("permit picker did not open");
        checkCompactLayout(mc);
        var first = button(mc, PermitPickerScreen.slotName(9));
        int hotbarY = button(mc, PermitPickerScreen.slotName(0)).getY();
        if (hotbarY < first.getY() + 54) throw new AssertionError("hotbar above inventory");
        for (int i = 0; i <= Inventory.SLOT_OFFHAND; i++) {
            if (i >= Inventory.INVENTORY_SIZE && i != Inventory.SLOT_OFFHAND) continue;
            var card = button(mc, PermitPickerScreen.slotName(i));
            if (card.getWidth() != 18 || card.getHeight() != 18) throw new AssertionError("resized slot " + i);
            if (i == Inventory.SLOT_OFFHAND) continue;
            int y = i < 9 ? hotbarY : first.getY() + (i / 9 - 1) * 18;
            if (card.getX() != first.getX() + i % 9 * 18 || card.getY() != y)
                throw new AssertionError("misaligned slot " + i);
        }
        if (button(mc, PermitPickerScreen.slotName(excluded)).active)
            throw new AssertionError("invalid source enabled");
        click(mc, PermitPickerScreen.slotName(selected));
        if (selected == OTHER) {
            click(mc, Component.literal("▶"));
            checkCompactLayout(mc);
            if (button(mc, Component.literal("▶")).active) throw new AssertionError("unexpected third page");
            click(mc, Component.literal("◀"));
        }
        click(mc, Component.translatable("gui.singulo.permit.select"));
    }

    private static Button button(Minecraft mc, Component text) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.getMessage().getString().equals(text.getString()))
                .findFirst().orElseThrow(() -> new AssertionError("missing button " + text));
    }

    private static void click(Minecraft mc, Component text) {
        var button = button(mc, text);
        if (!button.active || !mc.screen.mouseClicked(button.getX() + 4, button.getY() + 4, 0))
            throw new AssertionError("inactive button " + text);
    }
}
