package io.github.genichimaruo.singulo.command;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.recipe.RecipePatches;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /singulo build &lt;マルチブロック&gt; [大きさ] — クリエイティブ用。見ている向きの数ブロック先に、マルチブロックを一発で組み立てる。
 * /singulo blackhole [位置] [質量] — 野良ブラックホールを出す（消すには /setblock で空気にする）。
 * /singulo ruin &lt;遺構&gt; [位置] — 遺構をその場に建てる（床の中心が位置。省くと足もと）。保管庫や警備機も入る。
 * コントローラが手前、形が奥に伸びる（ホロ投影機と同じ向き）。ここまでは権限レベル2（オペレーター）が要る。
 * /singulo world — このワールドを開いた Singulo の版の記録を見る（だれでも使える）。
 */
public final class SinguloCommands {
    private static final Gson PRETTY_JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private SinguloCommands() {}

    public static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("singulo")
                .then(Commands.literal("world").executes(SinguloCommands::showWorld))
                .then(Commands.literal("recipe").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("show")
                                .then(Commands.argument("id", IdentifierArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(c.getSource().getLevel().recipeAccess().getRecipes().stream().map(r -> r.id().identifier()), b))
                                        .executes(SinguloCommands::showRecipe))))
                .then(Commands.literal("build").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("multiblock", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        Arrays.stream(Blueprints.Kind.values()).map(Blueprints.Kind::id), b))
                                .executes(c -> build(c, -1))
                                .then(Commands.argument("size", IntegerArgumentType.integer(1, 64))
                                        .executes(c -> build(c, IntegerArgumentType.getInteger(c, "size"))))))
                .then(Commands.literal("blackhole").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(c -> blackHole(c, null, DEFAULT_BLACK_HOLE_MASS))
                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                .executes(c -> blackHole(c, net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                        DEFAULT_BLACK_HOLE_MASS))
                                .then(Commands.argument("mass", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(100, 20000))
                                        .executes(c -> blackHole(c, net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "mass"))))))
                .then(Commands.literal("ruin").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("ruin", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(RUINS, b))
                                .executes(c -> ruin(c, null))
                                .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                        .executes(c -> ruin(c, net.minecraft.commands.arguments.coordinates.BlockPosArgument
                                                .getLoadedBlockPos(c, "pos")))))));
    }

    /** /singulo world — このワールドを開いた版。不具合の報告にも使う。 */
    private static int showWorld(CommandContext<CommandSourceStack> context) {
        var record = io.github.genichimaruo.singulo.world.WorldRecord.get(context.getSource().getServer());
        var text = Component.translatable("command.singulo.world.opened", String.join(", ", record.versions()));
        if (!record.before().isEmpty()) {
            text.append("\n").append(Component.translatable("command.singulo.world.before", record.before()));
        }
        text.append("\n").append(Component.translatable("command.singulo.world.format", record.format()));
        context.getSource().sendSuccess(() -> text, false);
        return record.versions().size();
    }

    private static int showRecipe(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var id = IdentifierArgument.getId(context, "id");
        var source = context.getSource();
        String path = "data/" + id.getNamespace() + "/recipe/" + id.getPath() + ".json";
        try {
            String json = PRETTY_JSON.toJson(RecipePatches.read(source.getServer().getResourceManager(), id));
            var file = Component.literal(path).withStyle(style -> style.withUnderlined(true)
                    .withClickEvent(new ClickEvent.CopyToClipboard(json)));
            source.sendSuccess(() -> Component.empty().append(file).append("\n" + json), false);
        } catch (IOException | IllegalArgumentException | JsonParseException ex) {
            throw new SimpleCommandExceptionType(Component.literal(path + " — " + ex.getMessage())).create();
        }
        return 1;
    }

    /** 建てられる遺構。 */
    static final java.util.List<String> RUINS = java.util.stream.Stream.concat(
            java.util.Arrays.stream(io.github.genichimaruo.singulo.item.ExplorerCompassItem.TARGETS),
            java.util.stream.Stream.of(io.github.genichimaruo.singulo.item.ExplorerCompassItem.HANGAR)).toList();

    /** /singulo ruin &lt;遺構&gt; [位置] */
    private static int ruin(CommandContext<CommandSourceStack> c, BlockPos pos) throws CommandSyntaxException {
        String id = StringArgumentType.getString(c, "ruin");
        if (!RUINS.contains(id)) {
            c.getSource().sendFailure(Component.translatable("command.singulo.ruin.unknown", id));
            return 0;
        }
        if (pos == null) {
            pos = BlockPos.containing(c.getSource().getPosition());
        }
        net.minecraft.core.Vec3i size = placeRuin(c.getSource().getLevel(), id, pos);
        if (size == null) {
            c.getSource().sendFailure(Component.translatable("command.singulo.ruin.unknown", id));
            return 0;
        }
        BlockPos at = pos;
        c.getSource().sendSuccess(() -> Component.translatable("command.singulo.ruin.done",
                Component.translatable("ruin.singulo." + id), at.getX(), at.getY(), at.getZ()), true);
        return 1;
    }

    /** 遺構の型紙。機体格納庫は前室つきの型紙しかない（ほかの前室つきの遺構は、前室のない古い型紙を置く）。 */
    public static java.util.Optional<net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate> ruinTemplate(ServerLevel level, String id) {
        String name = id.equals(io.github.genichimaruo.singulo.item.ExplorerCompassItem.HANGAR) ? id + "_antechamber" : id;
        return level.getStructureManager().get(io.github.genichimaruo.singulo.Singulo.id("ruins/" + name));
    }

    /** 遺構の構造物を、床の中心が center に来るように置く。置いた大きさを返す（構造物がなければ null）。 */
    public static net.minecraft.core.@org.jspecify.annotations.Nullable Vec3i placeRuin(ServerLevel level, String id, BlockPos center) {
        var template = ruinTemplate(level, id);
        if (template.isEmpty()) {
            return null;
        }
        net.minecraft.core.Vec3i size = template.get().getSize();
        BlockPos origin = center.offset(-size.getX() / 2, 0, -size.getZ() / 2);
        template.get().placeInWorld(level, origin, origin,
                new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), level.getRandom(),
                Block.UPDATE_CLIENTS);
        return size;
    }

    private static int build(CommandContext<CommandSourceStack> c, int size) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        String id = StringArgumentType.getString(c, "multiblock");
        Blueprints.Kind kind = Blueprints.Kind.byId(id);
        if (kind == null) {
            c.getSource().sendFailure(Component.translatable("command.singulo.build.unknown", id));
            return 0;
        }
        if (size < 0) {
            size = kind.defaultSize();
        }
        if (!kind.validSize(size)) {
            c.getSource().sendFailure(Component.translatable("command.singulo.build.size", size));
            return 0;
        }
        Direction back = player.getDirection();
        BlockPos controller = player.blockPosition().relative(back, frontGap(kind));
        int placed = place((ServerLevel) player.level(), kind, controller, back, size);
        int finalSize = size;
        c.getSource().sendSuccess(() -> Component.translatable("command.singulo.build.done",
                Component.translatable("multiblock.singulo." + kind.id()), finalSize, placed), true);
        return placed;
    }

    static final double DEFAULT_BLACK_HOLE_MASS = 2000;

    /** /singulo blackhole [位置] [質量] — 野良ブラックホールを出す。位置を省くと、見ている方向の8ブロック先。 */
    private static int blackHole(CommandContext<CommandSourceStack> c, BlockPos pos, double mass) throws CommandSyntaxException {
        ServerLevel level = c.getSource().getLevel();
        if (pos == null) {
            ServerPlayer player = c.getSource().getPlayerOrException();
            pos = BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(8)));
        }
        level.setBlock(pos, io.github.genichimaruo.singulo.registry.SinguloBlocks.ROGUE_BLACK_HOLE.get().defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof io.github.genichimaruo.singulo.reactor.RogueBlackHoleBlockEntity hole) {
            hole.setCore(mass, 0);
        }
        BlockPos at = pos;
        c.getSource().sendSuccess(() -> Component.translatable("command.singulo.blackhole.done", at.getX(), at.getY(), at.getZ(),
                String.format("%.0f", mass)), true);
        return 1;
    }

    /** プレイヤーとコントローラの間の距離（形が手前に張り出す分だけ離す）。 */
    static int frontGap(Blueprints.Kind kind) {
        return switch (kind) {
            case PENROSE_REACTOR -> 8;
            case GENESIS_ENGINE -> 5;
            case JET_FORGE -> 3;
            case SHIELD_TOWER, TIPLER_CYLINDER, WORMHOLE_GENERATOR -> 3;
            default -> 2;
        };
    }

    /** 設計図どおりにブロックを置く（コントローラは最後）。置いた数を返す。 */
    public static int place(ServerLevel level, Blueprints.Kind kind, BlockPos controller, Direction back, int size) {
        Map<BlockPos, BlockState> layout = Blueprints.layout(kind, controller, back, size);
        int n = 0;
        BlockState controllerState = layout.get(controller);
        for (Map.Entry<BlockPos, BlockState> e : layout.entrySet()) {
            if (!e.getKey().equals(controller)) {
                level.setBlock(e.getKey(), e.getValue(), Block.UPDATE_ALL);
                n++;
            }
        }
        level.setBlock(controller, controllerState, Block.UPDATE_ALL);
        return n + 1;
    }
}
