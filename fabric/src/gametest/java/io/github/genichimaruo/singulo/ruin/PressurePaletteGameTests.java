package io.github.genichimaruo.singulo.ruin;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PressurePaletteGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() { PressurePalette.registerIsolated(); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 80)
    public void pressurePaletteProtectsActualBlocksAndVerifiesWiredRoute(GameTestHelper h) {
        var level = h.getLevel();
        var core = h.absolutePos(new BlockPos(7, 10, 7));
        level.setBlockAndUpdate(core, GuardianCoreBlockEntity.BLOCK.defaultBlockState());
        var marker = core.below(7);
        var glass = core.east(2);
        var hatch = core.east(3);
        var hullState = PressurePalette.HULL.defaultBlockState().setValue(PressureHullBlock.SEALED, true);
        var glassState = PressurePalette.GLASS.defaultBlockState().setValue(PressureHullBlock.SEALED, true);
        var hatchState = PressurePalette.HATCH.defaultBlockState().setValue(PressureHullBlock.SEALED, true);
        level.setBlockAndUpdate(marker, hullState);
        level.setBlockAndUpdate(glass, glassState);
        level.setBlockAndUpdate(hatch, hatchState);
        var saved = NbtUtils.writeBlockState(glassState);
        h.assertTrue(NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK), saved).equals(glassState),
                "The original glass id and sealed property must survive vanilla block-state NBT");

        var profile = new GameProfile(UUID.randomUUID(), "pressure-player");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(core.getX() + 1.5, core.getY() + 0.1, core.getZ() + 0.5);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        for (var p : new BlockPos[]{marker, glass, hatch}) {
            h.assertTrue(!player.gameMode.destroyBlock(p) && PressureHullBlock.isSealed(level.getBlockState(p)),
                    "Actual server Survival break allowed sealed pressure material");
        }
        level.setBlockAndUpdate(hatch, hatchState.setValue(PressureHullBlock.SEALED, false));
        h.assertTrue(player.gameMode.destroyBlock(hatch) && level.getBlockState(hatch).isAir(),
                "A legitimately unsealed hatch should be mineable");
        player.setGameMode(GameType.CREATIVE);
        h.assertTrue(player.gameMode.destroyBlock(glass) && level.getBlockState(glass).isAir(),
                "Original Creative exemption was lost");
        level.setBlockAndUpdate(glass, glassState);
        player.setGameMode(GameType.SURVIVAL);

        var gate = core.east(23).above();
        level.getChunk(gate);
        var gateBlock = RuinRelayBlockEntity.BULKHEAD;
        var closed = gateBlock.defaultBlockState().setValue(BulkheadBlock.WIRED, true);
        for (int x = -1; x <= 1; x++) for (int y = 0; y < 4; y++) level.setBlockAndUpdate(gate.south(x).above(y), closed);
        var spare = gate.south(3);
        level.setBlockAndUpdate(spare, closed);
        h.assertTrue(PressureRoomSeal.Room.of(level, core) == PressureRoomSeal.Room.SPHERE
                && PressureRoomSeal.gate(level, core, PressureRoomSeal.Room.SPHERE).equals(gate)
                && PressureRoomSeal.inside(core, PressureRoomSeal.Room.SPHERE, Vec3.atBottomCenterOf(core.east(22).above()))
                && !PressureRoomSeal.inside(core, PressureRoomSeal.Room.SPHERE, Vec3.atBottomCenterOf(core.east(22).south(5).above()))
                && PressureRoomSeal.wiredRoute(level, core) == PressureRoomSeal.Route.CLOSED,
                "Wrong origin, arm, rotation or route state for original Sunken Reactor sphere");
        h.assertTrue(PressureRoomSeal.wiredRoute(level, core.south(1)) == PressureRoomSeal.Route.UNRECOGNIZED,
                "An arbitrary adjacent origin must not claim the real room");

        var relayPos = gate.south(5);
        var relayState = RuinRelayBlockEntity.RELAY.defaultBlockState().setValue(RuinRelayBlock.FORWARD, Direction.EAST);
        level.setBlockAndUpdate(relayPos, relayState);
        var relay = (RuinRelayBlockEntity) level.getBlockEntity(relayPos);
        var nbt = new CompoundTag();
        nbt.putString("mode", "plain");
        nbt.put("door", coord(5, 0, 0)); // EAST forward has NORTH as its local right
        var stations = new ListTag(); stations.add(coord(0, 0, 0)); nbt.put("stations", stations);
        relay.loadWithComponents(nbt, level.registryAccess());
        player.setPos(relayPos.getX() + 1.5, relayPos.getY(), relayPos.getZ() + 0.5);
        RuinRelayBlockEntity.RELAY.useWithoutItem(relayState, level, relayPos, player,
                new BlockHitResult(Vec3.atCenterOf(relayPos), Direction.UP, relayPos, false));
        h.assertTrue(relay.active() && PressureRoomSeal.wiredRoute(level, core) == PressureRoomSeal.Route.OPEN
                && !level.getBlockState(spare).getValue(BulkheadBlock.OPEN),
                "Only the authored adjacent gate can open after the real relay activates");
        var changed = gate.north().above(2);
        level.setBlockAndUpdate(changed, Blocks.STONE.defaultBlockState());
        h.assertTrue(PressureRoomSeal.wiredRoute(level, core) == PressureRoomSeal.Route.INCOMPLETE
                && level.getBlockState(changed).is(Blocks.STONE) && level.getBlockState(marker).equals(hullState)
                && level.getBlockState(glass).equals(glassState), "Missing expected panel must fail closed without rewriting any neighbors");
        h.succeed();
    }

    private static ListTag coord(int x, int y, int z) {
        var t = new ListTag(); t.add(IntTag.valueOf(x)); t.add(IntTag.valueOf(y)); t.add(IntTag.valueOf(z)); return t;
    }
}
