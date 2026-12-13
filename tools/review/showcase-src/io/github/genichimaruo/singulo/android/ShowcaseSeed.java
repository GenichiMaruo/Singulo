package io.github.genichimaruo.singulo.android;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/** GameTest の平坦な地形設定だけを引き継ぐ。ワールド一覧の表示名も版ごとに分ける。 */
public final class ShowcaseSeed {
    private ShowcaseSeed() {}

    public static void main(String[] args) throws IOException {
        Path source = Path.of(args[0]), world = Path.of(args[1]);
        if (!Files.isRegularFile(source)) throw new IOException("Run GameTests first to produce " + source);
        var root = NbtIo.readCompressed(source, NbtAccounter.unlimitedHeap());
        var data = root.getCompound("Data").orElseThrow(() -> new IOException("Missing world data in " + source));
        data.putString("LevelName", world.getFileName().toString());
        data.remove("Player");
        Files.createDirectories(world.getParent());
        Files.createDirectory(world);
        NbtIo.writeCompressed(root, world.resolve("level.dat"));
    }
}
