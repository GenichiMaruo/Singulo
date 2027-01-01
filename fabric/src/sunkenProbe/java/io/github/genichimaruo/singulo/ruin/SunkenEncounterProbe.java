package io.github.genichimaruo.singulo.ruin;

import static io.github.genichimaruo.singulo.ruin.SunkenWorldgenProbe.at;
import static io.github.genichimaruo.singulo.ruin.SunkenWorldgenProbe.check;
import static io.github.genichimaruo.singulo.ruin.SunkenWorldgenProbe.sameStart;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Scripted server interactions on a disposable copy of the verified registered start. */
final class SunkenEncounterProbe {
    private enum Step { LOAD, TRESPASS, DOORWAY, RETREAT, FIRST, SECOND, REPAIRER, SOLVE, DISMISS, NEIGHBOR, OUTSIDE, ENTRY }
    private Step step = Step.LOAD;
    private final ServerLevel level;
    private final StructureStart start;
    private final PoolElementStructurePiece piece;
    private final BlockPos core, gate, vault, plain, drain, guard, pit, neighbor, outside, entry;
    private final List<BlockPos> seals;
    private final Direction forward;
    private final Set<ChunkPos> tickets = new HashSet<>();
    private final ServerPlayer player;
    private final EmbeddedChannel channel;
    private ItemEntity input;
    private HullRepairer repairer;
    private UUID normalBoss;
    private final SunkenAlarmChecks alarm;
    private int elapsed, held;
    private boolean closed;

