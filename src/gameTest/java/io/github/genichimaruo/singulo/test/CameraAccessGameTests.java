package io.github.genichimaruo.singulo.test;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraAccess;
import io.github.genichimaruo.singulo.camera.CameraAccess.Permit;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraPreviewPayload;
import io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity.Access;
import io.github.genichimaruo.singulo.camera.CameraSettingsPayload;
import io.github.genichimaruo.singulo.camera.SurveillanceServerBlockEntity;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.item.ShieldPermitEdit;
import io.github.genichimaruo.singulo.item.ShieldPermitItem;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CameraAccessGameTests {
    private static final BlockPos DESK = new BlockPos(2, 2, 2);
    private static final BlockPos SOURCE = DESK.east(2);
    private static final int PERMIT_SLOT = 17;

    private CameraAccessGameTests() {}

    private static ServerPlayer player(GameTestHelper h, String name, BlockPos pos) {
        var player = TestScope.loggedInPlayer(h, name);
        player.setPos(h.absolutePos(pos).getBottomCenter());
        return player;
    }

    private static void placed(GameTestHelper h, BlockPos pos, ServerPlayer owner) {
        var state = h.getBlockState(pos);
        state.getBlock().setPlacedBy(h.getLevel(), h.absolutePos(pos), state, owner, new ItemStack(state.getBlock()));
    }

    private static CameraBlockEntity camera(GameTestHelper h, BlockPos pos, ServerPlayer owner, boolean panoramic) {
        h.setBlock(pos.below(), Blocks.STONE);
        var block = panoramic ? SinguloBlocks.PANORAMIC_CAMERA.get() : SinguloBlocks.SECURITY_CAMERA.get();
        h.setBlock(pos, block.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        placed(h, pos, owner);
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, pos, CameraBlockEntity.class);
    }

    @GameTest(template = "empty")
    public static void cameraSetupExplainsPublicViewingAndSkyPanelPower(GameTestHelper h) {
        var chat = new ArrayList<Component>();
        var bar = new ArrayList<Component>();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "camera_setup"), false);
        var owner = TestScope.ownPlayer(h, new ServerPlayer(h.getLevel().getServer(), h.getLevel(),
                cookie.gameProfile(), cookie.clientInformation()) {
            @Override public void sendSystemMessage(Component message) { chat.add(message); }
            @Override public void sendOverlayMessage(Component message) { bar.add(message); }
        });
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
        owner.snapTo(h.absolutePos(DESK).getBottomCenter());
        // 初回ログイン時のハンドブックを持ったままだと素手での切り替えにならない。
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        chat.clear();
        bar.clear();
        var first = camera(h, SOURCE, owner, false);
        h.assertTrue(first.viewing() == Access.PUBLIC && first.operating() == Access.PRIVATE, "初期の公開範囲が違う");
        var notice = Component.translatable("message.singulo.camera.public_notice");
        h.assertTrue(chat.equals(List.of(notice)), "初設置時に公開を案内していない");
        camera(h, SOURCE.south(), owner, true);
        h.assertTrue(chat.equals(List.of(notice)), "別の種類のカメラで公開の案内を繰り返した");

        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState();
        h.setBlock(DESK, panel);
        h.setBlock(DESK.south(), SinguloBlocks.SKY_PANEL_CABLE.get());
        h.setBlock(DESK.south(2), panel.setValue(ArtificialSkyPanelBlock.LIT, true));
        var pos = h.absolutePos(DESK);
        var result = h.getBlockState(DESK).useWithoutItem(h.getLevel(), owner,
                new BlockHitResult(pos.getCenter(), Direction.DOWN, pos, false));
        h.assertTrue(result.consumesAction(), "空の手で人工空を切り替えられなかった");
        var expected = Component.translatable("message.singulo.artificial_sky_panel.power",
                Component.translatable("message.singulo.artificial_sky_panel.sunset"), 1, 2, 40L)
                .append(" · ").append(Component.translatable("message.singulo.artificial_sky_panel.receiver_hint"));
        h.assertTrue(bar.equals(List.of(expected)), "配線を除く人工空2枚の必要電力と受電器の案内が違う: " + bar);
        h.succeed();
    }

    private static CameraAccess access(CameraSettingsBlockEntity device, Access view, Access operate, Permit permit,
                                       CameraBlockEntity... cameras) {
        return access(device, view, operate, permit, -1, 0, cameras);
    }

    private static CameraAccess read(CameraSettingsBlockEntity device, Access view, Access operate, ItemStack selected,
                                     CameraBlockEntity... cameras) {
        return access(device, view, operate, Permit.READ, PERMIT_SLOT, ShieldPermitItem.fingerprint(selected), cameras);
    }

    private static CameraAccess access(CameraSettingsBlockEntity device, Access view, Access operate, Permit permit,
                                       int slot, long fingerprint, CameraBlockEntity... cameras) {
        return roundTrip(CameraAccess.STREAM_CODEC, new CameraAccess(device.getBlockPos(), "工場入口", 32,
                view, operate, permit, slot, fingerprint, java.util.Arrays.stream(cameras).map(BlockEntity::getBlockPos).toList()));
    }

    private static ShieldPermitEdit edit(ServerPlayer owner, int destination, UUID... members) {
        var inventory = owner.getInventory();
        return roundTrip(ShieldPermitEdit.STREAM_CODEC, new ShieldPermitEdit(inventory.getSelectedSlot(),
                ShieldPermitItem.fingerprint(owner.getMainHandItem()), List.of(members), destination,
                destination == -1 ? 0 : ShieldPermitItem.fingerprint(inventory.getItem(destination))));
    }

    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T packet) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, packet);
            return codec.decode(buf);
        } finally {
            buf.release();
        }
    }

    @GameTest(template = "empty")
    public static void shieldPermitEditsAndCopiesRosterToSelectedInventorySlot(GameTestHelper h) {
        var owner = player(h, "permit_writer", DESK);
        var guest = player(h, "permit_guest", SOURCE);
        var item = SinguloItems.SHIELD_PERMIT.get();
        var original = new ItemStack(item);
        var blank = new ItemStack(item);
        blank.set(DataComponents.CUSTOM_NAME, Component.literal("工場用"));
        ShieldPermitItem.add(original, owner);
        var spare = new ItemStack(item);
        owner.setItemInHand(InteractionHand.MAIN_HAND, original);
        owner.setItemInHand(InteractionHand.OFF_HAND, spare);
        item.use(h.getLevel(), owner, InteractionHand.MAIN_HAND);
        item.interactLivingEntity(original, owner, guest, InteractionHand.MAIN_HAND);
        h.assertTrue(ShieldPermitItem.members(spare).isEmpty() && ShieldPermitItem.members(original).size() == 1,
                "画面を開くだけでコピーや登録が実行された");
        owner.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        owner.getInventory().setItem(9, spare);
        owner.getInventory().setItem(PERMIT_SLOT, blank);
        h.assertTrue(edit(owner, PERMIT_SLOT, owner.getUUID(), guest.getUUID()).apply(owner),
                "名簿の編集と選択した持ち物へのコピーを確定できない");
        var expected = List.of(new ShieldPermitItem.Member(owner.getUUID(), owner.getGameProfile().name()),
                new ShieldPermitItem.Member(guest.getUUID(), guest.getGameProfile().name()));
        h.assertTrue(ShieldPermitItem.members(blank).equals(expected) && ShieldPermitItem.members(spare).isEmpty()
                && ShieldPermitItem.members(original).equals(expected), "登録者全員と原本を保持できない");
        h.assertTrue("工場用".equals(blank.getHoverName().getString())
                && owner.getMainHandItem() == original && owner.getInventory().getItem(PERMIT_SLOT) == blank
                && original.getCount() == 1 && blank.getCount() == 1, "名簿以外のデータか枚数を変更した");

        owner.setShiftKeyDown(true);
        item.use(h.getLevel(), owner, InteractionHand.MAIN_HAND);
        owner.setShiftKeyDown(false);
        h.assertTrue(ShieldPermitItem.members(original).equals(expected), "スニークで名簿が消えた");
        h.assertTrue(edit(owner, -1, owner.getUUID()).apply(owner) && ShieldPermitItem.members(original).size() == 1
                && ShieldPermitItem.members(blank).equals(expected), "複製後の原本だけを編集できない");
        h.assertFalse(edit(owner, PERMIT_SLOT, owner.getUUID(), guest.getUUID()).apply(owner),
                "登録済みの許可証への上書きを受理した");
        h.assertTrue(ShieldPermitItem.members(original).size() == 1 && ShieldPermitItem.members(blank).equals(expected),
                "コピー失敗時に片方の許可証を変更した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void shieldPermitRejectsChangedCardsAndUnknownMembers(GameTestHelper h) {
        var owner = player(h, "card_owner", DESK);
        var guest = player(h, "card_guest", SOURCE);
        var item = SinguloItems.SHIELD_PERMIT.get();
        var original = new ItemStack(item);
        var blank = new ItemStack(item);
        var other = new ItemStack(item);
        other.set(DataComponents.CUSTOM_NAME, Component.literal("別の許可証"));
        owner.setItemInHand(InteractionHand.MAIN_HAND, original);
        owner.getInventory().setItem(PERMIT_SLOT, blank);
        var request = edit(owner, PERMIT_SLOT, owner.getUUID(), guest.getUUID());
        owner.getInventory().setItem(PERMIT_SLOT, other);
        h.assertFalse(request.apply(owner), "選択後に交換した別の空の許可証にコピーできた");
        owner.getInventory().setItem(PERMIT_SLOT, blank);
        owner.setItemInHand(InteractionHand.MAIN_HAND, other);
        h.assertFalse(request.apply(owner), "画面を開いた後に交換した原本を編集できた");
        owner.setItemInHand(InteractionHand.MAIN_HAND, original);
        h.assertFalse(edit(owner, PERMIT_SLOT, owner.getUUID(), new UUID(0, 17)).apply(owner), "未登録の不明なUUIDを追加できた");
        h.assertFalse(edit(owner, PERMIT_SLOT, owner.getUUID(), owner.getUUID()).apply(owner), "同じUUIDを重複登録できた");
        h.assertFalse(edit(owner, PERMIT_SLOT, guest.getUUID()).apply(owner), "本人を除外できた");
        h.assertFalse(edit(owner, owner.getInventory().getSelectedSlot(), owner.getUUID()).apply(owner), "原本をコピー先にできた");
        h.assertTrue(ShieldPermitItem.members(original).isEmpty() && ShieldPermitItem.members(blank).isEmpty()
                && ShieldPermitItem.members(other).isEmpty(), "拒否した変更が一部だけ書き込まれた");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cameraOwnerAndRosterSurviveReloadAndLeaveOldCamerasPublic(GameTestHelper h) {
        var owner = player(h, "lens_owner", DESK.east().south());
        var guest = player(h, "lens_guest", DESK.south());
        var stranger = player(h, "lens_stranger", SOURCE.south());
        var camera = camera(h, SOURCE, owner, true);
        h.assertTrue(camera.owns(owner) && camera.range() == 64 && camera.canView(guest)
                && !camera.canOperate(guest), "新しいカメラの既定値");
        var permit = new ItemStack(SinguloItems.SHIELD_PERMIT.get());
        ShieldPermitItem.add(permit, guest);
        var other = new ItemStack(SinguloItems.SHIELD_PERMIT.get());
        ShieldPermitItem.add(other, stranger);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        owner.setItemInHand(InteractionHand.OFF_HAND, other);
        owner.setShiftKeyDown(true);
        h.assertTrue(other.doesSneakBypassUse(h.getLevel(), camera.getBlockPos(), owner),
                "オフハンドの許可証でスニーク時にカメラ設定を開けない");
        owner.setShiftKeyDown(false);
        owner.getInventory().setItem(PERMIT_SLOT, permit);
        var policy = read(camera, Access.PERMIT, Access.PRIVATE, permit);
        owner.getInventory().setItem(PERMIT_SLOT, ItemStack.EMPTY);
        h.assertFalse(policy.apply(owner), "選択した許可証が無いのに手にある名簿を読み取れた");
        owner.getInventory().setItem(PERMIT_SLOT, other.copy());
        h.assertTrue(!policy.apply(owner) && camera.range() == 64 && camera.memberCount() == 0,
                "選択後に別の名簿と入れ替えて設定を適用できた");
        owner.getInventory().setItem(PERMIT_SLOT, permit);
        h.assertTrue(policy.apply(owner) && camera.canView(guest) && !camera.canView(stranger)
                && owner.getInventory().getItem(PERMIT_SLOT) == permit && permit.getCount() == 1,
                "選択した許可証から名簿だけを読み込めない");
        ShieldPermitItem.add(permit, stranger);
        var registries = h.getLevel().registryAccess();
        var saved = camera.saveWithFullMetadata(registries);
        var update = camera.getUpdateTag(registries);
        h.assertTrue(saved.contains("CameraMembers") && !update.contains("CameraMembers")
                && update.getIntOr("CameraMemberCount",0) == 1 && update.getLongOr("CameraRevision",0L) != 0,
                "名簿の同期に登録者の情報が含まれているか、人数や版が欠けている");
        h.assertTrue(access(camera, Access.PERMIT, Access.PRIVATE, Permit.CLEAR).apply(owner)
                && !camera.canView(guest) && camera.getUpdateTag(registries).getLongOr("CameraRevision",0L) != update.getLongOr("CameraRevision",0L),
                "名簿の削除で古い許可が無効にならない");
        var restored = (CameraBlockEntity) BlockEntity.loadStatic(camera.getBlockPos(), camera.getBlockState(), saved, registries);
        h.assertTrue(restored != null && restored.owns(owner) && restored.canOperate(owner)
                && restored.ownerName().equals(owner.getGameProfile().name()) && restored.range() == 32
                && restored.displayName().equals("工場入口"), "名前・送信距離・所有者を復元できない");
        h.assertTrue(restored.canView(guest) && !restored.canOperate(guest) && !restored.canView(stranger)
                && restored.memberCount() == 1, "名簿の複製か権限の保存に失敗");

        var legacy = new CompoundTag();
        legacy.putInt("Yaw", 20);
        camera.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, legacy));
        h.assertTrue(camera.range() == 64 && camera.yaw() == 20 && camera.memberCount() == 0
                && camera.canView(stranger) && camera.canOperate(stranger), "旧カメラの公開設定と送信距離を復元できない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cameraAndControllerBothGateLiveAndSavedSettings(GameTestHelper h) {
        var owner = player(h, "cam_acl_owner", DESK.east().south());
        var guest = player(h, "cam_acl_guest", DESK.south());
        var camera = camera(h, SOURCE, owner, false);
        h.setBlock(DESK, SinguloBlocks.CAMERA_CONTROLLER.get());
        placed(h, DESK, owner);
        CameraControllerBlockEntity control = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, DESK, CameraControllerBlockEntity.class);
        BlockPos from = control.getBlockPos(), to = camera.getBlockPos();
        var steer = new CameraPreviewPayload(from, to, 42, 12, 0);
        var save = new CameraSettingsPayload(from, to, 42, 12, 0);
        var unlink = new CameraSettingsPayload(from, null, 0, 0, 0);
        h.assertTrue(new CameraSettingsPayload(from, to, 5, 0, 0).apply(owner), "持ち主の初期接続");
        h.assertFalse(access(control, Access.PUBLIC, Access.PUBLIC, Permit.CLEAR).apply(guest),
                "他人の制御盤を公開に変更できた");
        h.assertTrue(!steer.apply(guest) && !save.apply(guest) && !unlink.apply(guest)
                && camera.yaw() == 5 && to.equals(control.cameraPos()), "非公開の制御盤を操作できた");
        h.assertTrue(access(control, Access.PUBLIC, Access.PUBLIC, Permit.KEEP).apply(owner), "制御盤を公開できない");
        h.assertTrue(!steer.apply(guest) && !save.apply(guest), "公開制御盤から非公開カメラを動かせた");

        var permit = new ItemStack(SinguloItems.SHIELD_PERMIT.get());
        ShieldPermitItem.add(permit, guest);
        owner.getInventory().setItem(PERMIT_SLOT, permit);
        h.assertTrue(read(camera, Access.PERMIT, Access.PERMIT, permit).apply(owner)
                && steer.apply(guest) && camera.yaw() == 42, "登録者がプレビューできない");
        h.assertTrue(access(camera, Access.PRIVATE, Access.PUBLIC, Permit.CLEAR).apply(owner)
                && camera.memberCount() == 0 && camera.yaw() == 5, "権限失効で仮の向きが戻らない");
        h.assertTrue(!steer.heartbeat().apply(guest) && !steer.apply(guest) && !save.apply(guest),
                "閲覧権限を失った人が操作を続けられた");
        h.assertTrue(save.apply(owner) && unlink.apply(owner) && control.cameraPos() == null,
                "持ち主の適用・接続解除ができない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void cameraTeamPolicyFollowsMembershipAndSharingConfig(GameTestHelper h) {
        var owner = player(h, "cam_team_owner", DESK.east().south());
        var guest = player(h, "cam_team_guest", DESK.south());
        var camera = camera(h, SOURCE, owner, false);
        var board = h.getLevel().getScoreboard();
        var team = board.addPlayerTeam("cam_" + owner.getUUID().toString().substring(0, 8));
        boolean previous = ServerConfig.SHARE_WITH_TEAM.get();
        try {
            ServerConfig.SHARE_WITH_TEAM.set(true);
            board.addPlayerToTeam(owner.getScoreboardName(), team);
            h.assertTrue(access(camera, Access.TEAM, Access.TEAM, Permit.KEEP).apply(owner)
                    && !camera.canView(guest) && !camera.canOperate(guest), "チーム外からカメラを使えた");
            var registries = h.getLevel().registryAccess();
            var stale = camera.saveWithFullMetadata(registries);
            stale.putString("CameraOwnerName", "former_owner");
            camera.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, stale));
            h.assertTrue(camera.owns(owner) && owner.getScoreboardName().equals(camera.getUpdateTag(registries).getStringOr("CameraOwnerName", "")),
                    "改名後も設置時の名前をチーム判定用に送った");
            board.addPlayerToTeam(guest.getScoreboardName(), team);
            h.assertTrue(camera.canView(guest) && camera.canOperate(guest) && !camera.canManage(guest),
                    "チームの閲覧・操作と所有者の管理権限");
            ServerConfig.SHARE_WITH_TEAM.set(false);
            h.assertFalse(camera.canView(guest), "チーム共有のサーバー設定を無視した");
            ServerConfig.SHARE_WITH_TEAM.set(true);
            board.removePlayerFromTeam(guest.getScoreboardName(), team);
            h.assertFalse(camera.canOperate(guest), "チーム離脱後にも操作できた");
        } finally {
            board.removePlayerTeam(team);
            ServerConfig.SHARE_WITH_TEAM.set(previous);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void surveillanceServerRejectsMixedOwnersAtomically(GameTestHelper h) {
        var owner = player(h, "cam_batch_owner", DESK.east().south());
        var guest = player(h, "cam_batch_guest", DESK.south());
        h.setBlock(DESK, SinguloBlocks.SURVEILLANCE_SERVER.get());
        placed(h, DESK, owner);
        SurveillanceServerBlockEntity server = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, DESK, SurveillanceServerBlockEntity.class);
        var first = camera(h, SOURCE, owner, false);
        var second = camera(h, SOURCE.south(2), owner, true);
        var foreign = camera(h, SOURCE.south(), guest, false);
        var mixed = access(server, Access.PRIVATE, Access.PRIVATE, Permit.CLEAR, first, foreign, second);
        h.assertFalse(mixed.apply(owner), "他人のカメラを含む一括設定を受理した");
        h.assertTrue(first.range() == 64 && second.range() == 64 && foreign.owns(guest)
                && foreign.range() == 64 && server.displayName().isEmpty(), "一括設定が一部だけ反映された");
        var mine = access(server, Access.PRIVATE, Access.PRIVATE, Permit.CLEAR, first, second);
        h.assertTrue(mine.apply(owner) && first.range() == 32 && second.range() == 32
                && !first.canView(guest) && !second.canView(guest) && foreign.range() == 64,
                "監視カメラと全天球カメラの一括設定");
        var permit = new ItemStack(SinguloItems.SHIELD_PERMIT.get());
        ShieldPermitItem.add(permit, guest);
        owner.getInventory().setItem(PERMIT_SLOT, permit);
        h.assertTrue(read(server, Access.PERMIT, Access.PRIVATE, permit, first, second).apply(owner)
                && first.canView(guest) && second.canView(guest) && !first.canOperate(guest)
                && !second.canOperate(guest) && server.memberCount() == 1 && foreign.memberCount() == 0,
                "監視サーバーで選択した許可証を自分のカメラだけに適用できない");
        h.succeed();
    }
}
