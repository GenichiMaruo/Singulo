package singulo.packaging;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;

public final class DistributionFiles {
    // Match whole string tokens so spaces, escaped quotes and number literals survive verbatim.
    private static final Pattern JSON_TOKENS = Pattern.compile("(\"(?:[^\"\\\\]++|\\\\.)*+\")|[ \\t\\r\\n]+");

    public static void compact(Path file) throws IOException {
        String name = file.getFileName().toString();
        byte[] input = Files.readAllBytes(file);
        byte[] result;
        if (name.endsWith(".class")) {
            result = compactClass(input);
        } else if (name.endsWith(".png")) {
            result = LosslessPng.compact(input);
        } else {
            String json = new String(input, StandardCharsets.UTF_8);
            String compact = JSON_TOKENS.matcher(json).replaceAll("$1");
            result = compact.getBytes(StandardCharsets.UTF_8);
        }
        if (!java.util.Arrays.equals(input, result)) {
            Files.write(file, result);
        }
    }

    private static byte[] compactClass(byte[] input) {
        ClassNode cls = new ClassNode();
        new ClassReader(input).accept(cls, 0);
        // An opaque attribute may embed constant-pool indices or bytecode offsets that ASM cannot relocate.
        if (cls.attrs != null || cls.fields.stream().anyMatch(field -> field.attrs != null)
                || cls.methods.stream().anyMatch(method -> method.attrs != null)
                || (cls.recordComponents != null && cls.recordComponents.stream().anyMatch(record -> record.attrs != null))) {
            return input;
        }
        // Drop only the locals tables. Preserve stack frames, source/line information, annotations and parameter names.
        cls.methods.forEach(method -> method.localVariables = null);
        // A fresh writer interns only constants still referenced by the class.
        ClassWriter writer = new ClassWriter(0);
        cls.accept(writer);
        return writer.toByteArray();
    }
}
