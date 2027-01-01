// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferUShort;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Height maps for engines with smooth terrain: Unity, Unreal, Godot, Roblox and the rest. Writes a folder with the
 * heights as a 16-bit PNG and as a RAW file, a colour picture, a mask for each kind of ground, and the numbers to
 * type in.
 */
public final class Heightmaps {
    private Heightmaps() {}

    public static final int[] SIZES = { 257, 513, 1025, 2049, 4097 };

    /** The smallest usual size that keeps all the detail, up to 4097. */
    public static int sizeFor(TerrainModel m) {
        int longest = Math.max(m.width, m.height);
        for (int s : SIZES) if (s >= longest) return s;
        return 4097;
    }

    /** Heights stretched over a square of `size` points, 0 at the lowest and 65535 at the highest, north row first. */
    static short[] sample(TerrainModel m, int size) {
        float low = m.min();
        double span = Math.max(1e-6, m.max() - low);
        short[] o = new short[size * size];
        Parallel.rows(size, y -> {
            double north = m.y(0) + (m.y(m.height - 1) - m.y(0)) * y / (size - 1);
            for (int x = 0; x < size; x++) {
                double east = m.x(0) + (m.x(m.width - 1) - m.x(0)) * x / (size - 1);
                o[y * size + x] = (short) Math.max(0, Math.min(65535, Math.round((m.groundAt(east, north) - low) / span * 65535)));
            }
        });
        return o;
    }

    public static void write(TerrainModel m, Path dir, String base, int size) throws IOException {
        Files.createDirectories(dir);
        short[] h = sample(m, size);
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_USHORT_GRAY);
        System.arraycopy(h, 0, ((DataBufferUShort) img.getRaster().getDataBuffer()).getData(), 0, h.length);
        ImageIO.write(img, "png", dir.resolve(base + "-height.png").toFile());
        byte[] raw = new byte[h.length * 2];
        for (int y = 0; y < size; y++)   // Unity counts rows from the south
            for (int x = 0; x < size; x++) {
                int v = h[(size - 1 - y) * size + x], i = (y * size + x) * 2;
                raw[i] = (byte) v;
                raw[i + 1] = (byte) (v >> 8);
            }
        Files.write(dir.resolve(base + "-height-unity.raw"), raw);

        int cs = size - 1;
        boolean[] used = new boolean[32];
        BufferedImage colour = new BufferedImage(cs, cs, BufferedImage.TYPE_INT_RGB);
        byte[] cover = new byte[cs * cs];
        for (int y = 0; y < cs; y++)
            for (int x = 0; x < cs; x++) {
                LandClass c = m.classAt(Math.min(m.width - 1, (int) ((x + 0.5) * m.width / cs)), Math.min(m.height - 1, (int) ((y + 0.5) * m.height / cs)));
                colour.setRGB(x, y, c.natural());
                cover[y * cs + x] = (byte) c.code;
                used[c.code] = true;
            }
        ImageIO.write(colour, "png", dir.resolve(base + "-colour.png").toFile());
        for (LandClass c : LandClass.values()) {
            if (!used[c.code]) continue;
            BufferedImage mask = new BufferedImage(cs, cs, BufferedImage.TYPE_BYTE_GRAY);
            byte[] px = ((java.awt.image.DataBufferByte) mask.getRaster().getDataBuffer()).getData();
            for (int i = 0; i < px.length; i++) px[i] = (byte) (cover[i] == c.code ? 255 : 0);
            ImageIO.write(mask, "png", dir.resolve(base + "-mask-" + c.name().toLowerCase(Locale.ROOT) + ".png").toFile());
        }
        double wide = m.width * m.cell, deep = m.height * m.cell, tall = m.max() - m.min();
        String read = String.format(Locale.ROOT, "%s%n%nReal size: %.0f m west to east, %.0f m south to north, %.1f m from lowest to highest.%nLowest point: %.1f m above sea level.%n%n"
                + "Unity     Terrain settings > Import Raw: %s-height-unity.raw, %d x %d, 16 bit, Windows byte order.%n          Terrain size: %.0f x %.1f x %.0f.%n"
                + "Unreal    Landscape > Import from file: %s-height.png. Scale X %.3f, Y %.3f, Z %.3f.%n"
                + "Godot     Use %s-height.png with a terrain add-on such as Terrain3D or HTerrain. Height range: 0 to %.1f.%n"
                + "Roblox    Terrain Editor > Import: %s-height.png, and %s-colour.png as the colour map.%n"
                + "Blender   Displace modifier on a grid, or export a 3D model instead.%n%n%s%n",
                m.name, wide, deep, tall, m.min(), base, size, size, wide, tall, deep, base, wide * 100 / (size - 1), deep * 100 / (size - 1), tall * 100 / 512, base, tall, base, base, String.join(System.lineSeparator(), m.credits));
        Files.write(dir.resolve("READ ME.txt"), read.getBytes(StandardCharsets.UTF_8));
    }
}
