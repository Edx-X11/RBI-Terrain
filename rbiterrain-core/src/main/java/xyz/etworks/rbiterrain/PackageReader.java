// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Opens a .rbiterrain package again, the other half of {@link Exports#writePackage}. */
public final class PackageReader {
    private PackageReader() {}

    /** The biggest grid that's opened: 8192 x 8192 cells. */
    public static final long MOST_CELLS = 8192L * 8192;

    public static TerrainModel read(Path file) throws IOException {
        Map<String, byte[]> parts = new HashMap<>();
        try (InputStream in = Files.newInputStream(file); ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                String n = e.getName();
                if (n.equals("terrain.json") || n.equals("heights.f32") || n.equals("landcover.u8") || n.equals("features.json")) parts.put(n, unpack(zip, n));
            }
        }
        if (!parts.containsKey("terrain.json") || !parts.containsKey("heights.f32")) throw new IOException("that isn't an RBI Terrain file");
        try {
            return read(parts);
        } catch (ClassCastException | NullPointerException | IndexOutOfBoundsException e) {
            throw new IOException("this RBI Terrain file is damaged", e);
        } catch (IllegalArgumentException e) {
            throw new IOException("this RBI Terrain file is damaged: " + e.getMessage(), e);
        }
    }

    private static TerrainModel read(Map<String, byte[]> parts) throws IOException {
        Map<?, ?> meta = (Map<?, ?>) Json.parse(text(parts.get("terrain.json")));
        if (!"rbi-terrain".equals(meta.get("format"))) throw new IOException("that isn't an RBI Terrain file");
        if (num(meta, "version") > Exports.FORMAT_VERSION) throw new IOException("this file was made by a newer RBI Terrain. Update to open it");
        int w = (int) num(meta, "width"), h = (int) num(meta, "height");
        if (w < 2 || h < 2 || (long) w * h > MOST_CELLS) throw new IOException("this file's size can't be right: " + w + " x " + h);
        List<?> b = (List<?>) meta.get("box");
        GeoBox box = new GeoBox(d(b.get(0)), d(b.get(1)), d(b.get(2)), d(b.get(3)));
        TerrainModel m = new TerrainModel(String.valueOf(meta.get("name")), box, num(meta, "cellMetres"), w, h);
        byte[] hs = parts.get("heights.f32");
        if (hs.length != w * h * 4 || !(m.cell > 0) || Double.isInfinite(m.cell)) throw new IOException("this RBI Terrain file is damaged: its heights are the wrong size");
        ByteBuffer.wrap(hs).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(m.heights);
        for (int i = 0; i < m.heights.length; i++) if (Float.isNaN(m.heights[i]) || Float.isInfinite(m.heights[i])) m.heights[i] = 0;
        byte[] lc = parts.get("landcover.u8");
        if (lc != null && lc.length == m.classes.length) System.arraycopy(lc, 0, m.classes, 0, lc.length);
        if (meta.get("credits") instanceof List) for (Object c : (List<?>) meta.get("credits")) m.credits.add(String.valueOf(c));
        if (parts.containsKey("features.json")) {
            Map<?, ?> f = (Map<?, ?>) Json.parse(text(parts.get("features.json")));
            if (f.get("buildings") instanceof List)
                for (Object o : (List<?>) f.get("buildings")) {
                    Map<?, ?> x = (Map<?, ?>) o;
                    double[] ring = doubles(x.get("ring"));
                    if (ring.length >= 8 && ring.length % 2 == 0) m.buildings.add(new TerrainModel.Building(ring, num(x, "height"), (int) num(x, "levels"), str(x, "type", "yes"), str(x, "name", "")));
                }
            if (f.get("ways") instanceof List)
                for (Object o : (List<?>) f.get("ways")) {
                    Map<?, ?> x = (Map<?, ?>) o;
                    double[] line = doubles(x.get("line"));
                    if (line.length >= 4 && line.length % 2 == 0) m.ways.add(new TerrainModel.Way(line, str(x, "kind", "road"), str(x, "type", null), num(x, "width"), str(x, "name", ""),
                            Boolean.TRUE.equals(x.get("bridge")), Boolean.TRUE.equals(x.get("tunnel"))));
                }
        }
        return m;
    }

    /** One part of the package. A few kilobytes can be made to unpack into terabytes, so there's a limit. */
    private static byte[] unpack(InputStream in, String name) throws IOException {
        long most = name.equals("heights.f32") ? MOST_CELLS * 4 : name.equals("landcover.u8") ? MOST_CELLS : 512L << 20;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(1 << 16);
        byte[] some = new byte[1 << 16];
        for (int n; (n = in.read(some)) > 0; ) {
            if (out.size() + (long) n > most) throw new IOException("this RBI Terrain file is damaged: " + name + " is too big");
            out.write(some, 0, n);
        }
        return out.toByteArray();
    }

    private static String text(byte[] b) { return new String(b, StandardCharsets.UTF_8); }

    private static double d(Object o) {
        double v = ((Number) o).doubleValue();
        if (Double.isNaN(v) || Double.isInfinite(v)) throw new IllegalArgumentException("a number is too big");
        return v;
    }
    private static double num(Map<?, ?> m, String k) { Object o = m.get(k); return o instanceof Number ? d(o) : 0; }
    private static String str(Map<?, ?> m, String k, String def) { Object o = m.get(k); return o instanceof String ? (String) o : def; }

    private static double[] doubles(Object o) {
        if (!(o instanceof List)) return new double[0];
        List<?> l = (List<?>) o;
        double[] a = new double[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = d(l.get(i));
        return a;
    }
}
