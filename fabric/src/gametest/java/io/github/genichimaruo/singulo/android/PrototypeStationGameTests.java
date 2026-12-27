package io.github.genichimaruo.singulo.android;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Real station and server menu. Equipment and design data are development supplies. */
public final class PrototypeStationGameTests implements FabricGameTest, ModInitializer {
    @Override public void onInitialize() {
        PrototypePrinting.initialize();
        AndroidGear.supplyPacks();
        StationTransfer.supplyUpgrade();
        var id = SinguloFabric.id(AndroidUpgrades.IMPROVED_KIT);
        if (!BuiltInRegistries.ITEM.containsKey(id))
            Registry.register(BuiltInRegistries.ITEM, id, new SinguloItem(new Item.Properties(), 4, false));
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 260)
    public void ownedAxeStationResume(GameTestHelper h) { run(h, FoundryUnits.AXE); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 260)
    public void ownedBitStationResume(GameTestHelper h) { run(h, FoundryUnits.BIT); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void ownedGunnerStationResume(GameTestHelper h) { run(h, FoundryUnits.GUNNER); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void ownedKatanaStationResume(GameTestHelper h) { run(h, FoundryUnits.KATANA); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void ownedSparkStationResume(GameTestHelper h) { run(h, FoundryUnits.SPARK); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void ownedShiftStationResume(GameTestHelper h) { run(h, FoundryUnits.SHIFT); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void ownedMedicStationResume(GameTestHelper h) { run(h, FoundryUnits.MEDIC); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void ownedScytheStationResume(GameTestHelper h) { run(h, FoundryUnits.SCYTHE); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 160)
    public void androidGearCustodyAndCells(GameTestHelper h) { GearRegression.run(h, false); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 160)
    public void androidBuiltInCellsOverlap(GameTestHelper h) { GearRegression.run(h, true); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 360)
    public void androidManualDismantleReturnsOnce(GameTestHelper h) { HandoffRegression.run(h, false); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420)
    public void androidKeptGearRequiresNewPaidUnit(GameTestHelper h) { HandoffRegression.run(h, true); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420)
    public void stationRetainsGearAcrossPaidReprint(GameTestHelper h) { StationTransferRegression.run(h, false); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420)
    public void stationReturnsKeptGearOnceOnBreak(GameTestHelper h) { StationTransferRegression.run(h, true); }

    private static ItemStack supply(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(name)).orElseThrow());
    }

    private static final class Trial {
        final GameTestHelper h;
        final ServerLevel level;
        final BlockPos pos;
        final FoundryUnits kind;
        final ServerPlayer player, other;
        final java.util.List<EmbeddedChannel> connections = new java.util.ArrayList<>();
        final AndroidUpgrades upgrades;
        final int cost;
        OwnedAndroidStation station;
        OwnedAndroidStationMenu menu;
        UUID uuid;
        CompoundTag saved, dock;
        float hp;
        double armorBase;

        ServerPlayer join(String name) {
            var profile = new GameProfile(UUID.randomUUID(), name);
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var viewer = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            connections.add(new EmbeddedChannel(connection));
            level.getServer().getPlayerList().placeNewPlayer(connection, viewer, cookie);
            viewer.setGameMode(GameType.SURVIVAL);
            return viewer;
        }

        Trial(GameTestHelper h, FoundryUnits kind) {
            this.h = h;
            this.kind = kind;
            upgrades = kind == FoundryUnits.SHIFT ? new AndroidUpgrades(0, 0, 0, 3) : new AndroidUpgrades(1, 0, 0, 2);
            cost = switch (kind) {
                case AXE, BIT -> 40_000;
                case MEDIC -> 80_000;
                case GUNNER, KATANA, SPARK, SHIFT, SCYTHE -> 120_000;
                default -> throw new IllegalArgumentException();
            };
            level = h.getLevel();
            pos = new BlockPos(12_320_008 + AndroidStationRestart.freshOffset() + 256 * kind.ordinal(), level.getMaxBuildHeight() - 36, 12_320_008);
            level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
            level.getChunkAt(pos);
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++)
                level.setBlock(pos.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
            player = join("Owner" + kind.id);
            other = join("Guest" + kind.id);
            player.setPos(Vec3.atBottomCenterOf(pos.south(3)));
            other.setPos(Vec3.atBottomCenterOf(pos.east(3)));
            var block = OwnedAndroidStationMenus.block();
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            block.setPlacedBy(level, pos, level.getBlockState(pos), player, new ItemStack(block));
            station = (OwnedAndroidStation) level.getBlockEntity(pos);
            // Unconfigured stations are shared. Establish the restricted state via the actual owner menu.
            h.assertTrue(station.mayOperate(other) && !station.mayEditPermit(other), "Default station sharing");
            var permit = supply("shield_permit");
            h.assertTrue(io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit,player), "Owner permit");
            open(player);
            menu = (OwnedAndroidStationMenu) player.containerMenu;
            insert(permit);
            player.closeContainer();
            h.assertTrue(station.mayOperate(player) && !station.mayOperate(other), "Station ownership");
            open(other);
            h.assertTrue(!(other.containerMenu instanceof OwnedAndroidStationMenu), "Outsider opened station");
            open(player);
            menu = (OwnedAndroidStationMenu) player.containerMenu;
            h.assertTrue(!menu.clickMenuButton(other, 1) && menu.clickMenuButton(player, RuinAndroid.MODE_FOLLOW), "Owner controls");
            var memory = supply(kind.memoryId());
            h.assertTrue(RuinAndroidKind.byId(kind.id) == null && io.github.genichimaruo.singulo.fabric.RuinAndroidMemories.kindOf(memory) == null,
                    "Station-only pattern leaked into random fabricator");
            AndroidUpgrades.set(memory, upgrades);
            insert(memory);
            var validKit = supply(AndroidUpgrades.IMPROVED_KIT);
            validKit.setCount(2);
            insert(validKit);
        }

        void open(ServerPlayer viewer) {
            viewer.gameMode.useItemOn(viewer, level, viewer.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        }

        void insert(ItemStack stack) {
            player.getInventory().setItem(9, stack);
            h.assertTrue(!menu.quickMoveStack(player, OwnedAndroidStationMenu.INPUTS).isEmpty()
                    && player.getInventory().getItem(9).isEmpty(), "Shift insertion");
        }

        void power() { power(4_000); }

        void power(int amount) {
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(station.powerInput().insert(amount, tx) == amount, "Station intake");
                tx.commit();
            }
        }

        void correctKit() {
            h.assertTrue(station.menuStatus() == OwnedAndroidStation.WRONG_KIT && station.powerInput().getAmount() == cost
                    && station.linkedAndroid() == null
                    && station.slots().getItem(1).is(supply(AndroidUpgrades.KIT).getItem()), "Wrong kit paid or printed");
            h.assertTrue(!menu.quickMoveStack(player, 1).isEmpty(), "Return ordinary kit");
            int kitSlot = 0;
            while (kitSlot < 9 && !player.getInventory().getItem(kitSlot).is(supply(AndroidUpgrades.IMPROVED_KIT).getItem())) kitSlot++;
            h.assertTrue(kitSlot >= 0 && kitSlot < 9 && !menu.quickMoveStack(player,
                    OwnedAndroidStationMenu.INPUTS + 27 + kitSlot).isEmpty(), "Reinsert the same improved kits");
        }

        void checkLastFe() {
            h.assertTrue(station.menuStatus() == OwnedAndroidStation.NO_ENERGY && station.powerInput().getAmount() == cost - 1
                    && station.linkedAndroid() == null && station.slots().getItem(1).getCount() == 2, "Premature print");
            h.assertTrue(!menu.quickMoveStack(player, 1).isEmpty(), "Return improved kit");
            insert(supply(AndroidUpgrades.KIT));
            power(1);
        }

        FactoryPrototype unit() {
            var a = (FactoryPrototype) level.getEntity(uuid);
            h.assertTrue(a != null && a.pattern() == kind && a.isGuard() && station.serves(a)
                    && player.getUUID().equals(a.owner()) && pos.equals(a.home()) && !FoundryUnits.factoryMade(a)
                    && a.validChargeDock(level, pos) && a.ownedMode() == RuinAndroid.MODE_FOLLOW, "Wrong actor, owner or dock");
            h.assertTrue(a.upgradeTier() == 3 && a.weaponLevel() == upgrades.weapon() && switch (kind) {
                case AXE -> a instanceof AxeAndroid axe && axe.shockwaveLength() == 11;
                case BIT -> a instanceof BitAndroid bit && bit.bitsOut() == 6;
                case GUNNER -> a instanceof GunnerAndroid gun && gun.magazine() == 5 && gun.guardRange() == 28;
                case KATANA -> a instanceof KatanaAndroid;
                case SPARK -> a instanceof SparkAndroid spark && spark.arcChain() == 5;
                case SHIFT -> a instanceof ShiftAndroid shift && shift.shots() == 3;
                case MEDIC -> a instanceof MedicAndroid medic && medic.repairAmount() == 5;
                case SCYTHE -> a instanceof ScytheAndroid scythe && scythe.hookRadius() == 10;
                default -> false;
            }, "Lost pattern-specific weapon effect");
            if (a instanceof AdvancedAndroid advanced) {
                boolean fast = kind != FoundryUnits.MEDIC;
                h.assertTrue(advanced.builtInPack() && advanced.maxCharge() == (fast ? 4200 : 2800)
                        && advanced.workTicks(30) == (fast ? 20 : 30), "Wrong built-in profile");
            }
            double base = switch (kind) {
                case AXE -> 42;
                case BIT, MEDIC -> 26;
                case GUNNER -> 28;
                case KATANA -> 34;
                case SPARK -> 30;
                case SHIFT -> 32;
                case SCYTHE -> 36;
                default -> throw new IllegalArgumentException();
            };
            double expected = base * (kind == FoundryUnits.SHIFT ? 1.0 : 1.2);
            h.assertTrue(Math.abs(a.getMaxHealth() - expected) < 0.01, "Health modifier missing or stacked");
            return a;
        }

        void save() {
            uuid = station.linkedAndroid();
            h.assertTrue(uuid != null && station.powerInput().getAmount() == 0, "Incorrect print payment");
            var actor = unit();
            h.assertTrue(!actor.printed() && station.menuStatus() == OwnedAndroidStation.PRINTING, "Not a mid-print snapshot");
            h.assertTrue(actor.charge() == actor.maxCharge(), "Station did not fill built-in battery");
            if (actor instanceof ShiftAndroid shift) shift.setForm(ShiftAndroid.FORM_CANNON);
            armorBase = actor.getAttributeValue(Attributes.ARMOR);
            actor.setItemSlot(EquipmentSlot.CHEST, supply("android_armor_plate"));
            actor.setItemSlot(EquipmentSlot.MAINHAND, supply("android_weapon_module"));
            hp = actor.getHealth();
            saved = new CompoundTag();
            h.assertTrue(actor.save(saved) && !saved.getBoolean("factory_made") && !saved.getBoolean("prototype"),
                    "Owned guard inherited hostile drop flags");
            dock = station.saveWithFullMetadata(level.registryAccess());
            player.closeContainer();
            actor.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            level.removeBlockEntity(pos);
        }

        void restore() {
            var state = level.getBlockState(pos);
            station = (OwnedAndroidStation) OwnedAndroidStationMenus.block().newBlockEntity(pos, state);
            station.loadWithComponents(dock, level.registryAccess());
            level.setBlockEntity(station);
            h.assertTrue(!menu.clickMenuButton(player, 1) && uuid.equals(station.linkedAndroid()), "Stale menu or lost link");
            var actor = EntityType.loadEntityRecursive(saved.copy(), level, e -> e);
            h.assertTrue(actor != null && uuid.equals(actor.getUUID()) && level.addFreshEntity(actor), "Restore actor");
            var unit = unit();
            if (unit instanceof ShiftAndroid shift) h.assertTrue(shift.form() == ShiftAndroid.FORM_CANNON, "Lost form");
            h.assertTrue(unit.charge() == saved.getInt("charge"), "Charge changed on load");
            h.assertTrue(unit.saveWithoutId(new CompoundTag()).getInt("print") == saved.getInt("print")
                    && saved.getInt("print") > 0 && unit.getHealth() == hp, "Lost print or health");
            open(player);
            menu = (OwnedAndroidStationMenu) player.containerMenu;
            h.assertTrue(!menu.clickMenuButton(other, 1) && !station.mayOperate(other), "Permission lost on reload");
        }

        // Extra actors are isolated development supplies. Only the subject under test was station-printed.
        RuinAndroid ally(FoundryUnits pattern, ServerPlayer owner, int offset) {
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(SinguloFabric.id(pattern.id + "_android")).orElseThrow();
            var helper = (RuinAndroid) type.create(level);
            helper.assignOwner(owner.getUUID(), net.minecraft.core.GlobalPos.of(level.dimension(), pos));
            helper.setPos(Vec3.atBottomCenterOf(pos.east(offset).north(2)));
            h.assertTrue(level.addFreshEntity(helper), "Missing support actor");
            return helper;
        }

        void ability(FactoryPrototype actor) {
            var at = Vec3.atBottomCenterOf(pos.west(3).north(2));
            actor.moveTo(at.x, at.y, at.z, 0, 0);
            actor.yBodyRot = 0;
            if (actor instanceof SparkAndroid spark) {
                var outsider = ally(FoundryUnits.BLADE, other, -1);
                var friend = ally(FoundryUnits.WHIP, player, 1);
                friend.setCharge(50);
                outsider.setCharge(1);
                int before = spark.charge();
                int supplied = spark.supply(level);
                h.assertTrue(supplied == 84 && spark.charge() == before - supplied
                        && friend.charge() == 50 + supplied && outsider.charge() == 1, "Charge transfer or ownership");
                return;
            }
            if (actor instanceof MedicAndroid medic) {
                var outsider = ally(FoundryUnits.BLADE, other, -1);
                var friend = ally(FoundryUnits.WHIP, player, 1);
                friend.setHealth(5);
                outsider.setHealth(1);
                h.assertTrue(medic.launchDrones(level) == 1 && medic.launchDrones(level) == 0
                        && medic.dronesOut() == 1, "Repair drone duplicate or wrong owner");
                return;
            }
            var zombie = EntityType.ZOMBIE.create(level);
            zombie.setPos(at.add(0, 0, 4));
            zombie.setNoAi(true);
            h.assertTrue(level.addFreshEntity(zombie), "Missing target");
            try {
                float hp = zombie.getHealth();
                if (actor instanceof AxeAndroid axe) {
                    // An airborne target is not coupled to the ground wave.
                    zombie.setOnGround(false);
                    h.assertTrue(axe.shockwave(level) == 0 && zombie.getHealth() == hp, "Airborne shockwave hit");
                    zombie.setOnGround(true);
                    h.assertTrue(axe.shockwave(level) == 1 && zombie.getDeltaMovement().y > 0, "Single grounded hit");
                } else if (actor instanceof BitAndroid bit) {
                    bit.setDeployed(0);
                    h.assertTrue(!bit.fire(level, 0, zombie) && zombie.getHealth() == hp, "Undeployed bit fired");
                    bit.setDeployed(bit.bitsOut());
                    int last = bit.bitsOut() - 1;
                    h.assertTrue(!bit.fire(level, last, player) && !bit.fire(level, last + 1, zombie)
                            && bit.fire(level, last, zombie) && bit.shotBit() == last && bit.shotFlash() > 0,
                            "Bit ownership, deployment limit or shot sync");
                } else if (actor instanceof GunnerAndroid gun) {
                    h.assertTrue(!gun.shoot(level, player) && gun.shoot(level, zombie) && gun.shotFlash() > 0, "Gunner shot");
                } else if (actor instanceof KatanaAndroid blade) {
                    h.assertTrue(blade.cutAlong(level, at, at.add(0, 0, 5)) == 1
                            && blade.cutAlong(level, at, at.add(0, 0, 5)) == 0 && blade.markedCount() == 1
                            && blade.releaseCuts(level) == 1 && blade.markedCount() == 0, "Single marked cut");
                } else if (actor instanceof ShiftAndroid shift) {
                    shift.setForm(ShiftAndroid.FORM_CANNON);
                    h.assertTrue(shift.shoot(level, zombie, ShiftAndroid.SHOT_DAMAGE), "Cannon");
                } else if (actor instanceof ScytheAndroid scythe) {
                    ally(FoundryUnits.BLADE, player, 1);
                    ally(FoundryUnits.BLADE, player, 2);
                    ally(FoundryUnits.WHIP, player, 3);
                    ally(FoundryUnits.SABER, other, 4);
                    h.assertTrue(scythe.findPartners(level).isEmpty(), "Duplicate kind or wrong owner counted");
                    ally(FoundryUnits.SABER, player, 5);
                    h.assertTrue(scythe.findPartners(level).size() == 3 && scythe.hook(level) == 1, "Partner selection or hook");
                }
                h.assertTrue(zombie.getHealth() < hp, "Attack did not damage target");
            } finally { zombie.discard(); }
        }

        void finish() {
            try {
                var actor = unit();
                var hostile = EntityType.ZOMBIE.create(level);
                h.assertTrue(hostile != null && actor.canHit(hostile) && !actor.canHit(player)
                        && !actor.canHit(other) && !actor.canHit(actor), "Guard inherited the hostile target policy");
                h.assertTrue(actor.printed() && actor.getMainHandItem().is(supply("android_weapon_module").getItem())
                        && actor.getItemBySlot(EquipmentSlot.CHEST).is(supply("android_armor_plate").getItem())
                        && actor.getAttributeValue(Attributes.ARMOR) >= armorBase + AndroidArmorPlateItem.ARMOR, "Equipment lost");
                var memory = station.slots().getItem(0);
                h.assertTrue(memory.is(supply(kind.memoryId()).getItem()) && memory.getCount() == 1
                        && upgrades.equals(AndroidUpgrades.of(memory)) && station.slots().getItem(1).getCount() == 1
                        && station.powerInput().getAmount() == cost && uuid.equals(station.linkedAndroid())
                        && level.getEntitiesOfClass(FactoryPrototype.class, new AABB(pos).inflate(12)).size() == 1,
                        "Repeated print, lost memory or second payment");
                h.assertTrue(menu.clickMenuButton(player, RuinAndroid.MODE_GUARD) && actor.ownedMode() == RuinAndroid.MODE_GUARD,
                        "Restored owner could not command");
                ability(actor);
            } finally {
                for (var a : level.getEntitiesOfClass(RuinAndroid.class, new AABB(pos).inflate(14),
                        e -> player.getUUID().equals(e.owner()) || other.getUUID().equals(e.owner()))) a.discard();
                for (var viewer : java.util.List.of(player, other)) level.getServer().getPlayerList().remove(viewer);
                connections.forEach(EmbeddedChannel::finishAndReleaseAll);
                level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, false);
            }
        }
    }

    private static void run(GameTestHelper h, FoundryUnits kind) {
        var t = new Trial(h, kind);
        var seq = h.startSequence();
        for (int i = 0; i < t.cost / 4000 - 1; i++) seq.thenIdle(1).thenExecute(t::power);
        seq.thenIdle(1).thenExecute(() -> t.power(3999));
        seq.thenIdle(14).thenExecute(t::checkLastFe).thenIdle(14).thenExecute(t::correctKit).thenIdle(15).thenExecute(t::save).thenIdle(2).thenExecute(t::restore);
        for (int i = 0; i < t.cost / 4000; i++) seq.thenIdle(1).thenExecute(t::power);
        seq.thenIdle(63).thenExecute(t::finish).thenSucceed();
    }
}
