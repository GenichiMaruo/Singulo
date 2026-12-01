package io.github.genichimaruo.singulo.nativeaccel;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import net.minecraftforge.fml.loading.FMLPaths;

/** Loads the optional acceleration library supplied by this copy of Singulo. */
public final class NativeAcceleration {
    private static final int ABI_VERSION = 1;
    private static final boolean AVAILABLE = load();

    private NativeAcceleration() {}

    public static boolean available() {
        return AVAILABLE;
    }

    private static native int abiVersion();

    private static boolean load() {
        try {
            if (Boolean.getBoolean("singulo.disableNative")) return false;
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            String platform;
            if (os.startsWith("windows")) platform = "windows";
            else if (os.equals("linux")) platform = "linux";
            else if (os.equals("mac os x") || os.equals("macos") || os.equals("darwin")) platform = "macos";
            else return false;
            String arch = switch (System.getProperty("os.arch", "").toLowerCase(Locale.ROOT)) {
                case "x86_64", "amd64" -> "x86_64";
                case "aarch64", "arm64" -> "aarch64";
                default -> null;
            };
            if (arch == null) return false;
            String filename = System.mapLibraryName("singulo_native");
            String resource = "/META-INF/singulo/native/" + platform + "-" + arch + "/" + filename;
            try (var stream = NativeAcceleration.class.getResourceAsStream(resource)) {
                if (stream == null) return false;
                Path cache = FMLPaths.GAMEDIR.get().resolve(".cache/singulo/native");
                Path library = install(cache, filename, stream.readAllBytes());
                System.load(library.toAbsolutePath().toString());
            }
            int actual = abiVersion();
            if (actual != ABI_VERSION) {
                LogUtils.getLogger().warn("Singulo native ABI {} differs from expected {}; using Java", actual, ABI_VERSION);
                return false;
            }
            LogUtils.getLogger().info("Loaded Singulo native acceleration for {}-{}", platform, arch);
            return true;
        } catch (IOException | LinkageError | SecurityException ex) {
            LogUtils.getLogger().warn("Could not load Singulo native acceleration; using Java", ex);
            return false;
        }
    }

    // A running game can hold a Windows DLL open while a new version starts in the same directory.
    private static Path install(Path cache, String filename, byte[] contents) throws IOException {
        String digest;
        try {
            digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contents));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
        Files.createDirectories(cache);
        Path library = cache.resolve(digest + "-" + filename);
        if (matches(library, contents)) return library;
        Path staged = Files.createTempFile(cache, "extract-", ".tmp");
        try {
            Files.write(staged, contents);
            try {
                Files.move(staged, library, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(staged, library, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            // Another game may already have installed and loaded the same DLL.
            if (!matches(library, contents)) throw ex;
        } finally {
            Files.deleteIfExists(staged);
        }
        return library;
    }

    private static boolean matches(Path file, byte[] contents) throws IOException {
        return Files.isRegularFile(file) && Files.size(file) == contents.length
                && Arrays.equals(Files.readAllBytes(file), contents);
    }
}