    SunkenEncounterProbe(ServerLevel level, StructureStart start, PoolElementStructurePiece piece, boolean checkAlarm) {
        this.level = level;
        this.start = start;
        this.piece = piece;
        core = at(piece, new BlockPos(31, 8, 30));
        gate = at(piece, new BlockPos(31, 9, 53));
        vault = at(piece, new BlockPos(31, 10, 16));
        plain = at(piece, new BlockPos(40, 9, 52));
        drain = at(piece, new BlockPos(7, 1, 106));
        guard = at(piece, new BlockPos(31, 9, 98));
        pit = at(piece, new BlockPos(57, 2, 70));
        seals = List.of(at(piece, new BlockPos(29, 10, 16)), at(piece, new BlockPos(43, 9, 109)));
        forward = piece.getRotation().rotate(Direction.SOUTH);
        neighbor = at(piece, new BlockPos(31, 9, 67)); // Central control room beyond the antechamber.
        outside = core.above().relative(forward, GuardianCoreBlockEntity.TRIGGER_RADIUS + 1);
        entry = core.above().relative(forward, GuardianCoreBlockEntity.TRIGGER_RADIUS);
        alarm = checkAlarm ? new SunkenAlarmChecks(level, piece) : null;
        var server = level.getServer();
        var profile = new GameProfile(alarm == null ? UUID.randomUUID() : alarm.playerId(), "sunken-probe");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        channel = new EmbeddedChannel(connection);
        ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> {
            if (stopping == server) close();
        });
        check(level.getForcedChunks().isEmpty() && server.getPlayerList().getPlayerCount() == 0, "Expected an unused copy");
        // Keep only the start and the named checkpoints ticking across the eight-chunk span.
        tickets.add(start.getChunkPos());
        for (var pos : List.of(core, gate, vault, plain, drain, guard, pit, neighbor, outside, entry, seals.get(0), seals.get(1))) {
            sameStart(level, start, pos);
            tickets.add(new ChunkPos(pos));
        }
        if (alarm != null) {
            // Only the alarm fixture needs all room entities and the original hull for retreat.
            int r = ErgosphereLeviathan.ARENA;
            for (int x = (core.getX() - r) >> 4; x <= (core.getX() + r) >> 4; x++) {
                for (int z = (core.getZ() - r) >> 4; z <= (core.getZ() + r) >> 4; z++) {
                    tickets.add(new ChunkPos(x, z));
                }
            }
        }
        for (var cp : tickets) level.setChunkForced(cp.x, cp.z, true);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        if (SunkenWorldgenProbe.RESUME_ALARM) {
            check(player.blockPosition().equals(gate), "Saved challenger was not restored in the doorway");
        } else {
            player.setGameMode(GameType.SURVIVAL);
            // Keep the normal first-join book and use an empty hand for the relay.
            if (player.getMainHandItem().getItem() instanceof io.github.genichimaruo.singulo.item.HandbookItem book) {
                var inventory = player.getInventory();
                int empty = inventory.getFreeSlot();
                check(inventory.countItem(book) == 1 && net.minecraft.world.entity.player.Inventory.isHotbarSlot(empty),
                        "Expected one Handbook and a free relay hand");
                inventory.selected = empty;
            }
            stand(neighbor);
        }
        ServerTickEvents.END_SERVER_TICK.register(ticking -> {
            if (ticking == server && !closed) tick();
        });
    }

    private void close() {
        if (closed) return;
        closed = true;
        try {
            var players = level.getServer().getPlayerList();
            if (players.getPlayer(player.getUUID()) == player) players.remove(player);
        } finally {
            for (var cp : tickets) level.setChunkForced(cp.x, cp.z, false);
            channel.finishAndReleaseAll();
        }
    }

    private void stand(BlockPos pos) {
        sameStart(level, start, pos);
        if (step != Step.OUTSIDE && step != Step.ENTRY && step != Step.TRESPASS && step != Step.SOLVE) {
            check(!PressureRoomSeal.inside(core, PressureRoomSeal.Room.SPHERE, Vec3.atBottomCenterOf(pos)),
                    "Cannot enter the closed pressure room at " + pos);
        }
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        player.setDeltaMovement(Vec3.ZERO);
        check(level.noCollision(player, player.getBoundingBox()), "Obstructed station approach " + pos);
    }

    private void use(BlockPos pos) {
        stand(pos.relative(forward, pos.equals(guard) ? 3 : 1));
        var hit = level.clip(new ClipContext(player.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        check(player.getMainHandItem().isEmpty() && player.canInteractWithBlock(pos, 0) && level.mayInteract(player, pos)
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos), "Cannot reach " + pos);
        check(player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit)
                .consumesAction(), "Use failed at " + pos);
    }

    private RuinRelayBlockEntity relay(BlockPos pos) {
        return (RuinRelayBlockEntity) level.getBlockEntity(pos);
    }

    private void feed() {
        // Scripted extraction input. Only the real pit ticker may consume it and apply charge.
        input = new ItemEntity(level, pit.getX() + .5, pit.getY() + 1.25, pit.getZ() + .5, new ItemStack(Items.STONE, 64));
        input.setDeltaMovement(Vec3.ZERO);
        check(level.addFreshEntity(input), "Missing extraction input");
    }

    private GuardianCoreBlockEntity anchor() {
        return (GuardianCoreBlockEntity) level.getBlockEntity(core);
    }

    private RuinCacheBlockEntity cache() {
        return (RuinCacheBlockEntity) level.getBlockEntity(vault);
    }

    private List<ErgosphereLeviathan> bosses() {
        return level.getEntitiesOfClass(ErgosphereLeviathan.class, AABB.of(start.getBoundingBox()));
    }

    private void unopened() {
        check(anchor().encounterId() == null && anchor().linkedVault() == null && bosses().isEmpty()
                && cache().isSealed() && cache().isEmpty()
                && !cache().saveWithoutMetadata(level.registryAccess()).getBoolean("filled"), "Early spawn or roll at " + step);
    }

    private void progress(int active) {
        unopened();
        for (var pos : List.of(plain, drain, guard, pit)) {
            sameStart(level, start, pos);
            check(Arrays.equals(relay(pos).count(level), new int[]{active, 4}), "Expected " + active + "/4 at " + pos);
        }
        boolean complete = active == 4;
        check(RuinRelayBlockEntity.completedForGate(level, core, gate) == complete
                && PressureRoomSeal.wiredRoute(level, core) == (complete
                        ? PressureRoomSeal.Route.OPEN : PressureRoomSeal.Route.CLOSED), "Unexpected gate at " + active);
        System.out.println("SINGULO_SUNKEN_PROGRESS " + active + "/4 charge=" + relay(pit).charge() + " open=" + complete);
    }

    private void tick() {
        check(++elapsed <= 400, "Encounter timeout at " + step);
        check(player.isAlive() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Lost challenger at " + step);
        if (step == Step.LOAD) {
            for (var cp : tickets) if (!level.shouldTickBlocksAt(cp.toLong())) return;
            if (!level.isPositionEntityTicking(guard) || !level.isPositionEntityTicking(pit)
                    || !level.isPositionEntityTicking(core)) return;
        }
        sameStart(level, start, core);
        sameStart(level, start, gate);
        sameStart(level, start, vault);
        check(level.shouldTickBlocksAt(ChunkPos.asLong(core)) && level.isPositionEntityTicking(core)
                && start.getBoundingBox().equals(RuinRelayBlockEntity.structureAt(level, core)), "Lost registered core");
        if (alarm != null && step != Step.ENTRY) alarm.noRoll(anchor(), cache());
        if (step != Step.ENTRY && step != Step.TRESPASS && step != Step.DOORWAY && step != Step.RETREAT
                && step != Step.SOLVE && step != Step.DISMISS
                && !(SunkenWorldgenProbe.RESUME_ALARM && step == Step.LOAD)) unopened();
        if (step == Step.NEIGHBOR || step == Step.OUTSIDE || step == Step.ENTRY) {
            check(level.getEntitiesOfClass(ServerPlayer.class, new AABB(player.blockPosition())).contains(player),
                    "Challenger not tracked at " + step);
        }
        switch (step) {
            case LOAD -> {
                if (SunkenWorldgenProbe.RESUME_ALARM) {
                    for (var cp : tickets) if (!level.areEntitiesLoaded(cp.toLong())) return;
                    check(player.blockPosition().equals(gate), "Doorway lost during loading");
                    alarm.resumed(anchor(), bosses());
                    step = Step.DOORWAY;
                    return;
                }
                progress(0);
                if (alarm == null) {
                    beginRelays();
                    return;
                }
                for (var cp : tickets) if (!level.areEntitiesLoaded(cp.toLong())) return;
                alarm.breach();
                // Ten blocks from the core is inside the closed sphere but outside normal wake range.
                step = Step.TRESPASS;
                stand(outside);
            }
            case TRESPASS, SOLVE -> {
                check(player.blockPosition().equals(step == Step.TRESPASS ? outside : entry),
                        "Intruder moved or was teleported");
                if (anchor().encounterId() == null) {
                    unopened();
                    check(++held < 10, "No purge on the next core poll");
                    return;
                }
                alarm.raised(anchor(), bosses());
                if (step == Step.TRESPASS) {
                    held = 0;
                    step = Step.DOORWAY;
                    stand(gate);
                } else {
                    // Stay inside ordinary wake range through another core poll with the emergency gate open.
                    if (++held < 21) return;
                    held = 0;
                    // Activate the last guarded relay while the evacuation door is already open.
                    use(guard);
                    check(RuinRelayBlockEntity.completedForGate(level, core, gate), "Lost the real 4/4 receipt");
                    step = Step.DISMISS;
                    stand(neighbor);
                }
            }
            case DOORWAY -> {
                check(player.blockPosition().equals(gate), "Challenger left doorway");
                alarm.raised(anchor(), bosses());
                if (++held < 40) return;
                if (SunkenWorldgenProbe.SAVE_ALARM) {
                    SunkenWorldgenProbe.panels(level, piece, true);
                    alarm.checkpoint(anchor(), player.getUUID());
                    stopAlarmProbe("SAVE");
                    return;
                }
                held = 0;
                step = Step.RETREAT;
                stand(neighbor);
            }
            case RETREAT, DISMISS -> {
                if (anchor().encounterId() != null) {
                    var actor = anchor().activeLeviathan(level);
                    check(++held < 10 && actor != null && actor.intruderGuard(), "Purge did not clear safely");
                    return;
                }
                held = 0;
                boolean solved = step == Step.DISMISS;
                alarm.cleared(anchor(), solved);
                progress(solved ? 4 : 0);
                if (SunkenWorldgenProbe.RESUME_ALARM) {
                    check(!solved && player.blockPosition().equals(neighbor), "Wrong exit after restart");
                    SunkenWorldgenProbe.panels(level, piece, false);
                    var room = new AABB(core).inflate(ErgosphereLeviathan.ARENA);
                    check(level.getEntitiesOfClass(ItemEntity.class, room).isEmpty()
                            && level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, room).isEmpty(),
                            "Unexpected item or XP on dismissal");
                    stopAlarmProbe("RESEALED");
                    return;
                }
                if (solved) step = Step.NEIGHBOR;
                else beginRelays();
            }
            case FIRST, SECOND -> {
                if (!input.isRemoved()) return;
                if (step == Step.FIRST) {
                    check(relay(pit).charge() == 256 && !relay(pit).active(), "First stack did not yield 256");
                    progress(2);
                    feed();
                    step = Step.SECOND;
                } else {
                    check(relay(pit).charge() == 512 && relay(pit).active(), "Second stack did not finish extraction");
                    progress(3);
                    step = Step.REPAIRER;
                }
            }
            case REPAIRER -> {
                check(relay(guard).activeRepairer(level) == repairer, "Lost original repairer");
                if (repairer.emergeTicks() > 0) return;
                stand(guard.relative(forward, 2));
                // Controlled lethal damage after emergence. The genuine death callback must release the guarded relay.
                check(player.canInteractWithEntity(repairer, 0)
                        && repairer.hurt(repairer.damageSources().playerAttack(player), 1000)
                        && repairer.isDeadOrDying() && relay(guard).guardDefeated() && !relay(guard).active(),
                        "Repairer death did not release guarded relay");
                progress(3);
                if (alarm != null) {
                    step = Step.SOLVE;
                    stand(entry);
                    return;
                }
                use(guard);
                progress(4);
                step = Step.NEIGHBOR;
                stand(neighbor);
            }
            case NEIGHBOR, OUTSIDE -> {
                var expected = step == Step.NEIGHBOR ? neighbor : outside;
                check(player.blockPosition().equals(expected) && gate.equals(PressureRoomSeal.openWiredGate(level, core))
                        && RuinRelayBlockEntity.completedForGate(level, core, gate), "Invalid negative control " + step);
                if (++held < 20) return;
                System.out.println("SINGULO_SUNKEN_NO_WAKE " + step + " at=" + expected + " ticks=" + held + " filled=false");
                held = 0;
                step = step == Step.NEIGHBOR ? Step.OUTSIDE : Step.ENTRY;
                stand(step == Step.OUTSIDE ? outside : entry);
            }
            case ENTRY -> verifyBoss();
        }
    }

    private void stopAlarmProbe(String phase) {
        alarm.noRoll(anchor(), cache());
        for (var pos : seals) {
            var seal = (SealedContainerBlockEntity) level.getBlockEntity(pos);
            check(seal.phase() == SealedContainerBlockEntity.Phase.SEALED && seal.isEmpty()
                    && seal.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"), "Spent seal " + pos);
        }
        close();
        check(level.getForcedChunks().isEmpty(), "Leaked alarm tickets");
        System.out.println("SINGULO_SUNKEN_ALARM_" + phase + "_OK start=" + start.getChunkPos()
                + " tick=" + level.getGameTime() + " tickets=0 pending=2 filled=false vault=sealed");
        level.getServer().halt(false);
    }

    private void beginRelays() {
        use(plain);
        progress(1);
        use(drain);
        progress(2);
        use(guard);
        repairer = relay(guard).activeRepairer(level);
        check(repairer != null && !relay(guard).guardDefeated(), "Missing bound repairer");
        feed();
        step = Step.FIRST;
    }

    private void verifyBoss() {
        check(player.blockPosition().equals(entry), "Challenger left trigger");
        var actor = anchor().activeLeviathan(level);
        if (++held < 10 && actor == null && normalBoss == null) {
            unopened();
            return;
        }
        check(actor != null && bosses().equals(List.of(actor)) && !actor.intruderGuard() && !actor.awakened()
                && actor.form() == 1 && actor.emergeTicks() > 0 && core.equals(actor.home()), "Wrong normal boss");
        if (normalBoss == null) normalBoss = actor.getUUID();
        var tag = anchor().saveWithoutMetadata(level.registryAccess());
        check(actor.getUUID().equals(normalBoss) && vault.equals(anchor().linkedVault())
                && cache().hasGuardianVault(tag.getUUID("fabric_core_identity"), tag.getUUID("fabric_vault_identity"))
                && cache().isSealed() && cache().saveWithoutMetadata(level.registryAccess()).getBoolean("filled"),
                "Lost normal boss or sealed vault binding");
        for (var pos : seals) {
            var box = (SealedContainerBlockEntity) level.getBlockEntity(pos);
            check(box.phase() == SealedContainerBlockEntity.Phase.SEALED && box.isEmpty()
                    && box.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot"), "Unrelated container spent " + pos);
        }
        if (held < 25) return;
        close();
        check(level.getForcedChunks().isEmpty(), "Leaked forced chunks");
        System.out.println("SINGULO_SUNKEN_REGISTERED_ENCOUNTER_OK start=" + start.getChunkPos() + " entry=" + entry
                + " home=" + core + " boss=" + normalBoss + " emerge=" + actor.emergeTicks()
                + " boundVault=" + vault + " filled=true sealed=true pending=2");
        level.getServer().halt(false);
    }
}
