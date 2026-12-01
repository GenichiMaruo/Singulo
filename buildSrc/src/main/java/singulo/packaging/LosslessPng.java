package singulo.packaging;

import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

final class LosslessPng {
    private static final int MAX_PIXELS = 2_000_000;
    private static final int IDAT = 0x49444154;

    static byte[] compact(byte[] original) throws IOException {
        if (original.length < 33) return original;
        ByteBuffer png = ByteBuffer.wrap(original);
        boolean indexed = original[25] == 3;
        boolean rgb = original[24] == 8 && (original[25] == 2 || original[25] == 6);
        if ((!indexed && !rgb) || png.getLong(0) != 0x89504e470d0a1a0aL) return original;
        int width = png.getInt(16), height = png.getInt(20);
        if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) return original;
        // Preserve profiles, animation, text and future chunks verbatim.
        png.position(8);
        while (png.remaining() >= 12) {
            int length = png.getInt();
            byte[] chunkType = new byte[4];
            png.get(chunkType);
            String type = new String(chunkType, StandardCharsets.US_ASCII);
            if (length < 0 || length > png.remaining() - 4) {
                throw new IOException("Invalid PNG chunk length");
            }
            if (!type.equals("IHDR") && !type.equals("IDAT") && !type.equals("IEND")
                    && !(indexed && (type.equals("PLTE") || type.equals("tRNS")))) {
                return original;
            }
            png.position(png.position() + length + 4);
        }

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(original));
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        byte[] best = original;
        if (!indexed) {
            best = smaller(best, encode(image));
            BufferedImage palette = indexedImage(width, height, pixels, false);
            if (palette != null) best = smaller(best, encode(palette));
        }
        best = recompressScanlines(best);
        // Palette order affects both index deltas and the size of the transparency table.
        if (best[25] == 3) {
            BufferedImage sorted = indexedImage(width, height, pixels, true);
            best = smaller(best, recompressScanlines(encode(sorted)));
        } else if (best[25] == 6 && Arrays.stream(pixels).allMatch(color -> color >>> 24 == 255)) {
            BufferedImage opaque = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            opaque.setRGB(0, 0, width, height, pixels, 0, width);
            best = smaller(best, recompressScanlines(encode(opaque)));
        }
        if (best != original) {
            BufferedImage check = ImageIO.read(new ByteArrayInputStream(best));
            if (!Arrays.equals(pixels, check.getRGB(0, 0, width, height, null, 0, width))) {
                return original;
            }
        }
        return best;
    }

    /** Keep every scanline byte (including its filter) and every non-IDAT chunk exactly as supplied. */
    private static byte[] recompressScanlines(byte[] image) throws IOException {
        ByteBuffer png = ByteBuffer.wrap(image);
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        int first = -1, end = -1;
        for (int pos = 8; pos <= image.length - 12;) {
            int length = png.getInt(pos);
            if (png.getInt(pos + 4) == IDAT) {
                if (first < 0) first = pos;
                else if (pos != end) return image;
                compressed.write(image, pos + 8, length);
                end = pos + 12 + length;
            }
            pos += 12 + length;
        }
        if (first < 0) return image;
        byte[] rows;
        // At most four channels per pixel plus filter bytes, including interlaced rows.
        int limit = MAX_PIXELS * 6;
        try (var in = new InflaterInputStream(new ByteArrayInputStream(compressed.toByteArray()))) {
            rows = in.readNBytes(limit + 1);
        }
        if (rows.length > limit) return image;
        byte[] best = image;
        for (int strategy : new int[]{Deflater.FILTERED, Deflater.HUFFMAN_ONLY}) {
            Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (var out = new DeflaterOutputStream(bytes, deflater)) {
                deflater.setStrategy(strategy);
                out.write(rows);
            } finally {
                deflater.end();
            }
            byte[] data = bytes.toByteArray();
            ByteBuffer result = ByteBuffer.allocate(first + 12 + data.length + image.length - end);
            result.put(image, 0, first).putInt(data.length).putInt(IDAT).put(data);
            CRC32 crc = new CRC32();
            crc.update(result.array(), first + 4, 4 + data.length);
            result.putInt((int) crc.getValue()).put(image, end, image.length - end);
            best = smaller(best, result.array());
        }
        return best;
    }

    private static BufferedImage indexedImage(int width, int height, int[] pixels, boolean sortColors) {
        Map<Integer, Integer> indices = new LinkedHashMap<>();
        for (int pixel : pixels) {
            indices.putIfAbsent(pixel, indices.size());
            if (indices.size() > 256) {
                return null;
            }
        }
        var ordered = indices.keySet().stream();
        if (sortColors) ordered = ordered.sorted(Integer::compareUnsigned);
        int[] colors = ordered.mapToInt(Integer::intValue).toArray();
        if (sortColors) {
            for (int i = 0; i < colors.length; i++) indices.put(colors[i], i);
        }
        int bits = colors.length <= 2 ? 1 : colors.length <= 4 ? 2 : colors.length <= 16 ? 4 : 8;
        IndexColorModel palette = new IndexColorModel(bits, colors.length, colors, 0, true, -1,
                java.awt.image.DataBuffer.TYPE_BYTE);
        WritableRaster raster = palette.createCompatibleWritableRaster(width, height);
        for (int i = 0; i < pixels.length; i++) {
            raster.setSample(i % width, i / width, 0, indices.get(pixels[i]));
        }
        return new BufferedImage(palette, raster, false, null);
    }

    private static byte[] encode(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var stream = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(stream);
            ImageWriteParam options = writer.getDefaultWriteParam();
            options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            options.setCompressionQuality(0.0f); // JDK PNG writer's highest lossless compression.
            writer.write(null, new IIOImage(image, null, null), options);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static byte[] smaller(byte[] current, byte[] candidate) {
        return jarSize(candidate) < jarSize(current) ? candidate : current;
    }

    private static int jarSize(byte[] data) {
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        try {
            deflater.setInput(data);
            deflater.finish();
            byte[] buffer = new byte[4096];
            while (!deflater.finished()) {
                deflater.deflate(buffer);
            }
            return deflater.getTotalOut();
        } finally {
            deflater.end();
        }
    }
}
